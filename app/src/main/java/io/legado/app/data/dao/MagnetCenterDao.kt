package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Upsert
import androidx.room.Query
import androidx.room.Transaction
import io.legado.app.data.entities.MagnetDownloadEntity
import io.legado.app.data.entities.MagnetFileEntity
import io.legado.app.data.entities.MagnetHistoryEntity
import io.legado.app.data.entities.MagnetResourceEntity
import io.legado.app.data.entities.MagnetResumeDataEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class MagnetCenterDao {

    @Query("SELECT * FROM magnet_resources ORDER BY lastActiveAtMs DESC, createdAtMs DESC")
    abstract fun flowResources(): Flow<List<MagnetResourceEntity>>

    @Query("SELECT * FROM magnet_files ORDER BY resourceId ASC, fileIndex ASC")
    abstract fun flowFiles(): Flow<List<MagnetFileEntity>>

    @Query("SELECT * FROM magnet_downloads ORDER BY updatedAtMs DESC, createdAtMs DESC")
    abstract fun flowDownloads(): Flow<List<MagnetDownloadEntity>>

    @Query("SELECT * FROM magnet_histories ORDER BY lastPlayedAtMs DESC")
    abstract fun flowHistories(): Flow<List<MagnetHistoryEntity>>

    @Query("SELECT * FROM magnet_resources ORDER BY lastActiveAtMs DESC, createdAtMs DESC")
    abstract suspend fun getResources(): List<MagnetResourceEntity>

    @Query("SELECT * FROM magnet_files ORDER BY resourceId ASC, fileIndex ASC")
    abstract suspend fun getFiles(): List<MagnetFileEntity>

    @Query("SELECT * FROM magnet_downloads ORDER BY updatedAtMs DESC, createdAtMs DESC")
    abstract suspend fun getDownloads(): List<MagnetDownloadEntity>

    @Query("SELECT * FROM magnet_histories ORDER BY lastPlayedAtMs DESC")
    abstract suspend fun getHistories(): List<MagnetHistoryEntity>

    @Upsert
    abstract suspend fun upsertResource(resource: MagnetResourceEntity)

    /** 不允许迟到的元数据/运行时事件在资源删除后重新插入资源行。 */
    @Query(
        """
        UPDATE magnet_resources SET
            v1Hash = :v1Hash,
            v2Hash = :v2Hash,
            magnetUri = :magnetUri,
            displayName = :displayName,
            totalSizeBytes = :totalSizeBytes,
            fileCount = :fileCount,
            metadataState = :metadataState,
            metadataError = :metadataError,
            createdAtMs = :createdAtMs,
            updatedAtMs = :updatedAtMs,
            lastActiveAtMs = :lastActiveAtMs
        WHERE id = :id AND updatedAtMs = :expectedUpdatedAtMs
        """,
    )
    abstract suspend fun updateResourceIfUnchanged(
        id: String,
        v1Hash: String?,
        v2Hash: String?,
        magnetUri: String,
        displayName: String?,
        totalSizeBytes: Long,
        fileCount: Int,
        metadataState: String,
        metadataError: String?,
        createdAtMs: Long,
        updatedAtMs: Long,
        lastActiveAtMs: Long,
        expectedUpdatedAtMs: Long,
    ): Int

    @Upsert
    abstract suspend fun upsertFiles(files: List<MagnetFileEntity>)

    @Upsert
    abstract suspend fun upsertDownload(download: MagnetDownloadEntity)

    /**
     * 只在调用方读取的版本仍是当前版本时更新。避免运行时旧快照覆盖用户暂停，
     * 也避免删除后用迟到的进度事件重新插入已删除任务。
     */
    @Query(
        """
        UPDATE magnet_downloads SET
            fileId = :fileId,
            resourceId = :resourceId,
            fileIndex = :fileIndex,
            intent = :intent,
            status = :status,
            desiredPaused = :desiredPaused,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            lastError = :lastError,
            pendingDelete = :pendingDelete,
            createdAtMs = :createdAtMs,
            updatedAtMs = :updatedAtMs,
            completedAtMs = :completedAtMs,
            lastProgressAtMs = :lastProgressAtMs
        WHERE id = :id AND updatedAtMs = :expectedUpdatedAtMs
        """,
    )
    abstract suspend fun updateDownloadIfUnchanged(
        id: String,
        fileId: String,
        resourceId: String,
        fileIndex: Int,
        intent: String,
        status: String,
        desiredPaused: Boolean,
        downloadedBytes: Long,
        totalBytes: Long,
        lastError: String?,
        pendingDelete: Boolean,
        createdAtMs: Long,
        updatedAtMs: Long,
        completedAtMs: Long?,
        lastProgressAtMs: Long,
        expectedUpdatedAtMs: Long,
    ): Int

    @Query("SELECT * FROM magnet_resume_data")
    abstract suspend fun getResumeData(): List<MagnetResumeDataEntity>

    @Query("SELECT * FROM magnet_resume_data WHERE resourceId = :resourceId")
    abstract suspend fun getResumeData(resourceId: String): MagnetResumeDataEntity?

    @Upsert
    abstract suspend fun upsertResumeData(resumeData: MagnetResumeDataEntity)

    @Query("DELETE FROM magnet_resume_data WHERE resourceId = :resourceId")
    abstract suspend fun deleteResumeData(resourceId: String)

    @Upsert
    abstract suspend fun upsertHistory(history: MagnetHistoryEntity)

    @Query(
        """
        UPDATE magnet_downloads
        SET desiredPaused = 1,
            status = 'PAUSED',
            updatedAtMs = MAX(:now, updatedAtMs + 1)
        WHERE pendingDelete = 0
          AND status != 'COMPLETED'
        """,
    )
    abstract suspend fun pauseAllActiveDownloads(now: Long): Int

    @Query("DELETE FROM magnet_downloads WHERE id = :downloadId")
    abstract suspend fun deleteDownload(downloadId: String)

    @Query("DELETE FROM magnet_histories WHERE id = :historyId")
    abstract suspend fun deleteHistory(historyId: String)

    @Query("DELETE FROM magnet_histories")
    abstract suspend fun clearHistories()

    @Query("DELETE FROM magnet_resources WHERE id = :resourceId")
    abstract suspend fun deleteResourceRow(resourceId: String)

    @Query("DELETE FROM magnet_resources")
    abstract suspend fun clearResourceRows()

    @Query(
        """
        UPDATE magnet_histories
        SET availability = 'RESOURCE_DELETED'
        WHERE resourceId = :resourceId
        """,
    )
    abstract suspend fun markHistoriesResourceDeleted(resourceId: String)

    @Query("UPDATE magnet_histories SET availability = 'RESOURCE_DELETED'")
    abstract suspend fun markAllHistoriesResourceDeleted()

    @Query(
        """
        DELETE FROM magnet_files
        WHERE resourceId = :resourceId
          AND fileIndex NOT IN (:fileIndexes)
          AND id NOT IN (SELECT fileId FROM magnet_downloads)
        """,
    )
    abstract suspend fun deleteStaleFilesWithoutDownloads(
        resourceId: String,
        fileIndexes: List<Int>,
    )

    @Query(
        """
        DELETE FROM magnet_files
        WHERE resourceId = :resourceId
          AND id NOT IN (SELECT fileId FROM magnet_downloads)
        """,
    )
    abstract suspend fun deleteAllFilesWithoutDownloads(resourceId: String)

    /**
     * 元数据目录刷新：先 upsert 新目录，再清掉没有下载意图的旧目录行。
     * 已有下载任务的文件行不因一次异常元数据刷新被级联删除；协调器会校验
     * path/size 后再决定任务是否失效。
     */
    @Transaction
    open suspend fun replaceResourceFiles(resourceId: String, files: List<MagnetFileEntity>) {
        if (files.isNotEmpty()) upsertFiles(files)
        if (files.isEmpty()) {
            deleteAllFilesWithoutDownloads(resourceId)
        } else {
            deleteStaleFilesWithoutDownloads(resourceId, files.map { it.fileIndex })
        }
    }

    @Transaction
    open suspend fun deleteResource(resourceId: String) {
        // 先标记历史，再删资源；外键 SET_NULL 会保留历史快照行。
        markHistoriesResourceDeleted(resourceId)
        deleteResourceRow(resourceId)
    }

    @Transaction
    open suspend fun clearResourcesKeepHistories() {
        markAllHistoriesResourceDeleted()
        clearResourceRows()
    }
}
