package io.legado.app.service

import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.NotificationId
import io.legado.app.torrent.MagnetCenterPolicy
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.magnet.MagnetCenterActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * 持有 BT 会话的前台服务（Android 14 以下；14+ 使用 UIDT Job）。
 *
 * Room 是资源/下载意图的事实来源，[MagnetCenterCoordinator] 负责把 wanted set
 * 同步到引擎并节流落盘进度。Service 本身不保存任务列表状态，清缓存/删除后
 * 不会残留旧任务；无 active work 时主动结束，避免常驻通知。
 */
class MagnetDownloadService : BaseService() {

    private var monitorJob: Job? = null
    private var hostGeneration: Long = 0L
    private var latestStartId: Int = 0

    override fun startForegroundNotification() {
        val openIntent = PendingIntent.getActivity(
            this,
            NotificationId.MagnetDownloadService,
            Intent(this, MagnetCenterActivity::class.java),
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
        latestStartId = startId
        hostGeneration = MagnetCenterCoordinator.currentHostGeneration()
        startMonitor()
        return START_STICKY
    }

    private fun startMonitor() {
        if (monitorJob?.isActive == true) return
        monitorJob = lifecycleScope.launch {
            try {
                if (!MagnetTorrentEngine.isSupportedDevice()) {
                    AppLog.put("磁力任务不受当前设备支持", null, true)
                    stopSelf(latestStartId)
                    return@launch
                }
                while (isActive) {
                    withContext(Dispatchers.IO) {
                        MagnetCenterCoordinator.syncEngineFromStore(
                            this@MagnetDownloadService,
                            clearSuspend = true,
                            coalesceIfBusy = true,
                        )
                        MagnetCenterCoordinator.persistRuntime(this@MagnetDownloadService)
                    }
                    if (!MagnetCenterCoordinator.hasActiveWork(this@MagnetDownloadService)) {
                        stopSelf(latestStartId)
                        break
                    }
                    delay(2_000L)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                AppLog.put("磁力前台服务运行失败: ${error.localizedMessage}", error, true)
                stopSelf(latestStartId)
            }
        }
    }

    /**
     * Android 15+ 对 dataSync 前台服务有系统运行时限。
     * 到达时限后把下载期望状态落为暂停，避免服务反复重启消耗配额；用户可手动恢复。
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ 到达 FGS 时限后可能立即销毁 Service；暂停意图必须在返回前提交。
        runCatching {
            runBlocking(Dispatchers.IO) {
                MagnetCenterCoordinator.pauseAll(this@MagnetDownloadService)
            }
        }.onFailure { error ->
            AppLog.put("前台服务超时后保存暂停状态失败: ${error.localizedMessage}", error, true)
        }
        MagnetTorrentEngine.pauseAllAsync()
        super.onTimeout(startId, fgsType)
    }

    /** 从最近任务划掉 App 不代表用户要求停止磁力下载。 */
    @Suppress("MissingSuperCall")
    override fun onTaskRemoved(rootIntent: Intent?) {
        // 刻意不调用 BaseService.onTaskRemoved()，其默认行为会 stopSelf()。
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        // 与 UIDT Job 相同：旧宿主结束与用户添加新资源竞态时，协调器已置位
        // 宿主工作意图，不能无条件挂起刚添加的元数据任务。
        val hostWorkDesired = MagnetCenterCoordinator.isHostWorkDesired()
        AppLog.putDebug(
            "[磁力后台诊断] 前台 Service onDestroy：" +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}, " +
                "hostWorkDesired=$hostWorkDesired"
        )
        if (MagnetCenterCoordinator.shouldSuspendHost(hostGeneration)) {
            MagnetTorrentEngine.suspendAllAsync("foreground_service_destroy")
        } else {
            AppLog.putDebug(
                "[磁力后台诊断] 宿主销毁但仍有活跃工作，跳过挂起等待新宿主接管"
            )
        }
        super.onDestroy()
    }
}
