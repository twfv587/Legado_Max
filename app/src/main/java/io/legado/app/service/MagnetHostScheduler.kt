package io.legado.app.service

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import io.legado.app.constant.AppLog

/**
 * 磁力后台宿主调度入口：Android 14+ 使用 UIDT Job，低版本使用前台 Service。
 * 调度失败只返回 false 交给 UI/协调器提示，绝不抛异常崩溃；任务意图已落 Room，
 * 下次进入磁力中心或前台播放时仍可恢复。
 */
internal object MagnetHostScheduler {

    fun schedule(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                MagnetTransferJobService.schedule(context)
            } else {
                val intent = Intent(context, MagnetDownloadService::class.java)
                ContextCompat.startForegroundService(context, intent)
                true
            }
        } catch (error: Throwable) {
            AppLog.put("启动磁力后台任务失败: ${error.localizedMessage}", error, true)
            false
        }
    }

    fun cancelAndStop(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            MagnetTransferJobService.cancel(context)
        }
        context.stopService(Intent(context, MagnetDownloadService::class.java))
    }
}
