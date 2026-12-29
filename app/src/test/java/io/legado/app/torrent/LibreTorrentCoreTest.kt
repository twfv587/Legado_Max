package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

class LibreTorrentCoreTest {

    @Test
    fun sessionAddsDeduplicatesByAliases() {
        val adds = LibreTorrentCore.SessionAdds()
        assertTrue(adds.tryBegin("task-a", listOf("hash-a", "hash-b")))
        assertFalse(adds.tryBegin("task-a", listOf("hash-a")))
        assertFalse(adds.tryBegin("task-b", listOf("hash-b")))
        assertTrue(adds.isPending("task-a"))
        adds.complete(listOf("hash-b"))
        assertFalse(adds.isPending("task-a"))
        assertTrue(adds.tryBegin("task-b", listOf("hash-b")))
        adds.abort("task-b")
        assertFalse(adds.isPending("task-b"))
    }

    @Test
    fun nativeExecutorRunsCriticalBeforeDiagnostic() {
        val executor = LibreTorrentCore.NativeExecutor()
        val order = CopyOnWriteArrayList<String>()
        val gate = CountDownLatch(1)
        val done = CountDownLatch(3)
        executor.execute {
            gate.await(5, TimeUnit.SECONDS)
            order += "gate"
            done.countDown()
        }
        executor.postDiagnostic {
            order += "diagnostic"
            done.countDown()
        }
        executor.postCritical {
            order += "critical"
            done.countDown()
        }
        gate.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("gate", "critical", "diagnostic"), order)
    }

    @Test
    fun timedOutQueuedNativeCallIsRemovedBeforeExecution() {
        val executor = LibreTorrentCore.NativeExecutor()
        val gate = CountDownLatch(1)
        val entered = CountDownLatch(1)
        val lateCallExecuted = AtomicBoolean(false)

        executor.execute {
            entered.countDown()
            gate.await(5, TimeUnit.SECONDS)
        }
        assertTrue(entered.await(2, TimeUnit.SECONDS))

        val error = runCatching {
            executor.call(50L) {
                lateCallExecuted.set(true)
                "late"
            }
        }.exceptionOrNull()

        assertTrue(error is TimeoutException)
        gate.countDown()
        // The worker must skip the cancelled FutureTask after the blocking operation exits.
        Thread.sleep(100L)
        assertFalse(lateCallExecuted.get())
    }

    @Test
    fun settingsUseDocumentedMobileTorrentBudgets() {
        assertEquals(4, LibreTorrentCore.Settings.ACTIVE_DOWNLOADS)
        assertEquals(4, LibreTorrentCore.Settings.ACTIVE_SEEDS)
        assertEquals(6, LibreTorrentCore.Settings.ACTIVE_LIMIT)
        assertEquals(200, LibreTorrentCore.Settings.CONNECTIONS_LIMIT)
        assertEquals(40, LibreTorrentCore.Settings.CONNECTIONS_PER_TORRENT)
        assertEquals(4, LibreTorrentCore.Settings.UPLOADS_PER_TORRENT)
        assertEquals(500, LibreTorrentCore.Settings.MAX_PEER_LIST_SIZE)
        assertEquals(200, LibreTorrentCore.Settings.MAX_PAUSED_PEER_LIST_SIZE)
        assertEquals(500, LibreTorrentCore.Settings.TICK_INTERVAL_MS)
        assertEquals(250, LibreTorrentCore.Settings.TRACKER_BACKOFF)
        assertEquals(5_000, LibreTorrentCore.Settings.ALERT_QUEUE_SIZE)
        assertEquals(10_000L, LibreTorrentCore.Settings.SAVE_RESUME_INTERVAL_MS)
        assertEquals(
            listOf("67.215.246.10:6881", "87.98.162.88:6881", "82.221.103.244:6881"),
            LibreTorrentCore.Settings.DHT_BOOTSTRAP_IP_NODES.split(","),
        )
        assertTrue(
            LibreTorrentCore.Settings.DHT_BOOTSTRAP_IP_NODES.split(",").all { node ->
                val host = node.substringBefore(":")
                host.split(".").size == 4 && host.all { it.isDigit() || it == '.' }
            }
        )
    }
}
