package io.legado.app.torrent

/**
 * 后台宿主停止与前台播放之间的挂起决策纯逻辑。
 *
 * UIDT Job / 前台 Service 是后台下载的宿主，但进程与播放器仍在前台时，
 * 本地流租约本身也是任务继续下载的理由。宿主结束只能挂起非播放任务；
 * 用户明确暂停、从系统停止 UIDT、删除/清缓存则必须优先于播放豁免，
 * 迟到的 Range 请求不能把这些任务擅自复活。
 */
internal object MagnetSuspendPolicy {

    enum class HostStopAction {
        SUSPEND_TASK,
        KEEP_ACTIVE_PLAYBACK,
        TASK_GONE,
    }

    fun onHostStopped(
        taskExists: Boolean,
        desiredPaused: Boolean,
        activeStreamMatches: Boolean,
    ): HostStopAction = when {
        !taskExists -> HostStopAction.TASK_GONE
        activeStreamMatches && !desiredPaused -> HostStopAction.KEEP_ACTIVE_PLAYBACK
        else -> HostStopAction.SUSPEND_TASK
    }

    enum class AwaitAction {
        CONTINUE,
        RECOVER_AND_CONTINUE,
        FAIL_TASK_GONE,
        FAIL_PAUSED,
        FAIL_TERMINAL,
        FAIL_SUSPENDED,
    }

    data class AwaitInput(
        val taskExists: Boolean,
        val desiredPaused: Boolean,
        val backgroundSuspended: Boolean,
        val activeStreamMatches: Boolean,
        val terminalFailed: Boolean,
    )

    fun onAwaitRange(input: AwaitInput): AwaitAction = when {
        !input.taskExists -> AwaitAction.FAIL_TASK_GONE
        // 暂停全部 / 系统任务管理器停止 UIDT 会落 desiredPaused，
        // 即使本地流服务还没来得及停止，也不能继续下载。
        input.desiredPaused -> AwaitAction.FAIL_PAUSED
        input.terminalFailed -> AwaitAction.FAIL_TERMINAL
        input.backgroundSuspended && input.activeStreamMatches ->
            AwaitAction.RECOVER_AND_CONTINUE
        input.backgroundSuspended -> AwaitAction.FAIL_SUSPENDED
        else -> AwaitAction.CONTINUE
    }

    /**
     * 显式播放是前台恢复操作：清除宿主级挂起标记，但不替其他任务清除
     * 各自的 backgroundSuspended 状态。
     */
    fun shouldClearHostSuspendForPlayback(
        taskExists: Boolean,
        explicitResume: Boolean,
    ): Boolean = taskExists && explicitResume

    enum class SelectAction {
        CLEAR_SUSPEND_AND_CONTINUE,
        KEEP_SUSPENDED,
        TASK_GONE,
    }

    /**
     * READY（元数据已到、待选文件）时 Job 会正常结束并挂起任务；
     * 用户随后在前台点选文件是显式播放，应只清该任务的挂起状态。
     */
    fun onSelectFile(
        taskExists: Boolean,
        backgroundSuspended: Boolean,
        explicitResume: Boolean,
    ): SelectAction = when {
        !taskExists -> SelectAction.TASK_GONE
        explicitResume && backgroundSuspended ->
            SelectAction.CLEAR_SUSPEND_AND_CONTINUE
        else -> SelectAction.KEEP_SUSPENDED
    }

    enum class StreamStoppedAction {
        SUSPEND_AFTER_PLAYBACK,
        KEEP_DOWNLOADING,
        TASK_GONE,
    }

    /**
     * 播放期间豁免挂起不等于无限后台下载：本地流租约释放后，
     * 若后台宿主仍处于停止状态，应把该任务重新挂起。
     */
    fun onStreamStopped(
        taskExists: Boolean,
        backgroundHostSuspended: Boolean,
        desiredPaused: Boolean,
        activeStreamForTask: Boolean,
    ): StreamStoppedAction = when {
        !taskExists -> StreamStoppedAction.TASK_GONE
        activeStreamForTask -> StreamStoppedAction.KEEP_DOWNLOADING
        backgroundHostSuspended && !desiredPaused ->
            StreamStoppedAction.SUSPEND_AFTER_PLAYBACK
        else -> StreamStoppedAction.KEEP_DOWNLOADING
    }
}
