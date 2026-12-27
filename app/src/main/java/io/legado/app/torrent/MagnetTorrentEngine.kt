package io.legado.app.torrent

import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * BT 引擎门面。下载会话与 UI、GSY 播放器分离，后续本地 Range 服务通过此类调度分块。
 *
 * libtorrent4j 2.1.0-38 的 Android native 构建要求 Android 7.0（API 24）及以上。
 * App 本身仍保持原有 minSdk；低版本只禁用磁力功能。
 */
object MagnetTorrentEngine {

    data class TorrentFile(
        val index: Int,
        val path: String,
        val name: String,
        val sizeBytes: Long,
        val isVideo: Boolean,
    )

    sealed interface Event {
        data class MetadataReady(
            val infoHash: String,
            val name: String,
            val files: List<TorrentFile>,
        ) : Event

        data class Failed(val message: String) : Event
    }

    private val lock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<Event>(replay = 16, extraBufferCapacity = 32)
    val events = _events.asSharedFlow()

    @Volatile
    private var sessionManager: SessionManager? = null

    @Volatile
    private var alertListener: AlertListener? = null

    private val handles = ConcurrentHashMap<String, TorrentHandle>()
    private val magnetHashes = ConcurrentHashMap<String, String>()
    private val removedInfoHashes = ConcurrentHashMap.newKeySet<String>()
    private val selectedFileIndices = ConcurrentHashMap<String, Int>()

    private val videoExtensions = setOf(
        "mp4", "m4v", "mkv", "mov", "webm", "avi", "ts", "m2ts",
        "mpg", "mpeg", "flv", "wmv", "3gp", "ogv", "vob",
    )

    /**
     * 启动 DHT/Tracker 会话。必须从后台线程调用。
     */
    suspend fun start() = withContext(Dispatchers.IO) {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            "磁力播放需要 Android 7.0 或更高版本"
        }

        synchronized(lock) {
            if (sessionManager != null) return@synchronized

            val manager = SessionManager()
            val listener = object : AlertListener {
                override fun types(): IntArray =
                    intArrayOf(AlertType.METADATA_RECEIVED.swig())

                override fun alert(alert: Alert<*>) {
                    if (alert is MetadataReceivedAlert) {
                        val handle = alert.handle()
                        ioScope.launch { publishMetadata(handle) }
                    }
                }
            }

            manager.addListener(listener)
            try {
                manager.start(SessionParams())
                sessionManager = manager
                alertListener = listener
            } catch (error: Throwable) {
                manager.removeListener(listener)
                runCatching { manager.stop() }
                throw error
            }
        }
    }

    /**
     * 添加磁力任务。元数据到达后通过 [events] 发出文件清单。
     */
    fun addMagnet(magnetUri: String, saveDirectory: File) {
        val manager = sessionManager ?: error("BT 引擎尚未启动")
        val uri = magnetUri.trim()
        require(uri.startsWith("magnet:?", ignoreCase = true)) {
            "请输入有效的 magnet 链接"
        }
        if (!saveDirectory.exists() && !saveDirectory.mkdirs()) {
            error("无法创建磁力下载目录")
        }
        val infoHash = extractInfoHash(uri) ?: error("磁力链接缺少有效的 BTIH")
        magnetHashes[uri] = infoHash
        manager.download(uri, saveDirectory, torrent_flags_t())
    }

    private fun extractInfoHash(magnetUri: String): String? {
        val encoded = Regex("(?i)(?:\\?|&)xt=urn:btih:([^&]+)")
            .find(magnetUri)?.groupValues?.getOrNull(1) ?: return null
        val value = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: return null
        if (value.matches(Regex("(?i)[0-9a-f]{40}"))) return value.lowercase(Locale.ROOT)
        if (!value.matches(Regex("(?i)[a-z2-7]{32}"))) return null
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0
        var bits = 0
        val hex = StringBuilder(40)
        value.uppercase(Locale.ROOT).forEach { character ->
            val digit = alphabet.indexOf(character)
            if (digit < 0) return null
            buffer = (buffer shl 5) or digit
            bits += 5
            if (bits >= 8) {
                bits -= 8
                hex.append("%02x".format(Locale.ROOT, (buffer shr bits) and 0xff))
            }
        }
        return hex.toString().takeIf { it.length == 40 }
    }
    private suspend fun publishMetadata(handle: TorrentHandle) {
        try {
            if (!handle.isValid()) return
            val info = handle.torrentFile() ?: return
            val storage = info.files()
            val infoHash = handle.infoHash().toHex()

            // 元数据到达后先暂停所有文件的下载，等用户选定视频文件再开始。
            handle.prioritizeFiles(Priority.array(Priority.IGNORE, storage.numFiles()))
            if (removedInfoHashes.remove(infoHash)) {
                sessionManager?.remove(handle)
                return
            }
            handles[infoHash] = handle

            val files = buildList {
                for (index in 0 until storage.numFiles()) {
                    if (storage.padFileAt(index)) continue
                    val path = storage.filePath(index)
                    val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    add(
                        TorrentFile(
                            index = index,
                            path = path,
                            name = storage.fileName(index),
                            sizeBytes = storage.fileSize(index),
                            isVideo = extension in videoExtensions,
                        )
                    )
                }
            }
            _events.emit(Event.MetadataReady(infoHash, info.name(), files))
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _events.emit(Event.Failed(error.localizedMessage ?: "读取种子信息失败"))
        }
    }

    /**
     * 选择要下载/播放的文件。未选择的文件保持 IGNORE，不会被整包下载。
     */
    fun selectFile(infoHash: String, fileIndex: Int) {
        val handle = requireHandle(infoHash)
        val info = handle.torrentFile() ?: error("种子元数据尚未就绪")
        val storage = info.files()
        require(fileIndex in 0 until storage.numFiles()) { "视频文件索引无效" }
        require(!storage.padFileAt(fileIndex)) { "不能选择填充文件" }

        val priorities = Priority.array(Priority.IGNORE, storage.numFiles())
        priorities[fileIndex] = Priority.DEFAULT
        handle.prioritizeFiles(priorities)

        val firstPiece = storage.pieceIndexAtFile(fileIndex)
        if (firstPiece in 0 until info.numPieces()) {
            handle.setSequentialRange(firstPiece)
        }
        selectedFileIndices[infoHash] = fileIndex
    }

    /**
     * 返回所选视频在 BT 保存目录中的真实文件路径。
     */
    fun streamFile(infoHash: String, fileIndex: Int): File {
        val handle = requireHandle(infoHash)
        require(selectedFileIndices[infoHash] == fileIndex) { "请先选择视频文件" }
        val storage = handle.torrentFile()?.files() ?: error("种子元数据已失效")
        return File(storage.filePath(fileIndex, handle.savePath()))
    }

    /**
     * 为播放器请求的字节范围设置 piece deadline，优先下载当前播放位置附近的数据。
     */
    fun prioritizeRange(infoHash: String, fileIndex: Int, start: Long, length: Long) {
        val handle = requireHandle(infoHash)
        require(selectedFileIndices[infoHash] == fileIndex) { "请求的不是当前选中的视频文件" }
        val info = handle.torrentFile() ?: return
        val storage = info.files()
        require(fileIndex in 0 until storage.numFiles()) { "文件索引无效" }
        val fileSize = storage.fileSize(fileIndex)
        if (fileSize <= 0L || start < 0L || start >= fileSize || length <= 0L) return

        // 先减后加，避免 start + length 在 Long 边界处溢出。
        val safeLength = minOf(length, fileSize - start)
        val safeEnd = start + safeLength - 1L
        val pieceLength = info.pieceLength().toLong()
        if (pieceLength <= 0L) return

        val torrentStart = storage.fileOffset(fileIndex) + start
        val torrentEnd = storage.fileOffset(fileIndex) + safeEnd
        val firstPiece = (torrentStart / pieceLength).toInt()
        val lastPiece = (torrentEnd / pieceLength).toInt()

        handle.clearPieceDeadlines()
        for (piece in firstPiece..lastPiece) {
            if (piece in 0 until info.numPieces() && !handle.havePiece(piece)) {
                val deadlineMs = ((piece - firstPiece).toLong() * 250L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt()
                handle.setPieceDeadline(piece, deadlineMs)
            }
        }
    }

    /**
     * 判断某个文件字节范围涉及的 piece 是否全部通过校验并已落盘。
     */
    fun isRangeDownloaded(
        infoHash: String,
        fileIndex: Int,
        start: Long,
        length: Long,
    ): Boolean {
        val handle = requireHandle(infoHash)
        val info = handle.torrentFile() ?: return false
        val storage = info.files()
        if (fileIndex !in 0 until storage.numFiles()) return false
        val fileSize = storage.fileSize(fileIndex)
        if (fileSize <= 0L || start < 0L || start >= fileSize || length <= 0L) return false

        // 不直接计算 start + length - 1：播放器或恶意请求可能传入接近 Long.MAX_VALUE 的长度。
        val safeLength = minOf(length, fileSize - start)
        val safeEnd = start + safeLength - 1L
        val pieceLength = info.pieceLength().toLong()
        if (pieceLength <= 0L) return false

        val torrentStart = storage.fileOffset(fileIndex) + start
        val torrentEnd = storage.fileOffset(fileIndex) + safeEnd
        val firstPiece = (torrentStart / pieceLength).toInt()
        val lastPiece = (torrentEnd / pieceLength).toInt()
        if (firstPiece < 0 || lastPiece >= info.numPieces() || firstPiece > lastPiece) return false
        return (firstPiece..lastPiece).all { handle.havePiece(it) }
    }

    fun fileSize(infoHash: String, fileIndex: Int): Long {
        val storage = requireHandle(infoHash).torrentFile()?.files() ?: error("种子元数据已失效")
        require(fileIndex in 0 until storage.numFiles()) { "文件索引无效" }
        return storage.fileSize(fileIndex)
    }

    /**
     * 在 HTTP 流读取线程中等待当前字节范围涉及的 piece 下载完成。
     * 只等待播放器当前请求的分块，不等待整部视频下载完成。
     */
    fun awaitRangeDownloaded(
        infoHash: String,
        fileIndex: Int,
        start: Long,
        length: Long,
        timeoutMs: Long = 120_000L,
    ): Boolean {
        if (isRangeDownloaded(infoHash, fileIndex, start, length)) return true
        prioritizeRange(infoHash, fileIndex, start, length)
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isRangeDownloaded(infoHash, fileIndex, start, length)) return true
            try {
                Thread.sleep(150L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    fun prioritizePlaybackPosition(
        infoHash: String,
        fileIndex: Int,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (durationMs <= 0L) return
        val handle = requireHandle(infoHash)
        val storage = handle.torrentFile()?.files() ?: return
        val fileSize = storage.fileSize(fileIndex)
        if (fileSize <= 0L) return
        val ratio = positionMs.coerceIn(0L, durationMs).toDouble() / durationMs.toDouble()
        val bytePosition = (fileSize.toDouble() * ratio).toLong().coerceIn(0L, fileSize - 1L)
        prioritizeRange(infoHash, fileIndex, bytePosition, 2L * 1024L * 1024L)
    }

    fun pause(infoHash: String) {
        requireHandle(infoHash).pause()
    }

    /** 按原始磁力链接移除任务；即使尚未收到元数据也会在元数据到达时立即移除。 */
    fun removeMagnet(magnetUri: String) {
        val infoHash = magnetHashes.remove(magnetUri.trim()) ?: return
        // 若元数据尚未发布到 handles，标记为待移除；publishMetadata 会在收到元数据时清理。
        val handle = handles.remove(infoHash)
        selectedFileIndices.remove(infoHash)
        if (handle != null && handle.isValid()) {
            sessionManager?.remove(handle)
        } else {
            removedInfoHashes.add(infoHash)
        }
    }

    /** 移除当前会话中的全部任务。 */
    fun removeAll() {
        handles.values.toList().forEach { handle ->
            if (handle.isValid()) runCatching { sessionManager?.remove(handle) }
        }
        magnetHashes.clear()
        removedInfoHashes.toList().forEach(removedInfoHashes::remove)
        handles.clear()
        selectedFileIndices.clear()
    }

    /** 暂停当前会话中的全部磁力任务。 */
    fun pauseAll() {
        // 也要暂停尚未收到 MetadataReceived 的任务；这些任务此时还没有进入 handles。
        sessionManager?.pause()
    }

    /** 恢复当前会话中的全部磁力任务，包括仍在获取元数据的任务。 */
    fun resumeAll() {
        sessionManager?.resume()
    }

    fun resume(infoHash: String) {
        requireHandle(infoHash).resume()
    }

    /**
     * 移除任务但保留已下载文件；缓存清理由上层明确发起。
     */
    fun remove(infoHash: String) {
        val handle = handles.remove(infoHash) ?: return
        selectedFileIndices.remove(infoHash)
        sessionManager?.remove(handle)
    }

    private fun requireHandle(infoHash: String): TorrentHandle {
        val handle = handles[infoHash] ?: error("找不到磁力任务")
        check(handle.isValid()) { "磁力任务已失效" }
        return handle
    }

    /**
     * 释放 BT 会话。正常后台下载期间不要调用。
     */
    suspend fun shutdown() = withContext(Dispatchers.IO) {
        val manager = synchronized(lock) {
            val current = sessionManager
            alertListener?.let { current?.removeListener(it) }
            sessionManager = null
            alertListener = null
            handles.clear()
            magnetHashes.clear()
            removedInfoHashes.toList().forEach(removedInfoHashes::remove)
            selectedFileIndices.clear()
            current
        }
        manager?.stop()
    }
}