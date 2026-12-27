package io.legado.app.service

import io.legado.app.torrent.MagnetFileSelection
import io.legado.app.torrent.MagnetLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetTaskRecordCodecTest {

    private val hash = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun `selected file and paused state survive codec round trip`() {
        val record = MagnetTaskRecord(
            parsed = MagnetLink.parseOrThrow(
                "magnet:?xt=urn:btih:$hash&dn=Movie%20Name&tr=udp%3A%2F%2Ftracker.example%3A6969%2Fannounce"
            ),
            selectedFile = MagnetFileSelection(
                fileIndex = 2,
                path = "Movie Name/movie.mkv",
                sizeBytes = 123456789L,
                updatedAtMs = 200L,
            ),
            selectionUpdatedAtMs = 200L,
            paused = true,
            completed = false,
            updatedAtMs = 300L,
        )

        val decoded = MagnetTaskRecordCodec.decode(
            MagnetTaskRecordCodec.encode(listOf(record))
        ).single()

        assertEquals(record.taskKey, decoded.taskKey)
        assertEquals(record.selectedFile, decoded.selectedFile)
        assertEquals(200L, decoded.selectionUpdatedAtMs)
        assertTrue(decoded.paused)
        assertEquals(record.parsed.trackers, decoded.parsed.trackers)
    }

    @Test
    fun `duplicate records merge trackers and keep newest selection`() {
        val older = MagnetTaskRecord(
            parsed = MagnetLink.parseOrThrow(
                "magnet:?xt=urn:btih:$hash&tr=udp%3A%2F%2Fa.example%2Fannounce"
            ),
            selectedFile = MagnetFileSelection(0, "a.mkv", 10L, 100L),
            selectionUpdatedAtMs = 100L,
            updatedAtMs = 100L,
        )
        val newerCancelled = MagnetTaskRecord(
            parsed = MagnetLink.parseOrThrow(
                "magnet:?xt=urn:btih:$hash&tr=udp%3A%2F%2Fb.example%2Fannounce"
            ),
            selectedFile = null,
            selectionUpdatedAtMs = 200L,
            paused = true,
            updatedAtMs = 200L,
        )

        val decoded = MagnetTaskRecordCodec.decode(
            MagnetTaskRecordCodec.encode(listOf(older, newerCancelled))
        ).single()

        assertEquals(2, decoded.parsed.trackers.size)
        assertNull(decoded.selectedFile)
        assertEquals(200L, decoded.selectionUpdatedAtMs)
        assertTrue(decoded.paused)
    }

    @Test
    fun `invalid persisted records are dropped`() {
        val encoded = listOf(
            "2\tnot-a-hash\t\t\t\t-1\t\t0\t0\t0\t0\t1\t0",
            "2\t$hash\t\t\t\t-1\tbad.mkv\t0\t0\t0\t0\t1\t0",
        ).joinToString("\n")
        val decoded = MagnetTaskRecordCodec.decode(encoded)
        assertEquals(1, decoded.size)
        assertNull(decoded.single().selectedFile)
        assertEquals(false, decoded.single().completed)
    }

    @Test
    fun `merge incoming magnet preserves selection`() {
        val record = MagnetTaskRecord(
            parsed = MagnetLink.parseOrThrow("magnet:?xt=urn:btih:$hash&dn=Old"),
            selectedFile = MagnetFileSelection(1, "movie.mp4", 42L, 100L),
            selectionUpdatedAtMs = 100L,
        )
        val merged = record.mergeIncoming(
            MagnetLink.parseOrThrow(
                "magnet:?xt=urn:btih:$hash&dn=New&tr=udp%3A%2F%2Ftracker.example%2Fannounce"
            ),
            nowMs = 200L,
        )

        assertEquals(1, merged.selectedFile?.fileIndex)
        assertEquals("New", merged.parsed.displayName)
        assertEquals(1, merged.parsed.trackers.size)
    }
}
