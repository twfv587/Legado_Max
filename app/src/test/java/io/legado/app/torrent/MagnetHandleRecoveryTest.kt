package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Test

class MagnetHandleRecoveryTest {

    private fun input(
        taskExists: Boolean = true,
        handleValid: Boolean = false,
        sessionStarted: Boolean = true,
        terminalFailed: Boolean = false,
        hasCachedMetadata: Boolean = true,
        explicitResume: Boolean = false,
        forceAttempt: Boolean = false,
        millisSinceLastAttempt: Long = Long.MAX_VALUE,
    ) = MagnetHandleRecovery.Input(
        taskExists = taskExists,
        handleValid = handleValid,
        sessionStarted = sessionStarted,
        terminalFailed = terminalFailed,
        hasCachedMetadata = hasCachedMetadata,
        explicitResume = explicitResume,
        forceAttempt = forceAttempt,
        millisSinceLastAttempt = millisSinceLastAttempt,
    )

    @Test
    fun validHandleIsReused() {
        assertEquals(
            MagnetHandleRecovery.Action.USE_HANDLE,
            MagnetHandleRecovery.decide(input(handleValid = true)),
        )
    }

    @Test
    fun invalidHandleWithCachedMetadataIsReadded() {
        assertEquals(
            MagnetHandleRecovery.Action.READD_TORRENT,
            MagnetHandleRecovery.decide(input()),
        )
    }

    @Test
    fun deletedTaskIsNeverRevived() {
        assertEquals(
            MagnetHandleRecovery.Action.TASK_GONE,
            MagnetHandleRecovery.decide(
                input(taskExists = false, explicitResume = true, forceAttempt = true)
            ),
        )
    }

    @Test
    fun terminalFailureNeedsExplicitResume() {
        assertEquals(
            MagnetHandleRecovery.Action.TERMINAL_FAILURE,
            MagnetHandleRecovery.decide(input(terminalFailed = true)),
        )
        assertEquals(
            MagnetHandleRecovery.Action.READD_TORRENT,
            MagnetHandleRecovery.decide(
                input(terminalFailed = true, explicitResume = true)
            ),
        )
    }

    @Test
    fun missingSessionFallsBackToCachedMetadata() {
        assertEquals(
            MagnetHandleRecovery.Action.USE_CACHED_METADATA,
            MagnetHandleRecovery.decide(input(sessionStarted = false)),
        )
        assertEquals(
            MagnetHandleRecovery.Action.WAIT_FOR_SESSION,
            MagnetHandleRecovery.decide(
                input(sessionStarted = false, hasCachedMetadata = false)
            ),
        )
    }

    @Test
    fun playbackRecoveryAttemptsAreThrottledButUserClickForcesRetry() {
        assertEquals(
            MagnetHandleRecovery.Action.USE_CACHED_METADATA,
            MagnetHandleRecovery.decide(input(millisSinceLastAttempt = 100L)),
        )
        assertEquals(
            MagnetHandleRecovery.Action.READD_TORRENT,
            MagnetHandleRecovery.decide(
                input(millisSinceLastAttempt = 100L, forceAttempt = true)
            ),
        )
    }
}
