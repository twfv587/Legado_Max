package io.legado.app.domain.model

/** 磁力资源的元数据状态。 */
enum class MagnetMetadataState {
    WAITING,
    READY,
    FAILED,
}

/** 用户对单个文件表达的下载意图。播放也必须落成下载任务，退出播放器后继续下载。 */
enum class MagnetDownloadIntent {
    DOWNLOAD,
    PLAYBACK_DOWNLOAD,
}

/** 下载任务的持久化状态；实时速度和 peers 不落库，由引擎运行时快照提供。 */
enum class MagnetDownloadStatus {
    WAITING_METADATA,
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    MISSING,
    PENDING_DELETE,
}

/** 观看记录对应的本地文件可用性。删文件或删资源后记录保留，但不能假装可继续播放。 */
enum class MagnetHistoryAvailability {
    AVAILABLE,
    DOWNLOADING,
    MISSING,
    RESOURCE_DELETED,
}

data class MagnetResourceModel(
    val id: String,
    val v1Hash: String?,
    val v2Hash: String?,
    val magnetUri: String,
    val displayName: String?,
    val totalSizeBytes: Long = 0L,
    val fileCount: Int = 0,
    val metadataState: MagnetMetadataState = MagnetMetadataState.WAITING,
    val metadataError: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastActiveAtMs: Long,
) {
    val taskKey: String get() = v1Hash ?: requireNotNull(v2Hash)
    val identityAliases: Set<String>
        get() = buildSet {
            v1Hash?.let(::add)
            v2Hash?.let(::add)
        }
}

data class MagnetFileModel(
    val id: String,
    val resourceId: String,
    val fileIndex: Int,
    val relativePath: String,
    val displayName: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val metadataUpdatedAtMs: Long,
)

data class MagnetDownloadModel(
    val id: String,
    val fileId: String,
    val resourceId: String,
    val fileIndex: Int,
    val intent: MagnetDownloadIntent,
    val status: MagnetDownloadStatus,
    val desiredPaused: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long,
    val lastError: String? = null,
    val pendingDelete: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
    val lastProgressAtMs: Long = 0L,
) {
    val isCompleted: Boolean get() = status == MagnetDownloadStatus.COMPLETED
    val hasActiveIntent: Boolean
        get() = !desiredPaused && !pendingDelete && status !in setOf(
            MagnetDownloadStatus.COMPLETED,
            MagnetDownloadStatus.FAILED,
            MagnetDownloadStatus.PAUSED,
            MagnetDownloadStatus.PENDING_DELETE,
        )
}

data class MagnetHistoryModel(
    val id: String,
    val stableKey: String,
    val fileId: String?,
    val resourceId: String?,
    val taskKeySnapshot: String,
    val fileIndexSnapshot: Int,
    val displayNameSnapshot: String,
    val relativePathSnapshot: String,
    val fileSizeBytesSnapshot: Long,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPlayedAtMs: Long,
    val finished: Boolean = false,
    val availability: MagnetHistoryAvailability = MagnetHistoryAvailability.DOWNLOADING,
)

data class MagnetCenterData(
    val resources: List<MagnetResourceModel> = emptyList(),
    val files: List<MagnetFileModel> = emptyList(),
    val downloads: List<MagnetDownloadModel> = emptyList(),
    val histories: List<MagnetHistoryModel> = emptyList(),
) {
    fun resourceById(id: String): MagnetResourceModel? = resources.firstOrNull { it.id == id }
    fun fileById(id: String): MagnetFileModel? = files.firstOrNull { it.id == id }
    fun downloadByFileId(fileId: String): MagnetDownloadModel? =
        downloads.firstOrNull { it.fileId == fileId }
}
