package io.legado.app.torrent

import fi.iki.elonen.NanoHTTPD
import io.legado.app.constant.AppLog
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import kotlin.math.min

/**
 * 仅监听 127.0.0.1 的本地 HTTP Range 服务。
 * GSY/ExoPlayer 通过标准 Range 请求读取 BT 文件；每个请求到达时才等待对应 piece。
 */
object TorrentStreamServer {

    data class Session(
        val url: String,
        val identity: MagnetStreamIdentity,
        val generation: Long,
    )

    @Volatile
    private var activeServer: StreamServer? = null

    /**
     * 活跃流身份的无锁快照。引擎在自身锁内判断播放豁免时只读这里，
     * 不反向获取本对象锁，避免与租约释放/停服形成锁顺序环。
     */
    @Volatile
    private var activeIdentitySnapshot: MagnetStreamIdentity? = null

    private val leases = StreamLeaseManager()

    @Synchronized
    fun start(
        infoHash: String,
        fileIndex: Int,
        fileSize: Long,
        fileName: String,
    ): Session {
        require(fileSize > 0L) { "视频文件大小无效" }
        val previousIdentity = activeIdentitySnapshot
        activeServer?.stop()
        val server = StreamServer(infoHash, fileIndex, fileSize, fileName)
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        activeServer = server
        val identity = MagnetStreamIdentity(infoHash, fileIndex)
        activeIdentitySnapshot = identity
        val generation = leases.beginGeneration()
        if (previousIdentity != null && previousIdentity != identity) {
            MagnetTorrentEngine.onPlaybackStreamStopped(previousIdentity)
        }
        return Session(
            url = server.streamUrl,
            identity = identity,
            generation = generation,
        )
    }

    fun activeIdentity(): MagnetStreamIdentity? = activeIdentitySnapshot

    fun isActiveStream(taskKey: String, fileIndex: Int): Boolean =
        activeIdentitySnapshot?.let {
            it.taskKey == taskKey && it.fileIndex == fileIndex
        } == true

    fun hasActiveStream(): Boolean = activeIdentitySnapshot != null

    @Synchronized
    fun currentGeneration(): Long = leases.currentGeneration()

    /** 播放器持有者登记租约；最后一个持有者释放时服务自动停止。 */
    @Synchronized
    fun acquire(ownerId: String, generation: Long? = null): Boolean =
        activeServer != null && leases.acquire(ownerId, generation)

    @Synchronized
    fun transferLease(
        fromOwnerId: String?,
        toOwnerId: String,
        generation: Long? = null,
    ): Boolean = activeServer != null && leases.transfer(fromOwnerId, toOwnerId, generation)

    @Synchronized
    fun releaseLease(ownerId: String) {
        if (leases.release(ownerId)) {
            stopLocked()
        }
    }

    @Synchronized
    fun stopIfMatches(identity: MagnetStreamIdentity?) {
        if (identity == null || activeIdentity() != identity) return
        stopLocked()
    }

    @Synchronized
    fun stop() {
        stopLocked()
    }

    private fun stopLocked() {
        val stoppedIdentity = activeIdentitySnapshot
        activeServer?.stop()
        activeServer = null
        activeIdentitySnapshot = null
        leases.invalidate()
        // 播放豁免只持续到租约释放；后台宿主仍停止时由引擎重新挂起该任务。
        // 删除/清缓存后任务已不存在，引擎侧会按 TASK_GONE 处理，不会复活。
        stoppedIdentity?.let { MagnetTorrentEngine.onPlaybackStreamStopped(it) }
    }

    private class StreamServer(
        val infoHash: String,
        val fileIndex: Int,
        private val fileSize: Long,
        private val fileName: String,
    ) : NanoHTTPD("127.0.0.1", 0) {

        private val token = UUID.randomUUID().toString().replace("-", "")

        val streamUrl: String
            get() {
                val safeName = URLEncoder.encode(fileName.substringAfterLast('/'), StandardCharsets.UTF_8.name())
                    .replace("+", "%20")
                return "http://127.0.0.1:${getListeningPort()}/stream/$token/$infoHash/$fileIndex/$safeName"
            }

        override fun serve(session: IHTTPSession): Response {
            val rangeHeader = session.headers["range"]
            AppLog.putDebug(
                "[磁力流服务] HTTP请求：method=${session.method}, range=${rangeHeader ?: "none"}, fileIndex=$fileIndex"
            )
            if (session.method != Method.GET && session.method != Method.HEAD) {
                return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "Method not allowed")
            }

            val path = session.uri.split('/').filter { it.isNotEmpty() }
            if (
                path.size < 5 ||
                path[0] != "stream" ||
                path[1] != token ||
                path[2] != infoHash ||
                path[3].toIntOrNull() != fileIndex
            ) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
            }

            val range = parseRange(rangeHeader, fileSize)
            if (range == null) {
                AppLog.putDebug("[磁力流服务] 拒绝无效Range：header=$rangeHeader, fileSize=$fileSize")
                return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "Invalid range")
                    .apply { addHeader("Content-Range", "bytes */$fileSize") }
            }

            val status = if (range.partial) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            AppLog.putDebug(
                "[磁力流服务] HTTP响应：status=$status, start=${range.start}, end=${range.end}, length=${range.length}, mime=${mimeType(fileName)}"
            )
            val response = if (session.method == Method.HEAD) {
                newFixedLengthResponse(status, mimeType(fileName), "").apply {
                    addHeader("Content-Length", range.length.toString())
                }
            } else {
                newFixedLengthResponse(
                    status,
                    mimeType(fileName),
                    TorrentRangeInputStream(infoHash, fileIndex, range.start, range.length),
                    range.length,
                )
            }
            response.addHeader("Accept-Ranges", "bytes")
            response.addHeader("Cache-Control", "no-store")
            if (range.partial) {
                response.addHeader("Content-Range", "bytes ${range.start}-${range.end}/$fileSize")
            }
            return response
        }
    }

    internal data class ByteRange(
        val start: Long,
        val end: Long,
        val partial: Boolean,
    ) {
        val length: Long get() = end - start + 1L
    }

    internal fun parseRange(header: String?, size: Long): ByteRange? {
        if (size <= 0L) return null
        if (header.isNullOrBlank()) return ByteRange(0L, size - 1L, partial = false)
        if (!header.startsWith("bytes=", ignoreCase = true)) return null

        val value = header.substringAfter('=').trim()
        // 当前服务只实现单段 Range；多段请求明确返回 416，避免误把第一段当作完整响应。
        if (value.contains(',')) return null
        val parts = value.split('-', limit = 2)
        if (parts.size != 2) return null

        val start: Long
        var end: Long
        val startText = parts[0].trim()
        if (startText.isEmpty()) {
            val suffixLength = parts[1].trim().toLongOrNull() ?: return null
            if (suffixLength <= 0L) return null
            start = (size - suffixLength).coerceAtLeast(0L)
            end = size - 1L
        } else {
            start = startText.toLongOrNull() ?: return null
            val endText = parts[1].trim()
            end = if (endText.isEmpty()) {
                size - 1L
            } else {
                endText.toLongOrNull() ?: return null
            }
            if (start < 0L || start >= size || end < start) return null
            // RFC 允许客户端请求的末尾超出实体长度，服务端应截断到最后一个字节。
            if (end >= size) {
                end = size - 1L
            }
        }
        return ByteRange(start, end, partial = true)
    }

    private fun mimeType(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts", "m2ts" -> "video/mp2t"
            "mpg", "mpeg" -> "video/mpeg"
            "flv" -> "video/x-flv"
            "wmv" -> "video/x-ms-wmv"
            "3gp" -> "video/3gpp"
            else -> "application/octet-stream"
        }
    }

    private class TorrentRangeInputStream(
        private val infoHash: String,
        private val fileIndex: Int,
        start: Long,
        length: Long,
    ) : InputStream() {

        private var position = start
        private val endExclusive = start + length
        private var randomAccessFile: RandomAccessFile? = null

        override fun read(): Int {
            val oneByte = ByteArray(1)
            val count = read(oneByte, 0, 1)
            return if (count < 0) -1 else oneByte[0].toInt() and 0xff
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (offset < 0 || length < 0 || offset > buffer.size - length) {
                throw IndexOutOfBoundsException()
            }
            if (length == 0) return 0
            if (position >= endExclusive) return -1

            val chunkLength = min(
                min(length.toLong(), endExclusive - position),
                64L * 1024L,
            ).toInt()

            val waitStartedAt = System.nanoTime()
            val ready = try {
                MagnetTorrentEngine.awaitRangeDownloaded(
                    taskKey = infoHash,
                    fileIndex = fileIndex,
                    start = position,
                    length = chunkLength.toLong(),
                )
            } catch (error: Throwable) {
                AppLog.putDebug(
                    "[磁力流服务] 等待BT分块异常：fileIndex=$fileIndex, offset=$position, length=$chunkLength",
                    error,
                )
                throw IOException(error.localizedMessage ?: "BT 下载任务已失效", error)
            }
            val waitedMs = (System.nanoTime() - waitStartedAt) / 1_000_000L
            if (!ready) {
                AppLog.putDebug(
                    "[磁力流服务] 等待BT分块超时：fileIndex=$fileIndex, offset=$position, length=$chunkLength, waitedMs=$waitedMs"
                )
                throw IOException("等待 BT 视频分块超时")
            }
            if (waitedMs >= 1_000L) {
                AppLog.putDebug(
                    "[磁力流服务] BT分块就绪：fileIndex=$fileIndex, offset=$position, length=$chunkLength, waitedMs=$waitedMs"
                )
            }

            val file = try {
                MagnetTorrentEngine.streamFile(infoHash, fileIndex)
            } catch (error: Throwable) {
                AppLog.putDebug("[磁力流服务] 获取BT落盘文件失败：fileIndex=$fileIndex", error)
                throw IOException("无法打开 BT 视频文件", error)
            }
            val access = randomAccessFile ?: RandomAccessFile(file, "r").also {
                randomAccessFile = it
            }
            // havePiece 只说明校验完成，文件可能尚未刷盘或长度尚未扩展；短暂重试再失败。
            val flushDeadline = System.nanoTime() + 5_000_000_000L
            while (true) {
                access.seek(position)
                val count = try {
                    access.read(buffer, offset, chunkLength)
                } catch (error: Throwable) {
                    AppLog.putDebug(
                        "[磁力流服务] 读取BT文件异常：fileIndex=$fileIndex, offset=$position, length=$chunkLength",
                        error,
                    )
                    throw error
                }
                if (count > 0) {
                    position += count
                    return count
                }
                if (System.nanoTime() >= flushDeadline) {
                    AppLog.putDebug(
                        "[磁力流服务] BT文件数据未落盘：fileIndex=$fileIndex, offset=$position, expected=$chunkLength, fileLength=${file.length()}"
                    )
                    throw EOFException("BT 视频文件尚未写入请求的数据")
                }
                try {
                    Thread.sleep(100L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("读取 BT 视频文件被中断")
                }
            }
        }

        override fun close() {
            randomAccessFile?.close()
            randomAccessFile = null
            super.close()
        }
    }
}
