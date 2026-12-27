package io.legado.app.torrent

import java.net.URI
import java.util.Locale

/**
 * 本地磁力流的稳定身份。
 *
 * URL 中的端口和 token 每次启动都会变化，只能用于本次 HTTP 访问，
 * 不能进入播放进度、缓存 key 或日志。
 */
data class MagnetStreamIdentity(
    val taskKey: String,
    val fileIndex: Int,
) {
    val stableKey: String get() = "magnet:$taskKey:$fileIndex"
}

internal object MagnetStreamIdentityParser {

    fun parse(url: String?): MagnetStreamIdentity? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("http", ignoreCase = true)) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host != "127.0.0.1" && host != "localhost") return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (segments.size < 5 || segments[0] != "stream") return null
        val taskKey = segments[2].lowercase(Locale.ROOT)
        if (!taskKey.matches(Regex("[0-9a-f]{40}")) &&
            !taskKey.matches(Regex("[0-9a-f]{64}"))
        ) {
            return null
        }
        val fileIndex = segments[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        return MagnetStreamIdentity(taskKey, fileIndex)
    }

    fun isLocalMagnetStream(url: String?): Boolean = parse(url) != null

    /** 播放进度 key：磁力流用稳定身份，普通直链保持原 URL 行为。 */
    fun playbackPositionKey(url: String): String =
        parse(url)?.stableKey ?: url

    /** 日志中只保留稳定身份，绝不输出随机 token。 */
    fun redactedForLog(url: String?): String =
        parse(url)?.stableKey ?: "<non-magnet-url>"
}

/**
 * 本地流服务的生命周期租约。
 *
 * Activity、悬浮窗 Service、后台音频 Service 之间转交播放器时转移同一租约；
 * 最后一个持有者释放后才停止服务。被新 Activity 替换的旧实例释放租约时，
 * 新实例仍持有租约，因此不会误停正在播放的流。
 */
internal class StreamLeaseManager {

    private var generation: Long = 0L
    private val owners = mutableSetOf<String>()

    @Synchronized
    fun beginGeneration(): Long {
        generation += 1L
        owners.clear()
        return generation
    }

    @Synchronized
    fun currentGeneration(): Long = generation

    @Synchronized
    fun acquire(ownerId: String, expectedGeneration: Long? = null): Boolean {
        if (generation == 0L) return false
        if (expectedGeneration != null && expectedGeneration != generation) return false
        owners += ownerId
        return true
    }

    @Synchronized
    fun transfer(fromOwnerId: String?, toOwnerId: String, expectedGeneration: Long? = null): Boolean {
        if (generation == 0L) return false
        if (expectedGeneration != null && expectedGeneration != generation) return false
        // 过期 intent 不能凭空造租约；转交方必须真的持有。
        if (fromOwnerId.isNullOrBlank() || fromOwnerId !in owners) return false
        owners.remove(fromOwnerId)
        owners += toOwnerId
        return true
    }

    /** @return true 表示最后一个持有者已释放，调用方应停止当前代次的服务。 */
    @Synchronized
    fun release(ownerId: String): Boolean {
        if (!owners.remove(ownerId)) return false
        return owners.isEmpty() && generation != 0L
    }

    @Synchronized
    fun invalidate() {
        generation += 1L
        owners.clear()
    }

    @Synchronized
    fun ownerCount(): Int = owners.size
}

/**
 * 播放 piece deadline 窗口规划。
 *
 * 播放器常同时请求文件头和文件尾的容器元数据；若每次请求都清掉旧 deadline，
 * 头尾会互相打架。这里保留最近的头/尾/当前位置三类请求并取并集。
 */
internal object PieceDeadlinePlanner {

    data class Request(
        val bucket: Bucket,
        val firstPiece: Int,
        val lastPiece: Int,
        val baseDeadlineMs: Int,
        val expiresAtMs: Long,
    )

    enum class Bucket { HEAD, CURRENT, TAIL }

    fun bucketFor(
        start: Long,
        endInclusive: Long,
        fileSize: Long,
    ): Bucket = when {
        start <= HEAD_TAIL_BYTES -> Bucket.HEAD
        endInclusive >= fileSize - HEAD_TAIL_BYTES -> Bucket.TAIL
        else -> Bucket.CURRENT
    }

    /**
     * 当前请求向前预取一个窗口；文件头请求额外保留尾部元数据 piece，
     * 文件尾请求额外保留头部 piece，避免容器索引与正文互相清优先级。
     */
    fun plan(
        request: Request,
        fileFirstPiece: Int,
        fileLastPiece: Int,
        nowMs: Long,
        existing: Collection<Request>,
    ): List<Request> {
        val windowLast = minOf(
            fileLastPiece,
            maxOf(request.lastPiece, request.firstPiece + WINDOW_PIECES - 1),
        )
        val normalized = request.copy(
            firstPiece = request.firstPiece.coerceIn(fileFirstPiece, fileLastPiece),
            lastPiece = windowLast.coerceIn(fileFirstPiece, fileLastPiece),
            expiresAtMs = nowMs + REQUEST_TTL_MS,
        )
        val merged = existing
            .filter { it.expiresAtMs > nowMs && it.bucket != normalized.bucket }
            .toMutableList()
        merged += normalized

        when (normalized.bucket) {
            Bucket.HEAD -> merged += Request(
                bucket = Bucket.TAIL,
                firstPiece = fileLastPiece,
                lastPiece = fileLastPiece,
                baseDeadlineMs = METADATA_DEADLINE_MS,
                expiresAtMs = nowMs + REQUEST_TTL_MS,
            )
            Bucket.TAIL -> merged += Request(
                bucket = Bucket.HEAD,
                firstPiece = fileFirstPiece,
                lastPiece = fileFirstPiece,
                baseDeadlineMs = METADATA_DEADLINE_MS,
                expiresAtMs = nowMs + REQUEST_TTL_MS,
            )
            Bucket.CURRENT -> Unit
        }
        return merged.distinctBy { it.bucket }
    }

    /** 合并为 piece -> deadline，同一 piece 取最紧迫的 deadline。 */
    fun deadlines(requests: Collection<Request>, nowMs: Long): Map<Int, Int> {
        val result = mutableMapOf<Int, Int>()
        requests.filter { it.expiresAtMs > nowMs }.forEach { request ->
            for (piece in request.firstPiece..request.lastPiece) {
                val deadline = request.baseDeadlineMs +
                    (piece - request.firstPiece) * DEADLINE_STEP_MS
                val current = result[piece]
                if (current == null || deadline < current) result[piece] = deadline
            }
        }
        return result
    }

    private const val HEAD_TAIL_BYTES = 1024L * 1024L
    private const val WINDOW_PIECES = 16
    private const val DEADLINE_STEP_MS = 250
    private const val METADATA_DEADLINE_MS = 5_000
    private const val REQUEST_TTL_MS = 30_000L
}
