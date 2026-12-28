package io.legado.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.NotificationId
import io.legado.app.torrent.MagnetFileSelection
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.magnet.MagnetPlaybackActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 持有 BT 会话的前台服务（Android 14 以下；14+ 使用 UIDT Job）。
 *
 * 任务身份、选中文件、暂停/完成状态统一保存在 [MagnetTaskStore]；
 * Service/Job 实例不保存 addedMagnets/engineStarted 之类易过期状态，
 * 是否已添加、引擎是否启动都以 [MagnetTorrentEngine] 为准，清缓存后不会残留。
 */
class MagnetDownloadService : BaseService() {

    private var monitorJob: Job? = null

    override fun startForegroundNotification() {
        val openIntent = PendingIntent.getActivity(
            this,
            NotificationId.MagnetDownloadService,
            Intent(this, MagnetPlaybackActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, AppConst.channelIdDownload)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(getString(R.string.magnet_download_running))
            .setContentText(getString(R.string.magnet_download_notification))
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        startForeground(NotificationId.MagnetDownloadService, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val generation = MagnetTaskStore.currentGeneration()
        // 始终全量恢复：进程被杀后只添加单个任务会让其他未暂停任务停摆。
        restoreMagnets(generation)
        startMonitor()
        return START_STICKY
    }

    private fun enqueueRecord(taskKey: String, generation: Long) {
        lifecycleScope.launch {
            try {
                // 执行前重新读取记录：清理/删除后迟到的协程不能复活旧任务。
                if (generation != MagnetTaskStore.currentGeneration()) return@launch
                val record = MagnetTaskStore.find(this@MagnetDownloadService, taskKey)
                    ?: return@launch
                if (!MagnetTorrentEngine.isSupportedDevice()) {
                    AppLog.put("磁力任务不受当前设备支持", null, true)
                    return@launch
                }
                if (!MagnetTorrentEngine.isStarted()) {
                    MagnetTorrentEngine.start()
                }
                MagnetTorrentEngine.resumeFromSuspend()
                withContext(Dispatchers.IO) {
                    // 再次核对，避免引擎启动期间任务被删除/清理。
                    val latest = MagnetTaskStore.find(this@MagnetDownloadService, taskKey)
                        ?: return@withContext
                    MagnetTorrentEngine.addMagnet(
                        magnetUri = latest.magnetUri,
                        saveDirectory = File(filesDir, "magnet_torrents"),
                        selectedFile = latest.selectedFile,
                        selectionUpdatedAtMs = latest.selectionUpdatedAtMs,
                        paused = latest.paused,
                        completed = latest.completed,
                        stateUpdatedAtMs = latest.updatedAtMs,
                    )
                }
            } catch (error: Throwable) {
                AppLog.put("启动磁力任务失败: ${error.localizedMessage}", error, true)
            }
        }
    }

    private fun restoreMagnets(generation: Long) {
        MagnetTaskStore.getAllRecords(this).forEach { record ->
            enqueueRecord(record.taskKey, generation)
        }
    }

    /** 无 active work（全部暂停/完成/待选/失败）时主动结束 FGS，避免常驻通知。 */
    private fun startMonitor() {
        if (monitorJob?.isActive == true) return
        monitorJob = lifecycleScope.launch {
            while (isActive) {
                delay(2_000L)
                val records = MagnetTaskStore.getAllRecords(this@MagnetDownloadService)
                if (records.isEmpty()) {
                    stopSelf()
                    break
                }
                val snapshots = MagnetTorrentEngine.taskSnapshots()
                    .associateBy { it.taskKey }
                val hasActiveWork = records.any { record ->
                    if (record.paused) return@any false
                    val snapshot = snapshots[record.taskKey]
                    when (snapshot?.phase) {
                        MagnetTorrentEngine.Phase.WAITING_METADATA,
                        MagnetTorrentEngine.Phase.DOWNLOADING,
                        null -> true
                        MagnetTorrentEngine.Phase.COMPLETED -> !snapshot.hasMetadata
                        else -> false
                    }
                }
                if (!hasActiveWork) {
                    stopSelf()
                    break
                }
            }
        }
    }

    /**
     * Android 15+ 对 dataSync 前台服务有系统运行时限。
     * 到达时限后把任务期望状态落为暂停，避免服务反复重启消耗配额；用户可手动恢复。
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        MagnetTaskStore.setAllPaused(this, paused = true)
        MagnetTorrentEngine.pauseAll()
        super.onTimeout(startId, fgsType)
    }

    /**
     * 从最近任务划掉 App 不代表用户要求停止磁力下载。
     */
    @Suppress("MissingSuperCall")
    override fun onTaskRemoved(rootIntent: Intent?) {
        // 刻意不调用 BaseService.onTaskRemoved()，其默认行为会 stopSelf()。
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        AppLog.putDebug(
            "[磁力后台诊断] 前台 Service onDestroy：" +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}"
        )
        MagnetTorrentEngine.suspendAll("foreground_service_destroy")
        super.onDestroy()
    }

    companion object {
        data class StartResult(
            val record: MagnetTaskRecord,
            val scheduled: Boolean,
        )

        data class ClearResult(
            val cacheDeleted: Boolean,
        )

        /**
         * 添加/合并任务。用户主动获取时只恢复该任务，不连带恢复其他已暂停任务。
         * 调度失败不抛异常：任务已持久化，scheduled=false 由 UI 提示。
         */
        fun start(
            context: Context,
            magnetUri: String,
            resumeTask: Boolean = true,
        ): StartResult {
            val record = MagnetTaskStore.add(context, magnetUri, resumeTask = resumeTask)
            if (resumeTask) {
                // 只恢复用户刚操作的任务；后台宿主真正启动时再清全部挂起。
                MagnetTorrentEngine.setTaskPaused(record.taskKey, paused = false)
            }
            return StartResult(record, scheduleOrStartService(context, record))
        }

        fun pauseAll(context: Context) {
            MagnetTaskStore.setAllPaused(context, paused = true)
            MagnetTorrentEngine.pauseAll()
        }

        /** @return 后台调度是否成功；无任务时视为成功。 */
        fun resumeAll(context: Context): Boolean {
            val records = MagnetTaskStore.setAllPaused(context, paused = false)
            MagnetTorrentEngine.resumeAll()
            if (records.isEmpty()) return true
            return scheduleOrStartService(context, records.first())
        }

        /** 用户主动播放/获取单个任务时恢复它，其他任务保持原暂停状态。 */
        fun resumeTask(context: Context, taskKey: String): Boolean {
            val record = MagnetTaskStore.setTaskPaused(context, taskKey, paused = false)
                ?: return false
            MagnetTorrentEngine.setTaskPaused(record.taskKey, paused = false)
            return scheduleOrStartService(context, record)
        }

        /**
         * 前台播放的进程内兜底：UIDT/FGS 调度失败时，只要进程和播放器还在，
         * 就启动/复用现有 libtorrent session 并只恢复当前任务下载首块。
         * 已删除任务在记录层已不存在，不会被这里复活。
         */
        suspend fun ensurePlaybackEngine(context: Context, taskKey: String): Boolean {
            val record = MagnetTaskStore.find(context, taskKey) ?: return false
            if (!MagnetTorrentEngine.isSupportedDevice()) return false
            if (!MagnetTorrentEngine.isStarted()) {
                MagnetTorrentEngine.start()
            }
            val latest = MagnetTaskStore.find(context, taskKey) ?: return false
            MagnetTorrentEngine.addMagnet(
                magnetUri = latest.magnetUri,
                saveDirectory = File(context.filesDir, "magnet_torrents"),
                selectedFile = latest.selectedFile,
                selectionUpdatedAtMs = latest.selectionUpdatedAtMs,
                paused = false,
                completed = latest.completed,
                stateUpdatedAtMs = latest.updatedAtMs,
            )
            MagnetTorrentEngine.setTaskPaused(record.taskKey, paused = false)
            return true
        }

        fun persistSelection(
            context: Context,
            taskKey: String,
            selection: MagnetFileSelection?,
        ) {
            MagnetTaskStore.setSelectedFile(context, taskKey, selection)
        }

        /**
         * 删除单个任务。剩余任务由正在运行的 Job/Service 循环自然接管，
         * 不再先取消再重新调度，避免后台调度失败让剩余任务停摆。
         */
        fun deleteTask(context: Context, magnetUriOrTaskKey: String): Boolean {
            val removed = MagnetTaskStore.remove(context, magnetUriOrTaskKey)
            MagnetTorrentEngine.removeMagnet(magnetUriOrTaskKey)
            removed?.let { record ->
                TorrentStreamServer.activeIdentity()
                    ?.takeIf { it.taskKey == record.taskKey }
                    ?.let { TorrentStreamServer.stopIfMatches(it) }
            }
            val remaining = MagnetTaskStore.getAllRecords(context)
            if (remaining.isEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    MagnetTransferJobService.cancel(context)
                }
                context.stopService(Intent(context, MagnetDownloadService::class.java))
                return true
            }
            return scheduleOrStartService(context, remaining.first())
        }

        suspend fun clearAllAndCache(context: Context): ClearResult {
            MagnetTaskStore.clear(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                MagnetTransferJobService.cancel(context)
            }
            context.stopService(Intent(context, MagnetDownloadService::class.java))
            TorrentStreamServer.stop()
            MagnetTorrentEngine.shutdown()
            val cacheDir = File(context.filesDir, "magnet_torrents")
            val deleted = !cacheDir.exists() || cacheDir.deleteRecursively()
            if (!deleted) {
                AppLog.put("清理磁力缓存目录失败", null, true)
            }
            return ClearResult(cacheDeleted = deleted)
        }

        private fun scheduleOrStartService(
            context: Context,
            @Suppress("UNUSED_PARAMETER") record: MagnetTaskRecord,
        ): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    MagnetTransferJobService.schedule(context)
                } else {
                    // 无 action 表示全量恢复所有任务。
                    val intent = Intent(context, MagnetDownloadService::class.java)
                    ContextCompat.startForegroundService(context, intent)
                    true
                }
            } catch (error: Throwable) {
                AppLog.put("启动磁力后台任务失败: ${error.localizedMessage}", error, true)
                false
            }
        }
    }
}
