package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetStreamIdentityTest {

    private val hash = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun `stable key ignores port and token`() {
        val first = "http://127.0.0.1:12345/stream/token-a/$hash/3/movie.mkv"
        val second = "http://127.0.0.1:54321/stream/token-b/$hash/3/movie.mkv"

        assertEquals(
            MagnetStreamIdentityParser.playbackPositionKey(first),
            MagnetStreamIdentityParser.playbackPositionKey(second),
        )
        assertEquals("magnet:$hash:3", MagnetStreamIdentityParser.redactedForLog(first))
        assertFalse(MagnetStreamIdentityParser.redactedForLog(first).contains("token"))
    }

    @Test
    fun `ordinary urls are not magnet streams`() {
        assertNull(MagnetStreamIdentityParser.parse("https://example.com/stream/token/$hash/0/a.mp4"))
        assertNull(MagnetStreamIdentityParser.parse("http://127.0.0.1:1234/other/token/$hash/0/a.mp4"))
        assertEquals(
            "https://example.com/a.mp4",
            MagnetStreamIdentityParser.playbackPositionKey("https://example.com/a.mp4"),
        )
    }

    @Test
    fun `lease stops only after last owner releases`() {
        val leases = StreamLeaseManager()
        val generation = leases.beginGeneration()
        assertTrue(leases.acquire("activity-old", generation))
        assertTrue(leases.acquire("activity-new", generation))

        assertFalse(leases.release("activity-old"))
        assertTrue(leases.release("activity-new"))
    }

    @Test
    fun `lease transfer keeps stream alive across service handoff`() {
        val leases = StreamLeaseManager()
        val generation = leases.beginGeneration()
        assertTrue(leases.acquire("activity", generation))
        assertTrue(leases.transfer("activity", "service", generation))

        assertFalse(leases.release("activity"))
        assertTrue(leases.release("service"))
    }

    @Test
    fun `lease transfer requires actual owner`() {
        val leases = StreamLeaseManager()
        val generation = leases.beginGeneration()
        assertFalse(leases.transfer("stale-owner", "service", generation))
        assertEquals(0, leases.ownerCount())
    }

    @Test
    fun `deadline planner keeps head and tail metadata together`() {
        val head = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.HEAD,
            firstPiece = 0,
            lastPiece = 0,
            baseDeadlineMs = 0,
            expiresAtMs = 0L,
        )
        val planned = PieceDeadlinePlanner.plan(
            request = head,
            fileFirstPiece = 0,
            fileLastPiece = 999,
            nowMs = 1_000L,
            existing = emptyList(),
        )
        val deadlines = PieceDeadlinePlanner.deadlines(planned, nowMs = 1_000L)

        assertEquals(0, deadlines[0])
        assertTrue(deadlines.containsKey(15))
        assertTrue(deadlines.containsKey(999))
    }

    @Test
    fun `deadline planner does not let tail request erase current window`() {
        val current = PieceDeadlinePlanner.plan(
            request = PieceDeadlinePlanner.Request(
                bucket = PieceDeadlinePlanner.Bucket.CURRENT,
                firstPiece = 100,
                lastPiece = 100,
                baseDeadlineMs = 0,
                expiresAtMs = 0L,
            ),
            fileFirstPiece = 0,
            fileLastPiece = 999,
            nowMs = 1_000L,
            existing = emptyList(),
        )
        val withTail = PieceDeadlinePlanner.plan(
            request = PieceDeadlinePlanner.Request(
                bucket = PieceDeadlinePlanner.Bucket.TAIL,
                firstPiece = 999,
                lastPiece = 999,
                baseDeadlineMs = 0,
                expiresAtMs = 0L,
            ),
            fileFirstPiece = 0,
            fileLastPiece = 999,
            nowMs = 2_000L,
            existing = current,
        )
        val deadlines = PieceDeadlinePlanner.deadlines(withTail, nowMs = 2_000L)

        assertTrue(deadlines.containsKey(100))
        assertTrue(deadlines.containsKey(999))
        assertTrue(deadlines.containsKey(0))
    }


    @Test
    fun `seek replaces stale current window but preserves head and tail`() {
        val head = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.HEAD,
            firstPiece = 0,
            lastPiece = 0,
            baseDeadlineMs = 5_000,
            expiresAtMs = 40_000L,
        )
        val tail = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.TAIL,
            firstPiece = 999,
            lastPiece = 999,
            baseDeadlineMs = 5_000,
            expiresAtMs = 40_000L,
        )
        val oldSeek = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.CURRENT,
            firstPiece = 100,
            lastPiece = 100,
            baseDeadlineMs = 0,
            expiresAtMs = 40_000L,
        )
        val first = PieceDeadlinePlanner.plan(
            request = oldSeek,
            fileFirstPiece = 0,
            fileLastPiece = 999,
            nowMs = 10_000L,
            existing = listOf(head, tail),
        )
        val newSeek = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.CURRENT,
            firstPiece = 400,
            lastPiece = 400,
            baseDeadlineMs = 0,
            expiresAtMs = 0L,
        )
        val afterSeek = PieceDeadlinePlanner.plan(
            request = newSeek,
            fileFirstPiece = 0,
            fileLastPiece = 999,
            nowMs = 11_000L,
            existing = first,
        )
        val deadlines = PieceDeadlinePlanner.deadlines(afterSeek, nowMs = 11_000L)

        assertFalse(deadlines.containsKey(100))
        assertTrue(deadlines.containsKey(400))
        assertTrue(deadlines.containsKey(0))
        assertTrue(deadlines.containsKey(999))
    }

    @Test
    fun `deadline planner expires stale requests and clamps to file boundaries`() {
        val expired = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.Bucket.CURRENT,
            firstPiece = 20,
            lastPiece = 25,
            baseDeadlineMs = 0,
            expiresAtMs = 1_000L,
        )
        val next = PieceDeadlinePlanner.plan(
            request = PieceDeadlinePlanner.Request(
                bucket = PieceDeadlinePlanner.Bucket.CURRENT,
                firstPiece = 98,
                lastPiece = 99,
                baseDeadlineMs = 0,
                expiresAtMs = 0L,
            ),
            fileFirstPiece = 100,
            fileLastPiece = 105,
            nowMs = 2_000L,
            existing = listOf(expired),
        )
        val deadlines = PieceDeadlinePlanner.deadlines(next, nowMs = 2_000L)

        assertTrue(deadlines.keys.all { it in 100..105 })
        assertFalse(deadlines.containsKey(20))
        assertFalse(deadlines.containsKey(25))
    }

}
