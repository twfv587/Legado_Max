package io.legado.app.help.http

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AndroidRuntimeException
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import io.legado.app.constant.AppConst
import io.legado.app.data.appDb
import io.legado.app.data.entities.BaseSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.CacheManager
import io.legado.app.help.WebCacheManager
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.webView.PooledWebView
import io.legado.app.help.webView.Scope
import io.legado.app.help.webView.WebJsExtensions
import io.legado.app.help.webView.WebJsExtensions.Companion.getInjectionString
import io.legado.app.help.webView.WebJsExtensions.Companion.nameCache
import io.legado.app.help.webView.WebJsExtensions.Companion.nameJava
import io.legado.app.help.webView.WebJsExtensions.Companion.nameSource
import io.legado.app.help.webView.WebViewPool
import io.legado.app.help.source.SourceVerificationHelp
import io.legado.app.model.Debug
import io.legado.app.utils.get
import io.legado.app.utils.runOnUI
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.apache.commons.text.StringEscapeUtils
import splitties.init.appCtx
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 后台webView
 */
class BackstageWebView(
    private val url: String? = null,
    private val html: String? = null,
    private val encode: String? = null,
    private val tag: String? = null,
    private val headerMap: HashMap<String, String>? = null,
    private val sourceRegex: String? = null,
    private val overrideUrlRegex: String? = null,
    private val javaScript: String? = null,
    private var delayTime: Long = 0,
    private val cacheFirst: Boolean = false,
    private val timeout: Long? = null,
    private val result: String? = null,
    private val isRule: Boolean = false,
    private val allowAutoVerification: Boolean = true
) {

    private val mHandler = Handler(Looper.getMainLooper())
    private var callback: Callback? = null
    private var pooledWebView: PooledWebView? = null

    suspend fun getStrResponse(): StrResponse = withTimeout(
        timeout ?: if (allowAutoVerification) 180_000L else 60_000L
    ) {
        suspendCancellableCoroutine { block ->
            block.invokeOnCancellation {
                runOnUI {
                    destroy()
                }
            }
            callback = object : Callback() {
                override fun onResult(response: StrResponse) {
                    if (!block.isCompleted) {
                        block.resume(response)
                    }
                }

                override fun onError(error: Throwable) {
                    if (!block.isCompleted) {
                        block.resumeWithException(error)
                    }
                }
            }
            if (javaScript == null && delayTime == 0L) {
                delayTime = 900L
            }
            runOnUI {
                try {
                    load()
                } catch (error: Throwable) {
                    destroy()
                    block.resumeWithException(error)
                }
            }
        }
    }

    private fun getEncoding(): String {
        return encode ?: "utf-8"
    }

    @Throws(AndroidRuntimeException::class)
    private fun load() {
        val webView = createWebView()
        try {
            when {
                !html.isNullOrEmpty() -> {
                    if (isRule) {
                        webView.addJavascriptInterface(WebCacheManager, nameCache)
                        tag?.let { key ->
                           appDb.bookSourceDao.getBookSource(key)?.let {
                               webView.webChromeClient = object : WebChromeClient() {
                                   /* 监听网页日志 */
                                   override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                                       val messageLevel = consoleMessage.messageLevel().name
                                       val message = consoleMessage.message()
                                       Debug.log(it.bookSourceUrl, "${messageLevel}: $message", true)
                                       return true
                                   }
                               }
                               webView.addJavascriptInterface(it as BaseSource, nameSource)
                               val webJsExtensions = WebJsExtensions(it, null, webView)
                               webView.addJavascriptInterface(webJsExtensions, nameJava)
                            }
                        }
                    }
                    result?.let {
                        CacheManager.put("webview_result", it)
                    }
                    webView.loadDataWithBaseURL(url, html, "text/html", getEncoding(), url)
                }

                else -> if (headerMap == null) {
                    webView.loadUrl(url!!)
                } else {
                    webView.loadUrl(url!!, headerMap)
                }
            }
        } catch (e: Exception) {
            callback?.onError(e)
            destroy()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val pooledWebView = WebViewPool.acquire(appCtx, Scope.GLOBAL)
        this.pooledWebView = pooledWebView
        val webView = pooledWebView.realWebView
        webView.onResume() //缓存库拿的需要激活
        val settings = webView.settings
        settings.blockNetworkImage = true
        settings.userAgentString = headerMap?.get(AppConst.UA_NAME, true) ?: AppConfig.userAgent
        settings.cacheMode = if(cacheFirst) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
        if (sourceRegex.isNullOrBlank() && overrideUrlRegex.isNullOrBlank()) {
            webView.webViewClient = HtmlWebViewClient()
        } else {
            webView.webViewClient = SnifferWebClient()
        }
        return webView
    }

    private fun destroy() {
        pooledWebView?.let { WebViewPool.release(it) }
        pooledWebView = null
    }

    private fun getJs(): String {
        javaScript?.let {
            if (it.isNotEmpty()) {
                return it
            }
        }
        return JS
    }

    private fun setCookie(url: String) {
        tag?.let {
            Coroutine.async(executeContext = IO) {
                val cookie = CookieManager.getInstance().getCookie(url)
                CookieStore.setCookie(it, cookie)
            }
        }
    }

    private inner class HtmlWebViewClient : WebViewClient() {

        private var runnable: EvalJsRunnable? = null
        private var isRedirect = false

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            isRedirect = isRedirect || if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                request.isRedirect
            } else {
                request.url.toString() != view.url
            }
            return super.shouldOverrideUrlLoading(view, request)
        }

        override fun onPageFinished(view: WebView, url: String) {
            setCookie(url)
            result?.let {
                view.evaluateJavascript("window.result = $nameCache.getFromMemory('webview_result')", null)
            }
            val runnable = runnable ?: EvalJsRunnable(view, url, getJs()).also {
                runnable = it
            }
            mHandler.removeCallbacks(runnable)
            mHandler.postDelayed(runnable, 100L + delayTime)
        }

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(
            view: WebView?,
            handler: SslErrorHandler?,
            error: SslError?
        ) {
            handler?.proceed()
        }

        private inner class EvalJsRunnable(
            webView: WebView,
            private val url: String,
            mJavaScript: String
        ) : Runnable {
            private var retry = 0
            private val intervals = listOf(200L, 400L, 600L, 800L, 1000L)
            private val mWebView: WeakReference<WebView> = WeakReference(webView)
            private val jsStr = if (isRule) {
                "$getInjectionString\n$mJavaScript"
            } else mJavaScript
            override fun run() {
                mWebView.get()?.evaluateJavascript(jsStr) {
                    if (pooledWebView != null) {
                        handleResult(it)
                    }
                }
            }

            private fun handleResult(result: String) = Coroutine.async {
                if (result.isNotEmpty() && result != "null") {
                    val content = StringEscapeUtils.unescapeJson(result)
                        .replace(quoteRegex, "")
                    try {
                        val response = buildStrResponse(content)
                        val source = tag?.let { appDb.bookSourceDao.getBookSource(it) }
                        val resultResponse = if (
                            allowAutoVerification &&
                            source != null &&
                            VerificationDetector.isChallenge(
                                url = response.url,
                                statusCode = response.code(),
                                contentType = "text/html",
                                body = content
                            )
                        ) {
                            // Persist the background WebView's current site session before
                            // the visible verification browser is opened.
                            val webCookieManager = CookieManager.getInstance()
                            webCookieManager.flush()
                            CookieStore.setCookie(response.url, webCookieManager.getCookie(response.url))
                            SourceVerificationHelp.getVerificationResult(
                                source = source,
                                url = this@BackstageWebView.url ?: response.url,
                                title = source.getTag(),
                                useBrowser = true,
                                // Re-run the original WebView request below after cookies
                                // have been saved; the browser DOM is not a substitute for its result.
                                refetchAfterSuccess = false,
                                requestHeaders = headerMap?.filterKeys {
                                    !it.equals(io.legado.app.help.http.CookieManager.cookieJarHeader, ignoreCase = true)
                                }
                            )
                            // Re-run this exact WebView request for both the task owner and
                            // requests sharing its verification. This reapplies the original
                            // JavaScript, source regex, redirect handling and request headers.
                            val retryUrl = this@BackstageWebView.url ?: response.url
                            val retryHeaders = HashMap(
                                headerMap?.filterKeys {
                                    !it.equals(
                                        io.legado.app.help.http.CookieManager.cookieJarHeader,
                                        ignoreCase = true
                                    )
                                } ?: emptyMap()
                            )
                            CookieStore.getCookie(retryUrl).takeIf { it.isNotBlank() }?.let { storedCookie ->
                                io.legado.app.help.http.CookieManager.mergeCookies(
                                    retryHeaders["Cookie"],
                                    storedCookie
                                )?.let { retryHeaders["Cookie"] = it }
                            }
                            val retried = BackstageWebView(
                                url = retryUrl,
                                tag = tag,
                                headerMap = retryHeaders,
                                sourceRegex = sourceRegex,
                                overrideUrlRegex = overrideUrlRegex,
                                javaScript = javaScript,
                                delayTime = delayTime,
                                timeout = timeout,
                                result = result,
                                isRule = isRule,
                                allowAutoVerification = false
                            ).getStrResponse()
                            if (
                                VerificationDetector.isChallenge(
                                    url = retried.url,
                                    statusCode = retried.code(),
                                    contentType = "text/html",
                                    body = retried.body.orEmpty()
                                )
                            ) {
                                throw NoStackTraceException("验证后仍返回网站验证页面，请继续完成验证后重试")
                            }
                            retried
                        } else {
                            response
                        }
                        callback?.onResult(resultResponse)
                    } catch (e: Exception) {
                        callback?.onError(e)
                    }
                    mHandler.post {
                        destroy()
                    }
                    return@async
                }
                if (retry > 30) {
                    callback?.onError(NoStackTraceException("js执行超时"))
                    mHandler.post {
                        destroy()
                    }
                    return@async
                }
                val nextDelay = if (retry < intervals.size) {
                    intervals[retry]
                } else {
                    intervals.last()
                }
                retry++
                mHandler.postDelayed(this@EvalJsRunnable, nextDelay)
            }

            private fun buildStrResponse(content: String): StrResponse {
                if (!isRedirect) {
                    return StrResponse(url, content)
                }
                val originUrl = this@BackstageWebView.url ?: url
                val originResponse = Response.Builder()
                    .code(302)
                    .request(Request.Builder().url(originUrl).build())
                    .protocol(Protocol.HTTP_1_1)
                    .message("Found")
                    .build()
                val response = Response.Builder()
                    .code(200)
                    .request(Request.Builder().url(url).build())
                    .protocol(Protocol.HTTP_1_1)
                    .message("OK")
                    .priorResponse(originResponse)
                    .build()
                return StrResponse(response, content)
            }
        }

    }

    private inner class SnifferWebClient : WebViewClient() {

        private var checkingVerification = false
        private var verificationAttempted = false

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            if (shouldOverrideUrlLoading(request.url.toString())) {
                return true
            }
            return super.shouldOverrideUrlLoading(view, request)
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "KotlinRedundantDiagnosticSuppress")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            if (shouldOverrideUrlLoading(url)) {
                return true
            }
            return super.shouldOverrideUrlLoading(view, url)
        }

        private fun shouldOverrideUrlLoading(requestUrl: String): Boolean {
            overrideUrlRegex?.let {
                if (requestUrl.matches(it.toRegex())) {
                    try {
                        val response = StrResponse(url!!, requestUrl)
                        callback?.onResult(response)
                    } catch (e: Exception) {
                        callback?.onError(e)
                    }
                    destroy()
                    return true
                }
            }
            return false
        }

        override fun onLoadResource(view: WebView, resUrl: String) {
            sourceRegex?.let {
                if (resUrl.matches(it.toRegex())) {
                    try {
                        val response = StrResponse(url!!, resUrl)
                        callback?.onResult(response)
                    } catch (e: Exception) {
                        callback?.onError(e)
                    }
                    destroy()
                }
            }
        }

        override fun onPageFinished(webView: WebView, url: String) {
            setCookie(url)
            if (checkingVerification) {
                return
            }
            if (!allowAutoVerification) {
                runSnifferJavaScript(webView)
                return
            }
            val source = tag?.let { appDb.bookSourceDao.getBookSource(it) }
            if (source == null) {
                runSnifferJavaScript(webView)
                return
            }
            checkingVerification = true
            webView.evaluateJavascript("document.documentElement.outerHTML") { encodedHtml ->
                val pageUrl = webView.url ?: url
                val pageHtml = StringEscapeUtils.unescapeJson(encodedHtml).trim('"')
                if (
                    !VerificationDetector.isChallenge(
                        url = pageUrl,
                        statusCode = 200,
                        contentType = "text/html",
                        body = pageHtml
                    )
                ) {
                    checkingVerification = false
                    runSnifferJavaScript(webView)
                    return@evaluateJavascript
                }
                if (verificationAttempted) {
                    checkingVerification = false
                    callback?.onError(
                        NoStackTraceException("验证后仍返回网站验证页面，请检查 Cookie 或验证状态")
                    )
                    destroy()
                    return@evaluateJavascript
                }
                verificationAttempted = true
                Coroutine.async(executeContext = IO) {
                    val webCookieManager = CookieManager.getInstance()
                    webCookieManager.flush()
                    CookieStore.setCookie(pageUrl, webCookieManager.getCookie(pageUrl))
                    SourceVerificationHelp.getVerificationResult(
                        source = source,
                        url = this@BackstageWebView.url ?: pageUrl,
                        title = source.getTag(),
                        useBrowser = true,
                        refetchAfterSuccess = false,
                        requestHeaders = headerMap?.filterKeys {
                            !it.equals(
                                io.legado.app.help.http.CookieManager.cookieJarHeader,
                                ignoreCase = true
                            )
                        }
                    )
                    val retryUrl = this@BackstageWebView.url ?: pageUrl
                    val retryHeaders = HashMap(headerMap ?: emptyMap())
                    CookieStore.getCookie(retryUrl).takeIf { it.isNotBlank() }?.let { storedCookie ->
                        io.legado.app.help.http.CookieManager.mergeCookies(
                            retryHeaders["Cookie"],
                            storedCookie
                        )?.let { retryHeaders["Cookie"] = it }
                    }
                    retryHeaders.keys.removeAll {
                        it.equals(
                            io.legado.app.help.http.CookieManager.cookieJarHeader,
                            ignoreCase = true
                        )
                    }
                    runOnUI {
                        checkingVerification = false
                        if (pooledWebView != null) {
                            webView.loadUrl(retryUrl, retryHeaders)
                        }
                    }
                }.onError { error ->
                    checkingVerification = false
                    callback?.onError(error)
                    destroy()
                }
            }
        }

        private fun runSnifferJavaScript(webView: WebView) {
            if (!javaScript.isNullOrEmpty()) {
                val runnable = LoadJsRunnable(webView, javaScript)
                mHandler.postDelayed(runnable, 100L + delayTime)
            }
        }

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(
            view: WebView?,
            handler: SslErrorHandler?,
            error: SslError?
        ) {
            handler?.proceed()
        }

        private inner class LoadJsRunnable(
            webView: WebView,
            private val mJavaScript: String?
        ) : Runnable {
            private val mWebView: WeakReference<WebView> = WeakReference(webView)
            override fun run() {
                mWebView.get()?.loadUrl("javascript:${mJavaScript}")
            }
        }

    }

    companion object {
        const val JS = "document.documentElement.outerHTML"
        private val quoteRegex = "^\"|\"$".toRegex()
    }

    abstract class Callback {
        abstract fun onResult(response: StrResponse)
        abstract fun onError(error: Throwable)
    }
}