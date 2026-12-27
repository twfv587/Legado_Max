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
import java.util.concurrent.ConcurrentHashMap

/**
 * Android 14+ 的用户主动数据传输任务。
 *
 * 相比 dataSync 前台服务，它不受 Android 15 的 6 小时 dataSync 配额限制。
 * JobScheduler 持有任务期间的运行唤醒锁，并在网络约束恢复后重新调度。
 */
class MagnetTransferJobService : JobService() {

    @Volatile
    private var engineStarted = false

    private val addedMagnets = ConcurrentHashMap.newKeySet<String>()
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
            try {
                if (!engineStarted) {
                    MagnetTorrentEngine.start()
                    engineStarted = true
                }
                if (MagnetTaskStore.isPaused(this@MagnetTransferJobService)) {
                    MagnetTorrentEngine.pauseAll()
                } else {
                    MagnetTorrentEngine.resumeAll()
                }

                while (isActive) {
                    if (MagnetTaskStore.isPaused(this@MagnetTransferJobService)) {
                        MagnetTorrentEngine.pauseAll()
                        delay(1_000L)
                        continue
                    } else {
                        MagnetTorrentEngine.resumeAll()
                    }
                    val currentTasks = MagnetTaskStore.getAll(this@MagnetTransferJobService).toSet()
                    addedMagnets.retainAll(currentTasks)
                    currentTasks.forEach { magnetUri ->
                        // 只有真正成功交给 libtorrent 后才记录，失败时允许 JobScheduler 重试。
                        if (!addedMagnets.contains(magnetUri)) {
                            MagnetTorrentEngine.addMagnet(
                                magnetUri,
                                File(filesDir, "magnet_torrents"),
                            )
                            addedMagnets.add(magnetUri)
                        }
                    }
                    delay(2_000L)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                AppLog.put("磁力后台任务运行失败: ${error.localizedMessage}", error, true)
                withContext(Dispatchers.Main) {
                    jobFinished(params, true)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        transferJob?.cancel()
        transferJob = null
        MagnetTorrentEngine.pauseAll()
        return true
    }

    override fun onDestroy() {
        transferJob?.cancel()
        serviceScope.cancel()
        MagnetTorrentEngine.pauseAll()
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
            context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        fun schedule(context: Context) {
            check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                "用户主动数据传输任务需要 Android 14 或更高版本"
            }
            val scheduler = context.getSystemService(JobScheduler::class.java)
                ?: error("系统不支持 JobScheduler")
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
            check(scheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS) {
                "系统拒绝安排磁力后台任务"
            }
        }
    }
}