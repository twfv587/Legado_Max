package io.legado.app.help.exoplayer

import android.net.Uri
import androidx.media3.common.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.TransferListener
import io.legado.app.model.jsSource.HlsAdapterConfig
import java.io.IOException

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
    private var activeSpec: DataSpec? = null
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
        activeSpec = dataSpec
        bytesRead = 0L
        recoveryAttempted = false
        return openWithRecovery(dataSpec, allowAdapter = true)
    }

    @Throws(IOException::class)
    private fun openWithRecovery(spec: DataSpec, allowAdapter: Boolean): Long {
        recoveryAttempted = true
        var lastError: IOException? = null
        val candidates = mutableListOf(spec)
        candidates += spec
        val proxyUrl = if (allowAdapter && bytesRead == 0L) {
            adapter?.takeIf { it.maxRetries > 0 }?.buildProxyUrl(spec.uri.toString())
        } else null
        if (proxyUrl != null) candidates += spec.buildUpon().setUri(Uri.parse(proxyUrl)).build()

        candidates.forEachIndexed { index, candidate ->
            try {
                closeUpstream()
                val next = upstreamFactory.createDataSource()
                transferListener?.let(next::addTransferListener)
                upstream = next
                activeSpec = candidate
                val length = next.open(candidate)
                opened = true
                return length
            } catch (error: IOException) {
                lastError = error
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
                    activeSpec = resumeSpec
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
        activeSpec = null
        bytesRead = 0L
        recoveryAttempted = false
    }

    @Throws(IOException::class)
    private fun closeUpstream() {
        val current = upstream
        upstream = null
        current?.close()
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val adapter: HlsAdapterConfig?,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            HlsRecoveryDataSource(upstreamFactory, adapter)
    }
}
