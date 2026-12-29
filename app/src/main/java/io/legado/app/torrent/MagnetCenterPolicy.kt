package io.legado.app.torrent

/**
 * 磁力中心多文件下载的纯逻辑决策。
 *
 * 引擎负责把这里的优先级映射到 libtorrent；协调器负责把状态落到 Room。
 * 把决策抽成纯函数是为了在没有 Android/libtorrent 运行时的 JVM 单测里覆盖
 * “播放不取消其他下载、单文件暂停、文件级完成、删除文件安全条件”等核心语义。
 */
internal object MagnetCenterPolicy {

    enum class FilePriority {
        IGNORE,
        DEFAULT,
        TOP,
    }

    data class WantedFileState(
        val fileIndex: Int,
        val desiredPaused: Boolean,
        val completed: Boolean,
    )

    /**
     * 计算每个 wanted 文件的 libtorrent 文件优先级。
     *
     * - 正在播放且未暂停/未完成的文件最高优先级；
     * - 其他未暂停下载保持 DEFAULT，不因播放被取消；
     * - 用户暂停或已完成文件 IGNORE，避免继续占用带宽/做种；
     * - 未在 wanted set 中的文件由调用方统一 IGNORE。
     */
    fun priorities(
        wantedFiles: Collection<WantedFileState>,
        playbackFileIndex: Int?,
    ): Map<Int, FilePriority> = wantedFiles.associate { file ->
        file.fileIndex to when {
            file.desiredPaused || file.completed -> FilePriority.IGNORE
            file.fileIndex == playbackFileIndex -> FilePriority.TOP
            else -> FilePriority.DEFAULT
        }
    }

    /** torrent 是否还有需要后台宿主保持运行的下载意图。 */
    fun hasActiveDownload(
        wantedFiles: Collection<WantedFileState>,
        metadataReady: Boolean,
        terminalFailed: Boolean,
    ): Boolean {
        if (terminalFailed) return false
        if (!metadataReady) return wantedFiles.any { !it.desiredPaused && !it.completed } ||
            wantedFiles.isEmpty()
        return wantedFiles.any { !it.desiredPaused && !it.completed }
    }

    /**
     * 后台宿主是否还有必须保持运行的工作。
     *
     * [restoringMetadata] 指 Room 已记录元数据就绪、但当前引擎会话尚未拿回
     * 元数据（进程重启/handle 失效后重新获取中）。这类资源尚无下载任务时
     * 也不能让宿主结束，否则 onDestroy 挂起会暂停元数据获取本身。
     */
    fun hasActiveWork(
        waitingMetadata: Boolean,
        restoringMetadata: Boolean,
        activeDownload: Boolean,
        pendingDelete: Boolean,
        activeStream: Boolean,
    ): Boolean = waitingMetadata || restoringMetadata || activeDownload ||
        pendingDelete || activeStream

    /**
     * 宿主销毁时是否应挂起引擎。
     *
     * 旧宿主刚判定无工作并结束时，用户可能已添加新资源并重新调度；此时
     * [hostWorkDesired] 已被添加路径置位，旧宿主的 onDestroy 不能再无条件
     * suspendAll 误杀新任务，应等待新宿主接管。
     */
    fun shouldSuspendOnHostDestroy(hostWorkDesired: Boolean): Boolean =
        !hostWorkDesired

    /**
     * UIDT 同 JOB_ID 重新调度会先以 STOP_REASON_CANCELLED_BY_APP(1) 停止旧 Job。
     * 这不是系统约束停止，也不是用户停止；若此时仍有工作意图，不能 suspendAll，
     * 否则刚添加的元数据任务会被旧 Job 误暂停。用户停止走单独的暂停落库路径。
     */
    fun shouldSuspendOnUidtStop(stopReason: Int, hostWorkDesired: Boolean): Boolean {
        // 用户主动停止在 Service 中单独持久化暂停意图；所有其他系统停止原因
        // 都不能把仍有活跃工作意图的 torrent 挂起（包括 quota/系统回收）。
        return !hostWorkDesired
    }

    /**
     * 活跃工作被系统停止时请求 JobScheduler 重调度；同 ID 被应用主动替换时
     * 不重调度旧 Job，避免旧宿主与新宿主重复争抢。用户停止由 Service 单独处理。
     */
    fun shouldRescheduleOnUidtStop(
        stopReason: Int,
        hostWorkDesired: Boolean,
        userStopReason: Int,
        appCancelledReason: Int,
    ): Boolean = hostWorkDesired &&
        stopReason != userStopReason &&
        stopReason != appCancelledReason

    data class TorrentModeDecision(
        val shouldPause: Boolean,
        /** LibreTorrent 机制：torrent 永不交给 auto-manage 队列，恒为 true。 */
        val clearAutoManaged: Boolean,
        val clearUploadMode: Boolean,
        val resumePaused: Boolean,
    )

    /**
     * Room 资源是否应同步进引擎。
     *
     * FAILED 资源在用户点“重新获取”前不应被周期同步反复加入 session；
     * 全部下载都待删的资源同理，否则 cleanupPendingDeletes 刚 remove，
     * 下一轮 sync 又 re-add，形成 TORRENT_REMOVED 连接 churn。
     */
    fun shouldSyncResource(
        metadataFailed: Boolean,
        hasDownloads: Boolean,
        allDownloadsPendingDelete: Boolean,
    ): Boolean = !metadataFailed && !(hasDownloads && allDownloadsPendingDelete)

    /** 同步快照之后新添加的任务不能被本轮孤儿清理误删。 */
    fun shouldPruneOrphan(
        taskGeneration: Long,
        generationCutoff: Long,
        allowed: Boolean,
        activeStream: Boolean,
    ): Boolean = taskGeneration <= generationCutoff && !allowed && !activeStream

    /**
     * libtorrent torrent 模式决策（LibreTorrent 机制移植，见
     * docs/third-party/libretorrent-mechanism-notice.md）。
     *
     * 核心变化：torrent 永不进入 auto-managed 队列（默认 autoManaged=false）。
     * 此前等待元数据/活跃下载靠 auto-managed 保活，但队列会把无 wanted
     * pieces 的等待元数据 torrent 按 seed/finished 分类暂停（active_seeds
     * 上限），表现为 RESUMED 后数秒 PAUSED、peers 掉到 0；周期同步再
     * resume 与队列互搏。改为应用层两层暂停（手动暂停 desiredPaused +
     * 系统挂起 backgroundSuspended）直接控制 PAUSED flag：活跃时清
     * AUTO_MANAGED 与 PAUSED、且不设 UPLOAD_MODE；暂停时同样先清
     * AUTO_MANAGED 再 pause。UPLOAD_MODE 不发 piece/metadata 请求，
     * 连接会被以 NOT_INTERESTED_UPLOAD_ONLY 主动断开，活跃时必须退出。
     *
     * READY 但没有活跃 wanted 的空闲资源必须暂停：否则全部文件 IGNORE
     * 仍以 upload-only 形态占连接预算。活跃本地流豁免宿主挂起。
     */
    fun torrentMode(
        hasMetadata: Boolean,
        desiredPaused: Boolean,
        allWantedPausedOrCompleted: Boolean,
        completed: Boolean,
        terminalFailed: Boolean,
        backgroundSuspended: Boolean,
        activeStream: Boolean,
        hasActiveWanted: Boolean,
        explicitResume: Boolean = false,
    ): TorrentModeDecision {
        val hostSuspended = backgroundSuspended && !activeStream
        val idleReady = hasMetadata && !hasActiveWanted && !activeStream
        val shouldPause = hostSuspended || desiredPaused || terminalFailed || idleReady ||
            (hasMetadata && (completed || allWantedPausedOrCompleted))
        return TorrentModeDecision(
            shouldPause = shouldPause,
            // 永不 auto-managed：活跃与暂停两种状态都清该 flag，
            // 队列无权再自动 pause/resume 本应用的 torrent。
            clearAutoManaged = true,
            clearUploadMode = !shouldPause && (!hasMetadata || hasActiveWanted),
            // 非 auto-managed 后 PAUSED 只来自应用层两层暂停或
            // parse_magnet_uri 默认 flags；活跃决策下见到 PAUSED 必须
            // resume，不能再等显式恢复。explicitResume 保留给引擎
            // 节流判定（显式恢复不受元数据恢复节流限制）。
            resumePaused = !shouldPause,
        )
    }

    /**
     * wanted 校验保护：incoming 非空但校验后全被过滤、且已有 wanted 时，
     * 不得把已有下载意图清空。校验失败多为元数据 path/size 与持久化
     * 快照暂时不一致（重加/合并竞态），清空会让下载任务无声消失；
     * 保留旧 wanted 并打日志，待协调器按最新元数据重新同步。
     */
    fun shouldKeepExistingWanted(
        incomingCount: Int,
        validatedCount: Int,
        existingCount: Int,
    ): Boolean = incomingCount > 0 && validatedCount == 0 && existingCount > 0

    /**
     * 诊断 alert 入队前节流判定（peer/DHT/tracker 共用）。
     * [lastLoggedAtMs] 为 0 表示从未记录；时钟回拨（now < last）时
     * 视为已过间隔，避免节流表把日志永久堵死。
     */
    fun shouldLogDiagnostic(
        lastLoggedAtMs: Long,
        nowMs: Long,
        intervalMs: Long,
    ): Boolean = lastLoggedAtMs == 0L || nowMs < lastLoggedAtMs ||
        nowMs - lastLoggedAtMs >= intervalMs

    /**
     * 等待元数据时 resume 调用的节流。
     *
     * 非 auto-managed 后队列不再暂停 torrent，但 parse_magnet_uri 默认
     * PAUSED、旧版本遗留 flags 或宿主挂起恢复仍可能让活跃任务带 PAUSED。
     * 首次发现立即恢复；重复发现最多每 [intervalMs] 调一次 native
     * resume，避免后台 2 秒周期同步高频调用。显式恢复不受节流。
     */
    fun shouldResumeMetadata(
        hasMetadata: Boolean,
        shouldPause: Boolean,
        explicitResume: Boolean,
        millisSinceLastResume: Long,
        intervalMs: Long = 10_000L,
    ): Boolean = !hasMetadata && !shouldPause &&
        (explicitResume || millisSinceLastResume >= intervalMs)

    /** Tracker 错误分类：只保留 scheme/来源/类别，不记录完整 URL。 */
    fun trackerErrorCategory(
        trackerUrl: String,
        errorMessage: String,
        isPublicTracker: Boolean,
    ): String {
        val scheme = trackerUrl.substringBefore("://", "unknown")
            .lowercase()
            .takeIf { it in setOf("udp", "http", "https", "ws", "wss") }
            ?: "unknown"
        val source = if (isPublicTracker) "public" else "link"
        val message = errorMessage.lowercase()
        val category = when {
            "timed out" in message || "timeout" in message -> "timeout"
            "ssl" in message || "tls" in message || "certificate" in message -> "tls"
            "403" in message || "forbidden" in message -> "http_403"
            "404" in message || "not found" in message -> "http_404"
            "401" in message || "unauthorized" in message -> "http_401"
            "connection refused" in message -> "connection_refused"
            "name resolution" in message || "unknown host" in message ||
                "no such host" in message -> "dns"
            message.isBlank() -> "unknown"
            else -> "other"
        }
        return "scheme=$scheme, source=$source, category=$category"
    }

    /** 等待元数据时是否应重新 announce；节流避免周期同步高频打扰 DHT/Tracker。 */
    fun shouldNudgeMetadata(
        hasMetadata: Boolean,
        desiredPaused: Boolean,
        terminalFailed: Boolean,
        backgroundSuspended: Boolean,
        millisSinceLastNudge: Long,
        intervalMs: Long = 30_000L,
    ): Boolean = !hasMetadata && !desiredPaused && !terminalFailed &&
        !backgroundSuspended && millisSinceLastNudge >= intervalMs

    /** 全部 wanted 文件完成时才允许暂停整个 torrent 停止做种。 */
    fun allWantedCompleted(wantedFiles: Collection<WantedFileState>): Boolean =
        wantedFiles.isNotEmpty() && wantedFiles.all { it.completed }

    /**
     * 文件级完成判定。fileProgress 可能因共享 piece 略超文件大小，钳制后比较；
     * 零字节文件在元数据就绪后视为完成，避免永远下载中。
     */
    fun isFileCompleted(downloadedBytes: Long, totalBytes: Long): Boolean {
        if (totalBytes <= 0L) return true
        return downloadedBytes.coerceIn(0L, totalBytes) >= totalBytes
    }

    fun progressFraction(downloadedBytes: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return 1f
        return (downloadedBytes.coerceIn(0L, totalBytes).toDouble() / totalBytes.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
    }

    /** 只有速度为正且剩余字节明确时才给 ETA，避免 UI 显示不可靠估算。 */
    fun etaSeconds(
        downloadedBytes: Long,
        totalBytes: Long,
        downloadRateBytesPerSecond: Long,
    ): Long? {
        if (downloadRateBytesPerSecond <= 0L || totalBytes <= 0L) return null
        val remaining = totalBytes - downloadedBytes.coerceIn(0L, totalBytes)
        if (remaining <= 0L) return 0L
        val eta = (remaining + downloadRateBytesPerSecond - 1L) /
            downloadRateBytesPerSecond
        // 瞬时低速算出的天文数字 ETA（如 25192 小时）只会误导；
        // 超过 7 天不显示 ETA，速度起来后自然恢复。
        return eta.takeIf { it <= 7L * 24L * 3600L }
    }

    enum class DeleteFileAction {
        DELETE_NOW,
        MARK_PENDING_DELETE,
        BLOCK_ACTIVE_STREAM,
    }

    /**
     * 删除本地文件的安全判定。
     *
     * 正在播放的文件必须先停流；同 torrent 还有其他活跃下载时直接删物理文件
     * 不安全（libtorrent 可能重建文件、共享 piece 会让进度不一致），先标记
     * 待清理并移出 wanted set，等 torrent 空闲后再删。
     */
    fun deleteFileAction(
        activeStreamMatchesFile: Boolean,
        otherActiveDownloadsInTorrent: Boolean,
    ): DeleteFileAction = when {
        activeStreamMatchesFile -> DeleteFileAction.BLOCK_ACTIVE_STREAM
        otherActiveDownloadsInTorrent -> DeleteFileAction.MARK_PENDING_DELETE
        else -> DeleteFileAction.DELETE_NOW
    }

    /**
     * 公共 tracker（用户已选择默认开启，可对单个资源关闭）。
     * 向第三方 tracker 宣告 info-hash 会改变隐私边界，UI 必须明确提示；
     * 关闭选择以 magnetUri extra 参数持久化。列表取长期知名 UDP 公共 tracker。
     */
    const val PUBLIC_TRACKER_OPT_OUT_KEY = "x.publictracker"
    const val PUBLIC_TRACKER_OPT_OUT_VALUE = "off"
    const val PUBLIC_TRACKER_OPT_IN_VALUE = "on"
    val publicTrackers: List<String> = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://open.demonii.com:1337/announce",
        "udp://tracker.openbittorrent.com:6969/announce",
        "udp://open.tracker.cl:1337/announce",
        "udp://tracker.cyberia.is:6969/announce",
    )

    /** 是否已启用公共 tracker 加速（以链接中含公共 tracker 为持久化标记）。 */
    fun hasPublicTrackers(trackers: Collection<String>): Boolean =
        trackers.any { it in publicTrackers }

    /**
     * 合并 tracker：未启用或 private torrent 时不加入公共 tracker；
     * 启用时去重合并。private 判定在元数据到达后由引擎调用本函数过滤。
     */
    /** 默认开启：无自带 tracker、未关闭、非 private 时使用公共 tracker。 */
    fun shouldUsePublicTrackers(
        linkTrackers: Collection<String>,
        optOut: Boolean,
        isPrivate: Boolean,
    ): Boolean = !optOut && !isPrivate &&
        linkTrackers.none { it !in publicTrackers }

    /**
     * 资源卡片公共 Tracker 开关状态：已手动开启（链接含公共 tracker）
     * 或默认开启将自动补齐时为 true；自带 tracker 且未手动开启为 false，
     * UI 仍须显示开启按钮，不能因自带 tracker 隐藏开关。
     */
    fun publicTrackersEnabled(
        linkTrackers: Collection<String>,
        optOut: Boolean,
    ): Boolean = !optOut && (hasPublicTrackers(linkTrackers) ||
        shouldUsePublicTrackers(linkTrackers, optOut, isPrivate = false))

    /**
     * 从 magnet extra 参数恢复用户选择。显式 on/off 优先；未设置时保持
     * 产品默认策略：无自带 Tracker 默认开，自带专用 Tracker 默认不自动补充。
     */
    fun publicTrackersEnabled(
        linkTrackers: Collection<String>,
        extraParams: Collection<Pair<String, String>>,
    ): Boolean {
        val preference = extraParams.lastOrNull {
            it.first == PUBLIC_TRACKER_OPT_OUT_KEY
        }?.second
        return when (preference) {
            PUBLIC_TRACKER_OPT_OUT_VALUE -> false
            PUBLIC_TRACKER_OPT_IN_VALUE -> true
            else -> publicTrackersEnabled(linkTrackers, optOut = false)
        }
    }

    /** 只有确认非 private 后才能 announce；元数据未知时一律延迟。 */
    fun shouldAnnouncePublicTrackers(isPrivate: Boolean?, enabled: Boolean): Boolean =
        isPrivate == false && enabled

    fun mergeTrackers(
        existing: Collection<String>,
        publicTrackerEnabled: Boolean,
        isPrivate: Boolean,
    ): List<String> {
        val base = existing.filter { it !in publicTrackers }
        return if (publicTrackerEnabled && !isPrivate) {
            (base + publicTrackers).distinct()
        } else {
            base.distinct()
        }
    }
}


/**
 * 将 libtorrent PeerInfo 的累计 payload 字节转换为采样窗口内的有效 Peer 与吞吐。
 * totalDownload 是 Peer 级 payload 计数，不包含协议 chatter；不使用 downSpeed，
 * 因为后者包含协议消息，不能作为有效文件数据速度。
 *
 * 仅保存最多 maxTrackedPeers 个 peer key，采样状态只存在内存中，不持久化 IP。
 */
internal class PeerPayloadRateTracker(
    private val maxTrackedPeers: Int = 200,
) {
    data class PeerSample(
        val id: String,
        val downloadedPayloadBytes: Long,
    )

    data class Snapshot(
        val effectivePeers: Int,
        val payloadBytesPerSecond: Int,
    )

    private data class PreviousSample(val downloadedPayloadBytes: Long)

    private val previous = LinkedHashMap<String, PreviousSample>()
    private var lastSampleAtMs: Long = 0L

    fun sample(peers: Collection<PeerSample>, nowMs: Long): Snapshot {
        val elapsedMs = if (lastSampleAtMs > 0L && nowMs > lastSampleAtMs) {
            nowMs - lastSampleAtMs
        } else {
            0L
        }
        var effectivePeers = 0
        var downloadedDelta = 0L
        val next = LinkedHashMap<String, PreviousSample>()
        peers.asSequence().take(maxTrackedPeers.coerceAtLeast(1)).forEachIndexed { index, peer ->
            val key = peer.id.ifBlank { "unknown-$index" }
            val currentBytes = peer.downloadedPayloadBytes.coerceAtLeast(0L)
            val oldBytes = previous[key]?.downloadedPayloadBytes
            if (elapsedMs > 0L && oldBytes != null && currentBytes > oldBytes) {
                effectivePeers++
                val delta = currentBytes - oldBytes
                downloadedDelta = if (Long.MAX_VALUE - downloadedDelta < delta) {
                    Long.MAX_VALUE / 1_000L
                } else {
                    (downloadedDelta + delta).coerceAtMost(Long.MAX_VALUE / 1_000L)
                }
            }
            next[key] = PreviousSample(currentBytes)
        }
        previous.clear()
        previous.putAll(next)
        lastSampleAtMs = nowMs
        val rate = if (elapsedMs > 0L) {
            (downloadedDelta * 1_000L / elapsedMs).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else {
            0
        }
        return Snapshot(effectivePeers, rate)
    }
}


/**
 * 按文件累计进度差值计算文件级下载速度，避免把 Torrent 总速度复制给每个文件。
 * 采样表只保留当前 wanted 文件，文件数量有上限，进度回退时重新建立基线。
 */
internal class FilePayloadRateTracker(
    private val maxTrackedFiles: Int = 512,
) {
    private val previous = LinkedHashMap<Int, Long>()
    private var lastSampleAtMs: Long = 0L

    fun sample(downloadedBytesByFile: Map<Int, Long>, nowMs: Long): Map<Int, Int> {
        val elapsedMs = if (lastSampleAtMs > 0L && nowMs > lastSampleAtMs) {
            nowMs - lastSampleAtMs
        } else {
            0L
        }
        val next = LinkedHashMap<Int, Long>()
        val rates = LinkedHashMap<Int, Int>()
        downloadedBytesByFile.entries.take(maxTrackedFiles.coerceAtLeast(1)).forEach { (index, raw) ->
            val current = raw.coerceAtLeast(0L)
            val old = previous[index]
            val delta = if (elapsedMs > 0L && old != null && current > old) current - old else 0L
            val rate = if (delta > 0L) {
                (delta.toDouble() * 1_000.0 / elapsedMs.toDouble())
                    .coerceAtMost(Int.MAX_VALUE.toDouble())
                    .toInt()
            } else {
                0
            }
            next[index] = current
            rates[index] = rate
        }
        previous.clear()
        previous.putAll(next)
        lastSampleAtMs = nowMs
        return rates
    }
}
