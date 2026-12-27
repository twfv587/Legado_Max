package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TorrentStreamServerRangeTest {

    @Test
    fun `no Range header returns complete entity`() {
        assertEquals(
            TorrentStreamServer.ByteRange(0L, 99L, partial = false),
            TorrentStreamServer.parseRange(null, 100L),
        )
    }

    @Test
    fun `explicit range is parsed`() {
        assertEquals(
            TorrentStreamServer.ByteRange(10L, 29L, partial = true),
            TorrentStreamServer.parseRange("bytes=10-29", 100L),
        )
    }

    @Test
    fun `open ended range reaches entity end`() {
        assertEquals(
            TorrentStreamServer.ByteRange(10L, 99L, partial = true),
            TorrentStreamServer.parseRange("bytes=10-", 100L),
        )
    }

    @Test
    fun `suffix range returns final bytes`() {
        assertEquals(
            TorrentStreamServer.ByteRange(90L, 99L, partial = true),
            TorrentStreamServer.parseRange("bytes=-10", 100L),
        )
    }

    @Test
    fun `suffix longer than entity returns whole entity as partial response`() {
        assertEquals(
            TorrentStreamServer.ByteRange(0L, 99L, partial = true),
            TorrentStreamServer.parseRange("bytes=-200", 100L),
        )
    }

    @Test
    fun `range end beyond entity is clamped`() {
        assertEquals(
            TorrentStreamServer.ByteRange(80L, 99L, partial = true),
            TorrentStreamServer.parseRange("bytes=80-200", 100L),
        )
    }

    @Test
    fun `range with spaces is parsed`() {
        assertEquals(
            TorrentStreamServer.ByteRange(10L, 20L, partial = true),
            TorrentStreamServer.parseRange("bytes= 10-20", 100L),
        )
        assertEquals(
            TorrentStreamServer.ByteRange(90L, 99L, partial = true),
            TorrentStreamServer.parseRange("bytes=- 10", 100L),
        )
    }

    @Test
    fun `invalid and unsupported ranges are rejected`() {
        assertNull(TorrentStreamServer.parseRange("bytes=-0", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=100-", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=20-10", 100L))
        assertNull(TorrentStreamServer.parseRange("items=0-10", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=0-10,20-30", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=10-invalid", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=10-20-30", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=9223372036854775808-", 100L))
        assertNull(TorrentStreamServer.parseRange("bytes=0-10", 0L))
    }
}
