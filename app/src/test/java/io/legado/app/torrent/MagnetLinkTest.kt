package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetLinkTest {

    private val v1 = "0123456789abcdef0123456789abcdef01234567"
    private val v2 = "0123456789abcdef".repeat(4)

    @Test
    fun `same info hash with different dn and trackers is same task`() {
        val first = MagnetLink.parseOrThrow(
            "magnet:?xt=urn:btih:$v1&dn=First&tr=udp%3A%2F%2Ftracker-a.example%3A6969%2Fannounce"
        )
        val second = MagnetLink.parseOrThrow(
            "magnet:?dn=Second&tr=udp%3A%2F%2Ftracker-b.example%3A6969%2Fannounce&xt=urn:btih:${v1.uppercase()}"
        )

        assertEquals(first.taskKey, second.taskKey)
        assertTrue(first.overlaps(second))
        val merged = first.merge(second)
        assertEquals("Second", merged.displayName)
        assertEquals(2, merged.trackers.size)
        assertTrue(merged.toMagnetUri().contains("tracker-a"))
        assertTrue(merged.toMagnetUri().contains("tracker-b"))
    }

    @Test
    fun `base32 btih normalizes to hex`() {
        // 20 字节全零的 Base32 表示。
        val parsed = MagnetLink.parseOrThrow(
            "magnet:?xt=urn:btih:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        )
        assertEquals("0000000000000000000000000000000000000000", parsed.taskKey)
    }

    @Test
    fun `pure v2 btmh is supported`() {
        val parsed = MagnetLink.parseOrThrow("magnet:?xt=urn:btmh:1220$v2")
        assertEquals(v2, parsed.taskKey)
        assertEquals(v2.take(40), parsed.bestHash)
        assertTrue(parsed.aliases.contains(v2))
        assertTrue(parsed.aliases.contains(v2.take(40)))
        assertTrue(parsed.toMagnetUri().contains("xt=urn:btmh:1220$v2"))
    }

    @Test
    fun `hybrid overlaps v1-only and v2-only links`() {
        val hybrid = MagnetLink.parseOrThrow(
            "magnet:?xt=urn:btih:$v1&xt=urn:btmh:1220$v2"
        )
        val v1Only = MagnetLink.parseOrThrow("magnet:?xt=urn:btih:$v1")
        val v2Only = MagnetLink.parseOrThrow("magnet:?xt=urn:btmh:1220$v2")

        assertTrue(hybrid.overlaps(v1Only))
        assertTrue(hybrid.overlaps(v2Only))
        assertEquals(v1, hybrid.merge(v2Only).taskKey)
    }

    @Test
    fun `invalid magnets are rejected immediately`() {
        assertNull(MagnetLink.parse("https://example.com/file.torrent"))
        assertNull(MagnetLink.parse("magnet:?dn=no-hash"))
        assertNull(MagnetLink.parse("magnet:?xt=urn:btih:not-a-hash"))
        assertNull(MagnetLink.parse("magnet:?xt=urn:btmh:1220xyz"))
    }

    @Test
    fun `extra magnet params are preserved and truncated v2 is not identity`() {
        val parsed = MagnetLink.parseOrThrow(
            "magnet:?xt=urn:btmh:1220$v2&ws=https%3A%2F%2Fseed.example%2Ffile&x.pe=1.2.3.4%3A6881"
        )
        assertTrue(parsed.toMagnetUri().contains("ws=https%3A%2F%2Fseed.example%2Ffile"))
        assertTrue(parsed.toMagnetUri().contains("x.pe=1.2.3.4%3A6881"))
        assertFalse(parsed.identityAliases.contains(v2.take(40)))
        assertEquals(setOf(v2), MagnetLink.aliasesForTaskKey(v2))
    }

    @Test
    fun `tracker plus sign is not rewritten`() {
        val parsed = MagnetLink.parseOrThrow(
            "magnet:?xt=urn:btih:$v1&tr=https://tracker.example/announce?passkey=a+b"
        )
        assertEquals(
            listOf("https://tracker.example/announce?passkey=a+b"),
            parsed.trackers,
        )
        assertFalse(parsed.toMagnetUri().contains("a b"))
    }
}
