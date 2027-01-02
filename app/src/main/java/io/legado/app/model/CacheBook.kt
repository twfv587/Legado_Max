package io.legado.app.model

import android.content.Context
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.constant.IntentAction
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.exception.ConcurrentException
import io.legado.app.help.ConcurrentRateLimiter
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.CacheManifestHelper
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isVideo
import io.legado.app.help.config.AppConfig
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.model.VideoPlay
import io.legado.app.help.coroutine.CompositeCoroutine
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.model.webBook.WebBook
import io.legado.app.model.debug.ToastContext
import io.legado.app.model.debug.ToastSourceType
import io.legado.app.model.debug.ToastRuleType
import io.legado.app.service.CacheBookService
import io.legado.app.utils.onEachParallel
import io.legado.app.utils.postEvent
import io.legado.app.utils.startService
import io.legado.app.utils.toastOnUi
import splitties.init.appCtx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext

object CacheBook {

    val cacheBookMap = ConcurrentHashMap<String, CacheBookModel>()

    private val workingState = MutableStateFlow(true)
    private val mutex = Mutex()

    /** 同一书源同时下载的作品上限；总并发仍由下载服务线程池封顶（MAX_THREAD=9）。 */
    private const val MAX_BOOKS_PER_SOURCE = 3

    /** 书源 URL -> 正在下载的作品 bookUrl 集合（同源最多 MAX_BOOKS_PER_SOURCE 部）。 */
    private val downloadingBySource = ConcurrentHashMap<String, MutableSet<String>>()

    /** 占用一个同源下载名额；已占用或同源未满 3 部时返回 true。 */
    private fun tryAcquireSourceSlot(sourceUrl: String, bookUrl: String): Boolean =
        synchronized(downloadingBySource) {
            val books = downloadingBySource.getOrPut(sourceUrl) {
                ConcurrentHashMap.newKeySet()
            }
            if (bookUrl in books || books.size < MAX_BOOKS_PER_SOURCE) {
                books.add(bookUrl)
                true
            } else {
                false
            }
        }

    /** 释放本书占用的同源名额，不影响同源其他正在下载的作品。 */
    private fun releaseSourceSlot(sourceUrl: String, bookUrl: String) {
        synchronized(downloadingBySource) {
            val books = downloadingBySource[sourceUrl] ?: return
            books.remove(bookUrl)
            if (books.isEmpty()) {
                downloadingBySource.remove(sourceUrl)
            }
        }
    }

    /** 播放自动下载直传的已解析媒体地址（同进程内传递，避免下载器重跑正文规则）。 */
    private val pendingAutoRequests =
        ConcurrentHashMap<String, ExoPlayerHelper.MediaRequest>()

    private fun autoKey(bookUrl: String, chapterIndex: Int) = "$bookUrl#$chapterIndex"

    /** 已退出停止的自动章节墓碑：服务异步加任务晚于退出时不得再落地。 */
    private val stoppedAutoKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

    internal fun isAutoStopped(bookUrl: String, chapterIndex: Int): Boolean =
        stoppedAutoKeys.contains(autoKey(bookUrl, chapterIndex))

    internal fun takePendingAutoRequest(
        bookUrl: String,
        chapterIndex: Int,
    ): ExoPlayerHelper.MediaRequest? = pendingAutoRequests.remove(autoKey(bookUrl, chapterIndex))

    /**
     * 根据书籍URL获取或创建缓存模型
     * @param bookUrl 书籍URL
     * @return 缓存书籍模型，如果书籍或书源不存在则返回null
     */
    @Synchronized
    fun getOrCreate(bookUrl: String): CacheBookModel? {
        val book = appDb.bookDao.getBook(bookUrl) ?: return null
        val bookSource = appDb.bookSourceDao.getBookSource(book.origin) ?: return null
        updateBookSource(bookSource)
        var cacheBook = cacheBookMap[bookUrl]
        if (cacheBook != null) {
            //存在时更新,书源可能会变化,必须更新
            cacheBook.bookSource = bookSource
            cacheBook.book = book
            return cacheBook
        }
        cacheBook = CacheBookModel(bookSource, book)
        cacheBookMap[bookUrl] = cacheBook
        return cacheBook
    }

    /**
     * 根据书源和书籍获取或创建缓存模型
     * @param bookSource 书源
     * @param book 书籍
     * @return 缓存书籍模型
     */
    @Synchronized
    fun getOrCreate(bookSource: BookSource, book: Book): CacheBookModel {
        updateBookSource(bookSource)
        var cacheBook = cacheBookMap[book.bookUrl]
        if (cacheBook != null) {
            //存在时更新,书源可能会变化,必须更新
            cacheBook.bookSource = bookSource
            cacheBook.book = book
            return cacheBook
        }
        cacheBook = CacheBookModel(bookSource, book)
        cacheBookMap[book.bookUrl] = cacheBook
        return cacheBook
    }

    /**
     * 更新书源
     * @param newBookSource 新的书源
     */
    private fun updateBookSource(newBookSource: BookSource) {
        // 如果缓存服务正在运行，保留已注入的缓存并发率
        val userRate = if (CacheBookService.isRun) AppConfig.cacheConcurrentRate else null
        cacheBookMap.forEach {
            val model = it.value
            if (model.bookSource.bookSourceUrl == newBookSource.bookSourceUrl) {
                model.bookSource = newBookSource
                // 如果有有效的缓存并发率，重新注入
                if (userRate != null) {
                    val effectiveRate = ConcurrentRateLimiter.effectiveRate(
                        userRate,
                        newBookSource.concurrentRate
                    )
                    if (effectiveRate != null && effectiveRate != newBookSource.concurrentRate) {
                        model.bookSource.concurrentRate = effectiveRate
                        ConcurrentRateLimiter.updateConcurrentRate(newBookSource.bookSourceUrl, effectiveRate)
                    }
                }
            }
        }
    }

    /**
     * 启动缓存书籍服务
     * @param context 上下文
     * @param book 书籍
     * @param start 起始章节索引
     * @param end 结束章节索引
     */
    fun start(context: Context, book: Book, start: Int, end: Int) {
        if (!book.isLocal) {
            context.startService<CacheBookService> {
                action = IntentAction.start
                putExtra("bookUrl", book.bookUrl)
                putExtra("start", start)
                putExtra("end", end)
            }
        }
    }

    /**
     * 播放自动下载整集：复用离线下载器下载当前一章，已解析地址直传不重跑规则。
     * 任务标记为自动所有，退出播放时 [stopAuto] 只停它，手动任务不受影响。
     */
    fun startAuto(
        context: Context,
        book: Book,
        chapterIndex: Int,
        request: ExoPlayerHelper.MediaRequest,
    ) {
        if (book.isLocal) return
        stoppedAutoKeys.remove(autoKey(book.bookUrl, chapterIndex))
        pendingAutoRequests[autoKey(book.bookUrl, chapterIndex)] = request
        context.startService<CacheBookService> {
            action = IntentAction.start
            putExtra("bookUrl", book.bookUrl)
            putExtra("start", chapterIndex)
            putExtra("end", chapterIndex)
            putExtra("auto", true)
        }
    }

    /** 某章是否有下载任务在途（等待/下载中/已有进度），播放缓存先播据此不跑规则。 */
    fun isChapterDownloading(bookUrl: String, chapterIndex: Int): Boolean =
        cacheBookMap[bookUrl]?.isChapterDownloading(chapterIndex) == true

    /** 停止某章的播放自动下载（已下分片保留）；手动任务不归自动所有，不停。 */
    fun stopAuto(bookUrl: String, chapterIndex: Int) {
        stoppedAutoKeys.add(autoKey(bookUrl, chapterIndex))
        pendingAutoRequests.remove(autoKey(bookUrl, chapterIndex))
        cacheBookMap[bookUrl]?.stopAutoChapter(chapterIndex)
    }

    /**
     * 移除缓存书籍
     * @param context 上下文
     * @param bookUrl 书籍URL
     */
    fun remove(context: Context, bookUrl: String) {
        context.startService<CacheBookService> {
            action = IntentAction.remove
            putExtra("bookUrl", bookUrl)
        }
    }

    /**
     * 停止缓存书籍服务
     * @param context 上下文
     */
    fun stop(context: Context) {
        if (CacheBookService.isRun) {
            context.startService<CacheBookService> {
                action = IntentAction.stop
            }
        }
    }

    /**
     * 关闭所有缓存任务并清理资源
     */
    fun close() {
        cacheBookMap.forEach { it.value.stop() }
        cacheBookMap.clear()
        downloadingBySource.clear()
        successDownloadSet.clear()
        errorDownloadMap.clear()
    }

    /**
     * 设置工作状态
     * @param value 工作状态值
     */
    fun setWorkingState(value: Boolean) {
        workingState.value = value
    }

    /**
     * 启动处理任务
     * @param context 协程上下文
     */
    suspend fun startProcessJob(context: CoroutineContext) = mutex.withLock {
        setWorkingState(true)
        flow {
            while (currentCoroutineContext().isActive && cacheBookMap.isNotEmpty()) {
                var emitted = false

                cacheBookMap.forEach { (_, model) ->
                    if (!model.isLoading()) {
                        val sourceUrl = model.bookSource.bookSourceUrl
                        if (tryAcquireSourceSlot(sourceUrl, model.book.bookUrl)) {
                            emit(model)
                            emitted = true
                        }
                    }
                    workingState.first { it }
                }

                if (!emitted) {
                    delay(1000)
                }
            }
        }.onStart {
            postEvent(EventBus.UP_DOWNLOAD_STATE, "")
        }.onEachParallel(AppConfig.threadCount) {
            coroutineScope {
                it.download(this, context)
            }
        }.onCompletion {
            postEvent(EventBus.UP_DOWNLOAD_STATE, "")
        }.collect()
    }


    val downloadSummary: String
        get() {
            return "正在下载:${onDownloadCount}|等待中:${waitCount}|失败:${errorDownloadMap.count()}|成功:${successDownloadSet.size}"
        }

    val isRun: Boolean
        get() {
            cacheBookMap.forEach {
                if (it.value.isRun()) {
                    return true
                }
            }
            return false
        }

    private val waitCount: Int
        get() {
            var count = 0
            cacheBookMap.forEach {
                count += it.value.waitCount
            }
            return count
        }

    val onDownloadCount: Int
        get() {
            var count = 0
            cacheBookMap.forEach {
                count += it.value.onDownloadCount
            }
            return count
        }

    val successDownloadSet: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val errorDownloadMap = ConcurrentHashMap<String, Int>()

    class CacheBookModel(var bookSource: BookSource, var book: Book) {

        private val waitDownloadSet = linkedSetOf<Int>()
        private val onDownloadSet = linkedSetOf<Int>()
        /** 播放自动下载拥有的章节；手动 addDownload 会接管所有权。 */
        private val autoDownloadSet = linkedSetOf<Int>()
        /** 已解析地址直传，下载时优先用，失败重试时清除改走规则重解析。 */
        private val resolvedMediaRequests = mutableMapOf<Int, ExoPlayerHelper.MediaRequest>()
        private val mediaTasks = mutableMapOf<Int, Coroutine<*>>()
        /** 媒体章节下载百分比（章节索引 -> 0~100），缓存页进度条实时读；成功后清除改由已缓存章节数计。 */
        val mediaProgress = ConcurrentHashMap<Int, Float>()
        /** 已被退出播放停掉的自动章节：取消/失败回调不得把它重新排队。 */
        private val stoppedAutoSet = linkedSetOf<Int>()
        private val tasks = CompositeCoroutine()
        @Volatile
        private var isStopped = false
        private var waitingRetry = false

        /** 下载进度回调线程会读，用 @Volatile 保证可见性 */
        @Volatile
        private var isLoading = false

        @Synchronized
        fun isChapterDownloading(chapterIndex: Int): Boolean =
            waitDownloadSet.contains(chapterIndex) ||
                onDownloadSet.contains(chapterIndex) ||
                mediaProgress.containsKey(chapterIndex)

        val waitCount get() = waitDownloadSet.size
        val onDownloadCount get() = onDownloadSet.size

        init {
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /**
         * 判断是否正在运行
         * @return 是否正在运行
         */
        @Synchronized
        fun isRun(): Boolean {
            return waitDownloadSet.isNotEmpty() || onDownloadSet.isNotEmpty() || isLoading
        }

        /**
         * 判断是否已停止
         * @return 是否已停止
         */
        @Synchronized
        fun isStop(): Boolean {
            return isStopped || (!isRun() && !waitingRetry)
        }

        /**
         * 判断是否正在加载
         * @return 是否正在加载
         */
        @Synchronized
        fun isLoading(): Boolean {
            return isLoading
        }

        /**
         * 设置加载状态为true
         */
        @Synchronized
        fun setLoading() {
            isLoading = true
        }

        /**
         * 停止下载任务
         */
        @Synchronized
        fun stop() {
            waitDownloadSet.clear()
            autoDownloadSet.clear()
            resolvedMediaRequests.clear()
            mediaTasks.clear()
            tasks.clear()
            isStopped = true
            isLoading = false
            releaseSourceSlot(bookSource.bookSourceUrl, book.bookUrl)
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /**
         * 添加下载任务
         * @param start 起始章节索引
         * @param end 结束章节索引
         */
        @Synchronized
        fun addDownload(start: Int, end: Int) {
            isStopped = false
            for (i in start..end) {
                // 手动任务接管所有权：之后退出播放不再停这一章。
                autoDownloadSet.remove(i)
                stoppedAutoSet.remove(i)
                if (!onDownloadSet.contains(i)) {
                    waitDownloadSet.add(i)
                }
            }
            cacheBookMap[book.bookUrl] = this
            isLoading = false
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /** 播放自动下载一章；已在手动队列/下载中则不抢所有权。 */
        @Synchronized
        fun addAutoDownload(chapterIndex: Int, request: ExoPlayerHelper.MediaRequest?) {
            if (onDownloadSet.contains(chapterIndex) ||
                (waitDownloadSet.contains(chapterIndex) && !autoDownloadSet.contains(chapterIndex))
            ) return
            isStopped = false
            stoppedAutoSet.remove(chapterIndex)
            autoDownloadSet.add(chapterIndex)
            if (request != null) resolvedMediaRequests[chapterIndex] = request
            if (!onDownloadSet.contains(chapterIndex)) {
                waitDownloadSet.add(chapterIndex)
            }
            cacheBookMap[book.bookUrl] = this
            isLoading = false
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /** 只停自动拥有的这一章：移出等待、取消在途下载，已下分片保留。 */
        @Synchronized
        fun stopAutoChapter(chapterIndex: Int) {
            if (!autoDownloadSet.remove(chapterIndex)) return
            stoppedAutoSet.add(chapterIndex)
            waitDownloadSet.remove(chapterIndex)
            resolvedMediaRequests.remove(chapterIndex)
            mediaTasks.remove(chapterIndex)?.cancel()
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
            if (waitDownloadSet.isEmpty() && onDownloadSet.isEmpty()) {
                cacheBookMap.remove(book.bookUrl)
                releaseSourceSlot(bookSource.bookSourceUrl, book.bookUrl)
            }
        }

        /**
         * 下载成功回调
         * @param chapter 书籍章节
         */
        @Synchronized
        private fun onSuccess(chapter: BookChapter) {
            onDownloadSet.remove(chapter.index)
            mediaProgress.remove(chapter.index)
            autoDownloadSet.remove(chapter.index)
            resolvedMediaRequests.remove(chapter.index)
            mediaTasks.remove(chapter.index)
            successDownloadSet.add(chapter.primaryStr())
            errorDownloadMap.remove(chapter.primaryStr())
            AppLog.putReaderDebug("✅《${book.name}》章节《${chapter.title}》缓存成功")
        }

        /**
         * 下载错误预处理
         * @param chapter 书籍章节
         * @param error 错误信息
         */
        @Synchronized
        private fun onPreError(chapter: BookChapter, error: Throwable) {
            waitingRetry = true
            if (error !is ConcurrentException) {
                errorDownloadMap[chapter.primaryStr()] =
                    (errorDownloadMap[chapter.primaryStr()] ?: 0) + 1
            }
            onDownloadSet.remove(chapter.index)
        }

        /**
         * 下载错误后处理
         * @param chapter 书籍章节
         * @param error 错误信息
         */
        @Synchronized
        private fun onPostError(chapter: BookChapter, error: Throwable) {
            //重试3次（已被退出播放停掉的自动章节不重试）
            if ((errorDownloadMap[chapter.primaryStr()] ?: 0) < 3 && !isStopped &&
                !stoppedAutoSet.contains(chapter.index)
            ) {
                waitDownloadSet.add(chapter.index)
                AppLog.putReaderDebug("《${book.name}》章节《${chapter.title}》缓存失败，准备重试\n${error.localizedMessage}")
            } else {
                AppLog.put(
                    "❌《${book.name}》章节《${chapter.title}》缓存失败\n${error.localizedMessage}",
                    error
                )
            }
            waitingRetry = false
        }

        /**
         * 下载错误回调
         * @param chapter 书籍章节
         * @param error 错误信息
         */
        @Synchronized
        private fun onError(chapter: BookChapter, error: Throwable) {
            onPreError(chapter, error)
            onPostError(chapter, error)
        }

        /**
         * 取消下载回调
         * @param index 章节索引
         */
        @Synchronized
        private fun onCancel(index: Int) {
            onDownloadSet.remove(index)
            mediaTasks.remove(index)
            if (!isStopped && !stoppedAutoSet.contains(index)) waitDownloadSet.add(index)
        }

        /**
         * 最终处理回调
         */
        @Synchronized
        private fun onFinally() {
            if (waitDownloadSet.isEmpty() && onDownloadSet.isEmpty()) {
                cacheBookMap.remove(book.bookUrl)
                releaseSourceSlot(bookSource.bookSourceUrl, book.bookUrl)
                //缓存任务收尾时统一刷新清单：中途可能成功/失败了很多章
                CacheManifestHelper.refreshAsync(book)
            }
            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
        }

        /**
         * 从待下载列表内取第一条下载
         */
        @Synchronized
        fun download(scope: CoroutineScope, context: CoroutineContext) {
            val chapterIndex = waitDownloadSet.firstOrNull()
            if (chapterIndex == null) {
                if (!isLoading && onDownloadSet.isEmpty()) {
                    cacheBookMap.remove(book.bookUrl)
                    releaseSourceSlot(bookSource.bookSourceUrl, book.bookUrl)
                }
                return
            }
            if (onDownloadSet.contains(chapterIndex)) {
                waitDownloadSet.remove(chapterIndex)
                return
            }
            val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, chapterIndex) ?: let {
                waitDownloadSet.remove(chapterIndex)
                return
            }
            if (chapter.isVolume) {
                /** 修正下载计数 */
                postEvent(EventBus.SAVE_CONTENT, Pair(book, chapter))
                waitDownloadSet.remove(chapterIndex)
                return
            }
            if (book.isVideo || book.isAudio) {
                // 音视频章节的离线内容是媒体文件，不落正文文本。
                // 注意：这里同样要完成待下载/下载中的记账，否则并发下载会重复进入
                val useVideoCache = book.isVideo
                waitDownloadSet.remove(chapterIndex)
                onDownloadSet.add(chapterIndex)
                val cached = CacheManifestHelper.cachedMediaUrl(book, chapter) != null
                if (cached) {
                    onSuccess(chapter)
                    onFinally()
                } else {
                    downloadMedia(chapter, useVideoCache, scope, context)
                }
                return
            }
            if (bookSource.nextPageLazyLoad) {
                AppLog.putReaderDebug("书源「${bookSource.bookSourceName}」已开启下一页懒加载，仅支持通过阅读动作下载\n源URL: ${bookSource.bookSourceUrl}\n书名: ${book.name}")
                appCtx.toastOnUi(
                    "该书源已开启下一页懒加载，仅支持通过阅读动作下载",
                    ToastContext(
                        activityName = "CacheBook",
                        sourceName = bookSource.bookSourceName,
                        sourceType = ToastSourceType.BOOK,
                        ruleType = ToastRuleType.CONTENT
                    )
                )
                stop()
                return
            }
            if (BookHelp.hasImageContent(book, chapter)) {
                waitDownloadSet.remove(chapterIndex)
                return
            }
            waitDownloadSet.remove(chapterIndex)
            onDownloadSet.add(chapterIndex)
            if (BookHelp.hasContent(book, chapter)) {
                val task = Coroutine.async(scope, context, executeContext = context) {
                    BookHelp.getContent(book, chapter)?.let {
                        BookHelp.saveImages(bookSource, book, chapter, it, 1)
                    }
                }.onSuccess {
                    onSuccess(chapter)
                }.onError {
                    onPreError(chapter, it)
                    //出现错误等待一秒后重新加入待下载列表
                    delay(1000)
                    onPostError(chapter, it)
                }.onCancel {
                    onCancel(chapterIndex)
                }.onFinally {
                    onFinally()
                }
                task.invokeOnCompletion {
                    tasks.delete(task)
                }
                tasks.add(task)
                return
            }
            val task = WebBook.getContent(
                scope,
                bookSource,
                book,
                chapter,
                context = context,
                start = CoroutineStart.LAZY,
                executeContext = context
            ).onSuccess { content ->
                onSuccess(chapter)
                downloadFinish(chapter, content)
            }.onError {
                onPreError(chapter, it)
                //出现错误等待一秒后重新加入待下载列表
                delay(1000)
                onPostError(chapter, it)
                downloadFinish(chapter, "获取正文失败\n${it.localizedMessage}")
            }.onCancel {
                onCancel(chapterIndex)
            }.onFinally {
                onFinally()
            }
            task.invokeOnCompletion {
                tasks.delete(task)
            }
            tasks.add(task)
            task.start()
        }

        /**
         * 下载音视频章节的媒体文件
         *
         * 音视频书源的正文规则返回媒体地址（可能是地址数组），这里解析出地址与请求头后
         * 整章下载进书级媒体缓存目录（视频 video_media / 音频 audio_media），
         * 并把解析到的地址写回章节，供离线播放与缓存判定复用
         * @param chapter 书籍章节
         * @param useVideoCache true 缓存进视频目录，false 缓存进音频目录
         * @param scope 协程作用域
         * @param context 协程上下文
         */
        @Synchronized
        private fun downloadMedia(
            chapter: BookChapter,
            useVideoCache: Boolean,
            scope: CoroutineScope,
            context: CoroutineContext
        ) {
            val task = Coroutine.async(scope, context, executeContext = context) {
                // 播放自动下载直传的已解析地址优先，省一次规则请求且签名与播放一致；
                // 取走即清，失败重试时改走规则拿新签名。
                var request = synchronized(this@CacheBookModel) {
                    resolvedMediaRequests.remove(chapter.index)
                } ?: ExoPlayerHelper.resolveMediaRequest(bookSource, book, chapter)
                //进度回调很密集，节流后再刷新界面
                var lastPostTime = 0L
                // 下载中途签名过期（分片 401/403/404/410）不报失败：先刷新清单续下，
                // 仍不行重跑正文规则拿新签名续下，已下分片靠剥签名 key 命中不重下。
                var signatureRetry = 0
                while (true) {
                    if (chapter.resourceUrl != request.url) {
                        chapter.resourceUrl = request.url
                        appDb.bookChapterDao.upResourceUrl(chapter.bookUrl, chapter.url, request.url)
                    }
                    try {
                        ExoPlayerHelper.cacheMedia(
                    request = request,
                    useVideoCache = useVideoCache,
                    book = book,
                    cacheIdentity = if (useVideoCache) VideoPlay.videoCacheIdentity(book, chapter) else null,
                    progress = { _, percent ->
                        if (percent >= 0f) {
                            // 只增不减：重试时下载器从本次重新计数，
                            // 不能把已下过半的进度打回 1%。
                            mediaProgress.merge(chapter.index, percent.coerceIn(0f, 100f)) { old, new ->
                                maxOf(old, new)
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastPostTime > 500) {
                            lastPostTime = now
                            postEvent(EventBus.UP_DOWNLOAD_STATE, book.bookUrl)
                            //媒体缓存进度靠事件刷新（界面要重新扫缓存文件算占用）
                            postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
                        }
                    },
                    shouldCancel = { isStopped || stoppedAutoSet.contains(chapter.index) }
                        )
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 部分 CDN 对过期签名/缺 Referer 的分片返回 404 而非 403，
                        // 一并按签名失效处理：刷新清单/重解析续下（有界 5 次，
                        // 真 404 重解析后仍失败最终照常报失败）。
                        val expired = generateSequence(e as Throwable) { it.cause }.any { t ->
                            val msg = t.message.orEmpty()
                            val codes = listOf("401", "403", "404", "410")
                            (t.javaClass.simpleName == "InvalidResponseCodeException" &&
                                codes.any { msg.contains(it) }) ||
                                codes.any {
                                    msg.contains("response code: $it") || msg.contains("HTTP $it")
                                }
                        }
                        if (!expired || signatureRetry >= 5 ||
                            isStopped || stoppedAutoSet.contains(chapter.index)
                        ) throw e
                        signatureRetry++
                        AppLog.putReaderDebug(
                            "《${book.name}》章节《${chapter.title}》下载中途签名失效，" +
                                "刷新清单/重解析续下（第 $signatureRetry 次）"
                        )
                        delay(1000)
                        if (signatureRetry >= 2) {
                            request = ExoPlayerHelper.resolveMediaRequest(bookSource, book, chapter)
                        }
                    }
                }
            }.onSuccess {
                onSuccess(chapter)
            }.onError {
                onPreError(chapter, it)
                //出现错误等待一秒后重新加入待下载列表
                delay(1000)
                onPostError(chapter, it)
            }.onCancel {
                onCancel(chapter.index)
            }.onFinally {
                onFinally()
            }
            task.invokeOnCompletion {
                tasks.delete(task)
                synchronized(this@CacheBookModel) { mediaTasks.remove(chapter.index) }
            }
            tasks.add(task)
            synchronized(this) { mediaTasks[chapter.index] = task }
        }

        /**
         * 下载章节内容
         * @param scope 协程作用域
         * @param chapter 书籍章节
         * @return 章节内容
         */
        suspend fun downloadAwait(chapter: BookChapter): String {
            synchronized(this) {
                onDownloadSet.add(chapter.index)
                waitDownloadSet.remove(chapter.index)
            }
            try {
                val content = WebBook.getContentAwait(bookSource, book, chapter)
                onSuccess(chapter)
                ReadBook.downloadedChapters.add(chapter.index)
                ReadBook.downloadFailChapters.remove(chapter.index)
                return content
            } catch (e: Exception) {
                if (e is CancellationException) {
                    onCancel(chapter.index)
                }
                onError(chapter, e)
                ReadBook.downloadFailChapters[chapter.index] =
                    (ReadBook.downloadFailChapters[chapter.index] ?: 0) + 1
                return "获取正文失败\n${e.localizedMessage}"
            } finally {
                postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
            }
        }

        /**
         * 下载章节内容
         * @param scope 协程作用域
         * @param chapter 书籍章节
         * @param semaphore 信号量
         * @param resetPageOffset 是否重置页面偏移
         */
        @Synchronized
        fun download(
            scope: CoroutineScope,
            chapter: BookChapter,
            semaphore: Semaphore?,
            resetPageOffset: Boolean = false
        ) {
            if (onDownloadSet.contains(chapter.index)) {
                return
            }
            onDownloadSet.add(chapter.index)
            waitDownloadSet.remove(chapter.index)
            WebBook.getContent(
                scope,
                bookSource,
                book,
                chapter,
                start = CoroutineStart.LAZY,
                executeContext = IO,
                semaphore = semaphore
            ).onSuccess { content ->
                onSuccess(chapter)
                ReadBook.downloadedChapters.add(chapter.index)
                ReadBook.downloadFailChapters.remove(chapter.index)
                downloadFinish(chapter, content, resetPageOffset)
            }.onError {
                onError(chapter, it)
                ReadBook.downloadFailChapters[chapter.index] =
                    (ReadBook.downloadFailChapters[chapter.index] ?: 0) + 1
                downloadFinish(chapter, "获取正文失败\n${it.localizedMessage}", resetPageOffset)
            }.onCancel {
                onCancel(chapter.index)
                downloadFinish(chapter, "download canceled", resetPageOffset, true)
            }.onFinally {
                postEvent(EventBus.UP_DOWNLOAD, book.bookUrl)
            }.start()
        }

        /**
         * 下载完成处理
         * @param chapter 书籍章节
         * @param content 章节内容
         * @param resetPageOffset 是否重置页面偏移
         * @param canceled 是否被取消
         */
        private fun downloadFinish(
            chapter: BookChapter,
            content: String,
            resetPageOffset: Boolean = false,
            canceled: Boolean = false
        ) {
            if (ReadBook.book?.bookUrl == book.bookUrl) {
                ReadBook.contentLoadFinish(
                    book, chapter, content,
                    resetPageOffset = resetPageOffset,
                    canceled = canceled
                )
            }
        }

    }

}
