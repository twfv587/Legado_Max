package io.legado.app.data.repository

import io.legado.app.data.dao.MagnetCenterDao
import io.legado.app.data.entities.MagnetDownloadEntity
import io.legado.app.data.entities.MagnetFileEntity
import io.legado.app.data.entities.MagnetHistoryEntity
import io.legado.app.data.entities.MagnetResourceEntity
import io.legado.app.data.entities.MagnetResumeDataEntity
import io.legado.app.domain.gateway.MagnetCenterGateway
import io.legado.app.domain.model.MagnetCenterData
import io.legado.app.domain.model.MagnetDownloadIntent
import io.legado.app.domain.model.MagnetDownloadModel
import io.legado.app.domain.model.MagnetDownloadStatus
import io.legado.app.domain.model.MagnetFileModel
import io.legado.app.domain.model.MagnetHistoryAvailability
import io.legado.app.domain.model.MagnetHistoryModel
import io.legado.app.domain.model.MagnetMetadataState
import io.legado.app.domain.model.MagnetResourceModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class MagnetCenterRepository(
    private val dao: MagnetCenterDao,
) : MagnetCenterGateway {

    override fun observe(): Flow<MagnetCenterData> = combine(
        dao.flowResources(),
        dao.flowFiles(),
        dao.flowDownloads(),
        dao.flowHistories(),
    ) { resources, files, downloads, histories ->
        MagnetCenterData(
            resources = resources.map { it.toModel() },
            files = files.map { it.toModel() },
            downloads = downloads.map { it.toModel() },
            histories = histories.map { it.toModel() },
        )
    }

    override suspend fun getData(): MagnetCenterData = MagnetCenterData(
        resources = dao.getResources().map { it.toModel() },
        files = dao.getFiles().map { it.toModel() },
        downloads = dao.getDownloads().map { it.toModel() },
        histories = dao.getHistories().map { it.toModel() },
    )

    override suspend fun upsertResource(resource: MagnetResourceModel) =
        dao.upsertResource(resource.toEntity())

    override suspend fun updateResourceIfUnchanged(
        resource: MagnetResourceModel,
        expectedUpdatedAtMs: Long,
    ): Int {
        val entity = resource.toEntity()
        return dao.updateResourceIfUnchanged(
            id = entity.id,
            v1Hash = entity.v1Hash,
            v2Hash = entity.v2Hash,
            magnetUri = entity.magnetUri,
            displayName = entity.displayName,
            totalSizeBytes = entity.totalSizeBytes,
            fileCount = entity.fileCount,
            metadataState = entity.metadataState,
            metadataError = entity.metadataError,
            createdAtMs = entity.createdAtMs,
            updatedAtMs = entity.updatedAtMs,
            lastActiveAtMs = entity.lastActiveAtMs,
            expectedUpdatedAtMs = expectedUpdatedAtMs,
        )
    }

    override suspend fun upsertFiles(files: List<MagnetFileModel>) {
        if (files.isNotEmpty()) dao.upsertFiles(files.map { it.toEntity() })
    }

    override suspend fun replaceResourceFiles(
        resourceId: String,
        files: List<MagnetFileModel>,
    ) = dao.replaceResourceFiles(resourceId, files.map { it.toEntity() })

    override suspend fun upsertDownload(download: MagnetDownloadModel) =
        dao.upsertDownload(download.toEntity())

    override suspend fun updateDownloadIfUnchanged(
        download: MagnetDownloadModel,
        expectedUpdatedAtMs: Long,
    ): Int {
        val entity = download.toEntity()
        return dao.updateDownloadIfUnchanged(
            id = entity.id,
            fileId = entity.fileId,
            resourceId = entity.resourceId,
            fileIndex = entity.fileIndex,
            intent = entity.intent,
            status = entity.status,
            desiredPaused = entity.desiredPaused,
            downloadedBytes = entity.downloadedBytes,
            totalBytes = entity.totalBytes,
            lastError = entity.lastError,
            pendingDelete = entity.pendingDelete,
            createdAtMs = entity.createdAtMs,
            updatedAtMs = entity.updatedAtMs,
            completedAtMs = entity.completedAtMs,
            lastProgressAtMs = entity.lastProgressAtMs,
            expectedUpdatedAtMs = expectedUpdatedAtMs,
        )
    }

    override suspend fun pauseAllActiveDownloads(now: Long): Int =
        dao.pauseAllActiveDownloads(now)

    override suspend fun deleteDownload(downloadId: String) = dao.deleteDownload(downloadId)

    override suspend fun getResumeData(): Map<String, ByteArray> =
        dao.getResumeData().associate { it.resourceId to it.data }

    override suspend fun upsertResumeData(
        resourceId: String,
        data: ByteArray,
        updatedAtMs: Long,
    ) = dao.upsertResumeData(
        MagnetResumeDataEntity(resourceId = resourceId, data = data, updatedAtMs = updatedAtMs),
    )

    override suspend fun deleteResumeData(resourceId: String) =
        dao.deleteResumeData(resourceId)

    override suspend fun upsertHistory(history: MagnetHistoryModel) =
        dao.upsertHistory(history.toEntity())

    override suspend fun deleteHistory(historyId: String) = dao.deleteHistory(historyId)

    override suspend fun clearHistories() = dao.clearHistories()

    override suspend fun deleteResource(resourceId: String) = dao.deleteResource(resourceId)

    override suspend fun clearResourcesKeepHistories() =
        dao.clearResourcesKeepHistories()

    private fun MagnetResourceEntity.toModel() = MagnetResourceModel(
        id = id,
        v1Hash = v1Hash,
        v2Hash = v2Hash,
        magnetUri = magnetUri,
        displayName = displayName,
        totalSizeBytes = totalSizeBytes,
        fileCount = fileCount,
        metadataState = enumValueOr(metadataState, MagnetMetadataState.WAITING),
        metadataError = metadataError,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        lastActiveAtMs = lastActiveAtMs,
    )

    private fun MagnetResourceModel.toEntity() = MagnetResourceEntity(
        id = id,
        v1Hash = v1Hash,
        v2Hash = v2Hash,
        magnetUri = magnetUri,
        displayName = displayName,
        totalSizeBytes = totalSizeBytes,
        fileCount = fileCount,
        metadataState = metadataState.name,
        metadataError = metadataError,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        lastActiveAtMs = lastActiveAtMs,
    )

    private fun MagnetFileEntity.toModel() = MagnetFileModel(
        id = id,
        resourceId = resourceId,
        fileIndex = fileIndex,
        relativePath = relativePath,
        displayName = displayName,
        sizeBytes = sizeBytes,
        isVideo = isVideo,
        metadataUpdatedAtMs = metadataUpdatedAtMs,
    )

    private fun MagnetFileModel.toEntity() = MagnetFileEntity(
        id = id,
        resourceId = resourceId,
        fileIndex = fileIndex,
        relativePath = relativePath,
        displayName = displayName,
        sizeBytes = sizeBytes,
        isVideo = isVideo,
        metadataUpdatedAtMs = metadataUpdatedAtMs,
    )

    private fun MagnetDownloadEntity.toModel() = MagnetDownloadModel(
        id = id,
        fileId = fileId,
        resourceId = resourceId,
        fileIndex = fileIndex,
        intent = enumValueOr(intent, MagnetDownloadIntent.DOWNLOAD),
        status = enumValueOr(status, MagnetDownloadStatus.QUEUED),
        desiredPaused = desiredPaused,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        lastError = lastError,
        pendingDelete = pendingDelete,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        completedAtMs = completedAtMs,
        lastProgressAtMs = lastProgressAtMs,
    )

    private fun MagnetDownloadModel.toEntity() = MagnetDownloadEntity(
        id = id,
        fileId = fileId,
        resourceId = resourceId,
        fileIndex = fileIndex,
        intent = intent.name,
        status = status.name,
        desiredPaused = desiredPaused,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        lastError = lastError,
        pendingDelete = pendingDelete,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        completedAtMs = completedAtMs,
        lastProgressAtMs = lastProgressAtMs,
    )

    private fun MagnetHistoryEntity.toModel() = MagnetHistoryModel(
        id = id,
        stableKey = stableKey,
        fileId = fileId,
        resourceId = resourceId,
        taskKeySnapshot = taskKeySnapshot,
        fileIndexSnapshot = fileIndexSnapshot,
        displayNameSnapshot = displayNameSnapshot,
        relativePathSnapshot = relativePathSnapshot,
        fileSizeBytesSnapshot = fileSizeBytesSnapshot,
        positionMs = positionMs,
        durationMs = durationMs,
        lastPlayedAtMs = lastPlayedAtMs,
        finished = finished,
        availability = enumValueOr(
            availability,
            MagnetHistoryAvailability.DOWNLOADING,
        ),
    )

    private fun MagnetHistoryModel.toEntity() = MagnetHistoryEntity(
        id = id,
        stableKey = stableKey,
        fileId = fileId,
        resourceId = resourceId,
        taskKeySnapshot = taskKeySnapshot,
        fileIndexSnapshot = fileIndexSnapshot,
        displayNameSnapshot = displayNameSnapshot,
        relativePathSnapshot = relativePathSnapshot,
        fileSizeBytesSnapshot = fileSizeBytesSnapshot,
        positionMs = positionMs,
        durationMs = durationMs,
        lastPlayedAtMs = lastPlayedAtMs,
        finished = finished,
        availability = availability.name,
    )

    private inline fun <reified T : Enum<T>> enumValueOr(value: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == value } ?: fallback
}
