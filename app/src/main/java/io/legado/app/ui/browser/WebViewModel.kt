package io.legado.app.ui.browser

import android.app.Application
import android.content.Intent
import android.util.Base64
import android.webkit.CookieManager as AndroidCookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppConst.imagePathKey
import io.legado.app.constant.SourceType
import io.legado.app.data.appDb
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.http.CookieManager
import io.legado.app.help.http.CookieStore
import io.legado.app.help.http.VerificationDetector
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.source.SourceHelp
import io.legado.app.help.source.SourceVerificationHelp
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.utils.ACache
import io.legado.app.utils.FileDoc
import io.legado.app.utils.createFileIfNotExist
import io.legado.app.utils.openOutputStream
import io.legado.app.utils.printOnDebug
import io.legado.app.utils.toastOnUi
import org.apache.commons.text.StringEscapeUtils
import java.util.Date
import io.legado.app.data.entities.BaseSource
import io.legado.app.help.webView.WebJsExtensions.Companion.JS_INJECTION2

/**
 * WebView 视图模型
 * 管理 WebView 数据，包括源信息、URL、HTML 内容等
 * 支持图片保存、源验证结果保存、源禁用/删除等功能
 */
class WebViewModel(application: Application) : BaseViewModel(application) {
    var source: BaseSource? = null
    var intent: Intent? = null
    var baseUrl: String = ""
    var html: String? = null
    var localHtml: Boolean = false
    val headerMap: HashMap<String, String> = hashMapOf()
    var sourceVerificationEnable: Boolean = false
    var verificationResultSaved: Boolean = false
    var refetchAfterSuccess: Boolean = true
    var sourceName: String = ""
    var sourceOrigin: String = ""
    var sourceType = SourceType.book
    var verificationTaskKey: String? = null
    private var requestProxy: String? = null
    private var requestDnsIp: String? = null
    private var requestReadTimeout: Long? = null
    private var requestCallTimeout: Long? = null

    /**
     * 初始化数据
     * 从 Intent 中提取 URL、源信息等，并解析请求头
     * @param intent 包含初始化数据的 Intent
     * @param success 初始化成功回调
     */
    fun initData(
        intent: Intent,
        success: () -> Unit
    ) {
        execute {
            this@WebViewModel.intent = intent
            val url = intent.getStringExtra("url")
                ?: throw NoStackTraceException("url不能为空")
            sourceName = intent.getStringExtra("sourceName") ?: ""
            sourceOrigin = intent.getStringExtra("sourceOrigin") ?: ""
            sourceType = intent.getIntExtra("sourceType", SourceType.book)
            verificationTaskKey = intent.getStringExtra("verificationTaskKey")
            sourceVerificationEnable = intent.getBooleanExtra("sourceVerificationEnable", false)
            refetchAfterSuccess = intent.getBooleanExtra("refetchAfterSuccess", true)
            requestProxy = intent.getStringExtra("requestProxy")
            requestDnsIp = intent.getStringExtra("requestDnsIp")
            requestReadTimeout = intent.getLongExtra("requestReadTimeout", -1L).takeIf { it > 0L }
            requestCallTimeout = intent.getLongExtra("requestCallTimeout", -1L).takeIf { it > 0L }
            html = intent.getStringExtra("html")?.let{
                localHtml = true
                val headIndex = it.indexOf("<head", ignoreCase = true)
                if (headIndex >= 0) {
                    val closingHeadIndex = it.indexOf('>', startIndex = headIndex)
                    if (closingHeadIndex >= 0) {
                        val insertPos = closingHeadIndex + 1
                        StringBuilder(it).insert(insertPos, "<script>$JS_INJECTION2</script>").toString()
                    } else {
                        "<head><script>$JS_INJECTION2</script></head>$it"
                    }
                } else {
                    "<head><script>$JS_INJECTION2</script></head>$it"
                }
            }
            source = SourceHelp.getSource(sourceOrigin, sourceType)
            @Suppress("DEPRECATION")
            val requestHeaders = intent.getSerializableExtra("requestHeaders") as? HashMap<String, String>
            val analyzeUrl = AnalyzeUrl(
                url,
                source = source,
                coroutineContext = coroutineContext,
                headerMapF = requestHeaders
            )
            baseUrl = analyzeUrl.url
            headerMap.putAll(analyzeUrl.headerMap)
            if (analyzeUrl.isPost()) {
                html = analyzeUrl.getStrResponseAwait(useWebView = false).body
            }
        }.onSuccess {
            success.invoke()
        }.onError {
            context.toastOnUi("error\n${it.localizedMessage}")
            it.printOnDebug()
        }
    }

    /**
     * 保存网页图片
     * 支持从 URL 或 Base64 数据保存图片
     * @param webPic 图片 URL 或 Base64 数据
     * @param path 保存路径
     */
    fun saveImage(webPic: String?, path: String) {
        webPic ?: return
        execute {
            val fileName = "${AppConst.fileNameFormat.format(Date(System.currentTimeMillis()))}.jpg"
            webData2bitmap(webPic)?.let { byteArray ->
                val fileDoc = FileDoc.fromDir(path)
                val picFile = fileDoc.createFileIfNotExist(fileName)
                picFile.openOutputStream().getOrThrow().use {
                    it.write(byteArray)
                }
            } ?: throw Throwable("NULL")
        }.onError {
            ACache.get().remove(imagePathKey)
            context.toastOnUi("保存图片失败:${it.localizedMessage}")
        }.onSuccess {
            context.toastOnUi("保存成功")
        }
    }

    /**
     * 将网页数据转换为字节数组
     * 支持 URL 和 Base64 格式
     * @param data 图片数据（URL 或 Base64）
     * @return 图片字节数组
     */
    private suspend fun webData2bitmap(data: String): ByteArray? {
        return if (URLUtil.isValidUrl(data)) {
            okHttpClient.newCallResponseBody {
                url(data)
                headerMap.forEach { (key, value) ->
                    addHeader(key, value)
                }
            }.bytes()
        } else {
            Base64.decode(data.split(",").toTypedArray()[1], Base64.DEFAULT)
        }
    }

    /**
     * 保存源验证结果
     * 用于 Cloudflare 等验证通过后保存验证信息
     * @param WebView 用于获取页面 HTML 内容
     * @param success 保存成功回调
     */
    fun saveVerificationResult(
        webView: WebView,
        success: () -> Unit,
        failure: (Throwable) -> Unit
    ) {
        if (!sourceVerificationEnable) {
            return success.invoke()
        }
        if (refetchAfterSuccess) {
            // 在 UI 线程读取 WebView 当前 URL，并在用户点击确认时立即刷新 Cookie。
            // 不能只依赖 onPageFinished：挑战脚本可能在最后一次页面回调后才写入 Cookie。
            val webCookieManager = AndroidCookieManager.getInstance()
            webCookieManager.flush()
            val originalUrl = intent?.getStringExtra("url").orEmpty()
            webView.url?.takeIf { it.isNotBlank() }?.let { currentUrl ->
                webCookieManager.getCookie(currentUrl)?.takeIf { it.isNotBlank() }?.let { CookieStore.setCookie(currentUrl, it) }
            }
            originalUrl.takeIf { it.isNotBlank() }?.let { requestUrl ->
                webCookieManager.getCookie(requestUrl)?.takeIf { it.isNotBlank() }?.let { CookieStore.setCookie(requestUrl, it) }
            }
            execute {
                val url = originalUrl
                if (url.isBlank()) {
                    throw NoStackTraceException("原始请求地址为空，无法验证后重试")
                }
                val source = appDb.bookSourceDao.getBookSource(sourceOrigin)
                if (html == null) {
                    // 使用刚刚从 Android WebView CookieManager 同步的最新 Cookie，
                    // 覆盖初始请求头中的旧值，再用原请求头恢复一次请求。
                    CookieStore.getCookie(url).takeIf { it.isNotBlank() }?.let { storedCookie ->
                        CookieManager.mergeCookies(headerMap["Cookie"], storedCookie)?.let {
                            headerMap["Cookie"] = it
                        }
                    }
                    val refetched = AnalyzeUrl(
                        url,
                        headerMapF = headerMap,
                        source = source,
                        readTimeout = requestReadTimeout,
                        callTimeout = requestCallTimeout,
                        coroutineContext = coroutineContext,
                        allowAutoVerification = false,
                        proxyF = requestProxy,
                        dnsIpF = requestDnsIp
                    ).getStrResponseAwait(useWebView = false)
                    if (!refetched.isSuccessful()) {
                        throw NoStackTraceException("验证后原请求失败：HTTP ${refetched.code()}")
                    }
                    if (
                        VerificationDetector.isChallenge(
                            url = refetched.url,
                            statusCode = refetched.code(),
                            contentType = refetched.raw.body.contentType()?.toString(),
                            body = refetched.body.orEmpty()
                        )
                    ) {
                        throw NoStackTraceException("验证后仍返回网站验证页面，请继续完成验证后重试")
                    }
                    html = refetched.body
                }
                SourceVerificationHelp.setResult(
                    sourceOrigin,
                    html ?: "",
                    baseUrl,
                    verificationTaskKey
                )
                verificationResultSaved = true
            }.onSuccess {
                success.invoke()
            }.onError { error ->
                failure(error)
            }
        } else {
            // Capture the final verification cookies at the moment the user confirms.
            // onPageFinished may have run before a challenge script writes/replaces cookies.
            val webCookieManager = AndroidCookieManager.getInstance()
            webCookieManager.flush()
            val originalUrl = intent?.getStringExtra("url").orEmpty()
            webView.url?.takeIf { it.isNotBlank() }?.let { currentUrl ->
                webCookieManager.getCookie(currentUrl)?.takeIf { it.isNotBlank() }?.let { CookieStore.setCookie(currentUrl, it) }
            }
            originalUrl.takeIf { it.isNotBlank() }?.let { requestUrl ->
                webCookieManager.getCookie(requestUrl)?.takeIf { it.isNotBlank() }?.let { CookieStore.setCookie(requestUrl, it) }
            }
            webView.evaluateJavascript("document.documentElement.outerHTML") {
                val pageUrl = webView.url ?: baseUrl
                execute {
                    val pageHtml = StringEscapeUtils.unescapeJson(it).trim('"')
                    if (
                        VerificationDetector.isChallenge(
                            url = pageUrl,
                            statusCode = 200,
                            contentType = "text/html",
                            body = pageHtml
                        )
                    ) {
                        throw NoStackTraceException("当前页面仍是网站验证页，请完成验证后再确认")
                    }
                    html = pageHtml
                }.onSuccess {
                    SourceVerificationHelp.setResult(
                        sourceOrigin,
                        html ?: "",
                        pageUrl,
                        verificationTaskKey
                    )
                    verificationResultSaved = true
                    success.invoke()
                }.onError { error ->
                    failure(error)
                }
            }
        }
    }

    /**
     * 禁用源
     * @param block 禁用成功回调
     */
    fun disableSource(block: () -> Unit) {
        execute {
            SourceHelp.enableSource(sourceOrigin, sourceType, false)
        }.onSuccess {
            block.invoke()
        }
    }

    /**
     * 删除源
     * @param block 删除成功回调
     */
    fun deleteSource(block: () -> Unit) {
        execute {
            SourceHelp.deleteSource(sourceOrigin, sourceType)
        }.onSuccess {
            block.invoke()
        }
    }

}