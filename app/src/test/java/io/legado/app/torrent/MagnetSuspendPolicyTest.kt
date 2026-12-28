package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Test

class MagnetSuspendPolicyTest {

    @Test
    fun hostStopKeepsActivePlaybackButSuspendsOtherTasks() {
        assertEquals(
            MagnetSuspendPolicy.HostStopAction.KEEP_ACTIVE_PLAYBACK,
            MagnetSuspendPolicy.onHostStopped(
                taskExists = true,
                desiredPaused = false,
                activeStreamMatches = true,
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.HostStopAction.SUSPEND_TASK,
            MagnetSuspendPolicy.onHostStopped(
                taskExists = true,
                desiredPaused = false,
                activeStreamMatches = false,
            ),
        )
    }

    @Test
    fun awaitRecoversWhenHostStoppedDuringActivePlayback() {
        assertEquals(
            MagnetSuspendPolicy.AwaitAction.RECOVER_AND_CONTINUE,
            MagnetSuspendPolicy.onAwaitRange(
                MagnetSuspendPolicy.AwaitInput(
                    taskExists = true,
                    desiredPaused = false,
                    backgroundSuspended = true,
                    activeStreamMatches = true,
                    terminalFailed = false,
                )
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.AwaitAction.FAIL_SUSPENDED,
            MagnetSuspendPolicy.onAwaitRange(
                MagnetSuspendPolicy.AwaitInput(
                    taskExists = true,
                    desiredPaused = false,
                    backgroundSuspended = true,
                    activeStreamMatches = false,
                    terminalFailed = false,
                )
            ),
        )
    }

    @Test
    fun userPauseAndDeletedTaskAreNeverRevivedByActiveStream() {
        assertEquals(
            MagnetSuspendPolicy.HostStopAction.SUSPEND_TASK,
            MagnetSuspendPolicy.onHostStopped(
                taskExists = true,
                desiredPaused = true,
                activeStreamMatches = true,
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.AwaitAction.FAIL_PAUSED,
            MagnetSuspendPolicy.onAwaitRange(
                MagnetSuspendPolicy.AwaitInput(
                    taskExists = true,
                    desiredPaused = true,
                    backgroundSuspended = true,
                    activeStreamMatches = true,
                    terminalFailed = false,
                )
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.AwaitAction.FAIL_TASK_GONE,
            MagnetSuspendPolicy.onAwaitRange(
                MagnetSuspendPolicy.AwaitInput(
                    taskExists = false,
                    desiredPaused = false,
                    backgroundSuspended = true,
                    activeStreamMatches = true,
                    terminalFailed = false,
                )
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.StreamStoppedAction.TASK_GONE,
            MagnetSuspendPolicy.onStreamStopped(
                taskExists = false,
                backgroundHostSuspended = true,
                desiredPaused = false,
                activeStreamForTask = false,
            ),
        )
    }

    @Test
    fun explicitPlaybackClearsHostSuspendWithoutResumingUnrelatedTasks() {
        assertEquals(
            true,
            MagnetSuspendPolicy.shouldClearHostSuspendForPlayback(
                taskExists = true,
                explicitResume = true,
            ),
        )
        assertEquals(
            false,
            MagnetSuspendPolicy.shouldClearHostSuspendForPlayback(
                taskExists = true,
                explicitResume = false,
            ),
        )
        assertEquals(
            false,
            MagnetSuspendPolicy.shouldClearHostSuspendForPlayback(
                taskExists = false,
                explicitResume = true,
            ),
        )
    }

    @Test
    fun selectingFileAfterReadyClearsOnlyExplicitPlaybackSuspend() {
        assertEquals(
            MagnetSuspendPolicy.SelectAction.CLEAR_SUSPEND_AND_CONTINUE,
            MagnetSuspendPolicy.onSelectFile(
                taskExists = true,
                backgroundSuspended = true,
                explicitResume = true,
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.SelectAction.KEEP_SUSPENDED,
            MagnetSuspendPolicy.onSelectFile(
                taskExists = true,
                backgroundSuspended = true,
                explicitResume = false,
            ),
        )
    }

    @Test
    fun streamStopSuspendsOnlyWhenBackgroundHostIsStillStopped() {
        assertEquals(
            MagnetSuspendPolicy.StreamStoppedAction.SUSPEND_AFTER_PLAYBACK,
            MagnetSuspendPolicy.onStreamStopped(
                taskExists = true,
                backgroundHostSuspended = true,
                desiredPaused = false,
                activeStreamForTask = false,
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.StreamStoppedAction.KEEP_DOWNLOADING,
            MagnetSuspendPolicy.onStreamStopped(
                taskExists = true,
                backgroundHostSuspended = false,
                desiredPaused = false,
                activeStreamForTask = false,
            ),
        )
        assertEquals(
            MagnetSuspendPolicy.StreamStoppedAction.KEEP_DOWNLOADING,
            MagnetSuspendPolicy.onStreamStopped(
                taskExists = true,
                backgroundHostSuspended = true,
                desiredPaused = false,
                activeStreamForTask = true,
            ),
        )
    }
}
