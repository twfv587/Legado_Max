package io.legado.app.service

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.NotificationId
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.magnet.MagnetPlaybackActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 14+ 的用户主动数据传输任务。
 *
 * 相比 dataSync 前台服务，它不受 Android 15 的 6 小时 dataSync 配额限制。
 * Job 循环以 [MagnetTaskStore] 的逐任务记录为准：暂停、选中文件和完成状态都按任务应用，
 * 单条坏任务只记录失败并跳过，不毒化其他任务；全部任务进入终态/待选状态后主动结束 Job。
 */
class MagnetTransferJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var transferJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false

        setNotification(
            params,
            NotificationId.MagnetDownloadService,
            createNotification(),
            JobService.JOB_END_NOTIFICATION_POLICY_REMOVE,
        )

        transferJob?.cancel()
        transferJob = serviceScope.launch {
            var needsReschedule = false
            try {
                if (!MagnetTorrentEngine.isSupportedDevice()) {
                    AppLog.put("磁力后台任务不受当前设备支持", null, true)
                    return@launch
                }
                if (!MagnetTorrentEngine.isStarted()) {
                    MagnetTorrentEngine.start()
                }
                MagnetTorrentEngine.resumeFromSuspend()

                val failedTaskKeys = mutableSetOf<String>()
                while (isActive) {
                    val records = MagnetTaskStore.getAllRecords(this@MagnetTransferJobService)
                    if (records.isEmpty()) break
                    val snapshotByKey = MagnetTorrentEngine.taskSnapshots()
                        .associateBy { it.taskKey }

                    records.forEach { record ->
                        if (record.taskKey in failedTaskKeys) return@forEach
                        // 终态失败不靠周期同步自动重试，用户显式恢复后 phase 才会变化。
                        if (snapshotByKey[record.taskKey]?.phase ==
                            MagnetTorrentEngine.Phase.FAILED
                        ) {
                            return@forEach
                        }
                        try {
                            MagnetTorrentEngine.addMagnet(
                                magnetUri = record.magnetUri,
                                saveDirectory = File(filesDir, "magnet_torrents"),
                                selectedFile = record.selectedFile,
                                selectionUpdatedAtMs = record.selectionUpdatedAtMs,
                                paused = record.paused,
                                completed = record.completed,
                                stateUpdatedAtMs = record.updatedAtMs,
                            )
                        } catch (error: Throwable) {
                            if (error is CancellationException) throw error
                            failedTaskKeys += record.taskKey
                            AppLog.put(
                                "磁力任务启动失败，已跳过该任务: ${error.localizedMessage}",
                                error,
                                true,
                            )
                        }
                    }

                    // 同步引擎终态到持久化记录，重启后不重复做种/不误判完成。
                    val recordsByKey = records.associateBy { it.taskKey }
                    MagnetTorrentEngine.taskSnapshots().forEach { snapshot ->
                        if (snapshot.phase == MagnetTorrentEngine.Phase.COMPLETED &&
                            recordsByKey[snapshot.taskKey]?.completed != true
                        ) {
                            MagnetTaskStore.setTaskCompleted(
                                this@MagnetTransferJobService,
                                snapshot.taskKey,
                                completed = true,
                            )
                        }
                    }

                    val snapshots = MagnetTorrentEngine.taskSnapshots()
                    val hasActiveWork = records.any { record ->
                        if (record.paused) return@any false
                        if (record.taskKey in failedTaskKeys) return@any false
                        val snapshot = snapshots.firstOrNull { it.taskKey == record.taskKey }
                        when (snapshot?.phase) {
                            MagnetTorrentEngine.Phase.WAITING_METADATA,
                            MagnetTorrentEngine.Phase.DOWNLOADING,
                            null -> true
                            // 已完成任务重启后仍需拿回元数据才能展示/播放。
                            MagnetTorrentEngine.Phase.COMPLETED -> !snapshot.hasMetadata
                            else -> false
                        }
                    }
                    if (!hasActiveWork) {
                        // 添加失败可能是瞬时错误，请求系统退避重调度而非永久停摆。
                        needsReschedule = failedTaskKeys.isNotEmpty() &&
                            records.any { !it.paused && !it.completed }
                        break
                    }
                    delay(2_000L)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                AppLog.put("磁力后台任务运行失败: ${error.localizedMessage}", error, true)
                needsReschedule = true
            } finally {
                withContext(Dispatchers.Main) {
                    jobFinished(params, needsReschedule)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        transferJob?.cancel()
        transferJob = null
        val stopReason = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.stopReason
        } else {
            -1
        }
        // 用户从系统任务管理器停止 UIDT 后不能擅自重新调度；把期望状态落为暂停，
        // 活跃本地流也不享受播放豁免。用户下次主动播放单个任务时只恢复该任务。
        val stoppedByUser = stopReason == JobParameters.STOP_REASON_USER
        AppLog.putDebug(
            "[磁力后台诊断] UIDT Job onStopJob：stopReason=$stopReason, " +
                "stoppedByUser=$stoppedByUser, " +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}"
        )
        if (stoppedByUser) {
            MagnetTaskStore.setAllPaused(this, paused = true)
            MagnetTorrentEngine.pauseAll()
            MagnetTorrentEngine.suspendAll("uidt_user_stop")
            return false
        }
        // 系统约束停止不等于用户暂停：非播放任务挂起，活跃流继续等待分块。
        MagnetTorrentEngine.suspendAll("uidt_stop_$stopReason")
        val hasUnfinished = MagnetTaskStore.getAllRecords(this).any {
            !it.paused && !it.completed
        }
        return hasUnfinished
    }

    override fun onDestroy() {
        transferJob?.cancel()
        serviceScope.cancel()
        // READY 待选时 Job 正常结束也会走到这里；引擎会豁免活跃本地流，
        // 用户随后点选文件时 selectFile 只清该任务的挂起状态。
        AppLog.putDebug(
            "[磁力后台诊断] UIDT Job onDestroy：" +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}"
        )
        MagnetTorrentEngine.suspendAll("uidt_destroy")
        super.onDestroy()
    }

    private fun createNotification() = NotificationCompat.Builder(this, AppConst.channelIdDownload)
        .setSmallIcon(R.drawable.ic_download)
        .setContentTitle(getString(R.string.magnet_download_running))
        .setContentText(getString(R.string.magnet_download_notification))
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                NotificationId.MagnetDownloadService,
                Intent(this, MagnetPlaybackActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .build()

    companion object {
        private const val JOB_ID = 0x4D47

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        fun cancel(context: Context) {
            runCatching {
                context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            }
        }

        /**
         * 调度 UIDT Job。后台状态、用户刚从系统停止等情况下系统可能拒绝；
         * 返回 false 交给调用方提示，绝不抛异常崩溃。
         */
        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        fun schedule(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
            return try {
                val scheduler = context.getSystemService(JobScheduler::class.java)
                    ?: return false
                val jobInfo = JobInfo.Builder(
                    JOB_ID,
                    ComponentName(context, MagnetTransferJobService::class.java),
                )
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setUserInitiated(true)
                    .setEstimatedNetworkBytes(
                        JobInfo.NETWORK_BYTES_UNKNOWN.toLong(),
                        JobInfo.NETWORK_BYTES_UNKNOWN.toLong(),
                    )
                    .build()
                val scheduled = scheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS
                if (!scheduled) {
                    AppLog.put("系统拒绝安排磁力后台任务，任务已保存待下次前台恢复", null, true)
                }
                scheduled
            } catch (error: Throwable) {
                AppLog.put("安排磁力后台任务失败: ${error.localizedMessage}", error, true)
                false
            }
        }
    }
}
