package io.legado.app.ui.book.info

import io.legado.app.help.book.LineFollowHelper
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.script.rhino.runScriptWithContext
import io.legado.app.R
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern
import io.legado.app.constant.BookType
import io.legado.app.constant.EventBus
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreRule
import io.legado.app.exception.NoBooksDirException
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.AppWebDav
import io.legado.app.help.config.AppConfig
import io.legado.app.help.book.BookHelp
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.help.book.BookTagManagement
import io.legado.app.help.book.ContentProcessor
import io.legado.app.help.book.addType
import io.legado.app.help.book.getExportFileName
import io.legado.app.help.book.getRemoteUrl
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isVideo
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.isSameNameAuthor
import io.legado.app.help.book.isWebFile
import io.legado.app.help.book.removeType
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.help.book.sync
import io.legado.app.help.book.updateTo
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.lib.webdav.ObjectNotFoundException
import io.legado.app.model.AudioPlay
import io.legado.app.model.BookCover
import io.legado.app.model.ReadBook
import io.legado.app.model.ReadManga
import io.legado.app.model.SharedJsScope
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.localBook.LocalBook
import io.legado.app.model.webBook.WebBook
import io.legado.app.model.SourceCallBack
import io.legado.app.ui.login.SourceLoginJsExtensions
import io.legado.app.utils.ArchiveUtils
import io.legado.app.utils.UrlUtil
import io.legado.app.utils.isContentScheme
import io.legado.app.utils.postEvent
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.ExperimentalCoroutinesApi
import io.legado.app.domain.model.BookShelfState

@OptIn(ExperimentalCoroutinesApi::class)
class BookInfoViewModel(application: Application) : BaseViewModel(application) {
    val bookData = MutableLiveData<Book>()
    val detailLoadError = MutableLiveData<String?>()
    val chapterListData = MutableLiveData<List<BookChapter>>()
    val authorOtherWorksData = MutableLiveData<AuthorOtherWorksState>(AuthorOtherWorksState.Idle)
    val recommendedVideosData = MutableLiveData<RecommendedVideosState>(RecommendedVideosState.Idle)
    val webFiles = mutableListOf<WebFile>()
    var inBookshelf = false
    var hasCustomBtn = false
    var bookSource: BookSource? = null
    private var changeSourceCoroutine: Coroutine<*>? = null
    private var authorOtherWorksBookKey: String? = null
    private var recommendedVideosBookKey: String? = null
    private val recommendedVideosCache = mutableMapOf<String, List<SearchBook>>()
    private var fromAuthorOtherWorks = false
    val waitDialogData = MutableLiveData<Boolean>()
    val actionLive = MutableLiveData<String>()
    val tocLoading = MutableLiveData<Boolean>()

    fun initData(intent: Intent) {
        detailLoadError.postValue(null)
        execute {
            inBookshelf = false
            hasCustomBtn = false
            bookSource = null
            fromAuthorOtherWorks = intent.getBooleanExtra("fromAuthorOtherWorks", false)
            val name = intent.getStringExtra("name") ?: ""
            val author = intent.getStringExtra("author") ?: ""
            val bookUrl = intent.getStringExtra("bookUrl") ?: ""
            val origin = intent.getStringExtra("origin") ?: ""
            val incomingCoverUrl = intent.getStringExtra("coverUrl").orEmpty()

            // 按 bookUrl 查到的记录必须校验 origin：同 URL 不同源是不同作品，
            // 不匹配就不用该记录，落到下面用传入字段建临时 Book，避免串书。
            fun originMatches(recordOrigin: String): Boolean =
                origin.isBlank() || recordOrigin == origin

            // 优先按点击作品的精确 URL 取数据，避免同名作者的其他书源记录覆盖当前作品。
            if (bookUrl.isNotBlank()) {
                appDb.bookDao.getBook(bookUrl)
                    ?.takeIf { originMatches(it.origin) }
                    ?.let { book ->
                        inBookshelf = !book.isNotShelf
                        applyIncomingCover(book, bookUrl, origin, incomingCoverUrl)
                        applyIncomingSearchFields(book, intent)
                        upBook(book)
                        return@execute
                    }
                appDb.searchBookDao.getSearchBook(bookUrl)
                    ?.takeIf { originMatches(it.origin) }
                    ?.toBook()?.let { book ->
                        applyIncomingCover(book, bookUrl, origin, incomingCoverUrl)
                        applyIncomingSearchFields(book, intent)
                        upBook(book)
                        return@execute
                    }
            }

            // 只有没有指定作品 URL 时，才允许按名称和作者回退到本地记录。
            if (bookUrl.isBlank()) {
                appDb.bookDao.getBook(name, author)
                    ?.takeIf { originMatches(it.origin) }
                    ?.let { storedBook ->
                        inBookshelf = !storedBook.isNotShelf
                        applyIncomingSearchFields(storedBook, intent)
                        upBook(storedBook)
                        return@execute
                    }
                appDb.searchBookDao.getFirstByNameAuthor(name, author)
                    ?.takeIf { originMatches(it.origin) }
                    ?.toBook()?.let { book ->
                        appDb.bookDao.getBook(book.bookUrl)
                            ?.takeIf { it.origin == book.origin }
                            ?.let {
                                inBookshelf = !it.isNotShelf
                            }
                        applyIncomingSearchFields(book, intent)
                        upBook(book)
                        return@execute
                    }
            }

            // 搜索记录不存在时，用点击卡片传入的数据立即建立详情对象，封面不必等待二次查询。
            if (bookUrl.isNotBlank() && name.isNotBlank()) {
                val tempBook = Book(
                    bookUrl = bookUrl,
                    name = name,
                    author = author,
                    origin = origin,
                    coverUrl = incomingCoverUrl.takeIf(String::isNotBlank),
                ).apply {
                    // 先带上点击卡片传入的 SearchBook 字段（type/variable/tocUrl/
                    // kind 等），搜索记录只补空缺且同样校验 origin，不串书。
                    applyIncomingSearchFields(this, intent, replaceType = true)
                    appDb.searchBookDao.getSearchBook(bookUrl)
                        ?.takeIf { origin.isBlank() || it.origin == origin }
                        ?.let { searchBook ->
                            if (coverUrl.isNullOrBlank()) coverUrl = searchBook.coverUrl
                            if (intro.isNullOrBlank()) intro = searchBook.intro
                            if (latestChapterTitle.isNullOrBlank()) {
                                latestChapterTitle = searchBook.latestChapterTitle
                            }
                            if (tocUrl.isBlank()) tocUrl = searchBook.tocUrl
                            if (originName.isBlank()) originName = searchBook.originName
                            if (kind.isNullOrBlank()) kind = searchBook.kind
                            if (variable.isNullOrBlank()) variable = searchBook.variable
                            if (type == 0) type = searchBook.type
                        }
                    applyIncomingCover(this, bookUrl, origin, incomingCoverUrl)
                }
                upBook(tempBook)
                return@execute
            }

            throw NoStackTraceException("未找到书籍")
        }.onError {
            val message = it.localizedMessage?.takeIf(String::isNotBlank) ?: "无法加载作品信息"
            AppLog.put("作品详情初始化失败: $message", it)
            detailLoadError.postValue(message)
            context.toastOnUi(message)
        }
    }

    private fun applyIncomingCover(book: Book, bookUrl: String, origin: String, coverUrl: String) {
        if (
            coverUrl.isNotBlank() &&
            bookUrl.isNotBlank() &&
            book.bookUrl == bookUrl &&
            (origin.isBlank() || book.origin == origin) &&
            book.coverUrl.isNullOrBlank() &&
            book.customCoverUrl.isNullOrBlank()
        ) {
            book.coverUrl = coverUrl
        }
    }

    /**
     * 把调用方传入的 SearchBook 字段合并到 Book：只补空缺，不覆盖库中已有值；
     * type 只并入媒体类型位（text/image/audio/video），避免把 notShelf 等
     * 书架状态位带进已收藏记录。临时 Book 传 replaceType=true 时整值采用。
     * 旧调用方不传这些 extra 时全部为空/0，行为不变。
     */
    private fun applyIncomingSearchFields(
        book: Book,
        intent: Intent,
        replaceType: Boolean = false,
    ) {
        val incomingType = intent.getIntExtra("type", 0)
        if (incomingType != 0) {
            book.type = if (replaceType) {
                incomingType
            } else {
                book.type or (incomingType and
                    (BookType.text or BookType.image or BookType.audio or BookType.video))
            }
        }
        intent.getStringExtra("tocUrl")?.takeIf { it.isNotBlank() }?.let {
            if (book.tocUrl.isBlank()) book.tocUrl = it
        }
        intent.getStringExtra("variable")?.takeIf { it.isNotBlank() }?.let {
            if (book.variable.isNullOrBlank()) book.variable = it
        }
        intent.getStringExtra("kind")?.takeIf { it.isNotBlank() }?.let {
            if (book.kind.isNullOrBlank()) book.kind = it
        }
        intent.getStringExtra("intro")?.takeIf { it.isNotBlank() }?.let {
            if (book.intro.isNullOrBlank()) book.intro = it
        }
        intent.getStringExtra("latestChapterTitle")?.takeIf { it.isNotBlank() }?.let {
            if (book.latestChapterTitle.isNullOrBlank()) book.latestChapterTitle = it
        }
        intent.getStringExtra("originName")?.takeIf { it.isNotBlank() }?.let {
            if (book.originName.isBlank()) book.originName = it
        }
        intent.getStringExtra("wordCount")?.takeIf { it.isNotBlank() }?.let {
            if (book.wordCount.isNullOrBlank()) book.wordCount = it
        }
    }

    /**
     * 详情/目录加载失败时写 detailLoadError，让等待开始播放的调用方能立刻
     * 结束等待并展示重试；但库里有缓存目录可兜底时不写错误，直接把缓存
     * 目录发出去，播放/阅读照常进行。
     */
    private fun postDetailLoadErrorIfNoCache(bookUrl: String, message: String) {
        execute {
            val cached = appDb.bookChapterDao.getChapterList(bookUrl)
            if (cached.any { !it.isVolume }) {
                chapterListData.postValue(cached)
            } else {
                detailLoadError.postValue(message)
            }
        }.onError {
            detailLoadError.postValue(message)
        }
    }

    fun upBook(intent: Intent) {
        execute {
            val name = intent.getStringExtra("name") ?: ""
            val author = intent.getStringExtra("author") ?: ""
            val origin = intent.getStringExtra("origin") ?: ""
            appDb.bookDao.getBook(name, author)
                ?.takeIf { origin.isBlank() || it.origin == origin }
                ?.let { book ->
                    inBookshelf = !book.isNotShelf
                    upBook(book)
                }
        }
    }

    private fun upBook(book: Book) {
        execute {
            bookSource = if (book.isLocal) {
                null
            } else {
                LineFollowHelper.resolveSourceForBook(book)?.also {
                    hasCustomBtn = it.customButton
                    // 后台异步预下载 jsLib URL，避免首次 useweb 渲染时主线程 runBlocking 卡住
                    SharedJsScope.prefetch(it.jsLib)
                }
            }
            AppLog.putReaderDebug(
                "[TOC] upBook入口快照: name=${book.name}, author=${book.author}, " +
                    "bookUrl=${book.bookUrl}, tocUrl='${book.tocUrl}', " +
                    "intro.len=${book.intro?.length ?: -1}, intro.prefix='${book.intro?.take(16) ?: "null"}', " +
                    "coverUrl='${book.coverUrl?.take(40) ?: "null"}', " +
                    "latestChapterTitle='${book.latestChapterTitle}', " +
                    "inBookshelf=$inBookshelf, isLocal=${book.isLocal}",
            )
            detailLoadError.postValue(null)
            bookData.postValue(book)
            upCoverByRule(book)
            if (book.tocUrl.isEmpty() && !book.isLocal) {
                AppLog.putReaderDebug("[TOC] upBook: tocUrl为空, 走loadBookInfo分支")
                loadBookInfo(book, runPreUpdateJs = inBookshelf)
            } else if (!book.isLocal && needsDetailVariableRefresh(book)) {
                // 已有 tocUrl 时原本只刷新目录、不重解析详情，详情规则写入的
                // genreUrl/profileUrl 变量（如 JSON 源 kind 规则里
                // book.putVariable("genreUrl:<标签>", url)）永远不会落到这份
                // book 上，标签点击只能回退全局搜索。源声明了这类映射而当前
                // book 缺失时，补跑一次详情解析把变量写回来。
                AppLog.putReaderDebug("[TOC] upBook: 缺详情联动变量, 补loadBookInfo")
                loadBookInfo(book, runPreUpdateJs = inBookshelf)
            } else {
                val chapterList = appDb.bookChapterDao.getChapterList(book.bookUrl)
                AppLog.putReaderDebug("[TOC] upBook: DB已有${chapterList.size}章, isTocPartialLoad=${AppConfig.isTocPartialLoad}")
                if (chapterList.isNotEmpty()) {
                    AppLog.putReaderDebug("[TOC] upBook: 仅刷新目录、不走loadBookInfo（intro停留在DB快照）")
                    chapterListData.postValue(chapterList)
                } else {
                    AppLog.putReaderDebug("[TOC] upBook: tocUrl非空但DB无目录，仅 loadChapter、不走loadBookInfo")
                    loadChapter(book, isFromBookInfo = true)
                }
            }
        }.onError {
            val message = it.localizedMessage?.takeIf(String::isNotBlank) ?: "作品数据初始化失败"
            AppLog.put("作品详情数据加载失败: $message", it)
            detailLoadError.postValue(message)
            context.toastOnUi(message)
        }
    }

    /**
     * 源的详情规则声明了 genreUrl/profileUrl 联动映射（JSON 源在
     * ruleBookInfo 的 @js: 里 book.putVariable，或纯 JS 源 getBookInfo
     * 返回 variable），但当前 book 的 variableMap 里没有对应映射时返回 true。
     * 只看已显示的 kind 标签是否缺映射，避免无映射源每次打开都重解析详情。
     */
    private fun needsDetailVariableRefresh(book: Book): Boolean {
        val source = bookSource ?: return false
        val ruleText = buildString {
            source.mainJs?.let { append(it) }
            val info = source.ruleBookInfo
            if (info != null) {
                append(info.kind.orEmpty())
                append(info.author.orEmpty())
                append(info.init.orEmpty())
                append(info.intro.orEmpty())
            }
            append(source.jsLib.orEmpty())
        }
        val declaresGenre = ruleText.contains("genreUrl")
        val declaresProfile = ruleText.contains("profileUrl")
        if (!declaresGenre && !declaresProfile) return false
        if (declaresGenre) {
            val tags = book.kind.orEmpty()
                .split(",", "\n", "|")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .filterNot {
                    it.startsWith("演员:") || it.startsWith("演员：") ||
                        it.startsWith("女优:") || it.startsWith("女优：") ||
                        it.startsWith("Actor:", ignoreCase = true) ||
                        it.startsWith("Actor：", ignoreCase = true)
                }
            // kind 还没解析出来（为空）时也要补解析，否则标签和映射都不会有
            if (tags.isEmpty()) return true
            if (tags.any { book.variableMap["genreUrl:$it"].isNullOrBlank() }) return true
        }
        if (declaresProfile && book.author.isNotBlank()) {
            val hasProfile = !book.variableMap["profileUrl:${book.author.trim()}"]
                .isNullOrBlank() || !book.variableMap["profileUrl"].isNullOrBlank()
            if (!hasProfile) return true
        }
        return false
    }

    private fun upCoverByRule(book: Book) {
        execute {
            if (book.coverUrl.isNullOrBlank() && book.customCoverUrl.isNullOrBlank()) {
                val coverUrl = BookCover.searchCover(book)
                if (coverUrl.isNullOrBlank()) {
                    return@execute
                }
                book.customCoverUrl = coverUrl
                bookData.postValue(book)
                if (inBookshelf) {
                    saveBook(book)
                }
            }
        }
    }

    fun refreshBook(book: Book) {
        executeLazy(executeContext = IO) {
            if (book.isLocal) {
                book.tocUrl = ""
                book.getRemoteUrl()?.let {
                    val bookWebDav = AppWebDav.defaultBookWebDav
                        ?: throw NoStackTraceException("webDav没有配置")
                    val remoteBook = bookWebDav.getRemoteBook(it)
                    if (remoteBook == null) {
                        book.origin = BookType.localTag
                    } else if (remoteBook.lastModify > book.lastCheckTime) {
                        val uri = bookWebDav.downloadRemoteBook(remoteBook)
                        book.bookUrl = if (uri.isContentScheme()) uri.toString() else uri.path!!
                        book.lastCheckTime = remoteBook.lastModify
                    }
                }
            } else {
                // 刷新时重新从数据库解析书源，避免依赖 upBook() 的异步初始化状态。
                bookSource = null
                bookSource = LineFollowHelper.resolveSourceForBook(book)
                    ?: throw NoStackTraceException("找不到作品对应的书源")
                if (book.originName != bookSource?.bookSourceName) {
                    book.originName = bookSource?.bookSourceName.orEmpty()
                }
            }
        }.onError {
            when (it) {
                is ObjectNotFoundException -> {
                    book.origin = BookType.localTag
                }

                else -> {
                    AppLog.put("刷新作品详情<${book.name}>失败", it)
                    context.toastOnUi(it.localizedMessage?.takeIf(String::isNotBlank) ?: "刷新作品详情失败")
                }
            }
        }.onFinally {
            if (book.isLocal || bookSource != null) {
                loadBookInfo(book, canReName = false, runPreUpdateJs = inBookshelf)
            }
        }.start()
    }

    fun loadBookInfo(
        book: Book,
        canReName: Boolean = true,
        runPreUpdateJs: Boolean = true,
        scope: CoroutineScope = viewModelScope,
    ) {
        if (book.isLocal) {
            LocalBook.upBookInfo(book)
            bookData.postValue(book)
            loadChapter(book)
        } else {
            val bookSource = bookSource ?: let {
                chapterListData.postValue(emptyList())
                detailLoadError.postValue(context.getString(R.string.error_no_source))
                context.toastOnUi(R.string.error_no_source)
                return
            }
            AppLog.putReaderDebug("[TOC] loadBookInfo开始: bookUrl=${book.bookUrl}")
            WebBook.getBookInfo(
                scope = scope,
                bookSource = bookSource,
                book = book,
                canReName = canReName,
                onAuthorParsed = { parsedBook ->
                    bookData.postValue(parsedBook)
                },
            ).onSuccess(IO) {
                    try {
                        AppLog.putReaderDebug(
                            "[TOC] loadBookInfo成功: bookUrl=${book.bookUrl}, isWebFile=${it.isWebFile}, " +
                                "tocUrl='${it.tocUrl}', intro.len=${it.intro?.length ?: -1}, " +
                                "intro.prefix='${it.intro?.take(16) ?: "null"}', " +
                                "coverUrl='${it.coverUrl?.take(40) ?: "null"}', " +
                                "latestChapterTitle='${it.latestChapterTitle}'",
                        )
                        val dbBook = appDb.bookDao.getBook(book.name, book.author)
                        if (!inBookshelf && dbBook != null && !dbBook.isNotShelf && dbBook.origin == book.origin) {
                            dbBook.updateTo(it)
                            inBookshelf = true
                        }
                        bookData.postValue(it)
                        if (inBookshelf) {
                            it.save()
                        } else {
                            // 未收藏时详情解析结果不落库，下次打开又回到旧
                            // SearchBook 快照，规则写入的 genreUrl/profileUrl
                            // 变量随之丢失。把变量/kind/tocUrl 回写搜索记录，
                            // 保证重开详情时标签映射还在。
                            runCatching {
                                appDb.searchBookDao.getSearchBook(it.bookUrl)?.let { record ->
                                    // 解析结果为空时不覆盖搜索记录已有值，
                                    // 避免一次解析失败把标签/变量/目录地址清掉。
                                    if (!it.variable.isNullOrBlank()) {
                                        record.variable = it.variable
                                    }
                                    if (!it.kind.isNullOrBlank()) {
                                        record.kind = it.kind
                                    }
                                    if (it.tocUrl.isNotBlank()) {
                                        record.tocUrl = it.tocUrl
                                    }
                                    appDb.searchBookDao.update(record)
                                }
                            }
                        }
                        if (it.isWebFile) {
                            AppLog.putReaderDebug("[TOC] loadBookInfo: isWebFile=true, 走loadWebFile分支")
                            loadWebFile(it)
                        } else {
                            AppLog.putReaderDebug("[TOC] loadBookInfo: 即将调用loadChapter, isLocal=${it.isLocal}, bookSource=${bookSource != null}")
                            try {
                                loadChapter(it, runPreUpdateJs, isFromBookInfo = true)
                                AppLog.putReaderDebug("[TOC] loadChapter调用完成")
                            } catch (e: Throwable) {
                                AppLog.putReaderDebug("[TOC] loadChapter调用异常: ${e.localizedMessage}", e)
                            }
                        }
                    } catch (e: Throwable) {
                        AppLog.putReaderDebug("[TOC] loadBookInfo onSuccess异常: ${e.localizedMessage}", e)
                    }
                }.onError {
                    AppLog.putReaderDebug("[TOC] loadBookInfo失败: bookUrl=${book.bookUrl}, error=${it.localizedMessage}", it)
                    context.toastOnUi(R.string.error_get_book_info)
                    // 有缓存目录兜底时不写错误（helper 内处理），否则写
                    // detailLoadError，等待开始播放的一方不用挂到超时。
                    postDetailLoadErrorIfNoCache(
                        book.bookUrl,
                        it.localizedMessage?.takeIf(String::isNotBlank)
                            ?: context.getString(R.string.error_get_book_info),
                    )
                }
        }
    }

    fun loadChapter(
        book: Book,
        runPreUpdateJs: Boolean = true,
        scope: CoroutineScope = viewModelScope,
        isFromBookInfo: Boolean = false,
    ) {
        AppLog.putReaderDebug("[TOC] loadChapter入口A")
        AppLog.putReaderDebug("[TOC] loadChapter入口B: bookUrl=" + book.bookUrl)
        AppLog.putReaderDebug("[TOC] loadChapter入口C: isLocal=" + book.isLocal)
        if (book.isLocal) {
            execute(scope) {
                LocalBook.getChapterList(book).let {
                    appDb.bookDao.update(book)
                    appDb.bookChapterDao.delByBook(book.bookUrl)
                    appDb.bookChapterDao.insert(*it.toTypedArray())
                    ReadBook.onChapterListUpdated(book)
                    chapterListData.postValue(it)
                }
            }.onError {
                context.toastOnUi("LoadTocError:${it.localizedMessage}")
                postDetailLoadErrorIfNoCache(
                    book.bookUrl,
                    it.localizedMessage?.takeIf(String::isNotBlank) ?: "目录加载失败",
                )
            }
        } else {
            val bookSource = bookSource ?: let {
                chapterListData.postValue(emptyList())
                detailLoadError.postValue(context.getString(R.string.error_no_source))
                context.toastOnUi(R.string.error_no_source)
                return
            }
            val oldBook = book.copy()
            if (AppConfig.isTocPartialLoad) {
                tocLoading.postValue(true)
                AppLog.putReaderDebug("[TOC] 部分加载开始, bookUrl=${book.bookUrl}")
                var oldChapters: List<BookChapter> = emptyList()
                var latestChapters: List<BookChapter> = emptyList()
                execute(scope) {
                    oldChapters = appDb.bookChapterDao.getChapterList(oldBook.bookUrl)
                    var firstEmitChapterSize: Int? = null
                    var hasShownNextTocLazyLoadToast = false
                    WebBook.getChapterListFlow(bookSource, book, runPreUpdateJs, isFromBookInfo = isFromBookInfo)
                        .collect { partial ->
                            val chapters = partial.chapters
                            latestChapters = chapters.toList()
                            AppLog.putReaderDebug("[TOC] Flow emit: count=${chapters.size}, isComplete=${partial.isComplete}, bookUrl=${book.bookUrl}")
                            if (chapters.isEmpty()) {
                                if (partial.isComplete) {
                                    // 目录加载完成但为空是终态：写错误让等待方
                                    // 结束等待（有缓存目录时 helper 会兜底）。
                                    postDetailLoadErrorIfNoCache(book.bookUrl, "暂无章节目录")
                                }
                                return@collect
                            }
                            val firstSize = firstEmitChapterSize
                            if (firstSize == null) {
                                firstEmitChapterSize = chapters.size
                            } else if (!hasShownNextTocLazyLoadToast && chapters.size > firstSize) {
                                hasShownNextTocLazyLoadToast = true
                                context.toastOnUi("下一页目录懒加载已成功执行")
                            }
                            if (partial.isComplete) {
                                updatePartialBookChapterSummary(book, chapters, oldBook.totalChapterNum)
                                // 目录全部加载完成
                                if (inBookshelf) {
                                    saveShelfBook(oldBook, book, removeUpdateError = true)
                                } else {
                                    book.addType(BookType.notShelf)
                                    book.save()
                                }
                                replaceBookChapters(oldBook, chapters)
                                if (inBookshelf) {
                                    ReadBook.onChapterListUpdated(book)
                                }
                                chapterListData.postValue(chapters)
                            } else {
                                // 中间过程：增量保存到数据库，通知目录视图刷新
                                updatePartialBookChapterSummary(book, chapters, oldBook.totalChapterNum)
                                if (inBookshelf) {
                                    saveShelfBook(oldBook, book)
                                } else {
                                    book.addType(BookType.notShelf)
                                    book.save()
                                }
                                savePartialBookChapters(chapters)
                                chapterListData.postValue(chapters)
                                ReadBook.onChapterListUpdated(book, loadContent = false, isIncremental = true)
                            }
                            postEvent(EventBus.TOC_PARTIAL_LOADED, book.bookUrl)
                        }
                }.onError(IO) {
                    if (oldChapters.isNotEmpty()) {
                        restoreCachedChapterList(oldBook, book, oldChapters, latestChapters)
                        chapterListData.postValue(oldChapters)
                        AppLog.put("${context.getString(R.string.toc_load_failed_using_cache)}\n${it.localizedMessage}", it)
                        context.toastOnUi(R.string.toc_load_failed_using_cache)
                    } else {
                        chapterListData.postValue(emptyList())
                        detailLoadError.postValue(
                            it.localizedMessage?.takeIf(String::isNotBlank)
                                ?: context.getString(R.string.error_get_chapter_list),
                        )
                        AppLog.put("${context.getString(R.string.error_get_chapter_list)}\n${it.localizedMessage}", it)
                        context.toastOnUi(R.string.error_get_chapter_list)
                    }
                }.onFinally {
                    tocLoading.postValue(false)
                    postEvent(EventBus.TOC_LOAD_COMPLETE, book.bookUrl)
                }
            } else {
                WebBook.getChapterList(scope, bookSource, book, runPreUpdateJs, isFromBookInfo = isFromBookInfo)
                    .onSuccess(IO) {
                        if (inBookshelf) {
                            saveShelfBook(oldBook, book, removeUpdateError = true)
                            replaceBookChapters(oldBook, it)
                            ReadBook.onChapterListUpdated(book)
                        }
                        chapterListData.postValue(it)
                        if (it.none { chapter -> !chapter.isVolume }) {
                            // 成功但无可用章节也是终态，写错误结束等待；
                            // 有缓存目录时 helper 兜底不写。
                            postDetailLoadErrorIfNoCache(book.bookUrl, "暂无章节目录")
                        }
                    }.onError {
                        val oldChapters = appDb.bookChapterDao.getChapterList(oldBook.bookUrl)
                        if (oldChapters.isNotEmpty()) {
                            // 有缓存目录兜底：不写 detailLoadError。
                            bookData.postValue(oldBook)
                            chapterListData.postValue(oldChapters)
                            AppLog.put("${context.getString(R.string.toc_load_failed_using_cache)}\n${it.localizedMessage}", it)
                            context.toastOnUi(R.string.toc_load_failed_using_cache)
                        } else {
                            chapterListData.postValue(emptyList())
                            detailLoadError.postValue(
                                it.localizedMessage?.takeIf(String::isNotBlank)
                                    ?: context.getString(R.string.error_get_chapter_list),
                            )
                            AppLog.put("${context.getString(R.string.error_get_chapter_list)}\n${it.localizedMessage}", it)
                            context.toastOnUi(R.string.error_get_chapter_list)
                        }
                    }
            }
        }
    }

    private fun updatePartialBookChapterSummary(
        book: Book,
        chapters: List<BookChapter>,
        baseTotalChapterNum: Int,
    ) {
        val replaceRules = ContentProcessor.get(book).getTitleReplaceRules()
        val replaceBook = book.toReplaceBook()
        val currentChapter = chapters.getOrNull(book.durChapterIndex) ?: chapters.firstOrNull()
        if (book.durChapterTitle.isNullOrBlank()) {
            book.durChapterTitle = currentChapter?.getDisplayTitle(
                replaceRules,
                book.getUseReplaceRule(),
                replaceBook = replaceBook,
            )
        }
        if (baseTotalChapterNum < chapters.size) {
            book.lastCheckCount = chapters.size - baseTotalChapterNum
            book.latestChapterTime = System.currentTimeMillis()
        }
        book.lastCheckTime = System.currentTimeMillis()
        book.totalChapterNum = chapters.size
        book.latestChapterTitle = chapters.getOrElse(book.simulatedTotalChapterNum() - 1) { chapters.last() }
            .getDisplayTitle(
                replaceRules,
                book.getUseReplaceRule(),
                replaceBook = replaceBook,
            )
    }

    private fun saveShelfBook(
        oldBook: Book,
        book: Book,
        removeUpdateError: Boolean = false,
    ) {
        book.sync(oldBook)
        if (removeUpdateError) {
            book.removeType(BookType.updateError)
        }
        if (oldBook.bookUrl == book.bookUrl) {
            appDb.bookDao.update(book)
        } else {
            appDb.bookDao.replace(oldBook, book)
            BookHelp.updateCacheFolder(oldBook, book)
        }
    }

    private fun replaceBookChapters(oldBook: Book, chapters: List<BookChapter>) {
        appDb.bookChapterDao.delByBook(oldBook.bookUrl)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
    }

    private fun savePartialBookChapters(chapters: List<BookChapter>) {
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
    }

    /** 目录刷新失败时恢复旧目录、书籍信息和因标题/排序变化而改名的缓存文件。 */
    private fun restoreCachedChapterList(
        oldBook: Book,
        currentBook: Book,
        oldChapters: List<BookChapter>,
        latestChapters: List<BookChapter>,
    ) {
        if (latestChapters.isNotEmpty()) {
            BookHelp.createChapterCacheMigrator(currentBook, latestChapters).migrate(oldChapters)
        }
        if (currentBook.bookUrl != oldBook.bookUrl) {
            appDb.bookChapterDao.delByBook(currentBook.bookUrl)
        }
        appDb.bookChapterDao.delByBook(oldBook.bookUrl)
        appDb.bookChapterDao.insert(*oldChapters.toTypedArray())
        if (appDb.bookDao.has(oldBook.bookUrl)) {
            appDb.bookDao.update(oldBook)
        }
        if (inBookshelf) {
            ReadBook.onChapterListUpdated(oldBook, loadContent = false)
        }
        bookData.postValue(oldBook)
    }

    fun loadGroup(groupId: Long, success: ((groupNames: String?) -> Unit)) {
        execute {
            appDb.bookGroupDao.getGroupNames(groupId).joinToString(",")
        }.onSuccess {
            success.invoke(it)
        }
    }

    private fun loadWebFile(book: Book) {
        execute {
            webFiles.clear()
            val fileNameNoExtension = if (book.author.isBlank()) {
                book.name
            } else {
                "${book.name} 作者：${book.author}"
            }
            book.downloadUrls!!.map {
                val analyzeUrl = AnalyzeUrl(
                    it,
                    source = bookSource,
                    coroutineContext = coroutineContext,
                )
                var mFileName = UrlUtil.getFileName(analyzeUrl)
                    ?: fileNameNoExtension
                analyzeUrl.type?.let { suffix ->
                    mFileName += ".$suffix"
                }
                WebFile(it, mFileName)
            }
        }.onError {
            context.toastOnUi("LoadWebFileError\n${it.localizedMessage}")
        }.onSuccess {
            webFiles.addAll(it)
            book.latestChapterTitle = "已下载"
            bookData.postValue(book)
            chapterListData.postValue(emptyList())
        }
    }

    /* 导入或者下载在线文件 */
    fun <T> importOrDownloadWebFile(webFile: WebFile, success: ((T) -> Unit)?) {
        bookSource ?: return
        execute {
            waitDialogData.postValue(true)
            if (webFile.isSupported) {
                val book = LocalBook.importFileOnLine(
                    webFile.url,
                    bookData.value!!.getExportFileName(webFile.suffix),
                    bookSource,
                )
                changeToLocalBook(book)
            } else {
                LocalBook.saveBookFile(
                    webFile.url,
                    bookData.value!!.getExportFileName(webFile.suffix),
                    bookSource,
                )
            }
        }.onSuccess {
            @Suppress("unchecked_cast")
            success?.invoke(it as T)
        }.onError {
            when (it) {
                is NoBooksDirException -> actionLive.postValue("selectBooksDir")
                else -> {
                    AppLog.put("ImportWebFileError\n${it.localizedMessage}", it)
                    context.toastOnUi("ImportWebFileError\n${it.localizedMessage}")
                    webFiles.remove(webFile)
                }
            }
        }.onFinally {
            waitDialogData.postValue(false)
        }
    }

    fun getArchiveFilesName(archiveFileUri: Uri, onSuccess: (List<String>) -> Unit) {
        execute {
            ArchiveUtils.getArchiveFilesName(archiveFileUri) {
                AppPattern.bookFileRegex.matches(it)
            }
        }.onError {
            AppLog.put("getArchiveEntriesName Error:\n${it.localizedMessage}", it)
            context.toastOnUi("getArchiveEntriesName Error:\n${it.localizedMessage}")
        }.onSuccess {
            onSuccess.invoke(it)
        }
    }

    fun importArchiveBook(
        archiveFileUri: Uri,
        archiveEntryName: String,
        success: ((Book) -> Unit)? = null,
    ) {
        execute {
            val suffix = archiveEntryName.substringAfterLast(".")
            LocalBook.importArchiveFile(
                archiveFileUri,
                bookData.value!!.getExportFileName(suffix),
            ) {
                it.contains(archiveEntryName)
            }.first()
        }.onSuccess {
            val book = changeToLocalBook(it)
            success?.invoke(book)
        }.onError {
            AppLog.put("importArchiveBook Error:\n${it.localizedMessage}", it)
            context.toastOnUi("importArchiveBook Error:\n${it.localizedMessage}")
        }
    }

    fun changeTo(source: BookSource, book: Book, toc: List<BookChapter>) {
        changeSourceCoroutine?.cancel()
        changeSourceCoroutine = execute {
            bookSource = source.also {
                hasCustomBtn = it.customButton
            }
            val oldBook = bookData.value
            if (oldBook != null && oldBook.origin != book.origin && oldBook.bookUrl == book.bookUrl) {
                ExoPlayerHelper.clearVideoBookCache(oldBook)
            }
            oldBook?.migrateTo(book, toc)
            if (book.isWebFile) {
                loadWebFile(book)
            }
            if (inBookshelf) {
                book.removeType(BookType.updateError)
                bookData.value?.delete()
                appDb.bookDao.insert(book)
                appDb.bookChapterDao.insert(*toc.toTypedArray())
            }
            bookData.postValue(book)
            chapterListData.postValue(toc)
        }.onFinally {
            postEvent(EventBus.SOURCE_CHANGED, book.bookUrl)
        }
    }

    fun topBook() {
        execute {
            bookData.value?.let { book ->
                val minOrder = appDb.bookDao.minOrder
                book.order = minOrder - 1
                book.durChapterTime = System.currentTimeMillis()
                appDb.bookDao.update(book)
            }
        }
    }

    fun saveBook(book: Book?, success: (() -> Unit)? = null) {
        book ?: return
        execute {
            if (book.order == 0) {
                book.order = appDb.bookDao.minOrder - 1
            }
            // 进度只认同一作品（bookUrl+origin），不再按 name+author 拿
            // 另一本书的进度覆盖；含卷内序号，保持进度口径一致。
            appDb.bookDao.getBook(book.bookUrl)
                ?.takeIf { book.origin.isBlank() || it.origin == book.origin }
                ?.let {
                    book.durChapterIndex = it.durChapterIndex
                    book.durChapterPos = it.durChapterPos
                    book.durChapterTitle = it.durChapterTitle
                    book.durVolumeIndex = it.durVolumeIndex
                    book.chapterInVolumeIndex = it.chapterInVolumeIndex
                }
            book.save()
            if (ReadBook.book?.isSameNameAuthor(book) == true) {
                ReadBook.book = book
            } else if (AudioPlay.book?.isSameNameAuthor(book) == true) {
                AudioPlay.book = book
            }
        }.onSuccess {
            success?.invoke()
        }
    }

    /**
     * 将书籍标签注册进所属用户分组的标签配置，与管理标签"添加标签"语义一致：
     * 标签在 bookshelfGroupTags 中持久化，即使书籍移除标签后仍保留在分组标签列表中。
     */
    fun registerBookTags(book: Book, tags: List<String>) {
        if (tags.isEmpty()) return
        execute {
            val bookGroups = appDb.bookGroupDao.all
                .map { it.groupId }
                .filter { it > 0 && book.group and it > 0L }
            if (bookGroups.isEmpty()) return@execute
            val configMap = AppConfig.bookshelfGroupTags.toMutableMap()
            var changed = false
            bookGroups.forEach { groupId ->
                val merged = BookTagManagement.mergeTags(configMap[groupId].orEmpty(), tags)
                if (merged != configMap[groupId]) {
                    configMap[groupId] = merged
                    changed = true
                }
            }
            if (changed) {
                AppConfig.bookshelfGroupTags = configMap
            }
        }
    }

    fun saveChapterList(success: (() -> Unit)?) {
        execute {
            chapterListData.value?.let {
                appDb.bookChapterDao.insert(*it.toTypedArray())
            }
        }.onSuccess {
            success?.invoke()
        }
    }

    fun addToBookshelf(success: (() -> Unit)?, groupId: Long? = null) { // 点击书架按钮或在加分组时触发
        execute {
            inBookshelf = true // 尽早设置，防止loadChapter并发重新添加notShelf标记
            bookData.value?.let { book ->
                book.removeType(BookType.notShelf)
                if (groupId != null) {
                    AppLog.put("addToBookshelf: 设置groupId=$groupId, bookUrl=${book.bookUrl}")
                    book.group = groupId
                }
                if (book.order == 0) {
                    book.order = appDb.bookDao.minOrder - 1
                }
                // 同 saveBook：进度按 bookUrl+origin 查，含卷内序号。
                appDb.bookDao.getBook(book.bookUrl)
                    ?.takeIf { book.origin.isBlank() || it.origin == book.origin }
                    ?.let {
                        book.durChapterIndex = it.durChapterIndex
                        book.durChapterPos = it.durChapterPos
                        book.durChapterTitle = it.durChapterTitle
                        book.durVolumeIndex = it.durVolumeIndex
                        book.chapterInVolumeIndex = it.chapterInVolumeIndex
                    }
                if (ReadBook.book?.isSameNameAuthor(book) == true) {
                    ReadBook.book = book
                    ReadBook.inBookshelf = true
                } else if (AudioPlay.book?.isSameNameAuthor(book) == true) {
                    AudioPlay.book = book
                    AudioPlay.inBookshelf = true
                } else if (ReadManga.book?.isSameNameAuthor(book) == true) {
                    ReadManga.inBookshelf = true
                }
                book.save()
                SourceCallBack.callBackBook(SourceCallBack.ADD_BOOK_SHELF, bookSource, book)
            }
            chapterListData.value?.let {
                appDb.bookChapterDao.insert(*it.toTypedArray())
            }
        }.onError {
            inBookshelf = false // 保存失败时回滚状态，避免UI与数据库不一致
            AppLog.put("加入书架失败: ${it.localizedMessage}", it)
        }.onSuccess {
            success?.invoke()
        }
    }

    fun getBook(toastNull: Boolean = true): Book? {
        val book = bookData.value
        if (toastNull && book == null) {
            context.toastOnUi("book is null")
        }
        return book
    }

    fun delBook(
        deleteOriginal: Boolean = false,
        clearSearchBooks: Boolean = true,
        success: (() -> Unit)? = null,
    ) {
        execute {
            bookData.value?.let { book ->
                book.delete()
                inBookshelf = false
                if (clearSearchBooks) {
                    // 清除该书对应书源+作者的作者其他作品缓存
                    appDb.searchBookDao.clearByOriginAuthor(book.origin, book.author)
                }
                if (book.isLocal) {
                    // 本地书由 LocalBook 一并清缓存与封面
                    LocalBook.deleteBook(book, deleteOriginal)
                } else {
                    // 移出书架要连缓存一起清：缓存清单会让 clearInvalidCache 跳过该目录，
                    // 不清的话这份缓存会一直占着空间
                    BookHelp.clearCache(book)
                }
            }
        }.onSuccess {
            success?.invoke()
        }
    }

    fun clearCache(book: Book) {
        execute {
            BookHelp.clearCache(book)
            if (ReadBook.book?.bookUrl == book.bookUrl) {
                ReadBook.clearTextChapter()
            }
            if (ReadManga.book?.bookUrl == book.bookUrl) {
                ReadManga.clearMangaChapter()
            }
        }.onSuccess {
            context.toastOnUi(R.string.clear_cache_success)
        }.onError {
            context.toastOnUi("清理缓存出错\n${it.localizedMessage}")
        }
    }

    fun upEditBook() {
        bookData.value?.let {
            appDb.bookDao.getBook(it.bookUrl)?.let { book ->
                bookData.postValue(book)
            }
        }
    }

    private fun changeToLocalBook(localBook: Book): Book = LocalBook.mergeBook(localBook, bookData.value).let {
        bookData.postValue(it)
        loadChapter(it)
        inBookshelf = true
        it
    }

    fun onButtonClick(activity: AppCompatActivity, name: String, click: String) {
        val source = bookSource ?: return
        val book = bookData.value ?: return
        execute {
            val java = SourceLoginJsExtensions(activity, source)
            runScriptWithContext {
                source.evalJS(click) {
                    put("result", null)
                    put("java", java)
                    put("book", book)
                }
            }
        }.onError {
            AppLog.put("${source.bookSourceName}: ${it.localizedMessage}", it)
            context.toastOnUi("$name click error\n${it.localizedMessage}")
        }
    }

    data class WebFile(
        val url: String,
        val name: String,
    ) {

        override fun toString(): String = name

        // 后缀
        val suffix: String = UrlUtil.getSuffix(name)

        // txt epub umd pdf等文件
        val isSupported: Boolean = AppPattern.bookFileRegex.matches(name)

        // 压缩包形式的txt epub umd pdf文件
        val isSupportDecompress: Boolean = AppPattern.archiveFileRegex.matches(name)
    }

    // 当前视频相关推荐：使用当前章节播放页 + 当前书源发现列表规则解析，不改动目录数据。
    fun prepareRecommendedVideos(book: Book) {
        val key = "${book.bookUrl}\n${book.origin}\n${book.durChapterIndex}"
        if (recommendedVideosBookKey != key) {
            recommendedVideosBookKey = key
            recommendedVideosData.value = recommendedVideosCache[key]?.let {
                RecommendedVideosState.Success(it)
            } ?: RecommendedVideosState.Idle
        }
    }

    fun loadRecommendedVideos(forceRefresh: Boolean = false) {
        val book = bookData.value ?: return
        val source = bookSource ?: run {
            recommendedVideosData.value = RecommendedVideosState.Error("当前书籍没有可用书源")
            return
        }
        if (!book.isVideo || book.isLocal) {
            recommendedVideosData.value = RecommendedVideosState.Error("相关推荐仅支持网络视频书籍")
            return
        }
        val savedRuleConfig = getRecommendedVideoRuleConfig(source)
        val useCustomRule = savedRuleConfig?.enabled == true
        val exploreRule = if (useCustomRule) {
            savedRuleConfig.toExploreRule()
        } else {
            source.ruleExplore
        }
        if (exploreRule?.bookList.isNullOrBlank()) {
            recommendedVideosData.value = RecommendedVideosState.Error(
                if (useCustomRule) "自定义推荐视频规则未填写列表选择器" else "当前书源未配置可用于相关推荐的发现列表规则",
            )
            return
        }
        val key = "${book.bookUrl}\n${book.origin}\n${book.durChapterIndex}"
        recommendedVideosBookKey = key
        if (!forceRefresh) {
            recommendedVideosCache[key]?.let {
                recommendedVideosData.value = RecommendedVideosState.Success(it)
                return
            }
        }
        recommendedVideosData.value = RecommendedVideosState.Loading
        execute {
            val chapters = appDb.bookChapterDao.getChapterList(book.bookUrl)
            val chapter = chapters.getOrNull(book.durChapterIndex)
                ?: throw NoStackTraceException("未找到当前播放章节")
            if (chapter.url.isBlank()) throw NoStackTraceException("当前章节没有播放页地址")
            val requestUrl = if (useCustomRule) {
                savedRuleConfig?.requestUrl.orEmpty()
                    .replace("{chapterUrl}", chapter.url)
                    .replace("{url}", chapter.url)
                    .replace("{bookUrl}", book.bookUrl)
                    .replace("{bookName}", book.name)
                    .replace("{author}", book.author)
                    .replace("{page}", "1")
                    .ifBlank { chapter.url }
            } else {
                chapter.url
            }
            val requestSource = if (useCustomRule) {
                source.copy(ruleExplore = exploreRule)
            } else {
                source
            }
            val items = WebBook.exploreBookAwait(requestSource, requestUrl, 1)
                .onEach { it.releaseHtmlData() }
                .filterNot {
                    it.bookUrl == book.bookUrl ||
                        (it.name.trim() == book.name.trim() && it.author.trim() == book.author.trim())
                }
                .distinctBy { it.bookUrl.ifBlank { "${it.name.trim()}-${it.author.trim()}" } }
            recommendedVideosCache[key] = items
            items
        }.onSuccess {
            recommendedVideosData.postValue(
                if (it.isEmpty()) RecommendedVideosState.Empty else RecommendedVideosState.Success(it),
            )
        }.onError {
            AppLog.put("获取视频相关推荐失败\n${it.localizedMessage}", it)
            recommendedVideosData.postValue(
                RecommendedVideosState.Error(it.localizedMessage ?: it.javaClass.simpleName),
            )
        }
    }

    private fun getRecommendedVideoRuleConfig(source: BookSource): RecommendedVideoRuleConfig? {
        val key = "book_info_recommended_video_rule_${source.bookSourceUrl}"
        val raw = context.getSharedPreferences("book_info_recommended_video_rules", 0)
            .getString(key, null)
            ?: return null
        return runCatching {
            io.legado.app.utils.GSON.fromJson(raw, RecommendedVideoRuleConfig::class.java)
        }.getOrNull()
    }

    data class RecommendedVideoRuleConfig(
        var enabled: Boolean = false,
        var requestUrl: String = "{chapterUrl}",
        var bookList: String = "",
        var name: String = "",
        var author: String = "",
        var intro: String = "",
        var kind: String = "",
        var lastChapter: String = "",
        var updateTime: String = "",
        var bookUrl: String = "",
        var coverUrl: String = "",
        var wordCount: String = "",
    ) {
        fun toExploreRule() = ExploreRule(
            bookList = bookList,
            name = name,
            author = author,
            intro = intro,
            kind = kind,
            lastChapter = lastChapter,
            updateTime = updateTime,
            bookUrl = bookUrl,
            coverUrl = coverUrl,
            wordCount = wordCount,
        )
    }

    sealed class RecommendedVideosState {
        object Idle : RecommendedVideosState()
        object Loading : RecommendedVideosState()
        object Empty : RecommendedVideosState()
        data class Success(val books: List<SearchBook>) : RecommendedVideosState()
        data class Error(val message: String) : RecommendedVideosState()
    }

    // 作者其他作品相关方法
    fun prepareAuthorOtherWorks(book: Book) {
        val key = "${book.name}\n${book.author}\n${book.origin}"
        if (authorOtherWorksBookKey != key) {
            authorOtherWorksBookKey = key
            authorOtherWorksData.value = AuthorOtherWorksState.Idle
            loadCachedAuthorOtherWorks(book)
        }
    }

    private fun loadCachedAuthorOtherWorks(book: Book) {
        val source = bookSource ?: return
        val author = normalizeAuthor(book.author)
        if (author.isBlank()) return
        execute {
            val cachedBooks = appDb.searchBookDao.getByOriginAuthor(source.bookSourceUrl, author)
            if (cachedBooks.isEmpty()) {
                return@execute emptyList<SearchBook>()
            }
            filterAuthorOtherWorks(book, cachedBooks, author)
        }.onSuccess { items ->
            if (items.isNotEmpty()) {
                authorOtherWorksData.postValue(AuthorOtherWorksState.Success(items))
            }
        }.onError {
            AppLog.put("加载缓存的作者其他作品失败\n${it.localizedMessage}", it)
        }
    }

    fun searchAuthorOtherWorks(authorName: String) {
        val book = bookData.value ?: return
        val source = bookSource ?: let {
            authorOtherWorksData.value = AuthorOtherWorksState.Error(context.getString(R.string.error_no_source))
            return
        }
        val author = normalizeAuthor(authorName)
        if (author.isBlank()) {
            authorOtherWorksData.value = AuthorOtherWorksState.Empty
            return
        }
        authorOtherWorksData.value = AuthorOtherWorksState.Loading
        execute {
            val items = WebBook.searchBookAwait(
                bookSource = source,
                key = author,
                page = 1,
                filter = { _, itemAuthor, _ ->
                    normalizeAuthor(itemAuthor) == author
                },
            ).onEach {
                it.releaseHtmlData()
            }.let { filterAuthorOtherWorks(book, it, author) }
            if (items.isNotEmpty()) {
                appDb.searchBookDao.insert(*items.toTypedArray())
            }
            items
        }.onSuccess {
            authorOtherWorksData.postValue(
                if (it.isEmpty()) AuthorOtherWorksState.Empty else AuthorOtherWorksState.Success(it),
            )
        }.onError {
            AppLog.put("搜索作者其他作品失败\n${it.localizedMessage}", it)
            authorOtherWorksData.postValue(
                AuthorOtherWorksState.Error(it.localizedMessage ?: it.javaClass.simpleName),
            )
        }
    }

    private fun filterAuthorOtherWorks(book: Book, books: List<SearchBook>, authorName: String): List<SearchBook> {
        val author = normalizeAuthor(authorName)
        val currentName = book.name.trim()
        return books.filter {
            normalizeAuthor(it.author) == author &&
                !(author == normalizeAuthor(book.author) && it.name.trim() == currentName)
        }.distinctBy {
            "${it.name.trim()}-${it.author.trim()}"
        }
    }

    private fun normalizeAuthor(author: String): String = author.trim()

    fun getBookShelfState(book: SearchBook): BookShelfState = BookshelfMatcher.getState(book.name, book.author, book.bookUrl)

    /**
     * 将作者其他作品中的书籍加入书架
     */
    fun addAuthorOtherWorkToBookshelf(book: SearchBook) {
        execute {
            val bookEntity = book.toBook()
            appDb.bookDao.insert(bookEntity)
            // BookshelfMatcher 会通过 flowShelfKeys() 自动感知 DB 变化并刷新
        }.onError {
            AppLog.put("加入书架失败", it)
        }
    }

    sealed class AuthorOtherWorksState {
        object Idle : AuthorOtherWorksState()
        object Loading : AuthorOtherWorksState()
        object Empty : AuthorOtherWorksState()
        data class Success(val books: List<SearchBook>) : AuthorOtherWorksState()
        data class Error(val message: String) : AuthorOtherWorksState()
    }
}
