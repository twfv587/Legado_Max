package io.legado.app.model.jsSource

import io.legado.app.R
import io.legado.app.constant.BookSourceType
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.utils.InfoMap
import io.legado.app.exception.ContentEmptyException
import io.legado.app.exception.NoStackTraceException
import io.legado.app.exception.TocEmptyException
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.ContentProcessor
import io.legado.app.help.book.addType
import io.legado.app.help.book.isWebFile
import io.legado.app.help.book.simulatedTotalChapterNum
import io.legado.app.help.source.getBookType
import io.legado.app.model.Debug
import kotlinx.coroutines.ensureActive
import splitties.init.appCtx
import kotlin.coroutines.coroutineContext

/**
 * 单文件 JS 书源的五个业务入口：搜索 / 发现 / 详情 / 目录 / 正文。
 *
 * 与声明式书源的区别只在「数据怎么来」：这里调脚本函数并解析 JSON，之后的入库、缓存、
 * 正文保存、目录字段回填都尽量复用主流程已有的辅助（[ContentProcessor]、[BookHelp] 等）。
 *
 * 约定：脚本返回值不合法时抛异常，让上层按普通书源失败处理；单条数据不合法时只丢弃该条
 * 并记调试日志（见 [JsSourceMarshaller]）。
 */
object JsSourceBook {

    /**
     * 获取网站侧边分类菜单。函数可选；旧 JS 书源未实现时返回空列表。
     */
    suspend fun getExploreCategoriesAwait(source: BookSource): List<ExploreKind> {
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getExploreCategories",
            emptyList(),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        return JsSourceMarshaller.parseExploreCategories(json, source)
    }


    /**
     * 搜索。`filter` 与声明式书源一致，用于「精准搜索」等场景的二次过滤。
     */
    suspend fun getSearchSortsAwait(source: BookSource, key: String): List<JsProfileSortOption> {
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getSearchSorts",
            listOf("key" to key),
        )
        return JsProfileMarshaller.parseProfileWorkSorts(json)
    }

    suspend fun getSearchFiltersAwait(source: BookSource, key: String): List<JsProfileFilter> {
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getSearchFilters",
            listOf("key" to key),
        )
        return JsProfileMarshaller.parseProfileWorkFilters(json)
    }

    /**
     * 搜索。旧 JS 源仍按 search(key, page) 调用；只有用户选择查询条件时才使用扩展签名。
     */
    suspend fun searchAwait(
        source: BookSource,
        key: String,
        page: Int? = 1,
        filter: ((name: String, author: String, kind: String?) -> Boolean)? = null,
        sortKey: String? = null,
        filters: Map<String, String> = emptyMap(),
    ): ArrayList<SearchBook> {
        val engine = JsSourceEngine(source, coroutineContext)
        val json = if (sortKey.isNullOrBlank() && filters.isEmpty()) {
            engine.callFunction(
                "search",
                listOf("key" to key, "page" to (page ?: 1)),
            )
        } else {
            engine.callExpression(
                "search(key, page, sortKey, JSON.parse(filtersJson))",
                listOf(
                    "key" to key,
                    "page" to (page ?: 1),
                    "sortKey" to sortKey,
                    "filtersJson" to io.legado.app.utils.GSON.toJson(filters),
                ),
            )
        }
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        val books = JsSourceMarshaller.parseSearchBooks(json, source)
        if (filter != null) books.removeAll { !filter(it.name, it.author, it.kind) }
        Debug.log(source.bookSourceUrl, "◇JS源搜索完成，共${books.size}条")
        return books
    }

    /**
     * 发现。`url` 即书源 `exploreUrl` 里配置的地址。
     * JS 书源可选实现 getExploreSorts / getExploreFilters；只有实际选择服务端排序或筛选时，
     * 才使用 explore(url, page, sortKey, filters) 扩展签名，旧书源仍按 explore(url, page) 调用。
     */
    suspend fun getExploreSortsAwait(source: BookSource, url: String): List<JsProfileSortOption> {
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getExploreSorts",
            listOf("url" to url),
        )
        return JsProfileMarshaller.parseProfileWorkSorts(json)
    }

    suspend fun getExploreFiltersAwait(source: BookSource, url: String): List<JsProfileFilter> {
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getExploreFilters",
            listOf("url" to url),
        )
        return JsProfileMarshaller.parseProfileWorkFilters(json)
    }

    suspend fun exploreAwait(
        source: BookSource,
        url: String,
        page: Int? = 1,
        infoMap: InfoMap? = null,
        sortKey: String? = null,
        filters: Map<String, String> = emptyMap(),
    ): ArrayList<SearchBook> {
        val engine = JsSourceEngine(source, coroutineContext)
        val infoBindings = infoMap?.let { listOf("infoMap" to (it as Any?)) }.orEmpty()
        val json = if (sortKey.isNullOrBlank() && filters.isEmpty()) {
            // 未选择服务端排序/筛选时仍按旧签名调用，避免改变旧 JS 源第三个参数的既有含义。
            engine.callFunction(
                "explore",
                listOf("url" to url, "page" to (page ?: 1)),
                infoBindings,
            )
        } else {
            val bindings = buildList {
                add("url" to url)
                add("page" to (page ?: 1))
                add("sortKey" to sortKey)
                add("filtersJson" to io.legado.app.utils.GSON.toJson(filters))
                infoMap?.let { add("infoMap" to (it as Any?)) }
            }
            engine.callExpression(
                "explore(url, page, sortKey, JSON.parse(filtersJson))",
                bindings,
            )
        }
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        val books = JsSourceMarshaller.parseSearchBooks(json, source)
        Debug.log(source.bookSourceUrl, "◇JS源发现完成，共${books.size}条")
        return books
    }

    /**
     * 详情。`getBookInfo` 是可选函数：脚本没写就沿用搜索阶段字段，
     * 但仍会补齐 `tocUrl` 兜底、文件源下载链接校验。
     */
    suspend fun getBookInfoAwait(
        source: BookSource,
        book: Book,
        canReName: Boolean,
        onAuthorParsed: ((Book) -> Unit)? = null,
    ): Book {
        val originalAuthor = book.author
        book.addType(source.getBookType())
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "getBookInfo",
            listOf("book" to book),
        )
        if (json == null) {
            Debug.log(source.bookSourceUrl, "≡getBookInfo 未定义或无返回，沿用搜索阶段字段")
        }
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 20)
        JsSourceMarshaller.mergeBookInfo(book, json, source, canReName)
        if (book.author.isNotBlank() && book.author != originalAuthor) {
            onAuthorParsed?.invoke(book.copy())
        }
        if (source.bookSourceType == BookSourceType.file) {
            book.addType(source.getBookType())
        }
        if (!book.isWebFile && book.tocUrl.isBlank()) book.tocUrl = book.bookUrl
        if (book.isWebFile && book.downloadUrls.isNullOrEmpty()) {
            throw NoStackTraceException(appCtx.getString(R.string.js_source_download_url_empty))
        }
        return book
    }

    /**
     * 目录。除了返回章节列表，还必须回填 Book 的目录字段：
     * [Book.durChapterTitle]（详情页「目录」行直接显示它）、[Book.totalChapterNum]、
     * [Book.latestChapterTitle]。声明式书源由 `BookChapterList` 统一回填，JS 源这里要自己补，
     * 否则详情页会显示「目录：null」。
     */
    suspend fun getChapterListAwait(
        source: BookSource,
        book: Book,
    ): Result<List<BookChapter>> {
        book.addType(source.getBookType())
        val context = coroutineContext
        return runCatching {
            val json = JsSourceEngine(source, context).callFunction(
                "getChapters",
                listOf("book" to book),
            )
            Debug.log(source.bookSourceUrl, json.orEmpty(), state = 30)
            val chapters = JsSourceMarshaller.parseChapters(json, book, source)
            if (chapters.isEmpty()) {
                throw TocEmptyException(appCtx.getString(R.string.chapter_list_empty))
            }
            updateChapterSummary(book, chapters)
            Debug.log(source.bookSourceUrl, "◇JS源目录完成，共${chapters.size}章")
            chapters
        }.onFailure {
            context.ensureActive()
        }
    }

    /**
     * 正文。`nextChapterUrl` 供需要「下一章地址」参与解密/分页的站点使用；
     * `needSave` 为 false 时只返回内容不落缓存（预览、调试场景）。
     */
    suspend fun getContentAwait(
        source: BookSource,
        book: Book,
        chapter: BookChapter,
        nextChapterUrl: String? = null,
        needSave: Boolean = true,
    ): String {
        if (chapter.isVolume && chapter.url.startsWith(chapter.title)) {
            Debug.log(source.bookSourceUrl, "⇒一级目录正文不解析")
            return ""
        }
        val content = JsSourceEngine(source, coroutineContext).callFunction(
            "getContent",
            listOf(
                "chapter" to chapter,
                "book" to book,
                "nextChapterUrl" to nextChapterUrl,
            ),
        ).orEmpty()
        if (!chapter.isVolume && content.isBlank()) {
            throw ContentEmptyException(appCtx.getString(R.string.js_source_content_empty))
        }
        Debug.log(source.bookSourceUrl, content, state = 40)
        if (needSave) BookHelp.saveContent(source, book, chapter, content)
        return content
    }

    /**
     * 读取纯 JS 书源可选的 HLS 专用恢复适配器。
     *
     * 函数不存在、返回空值或协议无效时均不启用适配器，不影响旧书源。
     */
    suspend fun getHlsAdapterAwait(
        source: BookSource,
        url: String,
        book: Book,
        chapter: BookChapter,
    ): HlsAdapterConfig? {
        val context = coroutineContext
        val adapter = runCatching {
            val json = JsSourceEngine(source, context).callFunctionIfExists(
                "getHlsAdapter",
                listOf(
                    "url" to url,
                    "book" to book,
                    "chapter" to chapter,
                ),
            )
            HlsAdapterConfig.parse(json)
        }.onFailure {
            Debug.log(source.bookSourceUrl, "≡HLS 适配器声明解析失败，继续使用通用恢复：${it.message}")
            context.ensureActive()
        }.getOrNull()
        Debug.log(
            source.bookSourceUrl,
            if (adapter == null) "≡HLS 适配器：未声明或未通过校验，url=$url"
            else "≡HLS 适配器已加载：${adapter.adapterId}，videoId=${adapter.videoId}",
        )
        return adapter
    }

    /**
     * 读取纯 JS 书源的人物能力声明。
     *
     * 只有明确声明 legado.profile v1 且能力项为 true 时才启用；未声明或无效声明均视为不支持。
     * 能力探测失败不会影响原有作品搜索/发现链路。
     */
    suspend fun getProfileCapabilitiesAwait(source: BookSource): JsProfileCapabilities? {
        val context = coroutineContext
        return runCatching {
            val json = JsSourceEngine(source, context).callFunctionIfExists(
                "getProfileCapabilities",
                emptyList(),
            ) ?: return@runCatching null
            JsProfileMarshaller.parseCapabilities(json)
                ?.takeIf { it.protocol == JsProfileMarshaller.PROTOCOL && it.version == JsProfileMarshaller.VERSION }
                ?.takeIf { it.capabilities.profileList || it.capabilities.profileDetail || it.capabilities.profileWorks || it.capabilities.profileWorkSorts || it.capabilities.profileWorkFilters || it.capabilities.profileSearch }
        }.onFailure {
            Debug.log(source.bookSourceUrl, "≡人物能力探测失败，继续使用原作品解析：${it.message}")
            context.ensureActive()
        }.getOrNull()
    }

    /** 获取人物目录。只允许已声明 profileList 的书源调用。 */
    suspend fun getProfileListAwait(
        source: BookSource,
        url: String,
        page: Int = 1,
        filters: Map<String, String> = emptyMap(),
        cursor: String? = null,
    ): JsProfilePage<Profile> {
        requireProfileCapability(source, "profileList")
        val json = JsSourceEngine(source, coroutineContext).callExpression(
            "getProfileList(url, page, JSON.parse(filtersJson), cursor)",
            listOf(
                "url" to url,
                "page" to page.coerceAtLeast(1),
                "filtersJson" to io.legado.app.utils.GSON.toJson(filters),
                "cursor" to cursor,
            ),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        return JsProfileMarshaller.parseProfilePage(json, source)
    }

    /**
     * 人物搜索。只对声明 profileSearch 的 JS 源调用 searchProfiles(key, page)，
     * 返回字段与 getProfileList 一致。未声明返回空列表；调用失败由上层吞掉，
     * 不影响作品搜索结果。
     */
    suspend fun searchProfilesAwait(
        source: BookSource,
        key: String,
        page: Int = 1,
    ): List<Profile> {
        val declared = getProfileCapabilitiesAwait(source) ?: return emptyList()
        if (!declared.capabilities.profileSearch) return emptyList()
        val json = JsSourceEngine(source, coroutineContext).callFunctionIfExists(
            "searchProfiles",
            listOf("key" to key, "page" to page.coerceAtLeast(1)),
        ) ?: return emptyList()
        Debug.log(source.bookSourceUrl, json, state = 10)
        return JsProfileMarshaller.parseProfileSearchPage(json, source).items
            .distinctBy { it.favoriteIdentityKey() }
    }

    /** 获取单个人物主页资料。 */
    suspend fun getProfileAwait(source: BookSource, profile: Profile): Profile {
        requireProfileCapability(source, "profileDetail")
        val json = JsSourceEngine(source, coroutineContext).callExpression(
            "getProfile(JSON.parse(profileJson), profileUrl)",
            listOf(
                "profileJson" to io.legado.app.utils.GSON.toJson(profile),
                "profileUrl" to profile.profileUrl,
            ),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 20)
        return JsProfileMarshaller.parseProfile(json, source)
            ?: throw NoStackTraceException("人物详情返回数据无效")
    }

    /** 获取人物主页作品支持的排序选项；仅声明 profileWorkSorts 的书源可调用。 */
    suspend fun getProfileWorkSortsAwait(source: BookSource, profile: Profile): List<JsProfileSortOption> {
        requireProfileCapability(source, "profileWorkSorts")
        val json = JsSourceEngine(source, coroutineContext).callExpression(
            "getProfileWorkSorts(JSON.parse(profileJson), profileUrl)",
            listOf(
                "profileJson" to io.legado.app.utils.GSON.toJson(profile),
                "profileUrl" to profile.profileUrl,
            ),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        return JsProfileMarshaller.parseProfileWorkSorts(json)
    }

    /** 获取人物主页作品支持的过滤项；仅声明 profileWorkFilters 的书源可调用。 */
    suspend fun getProfileWorkFiltersAwait(source: BookSource, profile: Profile): List<JsProfileFilter> {
        requireProfileCapability(source, "profileWorkFilters")
        val json = JsSourceEngine(source, coroutineContext).callExpression(
            "getProfileWorkFilters(JSON.parse(profileJson), profileUrl)",
            listOf(
                "profileJson" to io.legado.app.utils.GSON.toJson(profile),
                "profileUrl" to profile.profileUrl,
            ),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        return JsProfileMarshaller.parseProfileWorkFilters(json)
    }

    /** 获取人物主页作品；分页优先使用书源返回的 nextPageUrl。 */
    suspend fun getProfileWorksAwait(
        source: BookSource,
        profile: Profile,
        page: Int = 1,
        cursor: String? = null,
        sortKey: String? = null,
        filters: Map<String, String> = emptyMap(),
    ): JsProfilePage<SearchBook> {
        requireProfileCapability(source, "profileWorks")
        val json = JsSourceEngine(source, coroutineContext).callExpression(
            "getProfileWorks(JSON.parse(profileJson), page, cursor, profileUrl, sortKey, JSON.parse(filtersJson))",
            listOf(
                "profileJson" to io.legado.app.utils.GSON.toJson(profile),
                "page" to page.coerceAtLeast(1),
                "cursor" to cursor,
                "profileUrl" to profile.profileUrl,
                "sortKey" to sortKey,
                "filtersJson" to io.legado.app.utils.GSON.toJson(filters),
            ),
        )
        Debug.log(source.bookSourceUrl, json.orEmpty(), state = 10)
        return JsProfileMarshaller.parseProfileWorksPage(json, source)
    }

    private suspend fun requireProfileCapability(source: BookSource, capability: String) {
        val declared = getProfileCapabilitiesAwait(source)
            ?: throw NoStackTraceException("书源未声明 legado.profile v1 人物能力")
        val enabled = when (capability) {
            "profileList" -> declared.capabilities.profileList
            "profileDetail" -> declared.capabilities.profileDetail
            "profileWorks" -> declared.capabilities.profileWorks
            "profileWorkSorts" -> declared.capabilities.profileWorkSorts
            "profileWorkFilters" -> declared.capabilities.profileWorkFilters
            "profileSearch" -> declared.capabilities.profileSearch
            else -> false
        }
        if (!enabled) throw NoStackTraceException("书源未声明人物能力：$capability")
    }

    /**
     * 按当前阅读进度回填 Book 的目录摘要字段。
     *
     * 标题统一走 [BookChapter.getDisplayTitle]，与声明式书源保持同样的替换规则/简繁处理，
     * 避免 JS 源与规则源在详情页、书架显示的标题不一致。
     */
    private fun updateChapterSummary(book: Book, chapters: List<BookChapter>) {
        val replaceRules = ContentProcessor.get(book).getTitleReplaceRules()
        val replaceBook = book.toReplaceBook()
        val useReplace = book.getUseReplaceRule()
        book.durChapterTitle = chapters.getOrElse(book.durChapterIndex) { chapters.last() }
            .getDisplayTitle(replaceRules, useReplace, replaceBook = replaceBook)
        book.totalChapterNum = chapters.size
        book.latestChapterTitle = chapters
            .getOrElse(book.simulatedTotalChapterNum() - 1) { chapters.last() }
            .getDisplayTitle(replaceRules, useReplace, replaceBook = replaceBook)
    }
}
