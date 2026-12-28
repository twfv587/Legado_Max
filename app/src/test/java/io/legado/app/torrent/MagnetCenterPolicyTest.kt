package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetCenterPolicyTest {

    @Test
    fun playbackFileIsTopPriorityAndOtherDownloadsContinue() {
        val priorities = MagnetCenterPolicy.priorities(
            wantedFiles = listOf(
                MagnetCenterPolicy.WantedFileState(0, desiredPaused = false, completed = false),
                MagnetCenterPolicy.WantedFileState(1, desiredPaused = false, completed = false),
                MagnetCenterPolicy.WantedFileState(2, desiredPaused = true, completed = false),
                MagnetCenterPolicy.WantedFileState(3, desiredPaused = false, completed = true),
            ),
            playbackFileIndex = 1,
        )

        assertEquals(MagnetCenterPolicy.FilePriority.DEFAULT, priorities[0])
        assertEquals(MagnetCenterPolicy.FilePriority.TOP, priorities[1])
        assertEquals(MagnetCenterPolicy.FilePriority.IGNORE, priorities[2])
        assertEquals(MagnetCenterPolicy.FilePriority.IGNORE, priorities[3])
    }

    @Test
    fun completionIsPerFileAndTorrentStopsOnlyWhenAllWantedComplete() {
        assertTrue(MagnetCenterPolicy.isFileCompleted(100L, 100L))
        assertTrue(MagnetCenterPolicy.isFileCompleted(120L, 100L))
        assertFalse(MagnetCenterPolicy.isFileCompleted(99L, 100L))
        assertFalse(
            MagnetCenterPolicy.allWantedCompleted(
                listOf(
                    MagnetCenterPolicy.WantedFileState(0, false, completed = true),
                    MagnetCenterPolicy.WantedFileState(1, false, completed = false),
                )
            )
        )
        assertTrue(
            MagnetCenterPolicy.allWantedCompleted(
                listOf(MagnetCenterPolicy.WantedFileState(0, false, completed = true))
            )
        )
    }

    @Test
    fun etaOnlyWhenRateAndRemainingAreReliable() {
        assertEquals(10L, MagnetCenterPolicy.etaSeconds(0L, 100L, 10L))
        assertEquals(0L, MagnetCenterPolicy.etaSeconds(100L, 100L, 10L))
        assertNull(MagnetCenterPolicy.etaSeconds(0L, 100L, 0L))
        assertNull(MagnetCenterPolicy.etaSeconds(0L, 0L, 10L))
    }

    @Test
    fun deleteFileWaitsWhenTorrentBusyAndBlocksActiveStream() {
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.BLOCK_ACTIVE_STREAM,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = true,
                otherActiveDownloadsInTorrent = false,
            ),
        )
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.MARK_PENDING_DELETE,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = false,
                otherActiveDownloadsInTorrent = true,
            ),
        )
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.DELETE_NOW,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = false,
                otherActiveDownloadsInTorrent = false,
            ),
        )
    }
}
