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
    fun shouldSuspendOnUidtStop(stopReason: Int, hostWorkDesired: Boolean): Boolean =
        !(stopReason == 1 && hostWorkDesired)

    data class TorrentModeDecision(
        val shouldPause: Boolean,
        val ensureAutoManaged: Boolean,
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
     * libtorrent torrent 模式决策。
     *
     * 等待元数据或有活跃下载意图时必须 auto-managed 且退出 upload mode：
     * upload mode 不发 piece/metadata 请求，连接会被 libtorrent 以
     * NOT_INTERESTED_UPLOAD_ONLY / upload-to-upload 主动断开，表现为 Peers
     * 很多、做种为 0、元数据永不到达。auto-managed 还保证磁盘错误等原因
     * 进入 upload mode 后会被周期性带出。
     *
     * 用户暂停、宿主挂起、全部完成/暂停或终态失败时则相反：先解除
     * auto-managed 再 pause，否则 auto-managed 队列可能自动 resume，
     * 破坏用户暂停与完成停止做种语义。活跃本地流豁免宿主挂起。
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
        // READY 但没有活跃 wanted 的空闲资源必须暂停：否则全部文件 IGNORE
        // 仍以 upload-only 形态占 active download/seed 槽位与连接预算，
        // 把真正等待元数据的任务挤进 auto-manage 队列反复 pause/resume。
        val idleReady = hasMetadata && !hasActiveWanted && !activeStream
        val shouldPause = hostSuspended || desiredPaused || terminalFailed || idleReady ||
            (hasMetadata && (completed || allWantedPausedOrCompleted))
        return TorrentModeDecision(
            shouldPause = shouldPause,
            ensureAutoManaged = !shouldPause,
            clearUploadMode = !shouldPause && (!hasMetadata || hasActiveWanted),
            // 等待元数据的 torrent 没有 wanted pieces，容易被 auto-manage
            // 队列按 seed/finished 分类暂停（active_seeds 上限）；周期同步
            // 必须能恢复它，否则 peers 会掉到 0 且永不到达。实际 resume
            // 由引擎按 shouldResumeMetadata 做节流，避免每 2 秒互搏。
            // 已有元数据的下载仍只在显式恢复时 resume，不与队列互搏。
            resumePaused = !shouldPause && (explicitResume || !hasMetadata),
        )
    }

    /**
     * 等待元数据被队列暂停后的恢复节流。
     *
     * 首次发现暂停立即恢复；若队列反复暂停，最多每 [intervalMs] 恢复一次，
     * 避免后台 2 秒周期同步与 auto-manage 队列互搏。显式恢复不受节流。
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
        return (remaining + downloadRateBytesPerSecond - 1L) / downloadRateBytesPerSecond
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
