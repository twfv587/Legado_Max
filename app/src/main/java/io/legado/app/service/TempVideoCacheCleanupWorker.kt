package io.legado.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.legado.app.data.appDb
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.CacheManifestHelper
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.isVideo
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.model.VideoPlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Cleans only video_media directories belonging to videos that are still outside the bookshelf. */
class TempVideoCacheCleanupWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result = try {
        withContext(Dispatchers.IO) {
            val mode = VideoPlay.tempCacheCleanMode
            if (mode == 1) {
                cleanByAge(VideoPlay.tempCacheKeepDays)
            } else if (mode == 2) {
                cleanBySize(VideoPlay.tempCacheMaxGb.toLong() * GB)
            }
        }
        Result.success()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Result.retry()
    }

    private fun temporaryVideoBooks() = appDb.bookDao.all
        .filter { it.isVideo && it.isNotShelf }

    private val manifestsByBookUrl by lazy {
        CacheManifestHelper.listManifests().associateBy { it.bookUrl }
    }

    private fun bookCacheDir(book: io.legado.app.data.entities.Book): File {
        val folderName = manifestsByBookUrl[book.bookUrl]?.folderName
        val manifestDir = folderName?.takeIf { it.isNotBlank() }?.let { File(BookHelp.cachePath, it) }
        return manifestDir?.takeIf { it.exists() } ?: BookHelp.getCacheDir(book)
    }

    private fun videoCacheDir(book: io.legado.app.data.entities.Book): File =
        File(bookCacheDir(book), "video_media")

    private fun clearVideoCache(book: io.legado.app.data.entities.Book) {
        val root = bookCacheDir(book)
        ExoPlayerHelper.releaseBookMediaCacheOf(root)
        File(root, "video_media").deleteRecursively()
        File(root, "video_media_complete").deleteRecursively()
    }

    private fun cleanByAge(days: Int) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        temporaryVideoBooks().forEach { book ->
            if (book.bookUrl == VideoPlay.book?.bookUrl) return@forEach
            val dir = videoCacheDir(book)
            val lastUsed = VideoPlay.tempVideoCacheLastUsed(book.bookUrl, dir.latestModified())
            if (dir.exists() && lastUsed in 1 until cutoff) {
                clearVideoCache(book)
            }
        }
    }

    private fun cleanBySize(limitBytes: Long) {
        val activeBookUrl = VideoPlay.book?.bookUrl
        val candidates = temporaryVideoBooks()
            .map { book ->
                val dir = videoCacheDir(book)
                CacheEntry(
                    book = book,
                    size = dir.directorySize(),
                    lastUsed = VideoPlay.tempVideoCacheLastUsed(book.bookUrl, dir.latestModified()),
                    isActive = book.bookUrl == activeBookUrl,
                )
            }
            .filter { it.size > 0L }
        var total = candidates.sumOf { it.size }
        if (total <= limitBytes) return
        candidates.filterNot { it.isActive }.sortedBy { it.lastUsed }.forEach { entry ->
            if (total <= limitBytes) return
            clearVideoCache(entry.book)
            total -= entry.size
        }
    }

    private data class CacheEntry(
        val book: io.legado.app.data.entities.Book,
        val size: Long,
        val lastUsed: Long,
        val isActive: Boolean,
    )

    private fun File.directorySize(): Long {
        if (!exists()) return 0L
        if (isFile) return length()
        return listFiles()?.sumOf { it.directorySize() } ?: 0L
    }

    private fun File.latestModified(): Long {
        if (!exists()) return 0L
        if (isFile) return lastModified()
        return listFiles()?.maxOfOrNull { it.latestModified() } ?: lastModified()
    }

    companion object {
        private const val UNIQUE_NAME = "temporary_video_cache_cleanup"
        private const val GB = 1024L * 1024L * 1024L

        fun sync(context: Context) {
            val manager = WorkManager.getInstance(context)
            if (VideoPlay.tempCacheCleanMode == 0) {
                manager.cancelUniqueWork(UNIQUE_NAME)
            } else {
                manager.enqueueUniquePeriodicWork(
                    UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<TempVideoCacheCleanupWorker>(24, TimeUnit.HOURS)
                        .setInitialDelay(24, TimeUnit.HOURS)
                        .addTag(UNIQUE_NAME)
                        .build(),
                )
            }
        }
    }
}
