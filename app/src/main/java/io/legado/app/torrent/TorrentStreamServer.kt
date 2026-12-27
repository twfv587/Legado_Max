package io.legado.app.torrent

import fi.iki.elonen.NanoHTTPD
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

    @Volatile
    private var activeServer: StreamServer? = null

    @Synchronized
    fun start(
        infoHash: String,
        fileIndex: Int,
        fileSize: Long,
        fileName: String,
    ): String {
        require(fileSize > 0L) { "视频文件大小无效" }
        activeServer?.stop()
        val server = StreamServer(infoHash, fileIndex, fileSize, fileName)
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        activeServer = server
        return server.streamUrl
    }

    @Synchronized
    fun stop() {
        activeServer?.stop()
        activeServer = null
    }

    private class StreamServer(
        private val infoHash: String,
        private val fileIndex: Int,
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

            val range = parseRange(session.headers["range"], fileSize)
            if (range == null) {
                return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "Invalid range")
                    .apply { addHeader("Content-Range", "bytes */$fileSize") }
            }

            val status = if (range.partial) Response.Status.PARTIAL_CONTENT else Response.Status.OK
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
        if (parts[0].isBlank()) {
            val suffixLength = parts[1].toLongOrNull() ?: return null
            if (suffixLength <= 0L) return null
            start = (size - suffixLength).coerceAtLeast(0L)
            end = size - 1L
        } else {
            start = parts[0].toLongOrNull() ?: return null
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

            val ready = try {
                MagnetTorrentEngine.awaitRangeDownloaded(
                    infoHash = infoHash,
                    fileIndex = fileIndex,
                    start = position,
                    length = chunkLength.toLong(),
                )
            } catch (error: Throwable) {
                throw IOException("BT 下载任务已失效", error)
            }
            if (!ready) throw IOException("等待 BT 视频分块超时")

            val file = MagnetTorrentEngine.streamFile(infoHash, fileIndex)
            val access = randomAccessFile ?: RandomAccessFile(file, "r").also {
                randomAccessFile = it
            }
            access.seek(position)
            val count = access.read(buffer, offset, chunkLength)
            if (count <= 0) throw EOFException("BT 视频文件尚未写入请求的数据")
            position += count
            return count
        }

        override fun close() {
            randomAccessFile?.close()
            randomAccessFile = null
            super.close()
        }
    }
}
