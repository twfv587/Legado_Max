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
import io.legado.app.torrent.MagnetCenterPolicy
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.magnet.MagnetCenterActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Android 14+ 的用户主动数据传输任务。
 *
 * 相比 dataSync 前台服务，它不受 Android 15 的 6 小时 dataSync 配额限制。
 * Job 循环以 Room 中的资源/下载意图为准，经 [MagnetCenterCoordinator] 同步
 * wanted set 并节流落盘进度；全部任务进入终态/待选状态后主动结束 Job。
 * 播放流活跃时后台宿主停止不挂起正在播放的任务（引擎侧豁免）。
 */
class MagnetTransferJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var transferJob: Job? = null
    private var hostGeneration: Long = 0L

    override fun onStartJob(params: JobParameters): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        hostGeneration = MagnetCenterCoordinator.currentHostGeneration()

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
                while (isActive) {
                    MagnetCenterCoordinator.syncEngineFromStore(
                        this@MagnetTransferJobService,
                        clearSuspend = true,
                        coalesceIfBusy = true,
                    )
                    MagnetCenterCoordinator.persistRuntime(this@MagnetTransferJobService)
                    if (!MagnetCenterCoordinator.hasActiveWork(
                            this@MagnetTransferJobService
                        )
                    ) {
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
        // 活跃本地流也不享受播放豁免。用户下次主动播放单个文件时只恢复该文件。
        val stoppedByUser = stopReason == JobParameters.STOP_REASON_USER
        AppLog.putDebug(
            "[磁力后台诊断] UIDT Job onStopJob：stopReason=$stopReason, " +
                "stoppedByUser=$stoppedByUser, " +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}"
        )
        if (stoppedByUser) {
            // onStopJob 返回后系统可能立即销毁 Service；必须等待 Room 暂停意图提交，
            // 不能把持久化工作放进随后会被 onDestroy 取消的 serviceScope。
            runCatching {
                runBlocking(Dispatchers.IO) {
                    MagnetCenterCoordinator.pauseAll(this@MagnetTransferJobService)
                }
            }.onFailure { error ->
                AppLog.put("UIDT 用户停止后保存暂停状态失败: ${error.localizedMessage}", error, true)
            }
            MagnetTorrentEngine.pauseAllAsync()
            MagnetTorrentEngine.suspendAllAsync("uidt_user_stop")
            return false
        }
        val hostWorkDesired = MagnetCenterCoordinator.isHostWorkDesired()
        if (!MagnetCenterPolicy.shouldSuspendOnUidtStop(stopReason, hostWorkDesired)) {
            // 应用主动替换同 ID Job 时不重调度旧任务；quota/系统回收等停止
            // 则保留活跃工作意图并请求 JobScheduler 重调度，避免任务无人接管。
            val reschedule = MagnetCenterPolicy.shouldRescheduleOnUidtStop(
                stopReason = stopReason,
                hostWorkDesired = hostWorkDesired,
                userStopReason = JobParameters.STOP_REASON_USER,
                appCancelledReason = JobParameters.STOP_REASON_CANCELLED_BY_APP,
            )
            AppLog.putDebug(
                "[磁力后台诊断] UIDT 停止未挂起活跃任务：" +
                    "stopReason=$stopReason, hostWorkDesired=$hostWorkDesired, " +
                    "reschedule=$reschedule"
            )
            return reschedule
        }
        // 系统约束停止不等于用户暂停：非播放任务挂起，活跃流继续等待分块。
        MagnetTorrentEngine.suspendAllAsync("uidt_stop_$stopReason")
        // 是否重调度由 Room 意图决定；这里同步读引擎快照做快速判断，
        // 避免在 onStopJob 主线程阻塞读库。无引擎任务时不重调度。
        return MagnetTorrentEngine.taskSnapshots().any {
            it.phase == MagnetTorrentEngine.Phase.WAITING_METADATA ||
                it.phase == MagnetTorrentEngine.Phase.DOWNLOADING
        }
    }

    override fun onDestroy() {
        transferJob?.cancel()
        serviceScope.cancel()
        // READY 待选时 Job 正常结束也会走到这里；引擎会豁免活跃本地流，
        // 用户随后点选文件时 selectFile 只清该任务的挂起状态。
        // 但旧 Job 结束与用户添加新资源竞态时，协调器已置位宿主工作意图，
        // 此时无条件 suspendAll 会误挂起刚添加的元数据任务，必须跳过，
        // 等待新调度的宿主接管（添加路径已前台同步引擎，任务不会丢）。
        val hostWorkDesired = MagnetCenterCoordinator.isHostWorkDesired()
        AppLog.putDebug(
            "[磁力后台诊断] UIDT Job onDestroy：" +
                "hasActiveStream=${TorrentStreamServer.hasActiveStream()}, " +
                "hostWorkDesired=$hostWorkDesired"
        )
        if (MagnetCenterCoordinator.shouldSuspendHost(hostGeneration)) {
            MagnetTorrentEngine.suspendAllAsync("uidt_destroy")
        } else {
            AppLog.putDebug(
                "[磁力后台诊断] 宿主销毁但仍有活跃工作，跳过挂起等待新宿主接管"
            )
        }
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
                Intent(this, MagnetCenterActivity::class.java),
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
                // 同 ID 重复 schedule 会取消正在运行的旧 Job 并触发 onStopJob；
                // 已有 pending/running Job 时直接复用，避免元数据任务被反复挂起。
                if (scheduler.getPendingJob(JOB_ID) != null) return true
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
