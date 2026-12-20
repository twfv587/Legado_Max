package io.legado.app.help.http

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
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

    private fun log(message: String) {
        AppLog.put("[后台验证] $message")
    }

    private fun host(url: String): String =
        url.substringAfter("://", url).substringBefore('/').substringBefore('?').take(120)

    private fun cookieNames(cookie: String?): String =
        cookie.orEmpty().split(';').mapNotNull {
            it.substringBefore('=').trim().takeIf(String::isNotEmpty)
        }.distinct().joinToString(",").ifEmpty { "(无)" }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun solve(url: String, headers: Map<String, String>? = null): Boolean {
        log("开始；站点=\${host(url)}")
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            log("终止：URL 不是 HTTP/HTTPS")
            return false
        }

        return try {
            withTimeout(VERIFY_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var pooled = null as io.legado.app.help.webView.PooledWebView?
                var finished = false
                var pollCount = 0

                fun finish(success: Boolean) {
                    if (finished) return
                    finished = true
                    log("流程结束：${if (success) "页面已脱离挑战判定" else "验证未成功"}")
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
                        pollCount++
                        webView.evaluateJavascript("document.documentElement ? document.documentElement.outerHTML : ''") { encoded ->
                            if (finished) return@evaluateJavascript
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
                                log("页面检测：站点=\${host(currentUrl)}，轮询=$pollCount，HTML长度=\${html.length}，仍是挑战页=$stillChallenge")
                            }
                            if (html.isNotBlank() && !stillChallenge) {
                                val cookie = android.webkit.CookieManager.getInstance().getCookie(currentUrl)
                                log("页面通过检测；WebView Cookie 名称=\${cookieNames(cookie)}")
                                if (!cookie.isNullOrBlank()) {
                                    CookieStore.saveWebViewCookie(currentUrl, cookie)
                                }
                                android.webkit.CookieManager.getInstance().flush()
                                val appCookie = CookieStore.getCookie(currentUrl)
                                log("Cookie 已回写；App Cookie 名称=\${cookieNames(appCookie)}；KEY存在=\${CookieStore.getKey(currentUrl, "KEY").isNotBlank()}")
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
                        log("已取得隐藏 WebView")
                        val webView = pooledWebView.realWebView
                        webView.onResume()
                        webView.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            blockNetworkImage = false
                            userAgentString = headers?.get(UA_NAME) ?: AppConfig.userAgent
                        }
                        webView.webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, pageUrl: String, favicon: android.graphics.Bitmap?) {
                                log("开始加载页面：${host(pageUrl)}")
                            }

                            override fun onPageFinished(view: WebView, pageUrl: String) {
                                log("页面加载回调：${host(pageUrl)}")
                                if (!finished) {
                                    handler.removeCallbacks(poll)
                                    handler.postDelayed(poll, 250L)
                                }
                            }
                        }
                        // 先把 App Cookie 写入 WebView，等待异步写入完成后再导航。
                        CookieManager.applyToWebView(url) {
                            if (!finished) {
                                log("App Cookie 已同步到 WebView，开始导航")

                                if (headers.isNullOrEmpty()) {
                                    webView.loadUrl(url)
                                } else {
                                    webView.loadUrl(url, headers)
                                }
                            }
                        }
                    } catch (e: Throwable) {
                        log("初始化或加载异常：${e.javaClass.simpleName}: ${e.message}")
                        finish(false)
                    }
                }
            }
            }
        } catch (e: TimeoutCancellationException) {
            log("超时：超过 \${VERIFY_TIMEOUT_MS / 1000} 秒仍未完成验证")
            false
        }
    }
}
