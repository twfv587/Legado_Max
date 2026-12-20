package io.legado.app.help.http

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import io.legado.app.constant.AppConst.UA_NAME
import io.legado.app.help.config.AppConfig
import io.legado.app.help.webView.Scope
import io.legado.app.help.webView.WebViewPool
import org.apache.commons.text.StringEscapeUtils
import splitties.init.appCtx
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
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

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun solve(url: String, headers: Map<String, String>? = null): Boolean {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return false
        }

        return withTimeout(VERIFY_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var pooled = null as io.legado.app.help.webView.PooledWebView?
                var finished = false

                fun finish(success: Boolean) {
                    if (finished) return
                    finished = true
                    handler.removeCallbacksAndMessages(null)
                    pooled?.let { runCatching { WebViewPool.release(it) } }
                    pooled = null
                    if (continuation.isActive) {
                        continuation.resume(success)
                    }
                }

                val poll = object : Runnable {
                    override fun run() {
                        if (finished) return
                        val webView = pooled?.realWebView
                        if (webView == null) {
                            finish(false)
                            return
                        }
                        val currentUrl = webView.url ?: url
                        webView.evaluateJavascript("document.documentElement ? document.documentElement.outerHTML : ''") { encoded ->
                            if (finished) return@evaluateJavascript
                            val html = encoded?.let {
                                StringEscapeUtils.unescapeJson(it).removeSurrounding("\"")
                            }.orEmpty()
                            if (html.isNotBlank() && !VerificationDetector.isChallenge(
                                    url = currentUrl,
                                    statusCode = 200,
                                    contentType = "text/html",
                                    body = html
                                )
                            ) {
                                val cookie = android.webkit.CookieManager.getInstance().getCookie(currentUrl)
                                if (!cookie.isNullOrBlank()) {
                                    CookieStore.saveWebViewCookie(currentUrl, cookie)
                                }
                                android.webkit.CookieManager.getInstance().flush()
                                finish(true)
                            } else {
                                handler.postDelayed(this, POLL_INTERVAL_MS)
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
                        val webView = pooledWebView.realWebView
                        webView.onResume()
                        webView.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            blockNetworkImage = false
                            userAgentString = headers?.get(UA_NAME) ?: AppConfig.userAgent
                        }
                        webView.webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, pageUrl: String) {
                                if (!finished) {
                                    handler.removeCallbacks(poll)
                                    handler.postDelayed(poll, 250L)
                                }
                            }
                        }
                        // 先把 App Cookie 写入 WebView，等待异步写入完成后再导航。
                        CookieManager.applyToWebView(url) {
                            if (!finished) {
                                if (headers.isNullOrEmpty()) {
                                    webView.loadUrl(url)
                                } else {
                                    webView.loadUrl(url, headers)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        finish(false)
                    }
                }
            }
        }
    }
}
