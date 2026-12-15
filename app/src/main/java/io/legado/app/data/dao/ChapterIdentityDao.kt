package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.legado.app.data.entities.ChapterIdentity

@Dao
abstract class ChapterIdentityDao {

    @Query("SELECT stableId FROM chapter_identities WHERE bookUrl = :bookUrl AND chapterUrl = :chapterUrl LIMIT 1")
    abstract fun getStableId(bookUrl: String, chapterUrl: String): Long?

    @Query("SELECT COALESCE(MAX(stableId), 0) FROM chapter_identities WHERE bookUrl = :bookUrl")
    abstract fun getMaxStableId(bookUrl: String): Long

    @Query("DELETE FROM chapter_identities WHERE bookUrl = :bookUrl")
    abstract fun deleteByBook(bookUrl: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insert(identity: ChapterIdentity)

    /**
     * 同一事务内分配编号，保证渐进目录重复发射或并发刷新不会分配出重复编号。
     * 已分配的映射不因目录刷新或章节暂时消失而删除，因此编号永不回收。
     */
    @Transaction
    open fun assign(bookUrl: String, chapterUrls: List<String>): Map<String, Long> {
        val result = LinkedHashMap<String, Long>(chapterUrls.size)
        var nextId = getMaxStableId(bookUrl) + 1L
        chapterUrls.asSequence().filter { it.isNotBlank() }.distinct().forEach { chapterUrl ->
            val existing = getStableId(bookUrl, chapterUrl)
            val stableId = existing ?: nextId++
            if (existing == null) {
                insert(ChapterIdentity(bookUrl, chapterUrl, stableId))
            }
            result[chapterUrl] = stableId
        }
        return result
    }

    @Transaction
    open fun getOrAssign(bookUrl: String, chapterUrl: String): Long {
        getStableId(bookUrl, chapterUrl)?.let { return it }
        val stableId = getMaxStableId(bookUrl) + 1L
        insert(ChapterIdentity(bookUrl, chapterUrl, stableId))
        return getStableId(bookUrl, chapterUrl) ?: stableId
    }
}
