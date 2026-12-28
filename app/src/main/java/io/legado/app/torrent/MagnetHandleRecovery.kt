package io.legado.app.torrent

/**
 * handle 恢复决策的纯逻辑。
 *
 * libtorrent 的 torrent 被移除后，旧 [org.libtorrent4j.TorrentHandle] 会永久失效，
 * 但任务记录与已缓存元数据仍然有效。播放路径必须区分“任务已删除/终态失败”和
 * “只是 handle 失效”：前者不能被迟到调用复活，后者应重新加入现有 session。
 */
internal object MagnetHandleRecovery {

    enum class Action {
        USE_HANDLE,
        READD_TORRENT,
        USE_CACHED_METADATA,
        WAIT_FOR_SESSION,
        TERMINAL_FAILURE,
        TASK_GONE,
    }

    data class Input(
        val taskExists: Boolean,
        val handleValid: Boolean,
        val sessionStarted: Boolean,
        val terminalFailed: Boolean,
        val hasCachedMetadata: Boolean,
        val explicitResume: Boolean,
        val forceAttempt: Boolean = false,
        val millisSinceLastAttempt: Long = Long.MAX_VALUE,
        val minAttemptIntervalMs: Long = DEFAULT_MIN_ATTEMPT_INTERVAL_MS,
    )

    fun decide(input: Input): Action = when {
        !input.taskExists -> Action.TASK_GONE
        input.handleValid -> Action.USE_HANDLE
        input.terminalFailed && !input.explicitResume -> Action.TERMINAL_FAILURE
        !input.sessionStarted -> {
            if (input.hasCachedMetadata) Action.USE_CACHED_METADATA
            else Action.WAIT_FOR_SESSION
        }
        !input.forceAttempt &&
            input.millisSinceLastAttempt < input.minAttemptIntervalMs -> {
            if (input.hasCachedMetadata) Action.USE_CACHED_METADATA
            else Action.WAIT_FOR_SESSION
        }
        else -> Action.READD_TORRENT
    }

    const val DEFAULT_MIN_ATTEMPT_INTERVAL_MS: Long = 2_000L
}
