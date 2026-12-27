package io.legado.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.NotificationId
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.ui.video.magnet.MagnetPlaybackActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 持有 BT 会话的前台服务。
 *
 * Activity 退出后服务继续持有 libtorrent SessionManager，避免磁力下载随页面销毁而停止。
 * 磁力 URI 会持久化；系统重建服务时重新提交任务，libtorrent 负责校验已有数据。
 */
class MagnetDownloadService : BaseService() {

    @Volatile
    private var engineStarted = false

    private val addedMagnets = ConcurrentHashMap.newKeySet<String>()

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
        when (intent?.action) {
            ACTION_ADD -> {
                val magnetUri = intent.getStringExtra(EXTRA_MAGNET_URI)?.trim().orEmpty()
                if (magnetUri.startsWith("magnet:?", ignoreCase = true)) {
                    rememberMagnet(magnetUri)
                    enqueueMagnet(magnetUri)
                }
            }

            else -> restoreMagnets()
        }
        return START_STICKY
    }

    private fun enqueueMagnet(magnetUri: String) {
        if (!addedMagnets.add(magnetUri)) {
            if (engineStarted) MagnetTorrentEngine.resumeAll()
            return
        }
        lifecycleScope.launch {
            try {
                if (!engineStarted) {
                    MagnetTorrentEngine.start()
                    engineStarted = true
                }
                withContext(Dispatchers.IO) {
                    MagnetTorrentEngine.addMagnet(
                        magnetUri,
                        File(filesDir, "magnet_torrents"),
                    )
                }
            } catch (error: Throwable) {
                addedMagnets.remove(magnetUri)
                AppLog.put("启动磁力任务失败: ${error.localizedMessage}", error, true)
            }
        }
    }

    private fun rememberMagnet(magnetUri: String) {
        val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val magnets = preferences.getStringSet(KEY_MAGNETS, emptySet()).orEmpty().toMutableSet()
        if (magnets.add(magnetUri)) {
            preferences.edit().putStringSet(KEY_MAGNETS, magnets).apply()
        }
    }

    private fun restoreMagnets() {
        val magnets = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getStringSet(KEY_MAGNETS, emptySet())
            .orEmpty()
            .toList()
        magnets.forEach(::enqueueMagnet)
    }

    /**
     * Android 15+ 对 dataSync 前台服务有系统运行时限。
     * 到达系统时限时必须尽快停止服务；先暂停会话，避免服务退出后仍无提示地消耗流量。
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        MagnetTorrentEngine.pauseAll()
        super.onTimeout(startId, fgsType)
    }

    /**
     * 从最近任务划掉 App 不代表用户要求停止磁力下载。
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // 刻意不调用 BaseService.onTaskRemoved()，其默认行为会 stopSelf()。
    }

    companion object {
        private const val ACTION_ADD = "io.legado.app.action.ADD_MAGNET"
        private const val EXTRA_MAGNET_URI = "magnet_uri"
        private const val PREFERENCES = "magnet_download_service"
        private const val KEY_MAGNETS = "magnet_uris"

        fun start(context: Context, magnetUri: String) {
            val intent = Intent(context, MagnetDownloadService::class.java)
                .setAction(ACTION_ADD)
                .putExtra(EXTRA_MAGNET_URI, magnetUri)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
