package io.legado.app.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * 章节永久身份映射。
 *
 * 目录刷新会重建 chapters 表中的章节行，因此身份映射独立保存。
 * 已消失章节的映射保留为 tombstone，避免其编号被后续新增章节复用。
 * 删除整本书时通过外键级联清理全部映射；换源创建新 bookUrl 后从 1 重新编号。
 */
@Entity(
    tableName = "chapter_identities",
    primaryKeys = ["bookUrl", "chapterUrl"],
    indices = [Index(value = ["bookUrl", "stableId"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["bookUrl"],
            childColumns = ["bookUrl"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChapterIdentity(
    val bookUrl: String,
    val chapterUrl: String,
    val stableId: Long,
)
