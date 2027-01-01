package io.legado.app.help.exoplayer

import android.net.Uri
import android.util.Base64
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import io.legado.app.model.jsSource.HlsAdapterConfig
import io.legado.app.constant.AppLog
import io.legado.app.help.http.CookieManager
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * HLS 网络上游恢复包装器。
 *
 * 每个 DataSpec 最多额外重试一次原地址；仅当书源显式提供适配器且 URL 命中规则时，
 * 才允许再尝试一次专用代理。已读出部分数据后只从当前偏移重试原地址，避免把不同响应拼接。
 *
 * 请求头对齐浏览器 hls.js：书源头（Referer/Origin/UA/Accept）与 Cookie 由上游
 * OkHttp 工厂的默认头带入（播放头经 getHeaderMapWithCookie 注入 Cookie 与
 * CookieJar 标记）；这里再按同源/跨站补浏览器自动带的 Sec-Fetch 头，并显式
 * 带上 CookieJar 标记，让网络拦截器按本次请求域名合并 CookieStore 的最新
 * Cookie——代理请求回到源站域名时能拿到站点 Cookie，而不是只靠默认头里
 * 播放开始时冻结的那一份。真机日志证实缺这层对齐时直连分片与本站代理
 * 都返回 403。
 */
internal class HlsRecoveryDataSource(
    private val upstreamFactory: DataSource.Factory,
    private val adapter: HlsAdapterConfig?,
) : DataSource {

    private var upstream: DataSource? = null
    private var transferListener: TransferListener? = null
    private var originalSpec: DataSpec? = null
    private var bytesRead = 0L
    private var opened = false
    private var recoveryAttempted = false

    override fun addTransferListener(transferListener: TransferListener) {
        this.transferListener = transferListener
        upstream?.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        close()
        originalSpec = dataSpec
        bytesRead = 0L
        recoveryAttempted = false
        val length = openWithRecovery(dataSpec, allowAdapter = true)
        recoveryAttempted = false
        return length
    }

    /**
     * 给一次候选请求补浏览器头。Sec-Fetch-Site 按请求域名与适配器代理
     * （即源站）域名是否相同判定：清单与代理同源、CDN 分片跨站，与
     * 浏览器里播放器页发出的 fetch 一致。无适配器时无法判定源站，
     * 按跨站处理（分片绝大多数在 CDN 上）。
     */
    private fun withBrowserHeaders(spec: DataSpec): DataSpec {
        val siteHost = adapter?.proxyUrlTemplate?.let { Uri.parse(it).host }
        val sameOrigin = siteHost != null &&
            spec.uri.host.equals(siteHost, ignoreCase = true)
        val headers = LinkedHashMap(spec.httpRequestHeaders)
        headers["Sec-Fetch-Dest"] = "empty"
        headers["Sec-Fetch-Mode"] = "cors"
        headers["Sec-Fetch-Site"] = if (sameOrigin) "same-origin" else "cross-site"
        // 标记头由网络拦截器移除不外发，只触发按请求域名合并 Cookie。
        headers[CookieManager.cookieJarHeader] = "1"
        if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
            headers["Accept"] = "*/*"
        }
        return spec.buildUpon().setHttpRequestHeaders(headers).build()
    }

    @Throws(IOException::class)
    private fun openWithRecovery(spec: DataSpec, allowAdapter: Boolean): Long {
        recoveryAttempted = true
        var lastError: IOException? = null
        val originalUrl = spec.uri.toString()
        val adapterConfig = adapter
        val matched = allowAdapter && bytesRead == 0L &&
            adapterConfig != null && adapterConfig.maxRetries > 0 &&
            adapterConfig.matches(originalUrl)
        val proxyUrl = if (matched) adapterConfig?.buildProxyUrl(originalUrl) else null
        val queryNames = spec.uri.queryParameterNames.sorted()
        AppLog.put(
            "[HLS恢复] open：adapter=${adapterConfig?.adapterId ?: "none"}, " +
                "matched=$matched, proxyAvailable=${proxyUrl != null}, " +
                "url=${safeUri(spec.uri)}, urlLength=${originalUrl.length}, " +
                "queryNames=${queryNames.joinToString(",")}, queryCount=${queryNames.size}",
        )

        // 同一个原始 DataSpec 只请求一次；只有书源显式声明适配器且 URL 命中时才追加代理候选。
        val candidates = mutableListOf("direct" to withBrowserHeaders(spec))
        if (proxyUrl != null) {
            val proxyUri = Uri.parse(proxyUrl)
            val encodedOriginal = proxyUri.getQueryParameter("u")
            val decodedOriginal = encodedOriginal?.let {
                runCatching {
                    String(
                        Base64.decode(
                            it,
                            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
                        ),
                        StandardCharsets.UTF_8,
                    )
                }.getOrNull()
            }
            val roundTripMatches = decodedOriginal == originalUrl
            AppLog.put(
                "[HLS恢复] adapter-proxy生成：uri=${safeUri(proxyUri)}, " +
                    "encodedLength=${encodedOriginal?.length ?: -1}, " +
                    "decodedLength=${decodedOriginal?.length ?: -1}, " +
                    "roundTripMatches=$roundTripMatches, " +
                    "decodedQueryNames=${decodedOriginal?.let(::queryParameterNames).orEmpty().joinToString(",")}",
            )
            candidates += "adapter-proxy" to
                withBrowserHeaders(spec.buildUpon().setUri(proxyUri).build())
        }

        candidates.forEachIndexed { index, (route, candidate) ->
            try {
                closeUpstream()
                val next = upstreamFactory.createDataSource()
                transferListener?.let(next::addTransferListener)
                upstream = next
                AppLog.put(
                    "[HLS恢复] 请求头对齐：route=$route, " +
                        "secFetchSite=${candidate.httpRequestHeaders["Sec-Fetch-Site"]}, " +
                        "headerNames=${candidate.httpRequestHeaders.keys.sorted().joinToString(",")}",
                )
                val length = next.open(candidate)
                opened = true
                AppLog.put(
                    "[HLS恢复] $route open成功：length=$length, uri=${safeUri(candidate.uri)}",
                )
                return length
            } catch (error: IOException) {
                lastError = error
                val responseHeaders = runCatching { upstream?.responseHeaders.orEmpty() }.getOrDefault(emptyMap())
                val finalUri = runCatching { upstream?.uri }.getOrNull() ?: candidate.uri
                val status = (error as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                AppLog.put(
                    "[HLS恢复] $route open失败：${error.javaClass.simpleName}: ${error.message}, " +
                        "httpStatus=${status ?: -1}, finalUri=${safeUri(finalUri)}, " +
                        "responseHeaderNames=${responseHeaders.keys.sorted().joinToString(",")}, " +
                        "safeResponseHeaders=${safeResponseHeaderSummary(responseHeaders)}",
                )
                closeUpstream()
                if (index == candidates.lastIndex) throw error
            }
        }
        throw lastError ?: IOException("HLS 请求恢复失败")
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!opened) throw IOException("HLS 数据源尚未打开")
        return try {
            val count = upstream?.read(buffer, offset, length) ?: throw IOException("HLS 上游数据源不存在")
            if (count > 0) bytesRead += count
            count
        } catch (error: IOException) {
            val spec = originalSpec ?: throw error
            if (recoveryAttempted) throw error
            recoveryAttempted = true
            AppLog.put("[HLS恢复] read失败：bytesRead=$bytesRead, ${error.javaClass.simpleName}: ${error.message}")
            if (bytesRead == 0L) {
                openWithRecovery(spec, allowAdapter = true)
            } else {
                // 已向上层交付部分字节，只能从已读偏移继续请求原地址，不能切换到代理响应。
                val resumeSpec = withBrowserHeaders(spec.subrange(bytesRead))
                try {
                    closeUpstream()
                    val next = upstreamFactory.createDataSource()
                    transferListener?.let(next::addTransferListener)
                    upstream = next
                    next.open(resumeSpec)
                    opened = true
                } catch (retryError: IOException) {
                    retryError.addSuppressed(error)
                    throw retryError
                }
            }
            val count = upstream?.read(buffer, offset, length) ?: throw error
            if (count > 0) bytesRead += count
            count
        }
    }

    override fun getUri(): Uri? = upstream?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        upstream?.responseHeaders ?: emptyMap()

    @Throws(IOException::class)
    override fun close() {
        opened = false
        closeUpstream()
        originalSpec = null
        bytesRead = 0L
        recoveryAttempted = false
    }

    @Throws(IOException::class)
    private fun closeUpstream() {
        val current = upstream
        upstream = null
        current?.close()
    }

    private fun safeUri(uri: Uri): String = "${uri.scheme}://${uri.host}${uri.encodedPath}"

    private fun queryParameterNames(url: String): List<String> =
        Uri.parse(url).queryParameterNames.sorted()

    private fun safeResponseHeaderSummary(headers: Map<String, List<String>>): String {
        val safeNames = setOf("server", "via", "content-type", "content-length")
        return headers.entries
            .filter { it.key.lowercase() in safeNames }
            .sortedBy { it.key.lowercase() }
            .joinToString(";") { (name, values) ->
                "$name=${values.joinToString(",").take(160)}"
            }
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val adapter: HlsAdapterConfig?,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            HlsRecoveryDataSource(upstreamFactory, adapter)
    }
}
