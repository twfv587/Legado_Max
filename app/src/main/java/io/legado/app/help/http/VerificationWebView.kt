package io.legado.app.help.http

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import io.legado.app.constant.AppConst.UA_NAME
import io.legado.app.constant.AppLog
import io.legado.app.help.config.AppConfig
import io.legado.app.help.webView.Scope
import io.legado.app.help.webView.WebViewPool
import org.apache.commons.text.StringEscapeUtils
import splitties.init.appCtx
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * 专用于验证挑战的隐藏 WebView。
 *
 * 与 BackstageWebView 的网页嗅探流程分离：只在 AnalyzeUrl 明确识别到挑战页后调用。
 * WebView 使用应用共享 CookieManager，验证成功后将 Cookie 合并写入 App CookieStore。
 */
object VerificationWebView {

    private const val VERIFY_TIMEOUT_MS = 25_000L
    private const val POLL_INTERVAL_MS = 500L
    private val nextVerifyId = AtomicInteger(0)

    private fun log(message: String) {
        AppLog.put("[后台验证] $message")
    }

    private fun log(id: Int, startedAt: Long, message: String) {
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        AppLog.put("[后台验证#$id] +${elapsed}ms $message")
    }

    // 只记录 host 和 path，避免把 query、fragment 中的 token 或签名写入日志。
    private fun safeUrl(url: String): String = runCatching {
        val uri = Uri.parse(url)
        "${uri.host ?: "(unknown)"}${uri.encodedPath.orEmpty().take(120)}"
    }.getOrDefault("(invalid-url)")

    private fun cookieNames(cookie: String?): String =
        cookie.orEmpty().split(';').mapNotNull {
            it.substringBefore('=').trim().takeIf(String::isNotEmpty)
        }.distinct().joinToString(",").ifEmpty { "(无)" }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun solve(url: String, headers: Map<String, String>? = null): Boolean {
        val verifyId = nextVerifyId.incrementAndGet()
        val verifyStartedAt = SystemClock.elapsedRealtime()
        log(verifyId, verifyStartedAt, "开始；目标=${safeUrl(url)}")
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            log(verifyId, verifyStartedAt, "终止：URL 不是 HTTP/HTTPS")
            return false
        }

        return try {
            withTimeout(VERIFY_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var pooled = null as io.legado.app.help.webView.PooledWebView?
                var finished = false
                var pollCount = 0
                var pageStartedCount = 0
                var pageFinishedCount = 0
                var lastPageStartedAt = 0L
                var lastProgress = -1
                var pageGeneration = 0
                var pollScheduled = false
                var pollInFlight = false
                lateinit var poll: Runnable

                fun schedulePoll(delayMs: Long, reason: String) {
                    if (finished || pollScheduled || pollInFlight) return
                    pollScheduled = true
                    log(verifyId, verifyStartedAt, "安排页面检测：原因=$reason，延迟=${delayMs}ms")
                    handler.postDelayed(poll, delayMs)
                }

                fun finish(success: Boolean) {
                    if (finished) return
                    finished = true
                    log(verifyId, verifyStartedAt, "流程结束：${if (success) "页面已脱离挑战判定" else "验证未成功"}；开始=$pageStartedCount，完成=$pageFinishedCount，检测轮询=$pollCount")
                    handler.removeCallbacksAndMessages(null)
                    pooled?.let { runCatching { WebViewPool.release(it) } }
                    pooled = null
                    if (continuation.isActive) {
                        continuation.resume(success)
                    }
                }

                poll = object : Runnable {
                    override fun run() {
                        pollScheduled = false
                        if (finished) return
                        if (pollInFlight) return
                        pollInFlight = true
                        val generation = pageGeneration
                        val webView = pooled?.realWebView
                        if (webView == null) {
                            pollInFlight = false
                            finish(false)
                            return
                        }
                        val currentUrl = webView.url ?: url
                        pollCount++
                        webView.evaluateJavascript("document.documentElement ? document.documentElement.outerHTML : ''") { encoded ->
                            pollInFlight = false
                            if (finished) return@evaluateJavascript
                            if (generation != pageGeneration) {
                                schedulePoll(250L, "主页面导航后重新检测")
                                return@evaluateJavascript
                            }
                            val html = encoded?.let {
                                StringEscapeUtils.unescapeJson(it).removeSurrounding("\"")
                            }.orEmpty()
                            val stillChallenge = VerificationDetector.isChallenge(
                                url = currentUrl,
                                statusCode = 200,
                                contentType = "text/html",
                                body = html
                            )
                            if (pollCount == 1 || pollCount % 10 == 0) {
                                log(verifyId, verifyStartedAt, "页面检测：地址=${safeUrl(currentUrl)}，轮询=$pollCount，HTML长度=${html.length}，仍是挑战页=$stillChallenge")
                            }
                            if (html.isNotBlank() && !stillChallenge) {
                                val cookie = android.webkit.CookieManager.getInstance().getCookie(currentUrl)
                                log(verifyId, verifyStartedAt, "页面通过检测；WebView Cookie 名称=${cookieNames(cookie)}")
                                if (!cookie.isNullOrBlank()) {
                                    CookieStore.saveWebViewCookie(currentUrl, cookie)
                                }
                                android.webkit.CookieManager.getInstance().flush()
                                val appCookie = CookieStore.getCookie(currentUrl)
                                log(verifyId, verifyStartedAt, "Cookie 已回写；App Cookie 名称=${cookieNames(appCookie)}；KEY存在=${CookieStore.getKey(currentUrl, "KEY").isNotBlank()}")
                                finish(true)
                            } else {
                                schedulePoll(POLL_INTERVAL_MS, "挑战状态尚未解除")
                            }
                        }
                    }
                }

                continuation.invokeOnCancellation {
                    handler.post { finish(false) }
                }

                handler.post {
                    if (finished) return@post
                    try {
                        val pooledWebView = WebViewPool.acquire(appCtx, Scope.GLOBAL)
                        pooled = pooledWebView
                        log(verifyId, verifyStartedAt, "已取得隐藏 WebView")
                        val webView = pooledWebView.realWebView
                        webView.onResume()
                        webView.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            blockNetworkImage = false
                            userAgentString = headers?.get(UA_NAME) ?: AppConfig.userAgent
                        }
                        webView.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) {
                                if (newProgress == 0 || newProgress == 100 ||
                                    (lastProgress >= 0 && newProgress < lastProgress)
                                ) {
                                    log(verifyId, verifyStartedAt, "加载进度=$newProgress；地址=${safeUrl(view.url.orEmpty())}")
                                }
                                lastProgress = newProgress
                                if (newProgress == 100) {
                                    schedulePoll(250L, "加载进度100兜底")
                                }
                            }
                        }
                        webView.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                log(
                                    verifyId,
                                    verifyStartedAt,
                                    "导航请求：mainFrame=${request.isForMainFrame}，method=${request.method}，地址=${safeUrl(request.url.toString())}"
                                )
                                return false
                            }

                            @Suppress("DEPRECATION")
                            override fun shouldOverrideUrlLoading(view: WebView, pageUrl: String): Boolean {
                                log(verifyId, verifyStartedAt, "旧版导航回调：地址=${safeUrl(pageUrl)}")
                                return false
                            }

                            override fun onPageStarted(view: WebView, pageUrl: String, favicon: android.graphics.Bitmap?) {
                                pageStartedCount++
                                pageGeneration++
                                handler.removeCallbacks(poll)
                                pollScheduled = false
                                lastPageStartedAt = SystemClock.elapsedRealtime()
                                log(
                                    verifyId,
                                    verifyStartedAt,
                                    "页面开始#$pageStartedCount：地址=${safeUrl(pageUrl)}"
                                )
                            }

                            override fun onPageFinished(view: WebView, pageUrl: String) {
                                pageFinishedCount++
                                val pageElapsed = if (lastPageStartedAt > 0L) {
                                    SystemClock.elapsedRealtime() - lastPageStartedAt
                                } else -1L
                                log(
                                    verifyId,
                                    verifyStartedAt,
                                    "页面完成#$pageFinishedCount：耗时=${pageElapsed}ms，地址=${safeUrl(pageUrl)}"
                                )
                                schedulePoll(250L, "onPageFinished")
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError
                            ) {
                                log(
                                    verifyId,
                                    verifyStartedAt,
                                    "网络错误：mainFrame=${request.isForMainFrame}，code=${error.errorCode}，description=${error.description}，地址=${safeUrl(request.url.toString())}"
                                )
                            }

                            override fun onReceivedHttpError(
                                view: WebView,
                                request: WebResourceRequest,
                                errorResponse: android.webkit.WebResourceResponse
                            ) {
                                log(
                                    verifyId,
                                    verifyStartedAt,
                                    "HTTP错误：mainFrame=${request.isForMainFrame}，status=${errorResponse.statusCode}，reason=${errorResponse.reasonPhrase}，地址=${safeUrl(request.url.toString())}"
                                )
                            }
                        }
                        // 先把 App Cookie 写入 WebView，等待异步写入完成后再导航。
                        CookieManager.applyToWebView(url) {
                            if (!finished) {
                                log(verifyId, verifyStartedAt, "App Cookie 已同步到 WebView，开始首次导航：${safeUrl(url)}")

                                if (headers.isNullOrEmpty()) {
                                    webView.loadUrl(url)
                                } else {
                                    webView.loadUrl(url, headers)
                                }
                            }
                        }
                    } catch (e: Throwable) {
                        log(verifyId, verifyStartedAt, "初始化或加载异常：${e.javaClass.simpleName}: ${e.message}")
                        finish(false)
                    }
                }
            }
            }
        } catch (e: TimeoutCancellationException) {
            log(verifyId, verifyStartedAt, "超时：超过 ${VERIFY_TIMEOUT_MS / 1000} 秒仍未完成验证")
            false
        }
    }
}
