package io.legado.app.model

import android.annotation.SuppressLint
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import io.legado.app.ui.video.VideoPlayerActivity
import androidx.lifecycle.lifecycleScope
import android.content.Intent
import androidx.fragment.app.FragmentActivity
import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.content.edit
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.BookType
import io.legado.app.constant.EventBus
import io.legado.app.constant.SourceType
import io.legado.app.data.appDb
import io.legado.app.data.entities.BaseSource
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.RssReadRecord
import io.legado.app.data.entities.RssSource
import io.legado.app.data.entities.RssStar
import io.legado.app.model.BookCover
import io.legado.app.exception.ContentEmptyException
import io.legado.app.help.CacheManager
import io.legado.app.help.book.LineFollowHelper
import io.legado.app.help.book.CacheManifestHelper
import io.legado.app.help.book.getDanmaku
import io.legado.app.help.book.update
import io.legado.app.help.book.removeType
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.help.exoplayer.mediaExtensionOfUrl
import io.legado.app.ui.video.player.ExoVideoManager
import io.legado.app.ui.video.player.VideoQualityOption
import org.json.JSONObject
import io.legado.app.ui.video.player.ExoVideoManager.Companion.FULLSCREEN_ID
import io.legado.app.ui.video.player.FloatingPlayer
import io.legado.app.ui.video.player.VideoPlayer
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.rss.Rss
import io.legado.app.model.webBook.WebBook
import io.legado.app.service.TempVideoCacheCleanupWorker
import io.legado.app.utils.FileUtils
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.NetworkUtils
import io.legado.app.utils.externalCache
import io.legado.app.utils.isAbsUrl
import io.legado.app.utils.postEvent
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File
import java.util.concurrent.atomic.AtomicLong

object VideoPlay : CoroutineScope by MainScope() {
    // 搜索/发现列表进入播放器时保留轻量列表快照；Intent 只传 ID，避免 Binder 超限。
    private val videoPlaylistLock = Any()
    private val videoPlaylists = LinkedHashMap<String, List<SearchBook>>()
    private val videoPlaylistIndices = HashMap<String, Int>()
    private val videoPlaylistLoaders = HashMap<String, (String) -> Unit>()

    @Synchronized
    fun registerVideoPlaylist(
        books: List<SearchBook>,
        currentBookUrl: String,
        currentOrigin: String,
        onLoadMore: ((String) -> Unit)? = null,
    ): String? {
        val snapshot = books.filter { (it.type and BookType.video) != 0 }
            .distinctBy { it.origin to it.bookUrl }
            .map { original ->
                original.copy().apply {
                    infoHtml = original.infoHtml
                    tocHtml = original.tocHtml
                    origins.addAll(original.origins)
                }
            }
        val currentIndex = snapshot.indexOfFirst {
            it.bookUrl == currentBookUrl &&
                (currentOrigin.isBlank() || it.origin == currentOrigin)
        }
        if (snapshot.isEmpty() || currentIndex < 0) return null
        val id = java.util.UUID.randomUUID().toString()
        synchronized(videoPlaylistLock) {
            videoPlaylists[id] = snapshot
            videoPlaylistIndices[id] = currentIndex
            if (onLoadMore != null) videoPlaylistLoaders[id] = onLoadMore
            while (videoPlaylists.size > 12) {
                val oldestId = videoPlaylists.keys.first()
                videoPlaylists.remove(oldestId)
                videoPlaylistIndices.remove(oldestId)
                videoPlaylistLoaders.remove(oldestId)
            }
        }
        return id
    }

    /** 连点防重复：同一作品 1 秒内只跳一次播放页。 */
    private val openingKeys = HashMap<String, Long>()

    @Synchronized
    private fun tryMarkOpening(origin: String, bookUrl: String): Boolean {
        val now = System.currentTimeMillis()
        openingKeys.entries.removeIf { now - it.value > 1_000 }
        val key = "$origin|$bookUrl"
        if (openingKeys.containsKey(key)) return false
        openingKeys[key] = now
        return true
    }

    /**
     * 从搜索/发现等视频作品列表直接进入播放器：点击立即跳播放页，
     * 详情+目录准备在播放页内异步完成（prepareInPlayer），不再停在原页面等。
     * 跳转前只做同步轻活：校验类型、算 inBookshelf、临时书落库、注册播放列表。
     */
    fun openSearchBook(
        activity: FragmentActivity,
        item: SearchBook,
        books: List<SearchBook>,
        onLoadMore: ((String) -> Unit)? = null,
    ) {
        if ((item.type and BookType.video) == 0) return
        if (!tryMarkOpening(item.origin, item.bookUrl)) return
        val existingBook = appDb.bookDao.getBook(item.bookUrl)
            ?.takeIf { it.origin == item.origin }
        val inBookshelf = existingBook != null &&
            (existingBook.type and BookType.notShelf) == 0
        if (existingBook == null) {
            // 播放页 initSource 按 bookUrl 读库，临时书必须先落库（带 notShelf）。
            val tempBook = item.toBook()
            tempBook.type = tempBook.type or BookType.video or BookType.notShelf
            runCatching { appDb.bookDao.insert(tempBook) }
        }
        val playlistId = registerVideoPlaylist(books, item.bookUrl, item.origin, onLoadMore)
        activity.startActivity(
            Intent(activity, VideoPlayerActivity::class.java)
                .putExtra("sourceKey", item.origin)
                .putExtra("sourceType", SourceType.book)
                .putExtra("bookUrl", item.bookUrl)
                .putExtra("inBookshelf", inBookshelf)
                .putExtra("prepareInPlayer", true)
                .putExtra("videoTitle", item.name)
                .apply {
                    playlistId?.let { putExtra("videoPlaylistId", it) }
                }
        )
    }

    /**
     * 书架视频点击入口：点击立即跳播放页，目录准备与书架播放列表注册
     * 在播放页内异步完成。
     */
    fun openBookFromShelf(
        context: Context,
        book: Book,
        configIntent: Intent.() -> Unit = {},
    ) {
        if (!tryMarkOpening(book.origin, book.bookUrl)) return
        val intent = Intent(context, VideoPlayerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("sourceKey", book.origin)
            .putExtra("sourceType", SourceType.book)
            .putExtra("bookUrl", book.bookUrl)
            .putExtra("inBookshelf", true)
            .putExtra("prepareInPlayer", true)
            .putExtra("registerShelfPlaylist", true)
            .putExtra("videoTitle", book.name)
            .apply(configIntent)
        context.startActivity(intent)
    }

    /** 书架播放列表注册（播放页 IO 调用）：当前书架全部视频作品。 */
    fun registerShelfPlaylist(book: Book): String? {
        val shelfVideoBooks = appDb.bookDao.all
            .filter {
                (it.type and BookType.video) != 0 &&
                    (it.type and BookType.notShelf) == 0
            }
            .map { it.toSearchBook() }
            .toMutableList()
            .apply {
                if (none { it.bookUrl == book.bookUrl && it.origin == book.origin }) {
                    add(book.toSearchBook())
                }
            }
        return registerVideoPlaylist(shelfVideoBooks, book.bookUrl, book.origin)
    }

    /**
     * 确保书架中的视频书籍有可播放目录，并将最新详情和目录保存到数据库。
     */

    /** 详情与目录并行预取：已知 tocUrl 时目录不等详情，失败回退串行原路径。 */
    private suspend fun fetchDetailAndChapters(
        source: BookSource,
        targetBook: Book,
        originalTocUrl: String,
    ): Pair<Book, List<BookChapter>> {
        val t0 = System.currentTimeMillis()
        return coroutineScope {
            val detailDeferred = async(IO) {
                try {
                    WebBook.getBookInfoAwait(source, targetBook)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    targetBook
                }
            }
            val tocDeferred: Deferred<List<BookChapter>>? = if (originalTocUrl.isNotBlank()) {
                async(IO) {
                    runCatching {
                        val tocBook = targetBook.copy().apply { tocUrl = originalTocUrl }
                        var result: List<BookChapter> = emptyList()
                        WebBook.getChapterListFlow(source, tocBook, runPerJs = true, isFromBookInfo = true)
                            .collect { partial ->
                                if (partial.chapters.size >= result.size) result = partial.chapters
                            }
                        result
                    }.getOrDefault(emptyList())
                }
            } else null
            val detailBook = detailDeferred.await()
            if (detailBook.tocUrl.isBlank()) {
                detailBook.tocUrl = originalTocUrl.ifBlank { detailBook.bookUrl }
            }
            var chapters = tocDeferred?.await().orEmpty()
            if (chapters.none { !it.isVolume && it.url.isNotBlank() }) {
                chapters = emptyList()
                WebBook.getChapterListFlow(source, detailBook, runPerJs = true, isFromBookInfo = true)
                    .collect { partial ->
                        if (partial.chapters.size >= chapters.size) chapters = partial.chapters
                    }
            }
            chapters.forEach { it.bookUrl = detailBook.bookUrl }
            AppLog.putDebug("[播放启动] prepare详情目录=${System.currentTimeMillis() - t0}ms chapters=${chapters.size}")
            detailBook to chapters
        }
    }

    suspend fun prepareBookForPlayback(book: Book): Book {
        val source = LineFollowHelper.resolveSourceForBook(book)
            ?: throw IllegalStateException("找不到视频书源")
        val cachedChapters = appDb.bookChapterDao.getChapterList(book.bookUrl)
        if (cachedChapters.any { !it.isVolume && it.url.isNotBlank() }) {
            return book
        }
        // 离线且目录表为空时先用缓存清单恢复目录，不联网也能进已缓存章节播放。
        val manifestChapters = CacheManifestHelper.read(book)
            ?.let { CacheManifestHelper.toChapters(it, book.bookUrl) }
            .orEmpty()
        if (manifestChapters.any { !it.isVolume && it.url.isNotBlank() }) {
            appDb.bookDao.insert(book)
            appDb.bookChapterDao.insert(*manifestChapters.toTypedArray())
            return book
        }

        val (detailBook, chapters) = fetchDetailAndChapters(source, book, book.tocUrl)
        detailBook.origin = book.origin
        detailBook.type = detailBook.type or BookType.video
        if (chapters.none { !it.isVolume && it.url.isNotBlank() }) {
            throw IllegalStateException("该作品没有可播放目录章节")
        }

        appDb.bookDao.insert(detailBook)
        appDb.bookChapterDao.delByBook(detailBook.bookUrl)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
        val savedChapters = appDb.bookChapterDao.getChapterList(detailBook.bookUrl)
        if (savedChapters.none { !it.isVolume && it.url.isNotBlank() }) {
            throw IllegalStateException("目录获取成功，但保存后没有可播放章节")
        }
        return detailBook
    }

    /**
     * 加入书架时复用播放入口的详情/目录准备逻辑，确保书架打开时有可播放章节。
     * 已存在的有效目录会保留；临时视频的 notShelf 标记在这里明确清除。
     */
    suspend fun prepareSearchBookForBookshelf(item: SearchBook): Book {
        val (book, _) = prepareSearchBookForPlayback(item)
        book.removeType(BookType.notShelf)
        appDb.bookDao.insert(book)
        return book
    }

    suspend fun prepareSearchBookForPlayback(item: SearchBook): Pair<Book, Boolean> {
        val source = LineFollowHelper.resolveSource(item.origin, item.originName)
            ?: throw IllegalStateException("找不到视频书源")
        if (source.bookSourceUrl != item.origin) item.origin = source.bookSourceUrl
        val existingBook = appDb.bookDao.getBook(item.bookUrl)
            ?.takeIf { it.origin == item.origin }
        val inBookshelf = existingBook != null &&
            (existingBook.type and BookType.notShelf) == 0
        val targetBook = existingBook ?: item.toBook()
        targetBook.origin = item.origin
        targetBook.type = targetBook.type or BookType.video

        val cachedChapters = appDb.bookChapterDao.getChapterList(item.bookUrl)
        if (cachedChapters.any { !it.isVolume && it.url.isNotBlank() }) {
            targetBook.type = if (inBookshelf) {
                targetBook.type and BookType.notShelf.inv()
            } else {
                targetBook.type or BookType.notShelf
            }
            appDb.bookDao.insert(targetBook)
            return targetBook to inBookshelf
        }

        val (detailBook, chapters) = fetchDetailAndChapters(source, targetBook, targetBook.tocUrl)
        detailBook.origin = item.origin
        detailBook.type = detailBook.type or BookType.video
        if (chapters.none { !it.isVolume && it.url.isNotBlank() }) {
            throw IllegalStateException("该作品没有可播放目录章节")
        }

        detailBook.type = if (inBookshelf) {
            detailBook.type and BookType.notShelf.inv()
        } else {
            detailBook.type or BookType.notShelf
        }
        // 先保存书籍，再写入目录，以便目录插入时分配永久章节编号。
        appDb.bookDao.insert(detailBook)
        appDb.bookChapterDao.delByBook(detailBook.bookUrl)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())

        // 必须以数据库实际落库结果作为跳转条件。只检查解析结果不够：
        // 播放器启动时会重新从 bookChapterDao 读取目录，若未成功写入就会出现“未找到章节”。
        val savedChapters = appDb.bookChapterDao.getChapterList(detailBook.bookUrl)
        if (savedChapters.none { !it.isVolume && it.url.isNotBlank() }) {
            throw IllegalStateException("目录获取成功，但保存后没有可播放章节")
        }
        return detailBook to inBookshelf
    }

    fun getVideoPlaylist(id: String?): List<SearchBook> {
        if (id.isNullOrBlank()) return emptyList()
        return synchronized(videoPlaylistLock) { videoPlaylists[id].orEmpty() }
    }

    /** 合并来源列表的新结果，保留已有作品顺序并去重。 */
    fun appendVideoPlaylist(id: String?, books: List<SearchBook>) {
        if (id.isNullOrBlank()) return
        synchronized(videoPlaylistLock) {
            val current = videoPlaylists[id] ?: return
            val merged = (current + books.filter { (it.type and BookType.video) != 0 })
                .distinctBy { it.origin to it.bookUrl }
            videoPlaylists[id] = merged
        }
    }

    /** 请求原搜索/发现页面加载下一页。 */
    fun requestVideoPlaylistLoadMore(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        val loader = synchronized(videoPlaylistLock) { videoPlaylistLoaders[id] } ?: return false
        loader(id)
        return true
    }

    fun getVideoPlaylistIndex(id: String?): Int {
        if (id.isNullOrBlank()) return -1
        return synchronized(videoPlaylistLock) { videoPlaylistIndices[id] ?: -1 }
    }

    fun updateVideoPlaylistIndex(id: String?, index: Int) {
        if (id.isNullOrBlank()) return
        synchronized(videoPlaylistLock) {
            if (videoPlaylists.containsKey(id) && index in videoPlaylists[id].orEmpty().indices) {
                videoPlaylistIndices[id] = index
            }
        }
    }
    private const val VIDEO_POS_NAME = "video_pos_" // 单链接播放进度
    private const val VIDEO_POS_SAVE_TIME = 60 * 60 * 24 * 20 // 20天
    private var needClearTemp = true // 需要清理缓存
    private const val VIDEO_TEMP_PATH = "video_temp"
    private val videoTempFile by lazy { File(FileUtils.getCachePath(), VIDEO_TEMP_PATH) }

    const val VIDEO_PREF_NAME = "video_config"

    private val videoPrefs: SharedPreferences by lazy { appCtx.getSharedPreferences(VIDEO_PREF_NAME, MODE_PRIVATE) }

    /** 是否在 App 进入后台后继续播放视频声音。 */
    var backgroundAudioEnabled
        get() = videoPrefs.getBoolean("backgroundAudioEnabled", false)
        set(value) {
            videoPrefs.edit { putBoolean("backgroundAudioEnabled", value) }
        }

    /** 是否自动播放新加载的视频。 */
    var autoPlay
        get() = videoPrefs.getBoolean("autoPlay", true)
        set(value) {
            videoPrefs.edit { putBoolean("autoPlay", value) }
        }

    /** 播放结束模式：0=顺序播放，1=循环播放，2=播完停止。默认顺序播放。 */
    var playMode: Int
        get() = videoPrefs.getInt("playMode", 0)
        set(value) {
            videoPrefs.edit { putInt("playMode", value.coerceIn(0, 2)) }
        }

    /** 当前播放会话结束时由 Activity 决定切换目录/列表或循环当前视频。 */
    var onVideoCompleted: ((VideoPlayer) -> Unit)? = null

    /**  直接全屏，需先启用自动播放 **/
    var startFull
        get() = videoPrefs.getBoolean("startFull", false)
        set(value) {
            videoPrefs.edit { putBoolean("startFull", value) }
        }

    /** 播放失败时自动重新播放，最多重试 3 次。 */
    var autoRetryEnabled
        get() = videoPrefs.getBoolean("autoRetryEnabled", true)
        set(value) {
            videoPrefs.edit { putBoolean("autoRetryEnabled", value) }
        }

    /**  长按倍速  **/
    var longPressSpeed
        get() = videoPrefs.getInt("longPressSpeed", 30)
        set(value) {
            videoPrefs.edit { putInt("longPressSpeed", value) }
        }

    /**  全屏底部进度条  **/
    var fullBottomProgressBar
        get() = videoPrefs.getBoolean("fullBottomProgressBar", true)
        set(value) {
            videoPrefs.edit { putBoolean("fullBottomProgressBar", value) }
        }

    /**  静音播放，默认不静音  **/
    var mutePlay
        get() = videoPrefs.getBoolean("mutePlay", false)
        set(value) {
            videoPrefs.edit { putBoolean("mutePlay", value) }
        }

    /** 播放时始终写入本地媒体缓存；保留只读兼容属性供旧调用点使用。 */
    val playCacheEnabled: Boolean
        get() = true

    /** 临时视频缓存自动清理模式：0=关闭，1=按时间，2=按容量。 */
    var tempCacheCleanMode: Int
        get() = videoPrefs.getInt("tempCacheCleanMode", 0).coerceIn(0, 2)
        set(value) {
            videoPrefs.edit { putInt("tempCacheCleanMode", value.coerceIn(0, 2)) }
            TempVideoCacheCleanupWorker.sync(appCtx)
        }

    var tempCacheKeepDays: Int
        get() = videoPrefs.getInt("tempCacheKeepDays", 7).let { it.takeIf { d -> d in listOf(1, 3, 5, 7, 15) } ?: 7 }
        set(value) {
            videoPrefs.edit { putInt("tempCacheKeepDays", value.coerceIn(1, 15)) }
            TempVideoCacheCleanupWorker.sync(appCtx)
        }

    var tempCacheMaxGb: Int
        get() = videoPrefs.getInt("tempCacheMaxGb", 10).let { it.takeIf { gb -> gb in listOf(5, 10, 15, 20) } ?: 10 }
        set(value) {
            videoPrefs.edit { putInt("tempCacheMaxGb", value.coerceIn(5, 20)) }
            TempVideoCacheCleanupWorker.sync(appCtx)
        }

    fun markTempVideoCacheAccess(book: Book) {
        if (book.type and BookType.notShelf == 0) return
        val key = "tempVideoCacheLastUsed_${MD5Utils.md5Encode(book.bookUrl)}"
        videoPrefs.edit { putLong(key, System.currentTimeMillis()) }
    }

    fun tempVideoCacheLastUsed(bookUrl: String, fallback: Long): Long {
        val key = "tempVideoCacheLastUsed_${MD5Utils.md5Encode(bookUrl)}"
        return videoPrefs.getLong(key, fallback)
    }

    /** 播放自动下载整集（原激进缓冲开关改义，存量 key 不变）：起播后后台下载当前整集写磁盘，退出停。 */
    var aggressiveBufferEnabled
        get() = videoPrefs.getBoolean("aggressiveBufferEnabled", false)
        set(value) {
            videoPrefs.edit { putBoolean("aggressiveBufferEnabled", value) }
            if (!value) stopAutoDownload()
        }

    /** 当前播放自动下载的章节（bookUrl to chapterIndex），退出/切集时只停它。 */
    @Volatile
    private var autoDownloadChapter: Pair<String, Int>? = null

    /**
     * 播放自动下载整集：起播拿到已解析地址后延迟几秒触发离线下载器写磁盘，
     * 不阻塞首帧、不与起播抢带宽；已完整缓存由下载器判定跳过。
     * 作品未入库（不在书架/目录未落库）时 CacheBook 查不到书，静默跳过。
     */
    private fun maybeStartAutoDownload(
        book: Book,
        chapter: BookChapter,
        playUrl: String,
        headers: Map<String, String>,
        requestId: Long,
    ) {
        if (!aggressiveBufferEnabled) return
        if (!isCurrentPlaybackRequest(requestId)) return
        if (!playUrl.isAbsUrl()) return
        val target = book.bookUrl to chapter.index
        // 切集/换作品：先停上一章自动下载（手动任务不受影响）。
        autoDownloadChapter?.takeIf { it != target }?.let {
            CacheBook.stopAuto(it.first, it.second)
        }
        autoDownloadChapter = target
        val bookCopy = book.copy()
        Coroutine.async(loadScope, IO) {
            kotlinx.coroutines.delay(3_000)
            if (!aggressiveBufferEnabled) return@async
            if (autoDownloadChapter != target) return@async
            // 书/章节须已入库下载器才成立；查不到静默跳过不打扰播放。
            if (appDb.bookDao.getBook(bookCopy.bookUrl) == null) return@async
            if (appDb.bookChapterDao.getChapter(bookCopy.bookUrl, chapter.index) == null) {
                return@async
            }
            AppLog.putDebug("[播放自动下载] 触发整集下载 chapter=${chapter.index}")
            CacheBook.startAuto(
                appCtx, bookCopy, chapter.index,
                ExoPlayerHelper.MediaRequest(playUrl, headers),
            )
        }
    }

    /** 退出播放停本章自动下载，已下分片保留；手动任务不归自动所有。 */
    private fun stopAutoDownload() {
        autoDownloadChapter?.let { CacheBook.stopAuto(it.first, it.second) }
        autoDownloadChapter = null
    }

    /**  双击快退/快进功能开关  **/
    var doubleTapSeekEnabled
        get() = videoPrefs.getBoolean("doubleTapSeekEnabled", true)
        set(value) {
            videoPrefs.edit { putBoolean("doubleTapSeekEnabled", value) }
        }

    /**  双击跳转秒数  **/
    var doubleTapSeekSeconds
        get() = videoPrefs.getInt("doubleTapSeekSeconds", 10)
        set(value) {
            videoPrefs.edit { putInt("doubleTapSeekSeconds", value) }
        }

    /**  快捷跳转按钮开关  **/
    var quickJumpButtonsEnabled
        get() = videoPrefs.getBoolean("quickJumpButtonsEnabled", false)
        set(value) {
            videoPrefs.edit { putBoolean("quickJumpButtonsEnabled", value) }
        }

    /**  快捷跳转a分钟数  **/
    var quickJumpMinutesA
        get() = videoPrefs.getInt("quickJumpMinutesA", 5)
        set(value) {
            videoPrefs.edit { putInt("quickJumpMinutesA", value) }
        }

    /**  快捷跳转b分钟数  **/
    var quickJumpMinutesB
        get() = videoPrefs.getInt("quickJumpMinutesB", 1)
        set(value) {
            videoPrefs.edit { putInt("quickJumpMinutesB", value) }
        }

    /**  左侧滑动调节亮度开关  **/
    var leftSlideBrightnessEnabled
        get() = videoPrefs.getBoolean("leftSlideBrightnessEnabled", true)
        set(value) {
            videoPrefs.edit { putBoolean("leftSlideBrightnessEnabled", value) }
        }

    /**  右侧滑动调节音量开关  **/
    var rightSlideVolumeEnabled
        get() = videoPrefs.getBoolean("rightSlideVolumeEnabled", true)
        set(value) {
            videoPrefs.edit { putBoolean("rightSlideVolumeEnabled", value) }
        }

    /** 横向滑动灵敏度：100% 保持原始 80px 触发阈值，较低数值更灵敏。 */
    var seekGestureSensitivity
        get() = videoPrefs.getInt("seekGestureSensitivity", 100).coerceIn(1, 100)
        set(value) {
            videoPrefs.edit { putInt("seekGestureSensitivity", value.coerceIn(1, 100)) }
        }

    /** 横向滑动快进/快退幅度：100% 保持原始时间映射。 */
    var seekGestureAmplitude
        get() = videoPrefs.getInt("seekGestureAmplitude", 100).coerceIn(1, 100)
        set(value) {
            videoPrefs.edit { putInt("seekGestureAmplitude", value.coerceIn(1, 100)) }
        }

    /**  跳过片头片尾开关  **/
    var skipIntroOutroEnabled
        get() = videoPrefs.getBoolean("skipIntroOutroEnabled", false)
        set(value) {
            videoPrefs.edit { putBoolean("skipIntroOutroEnabled", value) }
        }

    /**  跳过片头秒数  **/
    var skipIntroSeconds
        get() = videoPrefs.getInt("skipIntroSeconds", 30)
        set(value) {
            videoPrefs.edit { putInt("skipIntroSeconds", value) }
        }

    /**  跳过片尾秒数  **/
    var skipOutroSeconds
        get() = videoPrefs.getInt("skipOutroSeconds", 30)
        set(value) {
            videoPrefs.edit { putInt("skipOutroSeconds", value) }
        }

    /**  弹幕滚动速度  **/
    var danmakuSpeed = 1.2f

    /**  锁屏  **/
    var lockCurScreen = false

    /**  竖屏视频  **/
    var isPortraitVideo = false

    val videoManager by lazy { ExoVideoManager() }

    // 定时关闭属于播放会话状态，放在 VideoPlay 单例中，切换全屏/小窗时继续有效。
    private val sleepTimerHandler = Handler(Looper.getMainLooper())
    private var sleepTimerRunnable: Runnable? = null
    var sleepTimerMinutes: Int = 0
        private set

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        // 钳制上限，避免 minutes * 60_000L 溢出后定时立即/永不触发。
        val safeMinutes = minutes.coerceAtMost(24 * 60)
        sleepTimerMinutes = safeMinutes
        sleepTimerRunnable = Runnable {
            videoManager.listener()?.onVideoPause()
            appCtx.toastOnUi("定时结束，已暂停播放")
            sleepTimerRunnable = null
            sleepTimerMinutes = 0
        }.also { sleepTimerHandler.postDelayed(it, safeMinutes * 60_000L) }
        appCtx.toastOnUi("已设置 $safeMinutes 分钟后停止播放")
    }

    fun cancelSleepTimer() {
        sleepTimerRunnable?.let(sleepTimerHandler::removeCallbacks)
        sleepTimerRunnable = null
        sleepTimerMinutes = 0
    }

    /**
     * 切集通常发生在 GSY 的 onAutoCompletion 回调内。
     * 先让 GSY 完成旧播放状态收尾，再启动新媒体，避免全屏播放器停留在 AUTO_COMPLETE/PAUSE 状态。
     */
    private fun startPlayLogicAfterSetup(
        activePlayer: GSYBaseVideoPlayer,
        requestId: Long,
    ) {
        // 必须启动 setUp() 使用的同一个实例。全屏期间重新通过根播放器查找，
        // 可能拿到普通/全屏的另一个克隆实例，导致音频启动但当前画面 Surface 未绑定。
        if (isCurrentPlaybackRequest(requestId)) {
            // 调用方已在主线程完成 setUp；同一调用栈启动，避免延迟一帧期间全屏实例被替换。
            activePlayer.startPlayLogic()
        }
    }

    /**
     * 根据 URL 设置播放器的 overrideExtension，确保 ExoPlayer 能正确识别流媒体类型
     *
     * 当 URL 的 path 部分没有明确的文件扩展名（如 API 接口 URL），但实际返回的是 HLS(m3u8)/DASH(mpd) 流时，
     * ExoSourceManager 会通过 Util.inferContentType(Uri) 从 path 扩展名推断类型，导致识别失败，
     * 这里用 [ExoPlayerHelper.mediaExtensionOfUrl] 显式指定。
     *
     * 判定与缓存侧共用同一个口径：两侧对"这条地址是什么流"必须一致，否则会出现
     * "按普通文件缓存、按 HLS 播放"（缓存里只有播放列表、切片没下过）这种看不了的情况。
     */
    private fun applyOverrideExtension(player: GSYBaseVideoPlayer, url: String?) {
        if (url.isNullOrBlank()) return
        player.setOverrideExtension(mediaExtensionOfUrl(url))
    }
    @Volatile private var isLoading = false

    /** 正文解析/媒体初始化进行中；悬浮窗、画质切换等入口据此避免与在途请求竞态。 */
    val isPlaybackLoading: Boolean get() = isLoading
    private val loadScope = CoroutineScope(SupervisorJob() + IO)
    /** 每次切换播放目标都会递增；旧请求即使晚返回也不得覆盖当前视频。 */
    private val playbackGeneration = AtomicLong(0L)
    private fun isCurrentPlaybackRequest(requestId: Long): Boolean =
        playbackGeneration.get() == requestId

    private fun finishPlaybackRequest(requestId: Long) {
        if (isCurrentPlaybackRequest(requestId)) isLoading = false
    }
    data class ExternalVideoQuality(
        val label: String,
        val url: String,
        val headers: Map<String, String>,
    )

    /** 由正文规则传入的独立清晰度地址；空列表时使用 ExoPlayer 内部轨道切换。 */
    var externalVideoQualities: List<ExternalVideoQuality> = emptyList()
        private set
    private var currentExternalQualityLabel: String? = null
    private var pendingExternalQuality: ExternalVideoQuality? = null
    private var pendingResourceUrl: String? = null
    private var pendingResourceChapter: BookChapter? = null
    private var pendingResourceGeneration: Long = 0L

    /** 缓存先播（完整/部分）后台重解析拿到的新地址：旧地址播到未缓存处失效时切它续播。 */
    private data class CacheFirstFresh(
        val bookUrl: String,
        val chapterUrl: String,
        val url: String,
        val headers: Map<String, String>,
        val qualities: List<ExternalVideoQuality>,
    )

    @Volatile private var cacheFirstFresh: CacheFirstFresh? = null
    /** 当前这次起播是否走缓存先播（bookUrl+章节 url），出错时标记不再用旧地址重试。 */
    @Volatile private var cacheFirstKey: String? = null
    /** 已因旧地址失效失败过的缓存先播章节：重试改用新地址或重跑规则，不再旧地址打转。 */
    @Volatile private var cacheFirstFailedKey: String? = null

    private fun cacheFirstKeyOf(book: Book, chapter: BookChapter) =
        "${book.bookUrl}\n${chapter.url}"

    /** 后台新地址是否已就绪（播放器出错重试据此缩短等待、直接切新地址）。 */
    fun cacheFirstFreshReady(): Boolean {
        val fresh = cacheFirstFresh ?: return false
        val currentBook = book ?: return false
        val currentChapter = chapter ?: return false
        return fresh.bookUrl == currentBook.bookUrl && fresh.chapterUrl == currentChapter.url
    }

    /** 当前书籍章节对应的稳定缓存身份；具体清晰度由分片 URL 区分。 */
    var currentVideoCacheIdentity: String? = null
        private set

    fun videoCacheIdentity(
        book: Book,
        chapter: BookChapter,
    ): String {
        // 清晰度由媒体资源路径区分，不参与章节身份。
        // 缓存身份严格由书源 + 书籍 + 章节永久编号组成，不再依赖会变化的章节 URL。
        val chapterId = chapter.stableId.takeIf { it > 0L } ?: if (appDb.bookDao.has(book.bookUrl)) {
            appDb.chapterIdentityDao.getOrAssign(book.bookUrl, chapter.url).also {
                chapter.stableId = it
            }
        } else {
            // 未加入书架的临时播放没有可持久化的 Book 外键，使用 URL 派生临时编号。
            MD5Utils.md5Encode(chapter.url).take(15).toLong(16)
        }
        val stableChapterId = chapterId.toString().padStart(5, '0')
        // 身份不含域名：换线路后 bookUrl/origin 域名变化，若把完整 URL 算进身份，
        // scoped 缓存 key 前缀随之改变，之前缓存的分片全部变孤儿、判定不到也播不了。
        // 只取源名 + bookUrl 路径（视频 ID 在路径里）+ 章节永久编号，换线路不变；
        // 旧身份的缓存由 ExoPlayerHelper 按 key 后缀别名解析找回。
        val bookPath = runCatching {
            Uri.parse(book.bookUrl).encodedPath.orEmpty()
        }.getOrDefault(book.bookUrl)
        val stableVideoId = MD5Utils.md5Encode(
            "${book.originName}\n$bookPath\n$stableChapterId",
        )
        val videoIdentity = "video-$stableVideoId"
        return videoIdentity
    }

    var videoUrl: String? = null // 播放链接
    private var currentMediaHeaders: Map<String, String> = emptyMap()
    var singleUrl = false
    var videoTitle: String? = null
    var source: BaseSource? = null
    var book: Book? = null
    var toc: List<BookChapter>? = null
    var chapter: BookChapter? = null
    var volumes = arrayListOf<BookChapter>()
    var episodes: List<BookChapter>? = null

    /**  在当前episodes中的位置  **/
    var chapterInVolumeIndex = 0

    /**  卷章节-> 线路或者季  **/
    var durVolumeIndex = 0

    /**  当前卷  **/
    var durVolume: BookChapter? = null

    /**  本集的进度  **/
    var durChapterPos = 0
    var inBookshelf = true

    /**  订阅收藏  **/
    var rssStar: RssStar? = null

    /**  订阅历史记录,收藏优先  **/
    var rssRecord: RssReadRecord? = null

    /**  弹幕相关  **/
    var danmakuFile: File? = null
    var danmakuStr: String? = null
    var danmakuShow = true

    /**  画面比例，取值见 VideoPlayer.ASPECT_*  **/
    var videoAspect = VideoPlayer.ASPECT_AUTO

    /**  画面大小缩放倍率，1.0 为原始大小  **/
    var videoScale = 1f

    /**
     * 标记阅读开始，开启阅读会话
     */
    fun markReadStart() {
        if (!AppConfig.enableReadRecord || book == null) return
        val book = book ?: return
        ReadSessionRecorder.onReadStart(
            deviceId = AppConst.androidId,
            bookName = book.name,
            bookAuthor = book.author,
            chapterTitle = book.durChapterTitle.orEmpty(),
        )
    }

    /**
     * 阅读暂停/退出：以当前章节名收口并落库当前会话
     */
    fun flushReadTime() {
        if (!AppConfig.enableReadRecord || book == null) return
        val book = book ?: return
        ReadSessionRecorder.onReadTick(
            deviceId = AppConst.androidId,
            bookName = book.name,
            bookAuthor = book.author,
            chapterTitle = book.durChapterTitle.orEmpty(),
        )
        ReadSessionRecorder.flush()
    }

    /** 在主线程的资源绑定阶段重新解析当前可见播放器；无 Activity 场景回退到调用方实例。 */
    private fun resolveActivePlayer(player: GSYBaseVideoPlayer): GSYBaseVideoPlayer {
        val activity = CommonUtil.scanForActivity(player.context) as? VideoPlayerActivity
        return activity?.getActiveVideoPlayer() ?: player.getCurrentPlayer()
    }

    /**
     * 开始播放
     */
    fun startPlay(player: StandardGSYVideoPlayer, startPosition: Long? = null, forcePlay: Boolean = false) {
        // 单独保存可空 source：普通直链没有书源，也必须能走 singleUrl 播放分支。
        val sourceForSingleUrl = source
        val requestBook = book
        val requestTitle = videoTitle
        val requestId = playbackGeneration.incrementAndGet()
        val startPlayAt = System.currentTimeMillis()
        isLoading = true
        val shouldAutoPlay = autoPlay || forcePlay
        currentVideoCacheIdentity = null
        externalVideoQualities = emptyList()
        currentExternalQualityLabel = null
        pendingExternalQuality = null
        pendingResourceUrl = null
        pendingResourceChapter = null
        pendingResourceGeneration = 0L
        danmakuStr = null
        danmakuFile = null
        // 播放器可能在异步解析期间发生全屏克隆切换；实际 setUp 前必须重新从 Activity 根实例解析。
        val requestedStartPosition = startPosition
            ?: durChapterPos.takeIf { it > 0 }?.toLong()
        if (singleUrl) {
            val mUrl = videoUrl ?: run {
                finishPlaybackRequest(requestId)
                return
            }
            Coroutine.async(loadScope, IO) {
                if (!isCurrentPlaybackRequest(requestId)) return@async
                // 普通直链续播位置只存 CacheManager，key 为完整 URL 的 MD5，避免长 URL/签名参数进 key。
                val cachedPosition = CacheManager.getLong(
                    VIDEO_POS_NAME + MD5Utils.md5Encode(mUrl)
                )
                val analyzeUrl = sourceForSingleUrl?.let { source ->
                    AnalyzeUrl(
                        mUrl,
                        source = source,
                        ruleData = requestBook,
                        chapter = null,
                    )
                }
                withContext(Main) {
                    if (!isCurrentPlaybackRequest(requestId)) return@withContext
                    inBookshelf = true
                    pendingResourceGeneration = requestId
                    val activePlayer = resolveActivePlayer(player)
                    activePlayer.seekOnStart = requestedStartPosition ?: cachedPosition ?: 0L
                    activePlayer.mapHeadData = analyzeUrl?.getHeaderMapWithCookie() ?: HashMap()
                    val url = analyzeUrl?.url ?: mUrl
                    applyOverrideExtension(activePlayer, url)
                    val setupSuccess = activePlayer.setUp(url, false, File(appCtx.externalCache, "exoplayer"), requestTitle)
                    if (!setupSuccess) {
                        finishPlaybackRequest(requestId)
                        appCtx.toastOnUi("视频资源初始化失败")
                        return@withContext
                    }
                    if (shouldAutoPlay) {
                        startPlayLogicAfterSetup(activePlayer, requestId)
                    }
                }
            }.onError {
                finishPlaybackRequest(requestId)
                if (!isCurrentPlaybackRequest(requestId)) return@onError
                AppLog.put("加载视频链接失败", it, true)
                appCtx.toastOnUi("加载视频链接失败：${it.localizedMessage ?: "未知错误"}")
            }
            return
        }
        val requestSource = sourceForSingleUrl ?: run {
            finishPlaybackRequest(requestId)
            appCtx.toastOnUi("未找到源")
            return
        }
        (source as? RssSource)?.let { s ->
            val rssArticle = rssStar?.toRssArticle() ?: rssRecord?.toRssArticle()
            if (rssArticle == null) {
                finishPlaybackRequest(requestId)
                appCtx.toastOnUi("未找到订阅文章")
                return
            }
            val ruleContent = s.ruleContent
            if (ruleContent.isNullOrBlank()) {
                Coroutine.async(loadScope, IO) {
                    if (!isCurrentPlaybackRequest(requestId)) return@async
                    val mUrl = rssArticle.link
                    val analyzeUrl = AnalyzeUrl(
                        mUrl,
                        source = s,
                        ruleData = rssArticle,
                    )
                    withContext(Main) {
                        if (!isCurrentPlaybackRequest(requestId)) return@withContext
                        videoUrl = mUrl
                        pendingResourceGeneration = requestId
                        val activePlayer = resolveActivePlayer(player)
                        activePlayer.seekOnStart = requestedStartPosition ?: 0L
                        activePlayer.mapHeadData = analyzeUrl.getHeaderMapWithCookie()
                        applyOverrideExtension(activePlayer, analyzeUrl.url)
                        val setupSuccess = activePlayer.setUp(
                            analyzeUrl.url,
                            false,
                            File(appCtx.externalCache, "exoplayer"),
                            rssArticle.title,
                        )
                        if (!setupSuccess) {
                            finishPlaybackRequest(requestId)
                            appCtx.toastOnUi("订阅视频资源初始化失败")
                            return@withContext
                        }
                        if (shouldAutoPlay) {
                            startPlayLogicAfterSetup(activePlayer, requestId)
                        }
                    }
                }.onError {
                    finishPlaybackRequest(requestId)
                    if (!isCurrentPlaybackRequest(requestId)) return@onError
                    AppLog.put("加载订阅源视频链接失败", it, true)
                    appCtx.toastOnUi("加载订阅源视频失败：${it.localizedMessage ?: "未知错误"}")
                }
            } else {
                Rss.getContent(loadScope, rssArticle, ruleContent, s)
                    .onSuccess(IO) { content ->
                        if (!isCurrentPlaybackRequest(requestId)) return@onSuccess
                        val content = content.trim()
                        if (!isCurrentPlaybackRequest(requestId)) return@onSuccess
                        val mUrl = if (content.isEmpty()) {
                            throw ContentEmptyException("正文为空")
                        } else if (content.startsWith("<")) { // 当作mpd文本
                            val name = MD5Utils.md5Encode(content) + ".mpd"
                            val file = FileUtils.createFileIfNotExist(videoTempFile, name)
                            file.writeText(content)
                            Uri.fromFile(file).toString()
                        } else {
                            NetworkUtils.getAbsoluteURL(rssArticle.link, content)
                        }
                        val analyzeUrl = AnalyzeUrl(
                            mUrl,
                            source = s,
                            ruleData = rssArticle,
                        )
                        val playUrl = analyzeUrl.url
                        withContext(Main) {
                            if (!isCurrentPlaybackRequest(requestId)) return@withContext
                            videoUrl = mUrl
                            pendingResourceGeneration = requestId
                            val activePlayer = resolveActivePlayer(player)
                            activePlayer.seekOnStart = requestedStartPosition ?: 0L
                            activePlayer.mapHeadData = analyzeUrl.getHeaderMapWithCookie()
                            applyOverrideExtension(activePlayer, playUrl)
                            val setupSuccess = activePlayer.setUp(playUrl, false, File(appCtx.externalCache, "exoplayer"), rssArticle.title)
                            if (!setupSuccess) {
                                finishPlaybackRequest(requestId)
                                appCtx.toastOnUi("订阅视频资源初始化失败")
                                return@withContext
                            }
                            if (shouldAutoPlay) {
                                startPlayLogicAfterSetup(activePlayer, requestId)
                            }
                        }
                    }.onError {
                        finishPlaybackRequest(requestId)
                        if (!isCurrentPlaybackRequest(requestId)) return@onError
                        AppLog.put("加载订阅源为链接的正文失败", it, true)
                        appCtx.toastOnUi("获取订阅视频地址失败：${it.localizedMessage ?: "未知错误"}")
                    }
            }
            return
        }
        val book = book
        if (book == null) {
            finishPlaybackRequest(requestId)
            appCtx.toastOnUi("未找到书籍")
            return
        }
        markTempVideoCacheAccess(book)
        chapter = if (episodes.isNullOrEmpty()) {
            // 没有卷目录，那么卷就是播放的章节（适合电影类，没有剧集，全是线路卷章节，如果全是章节没有卷的写法，播放完后会继续下一个线路重复播放）
            val durVolume = durVolume
            when {
                durVolume == null -> null
                durVolume.title.isNotBlank() && durVolume.url.startsWith(durVolume.title) -> null // 卷章节没获取到链接（链接以标题开头）则返回null；标题为空时不能误判
                else -> durVolume
            }
        } else {
            // 优先获取当前索引的剧集，如果不存在则尝试获取第一个剧集
            episodes?.getOrNull(chapterInVolumeIndex) ?: run {
                chapterInVolumeIndex = 0
                episodes?.getOrNull(chapterInVolumeIndex)
            }
        }
        val chapter = chapter
        if (chapter == null) {
            finishPlaybackRequest(requestId)
            appCtx.toastOnUi("未找到章节")
            return
        }
        val bookSource = requestSource as? BookSource ?: run {
            finishPlaybackRequest(requestId)
            appCtx.toastOnUi("当前源不支持书籍视频播放")
            return
        }
        // 缓存先播：完整缓存或任意可用本地分片（部分缓存不限比例）都先用旧地址
        // 起播本地分片，不等正文规则；规则后台跑拿新地址更新记录与清单、不打断
        // 播放，播到未缓存处旧地址失效时出错重试直接切新地址续播（见
        // onVideoPlaybackError 与下方 fresh 分支）。无分片走正文解析，
        // 解析失败仍用记录地址兜底（见 onError）。
        val chapterKey = cacheFirstKeyOf(book, chapter)
        // 上次缓存先播已因旧地址失效失败、且后台新地址已就绪：直接切新地址，
        // 不再用旧地址打转、也不必重跑一遍规则。
        val freshReady = cacheFirstFresh?.takeIf {
            cacheFirstFailedKey == chapterKey &&
                it.bookUrl == book.bookUrl && it.chapterUrl == chapter.url
        }
        if (freshReady != null) {
            cacheFirstKey = null
            videoUrl = freshReady.url
            if (freshReady.qualities.isNotEmpty()) {
                externalVideoQualities = freshReady.qualities
                pendingExternalQuality = freshReady.qualities.first()
            }
            pendingResourceUrl = freshReady.url.takeIf { it.isAbsUrl() }
            pendingResourceChapter = chapter.takeIf { pendingResourceUrl != null }
            when (val danmaku = chapter.getDanmaku()) {
                is String -> danmakuStr = danmaku
                is File -> danmakuFile = danmaku
            }
            AppLog.putDebug("[播放启动] 缓存先播旧地址失效，切后台新地址续播")
            Coroutine.async(loadScope, IO) {
                if (!isCurrentPlaybackRequest(requestId)) return@async
                playVideo(player, book, freshReady.url, chapter, requestedStartPosition, freshReady.headers, shouldAutoPlay, requestId, startPlayAt, autoDownload = true)
            }.onError {
                finishPlaybackRequest(requestId)
                if (isCurrentPlaybackRequest(requestId)) {
                    AppLog.put("切换新播放地址失败", it, true)
                    appCtx.toastOnUi("切换新播放地址失败：${it.localizedMessage ?: "未知错误"}")
                }
            }
            return
        }
        val completeUrl = CacheManifestHelper.cachedMediaUrl(book, chapter)
            ?: CacheManifestHelper.recoverLegacyMediaUrl(book)
        // 旧地址已失败过且新地址还没回来：不再部分先播，落到下方重跑规则兜底。
        val partialUrl = if (completeUrl == null && cacheFirstFailedKey != chapterKey) {
            CacheManifestHelper.partialMediaUrl(book, chapter)
        } else null
        val cachedUrl = completeUrl ?: partialUrl
        AppLog.putDebug(
            "[播放启动] prepare=${System.currentTimeMillis() - startPlayAt}ms " +
                "cached=${completeUrl != null} partial=${partialUrl != null}"
        )
        if (cachedUrl == null) {
            // 判定失败原因一并打日志：候选来源/清单/缓存 key 命中情况，
            // 否则真机只看到 cached=false partial=false，无从定位卡在哪一环。
            AppLog.putDebug(
                "[视频缓存] 判定失败 ${CacheManifestHelper.cacheDiagnostic(book, chapter)}"
            )
        }
        if (cachedUrl != null) {
            cacheFirstKey = chapterKey
            videoUrl = cachedUrl
            when (val danmaku = chapter.getDanmaku()) {
                is String -> danmakuStr = danmaku
                is File -> danmakuFile = danmaku
            }
            Coroutine.async(loadScope, IO) {
                val cachedHeaders = runCatching {
                    AnalyzeUrl(cachedUrl, source = bookSource, ruleData = book, chapter = chapter)
                        .getHeaderMapWithCookie()
                }.getOrDefault(emptyMap())
                if (!isCurrentPlaybackRequest(requestId)) return@async
                playVideo(player, book, cachedUrl, chapter, requestedStartPosition, cachedHeaders, shouldAutoPlay, requestId, startPlayAt, refreshPlaylist = false)
            }.onError {
                finishPlaybackRequest(requestId)
                if (isCurrentPlaybackRequest(requestId)) {
                    AppLog.put("使用已有视频缓存地址失败", it, true)
                    appCtx.toastOnUi("使用已有视频缓存地址失败：${it.localizedMessage ?: "未知错误"}")
                }
            }
            // 后台重解析：更新章节资源记录与清单，并把新地址存好供旧地址
            // 失效时切换；不切换正在播的地址、不打断本地分片播放。
            val bgChapter = chapter.copy()
            val bgBook = book.copy()
            Coroutine.async(loadScope, IO) {
                val t0 = System.currentTimeMillis()
                runCatching {
                    val content = WebBook.getContentAwait(bookSource, bgBook, bgChapter).trim()
                    val qualitySources = parseExternalVideoQualities(content)?.map { quality ->
                        val qualityAnalyze = AnalyzeUrl(
                            quality.url, source = bookSource, ruleData = bgBook, chapter = bgChapter,
                        )
                        ExternalVideoQuality(
                            quality.label,
                            qualityAnalyze.url,
                            qualityAnalyze.getHeaderMapWithCookie().toMutableMap()
                                .apply { putAll(quality.headers) },
                        )
                    }
                    val fresh = qualitySources?.firstOrNull()?.url
                        ?: content.takeIf { it.isNotBlank() && !it.startsWith("<") }
                    if (!fresh.isNullOrBlank()) {
                        val freshAnalyze = AnalyzeUrl(fresh, source = bookSource, ruleData = bgBook, chapter = bgChapter)
                        val freshUrl = qualitySources?.firstOrNull()?.url ?: freshAnalyze.url
                        if (freshUrl.isAbsUrl()) {
                            val freshHeaders = qualitySources?.firstOrNull()?.headers
                                ?: runCatching { freshAnalyze.getHeaderMapWithCookie() }
                                    .getOrDefault(emptyMap())
                            cacheFirstFresh = CacheFirstFresh(
                                bookUrl = bgBook.bookUrl,
                                chapterUrl = bgChapter.url,
                                url = freshUrl,
                                headers = freshHeaders,
                                qualities = qualitySources.orEmpty(),
                            )
                            // 部分缓存先播等新地址就绪再自动下载；完整缓存下载器会判定跳过。
                            maybeStartAutoDownload(
                                bgBook, bgChapter, freshUrl, freshHeaders, requestId
                            )
                            if (freshUrl != cachedUrl) {
                                appDb.bookChapterDao.upResourceUrl(bgChapter.bookUrl, bgChapter.url, freshUrl)
                                ExoPlayerHelper.refreshPlaylistCache(
                                    freshUrl, freshHeaders,
                                    ExoPlayerHelper.videoBookCacheDir(bgBook),
                                    videoCacheIdentity(bgBook, bgChapter),
                                )
                            }
                        }
                    }
                }
                AppLog.putDebug("[播放启动] 后台重解析=${System.currentTimeMillis() - t0}ms")
            }
            return
        }
        cacheFirstKey = null
        val getContentAt = System.currentTimeMillis()
        WebBook.getContent(loadScope, bookSource, book, chapter)
            .onSuccess(IO) { content ->
                AppLog.putDebug("[播放启动] getContent=${System.currentTimeMillis() - getContentAt}ms")
                if (!isCurrentPlaybackRequest(requestId)) return@onSuccess
                val content = content.trim()
                val parsedQualitySources = parseExternalVideoQualities(content)
                val qualitySources = parsedQualitySources?.map { quality ->
                    val qualityAnalyze = AnalyzeUrl(
                        quality.url,
                        source = bookSource,
                        ruleData = book,
                        chapter = chapter,
                    )
                    ExternalVideoQuality(
                        quality.label,
                        qualityAnalyze.url,
                        qualityAnalyze.getHeaderMapWithCookie().toMutableMap().apply { putAll(quality.headers) },
                    )
                }
                val mUrl = when {
                    qualitySources != null -> qualitySources.first().url
                    content.isEmpty() -> throw ContentEmptyException("正文为空")
                    content.startsWith("<") -> {
                        val name = MD5Utils.md5Encode(content) + ".mpd"
                        val file = FileUtils.createFileIfNotExist(videoTempFile, name)
                        file.writeText(content)
                        Uri.fromFile(file).toString()
                    }
                    else -> content
                }
                val analyzeUrl = AnalyzeUrl(
                    mUrl,
                    source = bookSource,
                    ruleData = book,
                    chapter = chapter,
                )
                val playUrl = analyzeUrl.url
                val playHeaders = analyzeUrl.getHeaderMapWithCookie().toMutableMap().apply {
                    qualitySources?.firstOrNull()?.headers?.let { putAll(it) }
                }
                if (!isCurrentPlaybackRequest(requestId)) return@onSuccess
                // 只有当前请求才能修改全局播放状态，避免旧请求晚返回时覆盖新视频。
                if (qualitySources != null) {
                    externalVideoQualities = qualitySources
                    pendingExternalQuality = qualitySources.first()
                }
                videoUrl = mUrl
                when (val danmaku = chapter.getDanmaku()) {
                    is String -> danmakuStr = danmaku
                    is File -> danmakuFile = danmaku
                }
                // 资源地址与清晰度状态延迟到播放器 onPrepared 后提交；
                // 解析成功但 MediaSource 无法准备时，不把无效地址写进章节缓存记录。
                pendingResourceUrl = playUrl.takeIf { it.isAbsUrl() }
                pendingResourceChapter = chapter.takeIf { pendingResourceUrl != null }
                pendingResourceGeneration = requestId
                playVideo(player, book, playUrl, chapter, requestedStartPosition, playHeaders, shouldAutoPlay, requestId, startPlayAt, autoDownload = true)
            }.onError { error ->
                if (!isCurrentPlaybackRequest(requestId)) return@onError
                // 最新地址解析失败时，已有缓存仍可作为兜底；缓存缺失部分可能因旧签名失效而无法回源。
                // cachedUrl 非空时前面已直接起播不会走到这里，兜底要用章节记录的
                // 地址（边播缓存完但完整判定未过时，记录地址仍能命中本地分片离线播）。
                val fallbackUrl = cachedUrl
                    ?: CacheManifestHelper.recordedMediaUrl(book, chapter)
                if (fallbackUrl != null) {
                    val cachedUrl = fallbackUrl
                    AppLog.put("获取最新资源链接出错，尝试使用已有缓存地址\n$error", error, true)
                    // 与原缓存直播一致地恢复 videoUrl/弹幕，避免残留上一集状态；
                    // pendingResource* 保持 startPlay 时的清空状态：兜底的是旧地址，
                    // onPrepared 不应把它当新解析结果写回章节 resourceUrl/清晰度。
                    videoUrl = cachedUrl
                    when (val danmaku = chapter.getDanmaku()) {
                        is String -> danmakuStr = danmaku
                        is File -> danmakuFile = danmaku
                    }
                    Coroutine.async(loadScope, IO) {
                        val cachedHeaders = runCatching {
                            AnalyzeUrl(
                                cachedUrl,
                                source = bookSource,
                                ruleData = book,
                                chapter = chapter,
                            ).getHeaderMapWithCookie()
                        }.getOrDefault(emptyMap())
                        if (!isCurrentPlaybackRequest(requestId)) return@async
                        playVideo(player, book, cachedUrl, chapter, requestedStartPosition, cachedHeaders, shouldAutoPlay, requestId)
                    }.onError {
                        finishPlaybackRequest(requestId)
                        if (!isCurrentPlaybackRequest(requestId)) return@onError
                        AppLog.put("使用已有视频缓存地址失败", it, true)
                        appCtx.toastOnUi("使用已有视频缓存地址失败：${it.localizedMessage ?: "未知错误"}")
                    }
                } else {
                    AppLog.put("获取最新资源链接出错且无缓存地址可用\n$error", error, true)
                    finishPlaybackRequest(requestId)
                    appCtx.toastOnUi("获取视频播放地址失败：${error.localizedMessage ?: "未知错误"}")
                }
            }
    }

    /**
     * 识别正文规则输出的多清晰度数据。
     * 约定格式：LEGADO_VIDEO_QUALITY_V1:{ "sources":[{"label":"1080P","url":"https://...","headers":{"Referer":"...","User-Agent":"..."}}] }
     */
    private fun parseExternalVideoQualities(content: String): List<ExternalVideoQuality>? {
        val prefix = "LEGADO_VIDEO_QUALITY_V1:"
        if (!content.startsWith(prefix)) return null
        val root = JSONObject(content.substring(prefix.length))
        // 已带协议前缀却没有 sources：是坏数据，不能把整段协议串当播放地址。
        val array = root.optJSONArray("sources") ?: throw ContentEmptyException("清晰度数据为空")
        val result = mutableListOf<ExternalVideoQuality>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val label = item.optString("label").trim()
            val url = item.optString("url").trim()
            if (label.isEmpty() || !url.startsWith("http", true)) continue
            val headersJson = item.optJSONObject("headers")
            val headers = linkedMapOf<String, String>()
            if (headersJson != null) {
                val keys = headersJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = headersJson.optString(key)
                    if (value.isNotEmpty()) headers[key] = value
                }
            }
            result.add(ExternalVideoQuality(label, url, headers))
        }
        return result.distinctBy { it.label }.takeIf { it.isNotEmpty() }
            ?: throw ContentEmptyException("清晰度数据为空")
    }

    /** MediaSource 已成功准备后，才提交清晰度标签与章节实际资源地址。 */
    fun onVideoPrepared() {
        val generation = playbackGeneration.get()
        if (pendingResourceGeneration != generation) return
        // 切新地址已成功准备：清掉失败标记，下次打开仍可部分缓存先播。
        if (cacheFirstFresh != null && videoUrl == cacheFirstFresh?.url) {
            cacheFirstFailedKey = null
        }
        pendingExternalQuality?.let { currentExternalQualityLabel = it.label }
        val targetChapter = pendingResourceChapter
        val targetUrl = pendingResourceUrl
        if (targetChapter != null && !targetUrl.isNullOrBlank() &&
            targetChapter.resourceUrl != targetUrl
        ) {
            targetChapter.resourceUrl = targetUrl
            Coroutine.async(loadScope, IO) {
                // 已 prepared 的地址对该章节恒有效；用户快速切集时也不能丢弃落库，
                // 写入按 bookUrl+章节 url 定位，不会污染新章节。
                appDb.bookChapterDao.upResourceUrl(
                    targetChapter.bookUrl,
                    targetChapter.url,
                    targetUrl,
                )
            }.onError {
                AppLog.put("保存视频实际资源地址失败", it, true)
            }
        }
        pendingExternalQuality = null
        pendingResourceUrl = null
        pendingResourceChapter = null
        finishPlaybackRequest(generation)
    }

    /** 新媒体准备失败时丢弃尚未提交的资源/清晰度状态。 */
    fun onVideoPlaybackError() {
        // 缓存先播播到未缓存处旧地址失效：标记该章，重试时切后台新地址
        // （未就绪则重跑规则），不再用旧地址反复起播。进度由播放器
        // saveRead 落 durChapterPos、重试带位置续播，不丢。
        cacheFirstKey?.let { cacheFirstFailedKey = it }
        if (pendingResourceGeneration != playbackGeneration.get()) return
        pendingExternalQuality = null
        pendingResourceUrl = null
        pendingResourceChapter = null
        finishPlaybackRequest(playbackGeneration.get())
    }

    /** 获取弹窗需要展示的清晰度；独立 URL 优先于当前 HLS manifest 内部轨道。 */
    fun getVideoQualityOptions(): List<VideoQualityOption> {
        if (externalVideoQualities.isNotEmpty()) {
            return externalVideoQualities.map {
                VideoQualityOption(
                    label = it.label,
                    selected = it.label == currentExternalQualityLabel,
                    externalUrl = it.url,
                    externalHeaders = it.headers,
                )
            }
        }
        return videoManager.getVideoQualityOptions()
    }

    /**
     * 切换到正文规则提供的独立清晰度地址，并尽量恢复原播放位置与播放/暂停状态。
     * @return 是否已成功发起切换；失败时调用方不要再提示"已切换"。
     */
    fun selectVideoQuality(playerView: StandardGSYVideoPlayer, option: VideoQualityOption): Boolean {
        val externalUrl = option.externalUrl
        if (externalUrl.isNullOrBlank()) {
            playbackGeneration.incrementAndGet()
            pendingExternalQuality = null
            pendingResourceUrl = null
            pendingResourceChapter = null
            // generation 已递增使在途解析失效，必须同步清掉 loading/pending 代次，
            // 否则 isLoading 永远为 true，releaseAllVideos 不再重置会话状态。
            pendingResourceGeneration = 0L
            isLoading = false
            videoManager.selectVideoQuality(option)
            return true
        }
        // 同一地址可能对应多个标签，按标签+地址匹配，避免提交错误的清晰度标签。
        val target = externalVideoQualities.firstOrNull {
            it.url == externalUrl && it.label == option.label
        } ?: externalVideoQualities.firstOrNull { it.url == externalUrl } ?: return false
        val requestId = playbackGeneration.incrementAndGet()
        val player = playerView.getCurrentPlayer()
        val position = videoManager.currentPosition.coerceAtLeast(0).toLong()
        // 保留切换前的播放/暂停状态，不能用 autoPlay 偏好代替：
        // 手动播放后切画质不应停住，手动暂停后切画质不应自动续播。
        val wasPlaying = player.currentState == GSYVideoPlayer.CURRENT_STATE_PLAYING ||
            player.currentState == GSYVideoPlayer.CURRENT_STATE_PLAYING_BUFFERING_START
        val previousVideoUrl = videoUrl
        val previousHeaders = currentMediaHeaders
        videoUrl = target.url
        pendingExternalQuality = target
        pendingResourceUrl = target.url.takeIf { it.isAbsUrl() }
        pendingResourceChapter = chapter?.takeIf { pendingResourceUrl != null }
        pendingResourceGeneration = requestId
        isLoading = true
        currentVideoCacheIdentity = chapter?.let {
            book?.let { currentBook -> videoCacheIdentity(currentBook, it) }
        }
        player.seekOnStart = position
        player.mapHeadData = target.headers.toMutableMap()
        applyOverrideExtension(player, target.url)
        val cacheDir = book?.let { ExoPlayerHelper.videoBookCacheDir(it) }
            ?: File(appCtx.externalCache, "exoplayer")
        val setupSuccess = player.setUp(target.url, false, cacheDir, chapter?.title ?: videoTitle)
        if (!setupSuccess) {
            // 初始化失败时恢复旧地址/请求头，避免复制链接、重试等入口指向未生效的画质。
            videoUrl = previousVideoUrl
            currentMediaHeaders = previousHeaders
            onVideoPlaybackError()
            appCtx.toastOnUi("清晰度切换失败，无法初始化视频资源")
            return false
        }
        currentMediaHeaders = target.headers
        // 切画质后自动下载跟随新画质地址：先停旧画质自动任务再触发（手动任务不受影响）。
        stopAutoDownload()
        book?.let { currentBook ->
            chapter?.let { currentChapter ->
                maybeStartAutoDownload(
                    currentBook, currentChapter, target.url, target.headers, requestId
                )
            }
        }
        val qualityIdentity = currentVideoCacheIdentity
        Coroutine.async(loadScope, IO) {
            ExoPlayerHelper.refreshPlaylistCache(target.url, target.headers, cacheDir, qualityIdentity)
        }
        if (wasPlaying) startPlayLogicAfterSetup(player, requestId)
        return true
    }

    /**
     * 播放已解析出的媒体地址
     *
     * 缓存目录指向书级视频缓存目录：已离线缓存的章节直接读本地，
     * 播放过程中加载的数据也会写进同一个目录，与离线缓存共用一份缓存
     */
    private suspend fun playVideo(
        player: GSYBaseVideoPlayer,
        book: Book,
        playUrl: String,
        chapter: BookChapter,
        startPosition: Long?,
        headers: Map<String, String>,
        shouldAutoPlay: Boolean,
        requestId: Long,
        startPlayAt: Long = System.currentTimeMillis(),
        refreshPlaylist: Boolean = true,
        autoDownload: Boolean = false,
    ) {
        // 清单刷新后台异步：先 setUp 起播，刷新与播放并行，签名过期靠刷新后的
        // 新清单供后续分片/下次打开，不再串行阻塞首帧。
        val cacheDir = ExoPlayerHelper.videoBookCacheDir(book)
        val identityForRefresh = videoCacheIdentity(book, chapter)
        val setupAt = System.currentTimeMillis()
        withContext(Main) {
        if (!isCurrentPlaybackRequest(requestId)) return@withContext
        pendingResourceGeneration = requestId
        currentVideoCacheIdentity = videoCacheIdentity(
            book,
            chapter,
        )
        val activePlayer = resolveActivePlayer(player)
        activePlayer.seekOnStart = startPosition ?: 0L
        activePlayer.mapHeadData = headers.toMutableMap()
        currentMediaHeaders = headers.toMap()
        applyOverrideExtension(activePlayer, playUrl)
        val setupSuccess = activePlayer.setUp(playUrl, false, cacheDir, chapter.title)
        if (!setupSuccess) {
            currentVideoCacheIdentity = null
            // 丢弃未提交的资源/清晰度状态，防止下一次 onPrepared 把无效地址写进章节记录。
            pendingExternalQuality = null
            pendingResourceUrl = null
            pendingResourceChapter = null
            pendingResourceGeneration = 0L
            finishPlaybackRequest(requestId)
            appCtx.toastOnUi("视频资源初始化失败")
            return@withContext
        }
        AppLog.putDebug("[播放启动] setUp=${System.currentTimeMillis() - setupAt}ms total=${System.currentTimeMillis() - startPlayAt}ms")
        if (shouldAutoPlay) {
            startPlayLogicAfterSetup(activePlayer, requestId)
        }
        }
        if (autoDownload && isCurrentPlaybackRequest(requestId)) {
            maybeStartAutoDownload(book, chapter, playUrl, headers, requestId)
        }
        if (refreshPlaylist && isCurrentPlaybackRequest(requestId)) {
            Coroutine.async(loadScope, IO) {
                val t0 = System.currentTimeMillis()
                runCatching { ExoPlayerHelper.refreshPlaylistCache(playUrl, headers, cacheDir, identityForRefresh) }
                AppLog.putDebug("[播放启动] 清单后台刷新=${System.currentTimeMillis() - t0}ms")
            }
        }
    }

    /**
     * 退出全屏，主要用于返回
     *
     * @return 返回是否全屏
     */
    fun backFromWindowFull(context: Context?): Boolean {
        var backFrom = false
        val activity = CommonUtil.scanForActivity(context) ?: return false
        val vp =
            activity.findViewById<View?>(Window.ID_ANDROID_CONTENT) as? ViewGroup ?: return false
        val oldF = vp.findViewById<View?>(FULLSCREEN_ID)
        if (oldF != null) {
            backFrom = true
            CommonUtil.hideNavKey(context)
            if (videoManager.lastListener() != null) {
                videoManager.lastListener().onBackFullscreen()
            }
        }
        return backFrom
    }

    /**
     * 停止当前播放（释放媒体播放器），但不重置状态
     * 用于新会话启动时清理旧媒体，防止 onResume 恢复旧视频
     */
    fun stopPlayback() {
        stopAutoDownload()
        if (videoManager.listener() != null) {
            videoManager.listener().onCompletion()
        }
        videoManager.releaseMediaPlayer()
    }

    /**
     * 页面销毁了记得调用是否所有的video
     */
    fun releaseAllVideos() {
        stopAutoDownload()
        // 定时关闭属于本次会话，释放后不得再暂停下一个会话的视频。
        cancelSleepTimer()
        stopLoading()
        flushReadTime()
        if (videoManager.listener() != null) {
            videoManager.listener().onCompletion()
        }
        videoManager.releaseMediaPlayer()
        if (!isLoading) {
            // 还原所有状态
            cacheFirstFresh = null
            cacheFirstKey = null
            cacheFirstFailedKey = null
            videoUrl = null
            currentMediaHeaders = emptyMap()
            externalVideoQualities = emptyList()
            currentExternalQualityLabel = null
            currentVideoCacheIdentity = null
            singleUrl = false
            videoTitle = null
            source = null
            book = null
            toc = null
            chapter = null
            volumes.clear()
            episodes = null
            chapterInVolumeIndex = 0
            durVolumeIndex = 0
            durVolume = null
            durChapterPos = 0
            inBookshelf = true
            rssStar = null
            rssRecord = null
            danmakuStr = null
            danmakuFile = null
            lockCurScreen = false
            isPortraitVideo = false
            release()
            if (needClearTemp) {
                needClearTemp = false
                FileUtils.delete(videoTempFile)
            }
        }
    }

    /**
     * 暂停播放
     */
    fun onPause() {
        onPause(keepPlaying = false)
    }

    fun onPause(keepPlaying: Boolean) {
        flushReadTime()
        if (!keepPlaying && videoManager.listener() != null) {
            videoManager.listener().onVideoPause()
        }
    }

    /**
     * 恢复播放
     */
    fun onResume() {
        markReadStart()
        if (videoManager.listener() != null) {
            videoManager.listener().onVideoResume()
        }
    }

    /**
     * 恢复暂停状态
     * @param seek 是否产生seek动作,直播设置为false
     */
    fun onResume(seek: Boolean) {
        if (videoManager.listener() != null) {
            videoManager.listener().onVideoResume(seek)
        }
    }

    // 播放器移除 - 辅助函数
    @SuppressLint("StaticFieldLeak")
    private var sSwitchVideo: StandardGSYVideoPlayer? = null
    private var sMediaPlayerListener: GSYMediaPlayerListener? = null
    fun savePlayState(switchVideo: StandardGSYVideoPlayer) {
        when (switchVideo) {
            is VideoPlayer -> sSwitchVideo = switchVideo.saveState()
            is FloatingPlayer -> sSwitchVideo = switchVideo.saveState()
        }
        sMediaPlayerListener = switchVideo
    }
    fun clonePlayState(switchVideo: StandardGSYVideoPlayer) {
        when (switchVideo) {
            is VideoPlayer -> sSwitchVideo?.let { switchVideo.cloneState(it) }
            is FloatingPlayer -> sSwitchVideo?.let { switchVideo.cloneState(it) }
        }
    }

    fun release() {
        sMediaPlayerListener?.onAutoCompletion()
        sMediaPlayerListener = null
        sSwitchVideo = null
    }

    fun stopLoading() {
        playbackGeneration.incrementAndGet()
        isLoading = false
        pendingExternalQuality = null
        pendingResourceUrl = null
        pendingResourceChapter = null
        pendingResourceGeneration = 0L
        loadScope.coroutineContext.cancelChildren()
    }

    fun initSource(sourceKey: String?, sourceType: Int?, bookUrl: String?, record: String?): Boolean {
        isLoading = true
        // 重置可能残留的上一次会话状态，防止旧数据泄漏（当旧 Activity 未被销毁时尤为重要）
        rssStar = null
        rssRecord = null
        danmakuStr = null
        danmakuFile = null
        lockCurScreen = false
        isPortraitVideo = false
        videoAspect = VideoPlayer.ASPECT_AUTO
        videoScale = 1f
        chapter = null
        durVolume = null
        toc = null
        volumes.clear()
        episodes = null
        chapterInVolumeIndex = 0
        durVolumeIndex = 0
        durChapterPos = 0
        // 上一会话的清晰度/待提交资源/缓存身份不得泄漏到新会话的画质弹窗与 onPrepared。
        externalVideoQualities = emptyList()
        currentExternalQualityLabel = null
        pendingExternalQuality = null
        pendingResourceUrl = null
        pendingResourceChapter = null
        pendingResourceGeneration = 0L
        currentVideoCacheIdentity = null
        book = null
        source = sourceKey?.let {
            when (sourceType) {
                SourceType.book -> appDb.bookSourceDao.getBookSource(it)
                SourceType.rss -> appDb.rssSourceDao.getByKey(it)
                else -> null
            }
        }
        book = bookUrl?.let {
            toc = appDb.bookChapterDao.getChapterList(it)
            volumes.clear()
            toc?.forEach { t ->
                if (t.isVolume) {
                    volumes.add(t)
                }
            }
            appDb.bookDao.getBook(it) ?: appDb.searchBookDao.getSearchBook(it)?.toBook()
        }?.also { b ->
            // 数据库中的索引/进度可能为负数（旧数据/异常写入），钳制后再参与选集与续播。
            chapterInVolumeIndex = b.chapterInVolumeIndex.coerceAtLeast(0)
            durVolumeIndex = b.durVolumeIndex.coerceAtLeast(0)
            durChapterPos = b.durChapterPos.coerceAtLeast(0)
            source = appDb.bookSourceDao.getBookSource(b.origin)
            SourceCallBack.callBackBook(SourceCallBack.START_READ, source as? BookSource, b, chapter)
        }
        upEpisodes()
        // 独立直链不依赖书源；普通书源/RSS 播放仍要求源存在。
        if (source == null && !singleUrl) {
            isLoading = false
            appCtx.toastOnUi("未找到源")
            return false
        }
        // 明确按书籍进入却找不到书籍时直接失败，避免停在无法播放的空白播放页。
        if (!singleUrl && sourceType == SourceType.book && !bookUrl.isNullOrBlank() && book == null) {
            isLoading = false
            appCtx.toastOnUi("未找到书籍")
            return false
        }
        record?.let {
            // 订阅记录
            val sourceKey = sourceKey ?: return@let
            rssStar = appDb.rssStarDao.get(sourceKey, it)?.also { r ->
                durChapterPos = r.durPos.coerceAtLeast(0)
            }
            if (rssStar == null) {
                rssRecord = appDb.rssReadRecordDao.getRecord(it, sourceKey)?.also { r ->
                    durChapterPos = r.durPos.coerceAtLeast(0)
                }
            }
        }
        // 明确按订阅记录进入却找不到记录时直接失败，避免空白播放页。
        if (!singleUrl && source is RssSource && !record.isNullOrBlank() &&
            rssStar == null && rssRecord == null
        ) {
            isLoading = false
            appCtx.toastOnUi("未找到订阅文章")
            return false
        }
        // initSource 本身不是加载过程；真正的加载由随后的 startPlay 标记。
        isLoading = false
        return true
    }

    fun upEpisodes() {
        val volumes = volumes
        if (volumes.isEmpty()) {
            durVolume = null
            episodes = toc
            return
        }
        val toc = toc ?: run {
            durVolume = null
            episodes = null
            return
        }
        durVolume = volumes.getOrNull(durVolumeIndex)
        if (durVolume == null) {
            durVolumeIndex = 0
            durVolume = volumes.getOrNull(durVolumeIndex)
        }
        // 章节 index 可能过期/重复/超出目录长度（刷新目录后尤其如此），
        // subList 越界会直接崩溃，先把区间钳制到目录范围内。
        val startInt = (durVolume?.index ?: 0).coerceIn(-1, toc.size - 1)
        val endInt = (volumes.getOrNull(durVolumeIndex + 1)?.index ?: toc.size)
            .coerceIn(startInt + 1, toc.size)
        episodes = toc.subList(startInt + 1, endInt)
    }

    fun upDurIndex(offset: Int, player: StandardGSYVideoPlayer): Boolean {
        val episodes = episodes
        // 没有分集时卷本身就是可播放条目（多线路电影等）：上一集/下一集与播完续播
        // 都应能切换线路，而不是静默无反应。
        if (episodes.isNullOrEmpty() && volumes.isNotEmpty()) {
            val nextVolume = durVolumeIndex + offset
            if (nextVolume !in volumes.indices) {
                appCtx.toastOnUi(if (offset < 0) "已到开头" else "已播放完")
                return false
            }
            durVolumeIndex = nextVolume
            upEpisodes()
            saveRead(0)
            startPlay(player, forcePlay = true)
            postEvent(EventBus.UP_VIDEO_INFO, arrayListOf(1))
            return true
        }
        if (episodes.isNullOrEmpty()) return false
        val index = chapterInVolumeIndex + offset
        if (index < 0) {
            appCtx.toastOnUi("已到开头")
            return false
        }
        if (index >= episodes.size) {
            appCtx.toastOnUi("已播放完")
            return false
        }
        chapterInVolumeIndex = index
        saveRead(0)
        // 用户主动点击上一集/下一集，必须立即播放，不受自动播放偏好开关影响。
        startPlay(player, forcePlay = true)
        postEvent(EventBus.UP_VIDEO_INFO, arrayListOf(1)) // 更新选集视图
        return true
    }

    fun saveRead(durPos: Int? = null) {
        val book = book
        val rssStar = rssStar
        val rssRecord = rssRecord
        val explicitPos = durPos != null
        val reportedPos = durPos ?: videoManager.currentPosition.toInt()
        // 非显式 saveRead() 读到的 0（或未就绪的负数）多为播放位置尚未就绪
        // （启动后立刻保存、未播完就退出等），不能覆盖已有续播位置：
        // 保留内存中的 durChapterPos（initSource 时由 book.durChapterPos/rss durPos 载入，
        // 显式保存时同步更新，故不读 book 对象，避免其异步落库未完成时把上一集位置复活）。
        // 显式 saveRead(0)（切集/循环重播）仍清零；非显式读到正数位置照常保存。
        val durPos = if (!explicitPos && reportedPos <= 0) {
            durChapterPos.coerceAtLeast(0)
        } else {
            // 显式传入的负数（目录页回传异常值等）不能写进续播进度。
            reportedPos.coerceAtLeast(0)
        }
        durChapterPos = durPos
        if (book == null && rssStar == null && rssRecord == null) {
            videoUrl?.let { videoUrl ->
                // 普通直链续播位置只存 CacheManager（key 与 startPlay 读取一致：完整 URL 的 MD5）。
                // 非显式 0 不写，避免覆盖已存续播位置（也不能把上面保留的旧位置写到新直链的 key 下）；
                // 显式 saveRead(0)（如循环重播）仍允许清零。
                if (explicitPos || reportedPos > 0) {
                    CacheManager.put(
                        VIDEO_POS_NAME + MD5Utils.md5Encode(videoUrl),
                        durPos,
                        VIDEO_POS_SAVE_TIME,
                    )
                }
            }
            return
        }
        val durVolumeIndex = durVolumeIndex
        val chapterInVolumeIndex = chapterInVolumeIndex
        val source = source
        val volumes = volumes.toList()
        val durVolume = durVolume
        val toc = toc
        Coroutine.async {
            var savedTitle: String? = null
            book?.let { book ->
                book.lastCheckCount = 0
                val durTime = System.currentTimeMillis()
                book.durChapterTime = durTime
                book.durVolumeIndex = durVolumeIndex
                book.chapterInVolumeIndex = chapterInVolumeIndex
                val durChapterIndex = if (volumes.isEmpty()) {
                    chapterInVolumeIndex
                } else {
                    (durVolume?.index ?: 0) + chapterInVolumeIndex + 1
                }
                book.durChapterIndex = durChapterIndex
                book.durChapterPos = durPos
                val chapter = toc?.getOrNull(durChapterIndex)
                savedTitle = chapter?.title
                book.durChapterTitle = chapter?.title
                SourceCallBack.callBackBook(SourceCallBack.SAVE_READ, source as? BookSource, book, chapter, durTime.toString())
                book.update()
            }
            rssStar?.let {
                it.durPos = durPos
                savedTitle = it.title
                appDb.rssStarDao.update(it)
            }
            rssRecord?.let {
                it.durPos = durPos
                savedTitle = it.title
                appDb.rssReadRecordDao.update(it)
            }
            // 异步落库可能在切集/切作品之后才完成：只有仍停留在同一书籍同一集时
            // 才更新全局标题与副标题事件，避免旧标题覆盖新视频。
            val stillCurrent = when {
                book != null -> VideoPlay.book === book &&
                    VideoPlay.durVolumeIndex == durVolumeIndex &&
                    VideoPlay.chapterInVolumeIndex == chapterInVolumeIndex
                rssStar != null -> VideoPlay.rssStar === rssStar
                rssRecord != null -> VideoPlay.rssRecord === rssRecord
                else -> false
            }
            if (stillCurrent) {
                videoTitle = savedTitle
                postEvent(EventBus.VIDEO_SUB_TITLE, savedTitle ?: appCtx.getString(R.string.data_loading))
            }
        }
    }

    fun getDisplayCover(): String? = book?.let { BookCover.getDisplayCover(it) } ?: rssStar?.image ?: rssRecord?.image
}
