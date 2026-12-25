package io.legado.app.help.glide

import android.widget.ImageView
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestBuilder
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import java.util.WeakHashMap

/**
 * 对 ImageView 的 Glide 封面请求提供有限次重试。
 *
 * 重试回调绑定到目标 View：条目复用或 View 脱离窗口时可取消待执行的重试，
 * 避免旧作品的失败回调在新作品绑定后再次发起请求。
 */
internal object CoverRequestRetry {
    private const val MAX_ATTEMPTS = 2
    private const val RETRY_DELAY_MS = 1_000L

    private val pendingRetries = WeakHashMap<ImageView, Runnable>()

    fun load(
        builder: RequestBuilder<android.graphics.drawable.Drawable>,
        imageView: ImageView,
    ) {
        cancel(imageView)
        var attempt = 1

        fun startRequest() {
            builder.clone()
                .addListener(object : RequestListener<android.graphics.drawable.Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<android.graphics.drawable.Drawable>,
                        isFirstResource: Boolean,
                    ): Boolean {
                        if (attempt >= MAX_ATTEMPTS) {
                            clearPending(imageView)
                            return false
                        }

                        attempt++
                        val retry = Runnable {
                            clearPending(imageView)
                            startRequest()
                        }
                        synchronized(pendingRetries) {
                            pendingRetries[imageView] = retry
                        }
                        imageView.postDelayed(retry, RETRY_DELAY_MS)
                        // 保留当前占位图，避免第一次失败时立即闪现错误图。
                        return true
                    }

                    override fun onResourceReady(
                        resource: android.graphics.drawable.Drawable,
                        model: Any,
                        target: Target<android.graphics.drawable.Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean,
                    ): Boolean {
                        clearPending(imageView)
                        return false
                    }
                })
                .into(imageView)
        }

        startRequest()
    }

    fun cancel(imageView: ImageView) {
        val retry = synchronized(pendingRetries) {
            pendingRetries.remove(imageView)
        }
        retry?.let(imageView::removeCallbacks)
    }

    private fun clearPending(imageView: ImageView) {
        synchronized(pendingRetries) {
            pendingRetries.remove(imageView)
        }
    }
}
