package io.legado.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.legado.app.data.entities.MagnetDownloadEntity
import io.legado.app.data.entities.MagnetFileEntity
import io.legado.app.data.entities.MagnetHistoryEntity
import io.legado.app.data.entities.MagnetResourceEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MagnetCenterDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun deleteResourceKeepsHistorySnapshotAsUnavailable() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file()))
        dao.upsertDownload(download())
        dao.upsertHistory(history())

        dao.deleteResource("resource-1")

        assertTrue(dao.getResources().isEmpty())
        assertTrue(dao.getFiles().isEmpty())
        assertTrue(dao.getDownloads().isEmpty())
        val histories = dao.getHistories()
        assertEquals(1, histories.size)
        assertNull(histories.single().resourceId)
        assertNull(histories.single().fileId)
        assertEquals("movie.mp4", histories.single().displayNameSnapshot)
        assertEquals("RESOURCE_DELETED", histories.single().availability)
    }

    @Test
    fun staleMetadataUpdateCannotRecreateDeletedResource() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.deleteResource("resource-1")

        val updated = dao.updateResourceIfUnchanged(
            id = "resource-1",
            v1Hash = resource().v1Hash,
            v2Hash = resource().v2Hash,
            magnetUri = resource().magnetUri,
            displayName = "Late metadata",
            totalSizeBytes = 100L,
            fileCount = 1,
            metadataState = "READY",
            metadataError = null,
            createdAtMs = 1L,
            updatedAtMs = 2L,
            lastActiveAtMs = 2L,
            expectedUpdatedAtMs = 1L,
        )

        assertEquals(0, updated)
        assertTrue(dao.getResources().isEmpty())
    }

    @Test
    fun updatingResourceDoesNotCascadeDeleteFilesDownloadsOrHistory() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file()))
        dao.upsertDownload(download())
        dao.upsertHistory(history())

        dao.upsertResource(resource().copy(displayName = "Updated resource"))

        assertEquals("Updated resource", dao.getResources().single().displayName)
        assertEquals("file-1", dao.getFiles().single().id)
        assertEquals("download-1", dao.getDownloads().single().id)
        assertEquals("history-1", dao.getHistories().single().id)
    }

    @Test
    fun updatingFileDoesNotCascadeDeleteDownload() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file()))
        dao.upsertDownload(download())

        dao.upsertFiles(listOf(file().copy(displayName = "renamed.mp4")))

        assertEquals("renamed.mp4", dao.getFiles().single().displayName)
        assertEquals("download-1", dao.getDownloads().single().id)
    }

    @Test
    fun staleRuntimeUpdateCannotOverwritePauseOrResurrectDeletedDownload() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file()))
        dao.upsertDownload(download())

        dao.pauseAllActiveDownloads(99L)
        val staleWrite = dao.updateDownloadIfUnchanged(
            id = "download-1",
            fileId = "file-1",
            resourceId = "resource-1",
            fileIndex = 0,
            intent = "PLAYBACK_DOWNLOAD",
            status = "DOWNLOADING",
            desiredPaused = false,
            downloadedBytes = 50L,
            totalBytes = 100L,
            lastError = null,
            pendingDelete = false,
            createdAtMs = 1L,
            updatedAtMs = 100L,
            completedAtMs = null,
            lastProgressAtMs = 100L,
            expectedUpdatedAtMs = 1L,
        )
        assertEquals(0, staleWrite)
        assertEquals("PAUSED", dao.getDownloads().single().status)

        dao.deleteDownload("download-1")
        val resurrect = dao.updateDownloadIfUnchanged(
            id = "download-1",
            fileId = "file-1",
            resourceId = "resource-1",
            fileIndex = 0,
            intent = "PLAYBACK_DOWNLOAD",
            status = "DOWNLOADING",
            desiredPaused = false,
            downloadedBytes = 60L,
            totalBytes = 100L,
            lastError = null,
            pendingDelete = false,
            createdAtMs = 1L,
            updatedAtMs = 101L,
            completedAtMs = null,
            lastProgressAtMs = 101L,
            expectedUpdatedAtMs = 99L,
        )
        assertEquals(0, resurrect)
        assertTrue(dao.getDownloads().isEmpty())
    }

    @Test
    fun pauseAllActiveDownloadsPersistsUserIntentAndKeepsCompletedRows() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file(), file(id = "file-2", index = 1, name = "done.mp4")))
        dao.upsertDownload(download())
        dao.upsertDownload(
            download().copy(
                id = "download-2",
                fileId = "file-2",
                fileIndex = 1,
                status = "COMPLETED",
                desiredPaused = false,
            ),
        )

        dao.pauseAllActiveDownloads(99L)

        val rows = dao.getDownloads().associateBy { it.id }
        assertEquals("PAUSED", rows.getValue("download-1").status)
        assertTrue(rows.getValue("download-1").desiredPaused)
        assertEquals(99L, rows.getValue("download-1").updatedAtMs)
        assertEquals("COMPLETED", rows.getValue("download-2").status)
        assertTrue(!rows.getValue("download-2").desiredPaused)
    }

    @Test
    fun replaceResourceFilesKeepsExistingDownloadFileRow() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file(), file(id = "file-2", index = 1, name = "extra.mp4")))
        dao.upsertDownload(download())

        // 异常元数据刷新只剩另一个文件时，已有下载任务的文件行不能被级联删除。
        dao.replaceResourceFiles(
            "resource-1",
            listOf(file(id = "file-2", index = 1, name = "extra.mp4")),
        )

        assertEquals(setOf("file-1", "file-2"), dao.getFiles().map { it.id }.toSet())
        assertEquals(1, dao.getDownloads().size)
    }

    @Test
    fun updatingResourceAndFileKeepsChildren() = runBlocking {
        val dao = db.magnetCenterDao
        dao.upsertResource(resource())
        dao.upsertFiles(listOf(file()))
        dao.upsertDownload(download())
        dao.upsertHistory(history())

        // 元数据到达/点下载都会更新父行；REPLACE 会级联删子表，Upsert 不能。
        dao.upsertResource(resource().copy(displayName = "Updated", updatedAtMs = 2L))
        dao.upsertFiles(listOf(file().copy(metadataUpdatedAtMs = 2L)))
        dao.upsertDownload(download().copy(downloadedBytes = 20L, updatedAtMs = 2L))

        assertEquals("Updated", dao.getResources().single().displayName)
        assertEquals(1, dao.getFiles().size)
        assertEquals(20L, dao.getDownloads().single().downloadedBytes)
        assertEquals("file-1", dao.getHistories().single().fileId)
        assertEquals("resource-1", dao.getHistories().single().resourceId)
    }

    private fun resource() = MagnetResourceEntity(
        id = "resource-1",
        v1Hash = "0123456789abcdef0123456789abcdef01234567",
        v2Hash = null,
        magnetUri = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567",
        displayName = "Resource",
        totalSizeBytes = 100L,
        fileCount = 1,
        metadataState = "READY",
        metadataError = null,
        createdAtMs = 1L,
        updatedAtMs = 1L,
        lastActiveAtMs = 1L,
    )

    private fun file(
        id: String = "file-1",
        index: Int = 0,
        name: String = "movie.mp4",
    ) = MagnetFileEntity(
        id = id,
        resourceId = "resource-1",
        fileIndex = index,
        relativePath = name,
        displayName = name,
        sizeBytes = 100L,
        isVideo = true,
        metadataUpdatedAtMs = 1L,
    )

    private fun download() = MagnetDownloadEntity(
        id = "download-1",
        fileId = "file-1",
        resourceId = "resource-1",
        fileIndex = 0,
        intent = "PLAYBACK_DOWNLOAD",
        status = "DOWNLOADING",
        desiredPaused = false,
        downloadedBytes = 10L,
        totalBytes = 100L,
        lastError = null,
        pendingDelete = false,
        createdAtMs = 1L,
        updatedAtMs = 1L,
        completedAtMs = null,
        lastProgressAtMs = 1L,
    )

    private fun history() = MagnetHistoryEntity(
        id = "history-1",
        stableKey = "magnet:0123456789abcdef0123456789abcdef01234567:0",
        fileId = "file-1",
        resourceId = "resource-1",
        taskKeySnapshot = "0123456789abcdef0123456789abcdef01234567",
        fileIndexSnapshot = 0,
        displayNameSnapshot = "movie.mp4",
        relativePathSnapshot = "movie.mp4",
        fileSizeBytesSnapshot = 100L,
        positionMs = 5_000L,
        durationMs = 60_000L,
        lastPlayedAtMs = 2L,
        finished = false,
        availability = "DOWNLOADING",
    )
}
