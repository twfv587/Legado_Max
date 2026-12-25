package io.legado.app.help.glide

import android.content.Context
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.view.View
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.HttpException
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 封面失败分类与重试退避策略。
 *
 * 永久性 HTTP 4xx、Wi-Fi 限制和解密失败不重试；连接异常、超时、
 * 408/425、429 与 5xx 可有限重试。429 使用较长退避，避免继续触发限流。
 */
internal object CoverRetryPolicy {
    private const val IO_RETRY_DELAY_MS = 1_000L
    private const val SERVER_RETRY_DELAY_MS = 5_000L
    private const val RATE_LIMIT_RETRY_DELAY_MS = 30_000L

    fun retryDelay(error: Throwable?): Long? {
        val causes = when (error) {
            is GlideException -> error.rootCauses
            null -> emptyList()
            else -> listOf(error)
        }
        val httpError = causes.filterIsInstance<HttpException>().firstOrNull()
        if (httpError != null) {
            return when (httpError.statusCode) {
                408, 425 -> IO_RETRY_DELAY_MS
                429 -> RATE_LIMIT_RETRY_DELAY_MS
                in 500..599 -> SERVER_RETRY_DELAY_MS
                else -> null
            }
        }
        return if (causes.any { it is IOException }) IO_RETRY_DELAY_MS else null
    }
}

/**
 * 进程级网络恢复信号。只注册一个系统网络回调，避免每个封面 View/Compose 条目
 * 各自注册 callback；默认网络重新可用时，仍在组合中的封面会重新发起一次受控加载。
 */
internal object CoverNetworkRetrySignal {
    private val revision = MutableStateFlow(0L)
    private val availableNetworks = mutableSetOf<Network>()
    private var hasSeenAvailableNetwork = false
    @Volatile
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun observe(context: Context): StateFlow<Long> {
        if (callback == null) {
            synchronized(this) {
                if (callback == null) {
                    val manager = context.applicationContext
                        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    if (manager != null) {
                        // 预填当前在线网络，避免注册回调时系统立即发送的初始 onAvailable
                        // 被误判为网络恢复，导致刚进入页面就重复下载所有可见封面。
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            manager.allNetworks.forEach { network ->
                                if (
                                    manager.getNetworkCapabilities(network)
                                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                                ) {
                                    availableNetworks.add(network)
                                }
                            }
                        }
                        hasSeenAvailableNetwork = true
                        val networkCallback = object : ConnectivityManager.NetworkCallback() {
                            override fun onAvailable(network: Network) {
                                synchronized(this@CoverNetworkRetrySignal) {
                                    // 新的网络接口可用时重新加载；即使移动网络仍在线，
                                    // Wi-Fi-only 封面也需要在 Wi-Fi 恢复后重试。
                                    if (availableNetworks.add(network) && hasSeenAvailableNetwork) {
                                        revision.update { it + 1L }
                                    }
                                }
                            }

                            override fun onLost(network: Network) {
                                synchronized(this@CoverNetworkRetrySignal) {
                                    availableNetworks.remove(network)
                                }
                            }
                        }
                        runCatching {
                            manager.registerNetworkCallback(
                                NetworkRequest.Builder()
                                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                                    .build(),
                                networkCallback
                            )
                            callback = networkCallback
                        }
                    }
                }
            }
        }
        return revision.asStateFlow()
    }

    /** 供页面级手动刷新入口调用；不直接发起请求，只让当前可见封面重新执行加载。 */
    fun requestReload() {
        revision.update { it + 1L }
    }
}

/**
 * 对 ImageView 的 Glide 封面请求提供有限次重试和统一生命周期管理。
 *
 * View 重新绑定、脱离窗口或主动取消时，会同时清理延迟重试和正在执行的 Glide 请求。
 * 每次加载使用独立 generation，避免旧请求的迟到回调重新启动重试。
 */
internal object CoverRequestRetry {
    private const val MAX_ATTEMPTS = 2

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
                            val retryDelay = CoverRetryPolicy.retryDelay(e)
                            if (attempt >= MAX_ATTEMPTS || retryDelay == null) {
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
                                view.postDelayed(retry, retryDelay)
                            }
                            // 保留占位图，避免首次失败时立即闪现错误图。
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
