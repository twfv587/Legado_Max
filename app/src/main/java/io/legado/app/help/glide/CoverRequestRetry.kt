package io.legado.app.help.glide

import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * 对 ImageView 的 Glide 封面请求提供有限次重试和统一生命周期管理。
 *
 * View 重新绑定、脱离窗口或主动取消时，会同时清理延迟重试和正在执行的 Glide 请求。
 * 每次加载使用独立 generation，避免旧请求的迟到回调重新启动重试。
 */
internal object CoverRequestRetry {
    private const val MAX_ATTEMPTS = 2
    private const val RETRY_DELAY_MS = 1_000L

    private data class RequestState(
        var generation: Long = 0L,
        var retry: Runnable? = null,
    )

    private val requestStates = WeakHashMap<ImageView, RequestState>()
    private val observedViews = WeakHashMap<ImageView, View.OnAttachStateChangeListener>()

    /**
     * 在 View 脱离窗口时执行调用方的清理逻辑。
     * Listener 只持有 View 的弱引用，避免因监听器造成 View 泄漏。
     */
    fun observeDetach(imageView: ImageView, onDetach: (ImageView) -> Unit) {
        synchronized(observedViews) {
            if (observedViews.containsKey(imageView)) return

            val viewRef = WeakReference(imageView)
            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit

                override fun onViewDetachedFromWindow(view: View) {
                    viewRef.get()?.let(onDetach)
                }
            }
            observedViews[imageView] = listener
            imageView.addOnAttachStateChangeListener(listener)
        }
    }

    fun load(
        builder: RequestBuilder<Drawable>,
        imageView: ImageView,
    ) {
        observeDetach(imageView) { cancel(it) }
        cancel(imageView)

        val viewRef = WeakReference(imageView)
        val generation = synchronized(requestStates) {
            requestStates.getOrPut(imageView) { RequestState() }.generation
        }
        var attempt = 1

        fun isCurrent(): Boolean {
            val view = viewRef.get() ?: return false
            return synchronized(requestStates) {
                requestStates[view]?.generation == generation
            }
        }

        fun clearPending() {
            val view = viewRef.get() ?: return
            val retry = synchronized(requestStates) {
                val state = requestStates[view]
                if (state?.generation == generation) {
                    state.retry.also { state.retry = null }
                } else {
                    null
                }
            }
            retry?.let(view::removeCallbacks)
        }

        lateinit var startRequest: () -> Unit
        startRequest = {
            val view = viewRef.get()
            if (view != null && isCurrent()) {
                builder.clone()
                    .addListener(object : RequestListener<Drawable> {
                        override fun onLoadFailed(
                            e: GlideException?,
                            model: Any?,
                            target: Target<Drawable>,
                            isFirstResource: Boolean,
                        ): Boolean {
                            if (!isCurrent()) return true
                            if (attempt >= MAX_ATTEMPTS) {
                                clearPending()
                                return false
                            }

                            attempt++
                            val retry = Runnable {
                                clearPending()
                                if (isCurrent()) startRequest()
                            }
                            val stored = synchronized(requestStates) {
                                val state = requestStates[view]
                                if (state?.generation == generation) {
                                    state.retry = retry
                                    true
                                } else {
                                    false
                                }
                            }
                            if (stored) {
                                view.postDelayed(retry, RETRY_DELAY_MS)
                            }
                            // 保留占位图，避免第一次失败时立即闪现错误图。
                            return true
                        }

                        override fun onResourceReady(
                            resource: Drawable,
                            model: Any,
                            target: Target<Drawable>?,
                            dataSource: DataSource,
                            isFirstResource: Boolean,
                        ): Boolean {
                            if (!isCurrent()) return true
                            clearPending()
                            return false
                        }
                    })
                    .into(view)
            }
        }

        startRequest()
    }

    /**
     * 使当前请求代次失效，移除待执行重试，并清除在途 Glide 请求。
     */
    fun cancel(imageView: ImageView) {
        val retry = synchronized(requestStates) {
            val state = requestStates.getOrPut(imageView) { RequestState() }
            state.generation++
            state.retry.also { state.retry = null }
        }
        retry?.let(imageView::removeCallbacks)
        runCatching {
            Glide.with(imageView).clear(imageView)
        }
    }
}
