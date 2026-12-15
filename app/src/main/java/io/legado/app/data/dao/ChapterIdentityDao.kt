package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.legado.app.data.entities.ChapterIdentity

@Dao
abstract class ChapterIdentityDao {

    @Query("SELECT * FROM chapter_identities WHERE bookUrl = :bookUrl")
    abstract fun getAll(bookUrl: String): List<ChapterIdentity>

    @Query("DELETE FROM chapter_identities WHERE bookUrl = :bookUrl")
    abstract fun deleteByBook(bookUrl: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insertAll(vararg identities: ChapterIdentity)

    /**
     * 同一事务内批量分配编号，避免渐进目录每次发射都对每个章节单独查询。
     * 已分配的映射不因目录刷新或章节暂时消失而删除，因此编号永不回收。
     */
    @Transaction
    open fun assign(bookUrl: String, chapterUrls: List<String>): Map<String, Long> {
        if (chapterUrls.isEmpty()) return emptyMap()
        val existing = getAll(bookUrl).associate { it.chapterUrl to it.stableId }.toMutableMap()
        var nextId = (existing.values.maxOrNull() ?: 0L) + 1L
        val pending = ArrayList<ChapterIdentity>()
        val result = LinkedHashMap<String, Long>(chapterUrls.size)
        chapterUrls.asSequence().filter { it.isNotBlank() }.distinct().forEach { chapterUrl ->
            val stableId = existing[chapterUrl] ?: nextId++.also { id ->
                pending += ChapterIdentity(bookUrl, chapterUrl, id)
                existing[chapterUrl] = id
            }
            result[chapterUrl] = stableId
        }
        if (pending.isNotEmpty()) {
            insertAll(*pending.toTypedArray())
        }
        return result
    }

    @Transaction
    open fun getOrAssign(bookUrl: String, chapterUrl: String): Long =
        assign(bookUrl, listOf(chapterUrl))[chapterUrl] ?: 0L
}
