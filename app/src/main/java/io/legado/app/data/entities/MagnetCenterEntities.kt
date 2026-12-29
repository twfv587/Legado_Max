package io.legado.app.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 磁力中心 Room 实体（v107）。
 *
 * 主键使用应用层稳定 ID，而不是直接使用 canonical taskKey：纯 v2 资源后来合并
 * hybrid 链接时 taskKey 会从完整 v2 变成 v1，若外键跟着改键会连带改动文件、
 * 下载和历史。资源行保留 v1/v2 双哈希并各自唯一，合并时只补齐缺失哈希。
 */
@Entity(
    tableName = "magnet_resources",
    indices = [
        Index(value = ["v1Hash"], unique = true),
        Index(value = ["v2Hash"], unique = true),
        Index(value = ["lastActiveAtMs"]),
    ],
)
data class MagnetResourceEntity(
    @PrimaryKey val id: String,
    val v1Hash: String?,
    val v2Hash: String?,
    val magnetUri: String,
    val displayName: String?,
    val totalSizeBytes: Long,
    val fileCount: Int,
    val metadataState: String,
    val metadataError: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastActiveAtMs: Long,
)

@Entity(
    tableName = "magnet_files",
    foreignKeys = [
        ForeignKey(
            entity = MagnetResourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["resourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["resourceId", "fileIndex"], unique = true),
        Index(value = ["resourceId"]),
    ],
)
data class MagnetFileEntity(
    @PrimaryKey val id: String,
    val resourceId: String,
    val fileIndex: Int,
    val relativePath: String,
    val displayName: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val metadataUpdatedAtMs: Long,
)

@Entity(
    tableName = "magnet_downloads",
    foreignKeys = [
        ForeignKey(
            entity = MagnetFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MagnetResourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["resourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["fileId"], unique = true),
        Index(value = ["resourceId"]),
        Index(value = ["status", "desiredPaused"]),
        Index(value = ["updatedAtMs"]),
    ],
)
data class MagnetDownloadEntity(
    @PrimaryKey val id: String,
    val fileId: String,
    val resourceId: String,
    val fileIndex: Int,
    val intent: String,
    val status: String,
    val desiredPaused: Boolean,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val lastError: String?,
    val pendingDelete: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long?,
    val lastProgressAtMs: Long,
)

@Entity(
    tableName = "magnet_histories",
    foreignKeys = [
        ForeignKey(
            entity = MagnetFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = MagnetResourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["resourceId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["stableKey"], unique = true),
        Index(value = ["fileId"], unique = true),
        Index(value = ["resourceId"]),
        Index(value = ["lastPlayedAtMs"]),
    ],
)
data class MagnetHistoryEntity(
    @PrimaryKey val id: String,
    val stableKey: String,
    val fileId: String?,
    val resourceId: String?,
    val taskKeySnapshot: String,
    val fileIndexSnapshot: Int,
    val displayNameSnapshot: String,
    val relativePathSnapshot: String,
    val fileSizeBytesSnapshot: Long,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAtMs: Long,
    val finished: Boolean,
    val availability: String,
)

/**
 * LibreTorrent FastResume 对应表：每个资源一份 libtorrent resume data。
 * data 为 write_resume_data(...).bencode() 的原始字节，含 info dict、
 * piece 状态、文件优先级与 tracker；删除资源时级联删除。
 */
@Entity(
    tableName = "magnet_resume_data",
    foreignKeys = [
        ForeignKey(
            entity = MagnetResourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["resourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["updatedAtMs"])],
)
data class MagnetResumeDataEntity(
    @PrimaryKey val resourceId: String,
    val data: ByteArray,
    val updatedAtMs: Long,
) {
    override fun equals(other: Any?): Boolean =
        other is MagnetResumeDataEntity && resourceId == other.resourceId &&
            updatedAtMs == other.updatedAtMs && data.contentEquals(other.data)

    override fun hashCode(): Int =
        31 * (31 * resourceId.hashCode() + data.contentHashCode()) + updatedAtMs.hashCode()
}
