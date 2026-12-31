package io.legado.app.help.exoplayer

import android.net.Uri
import android.util.Base64
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import io.legado.app.model.jsSource.HlsAdapterConfig
import io.legado.app.constant.AppLog
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * HLS 网络上游恢复包装器。
 *
 * 每个 DataSpec 最多额外重试一次原地址；仅当书源显式提供适配器且 URL 命中规则时，
 * 才允许再尝试一次专用代理。已读出部分数据后只从当前偏移重试原地址，避免把不同响应拼接。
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
        val candidates = mutableListOf("direct" to spec)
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
            candidates += "adapter-proxy" to spec.buildUpon().setUri(proxyUri).build()
        }

        candidates.forEachIndexed { index, (route, candidate) ->
            try {
                closeUpstream()
                val next = upstreamFactory.createDataSource()
                transferListener?.let(next::addTransferListener)
                upstream = next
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
                val resumeSpec = spec.subrange(bytesRead)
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
