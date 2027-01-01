package io.legado.app.help.book

import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.utils.fromJsonObject
import java.net.URI

/**
 * 收藏跟随线路：源换线路（域名变化）后，书架/人物收藏里存的旧域名 URL
 * 打开失败时，按源当前线路域名保留 path/query 重试一次；成功才回写收藏，
 * 失败不破坏原收藏。
 *
 * 当前线路域名来源（按优先级）：
 * 1. 源变量里 *_base 键（麻豆 md_base、rou rou66_base 等线路管理约定，
 *    键名从 variableComment 声明与源变量 JSON 里发现）；
 * 2. bookSourceUrl 本身的域名（源更新换域名时）。
 */
object LineFollowHelper {

    /** scheme://host[:port]，解析失败返回 null。 */
    fun rootOf(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.isBlank()) return null
        val normalized = if (raw.contains("://")) raw else "https://$raw"
        return runCatching {
            val uri = URI(normalized)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host ?: return null
            buildString {
                append(scheme).append("://").append(host.lowercase())
                if (uri.port > 0) append(':').append(uri.port)
            }
        }.getOrNull()
    }

    fun hostOf(url: String?): String? = rootOf(url)?.substringAfter("://")?.substringBefore(':')

    /** 把 url 的域名换成 root 的域名，保留 path/query/fragment；同域名或无法解析返回 null。 */
    fun rewriteToRoot(url: String?, root: String?): String? {
        val rawFull = url?.trim().orEmpty()
        // AnalyzeUrl 参数后缀 ,{...} 只改逗号前 URL 部分。
        val suffixIndex = rawFull.indexOf(",{")
        val raw = if (suffixIndex > 0) rawFull.substring(0, suffixIndex) else rawFull
        val suffix = if (suffixIndex > 0) rawFull.substring(suffixIndex) else ""
        if (raw.isBlank() || root.isNullOrBlank()) return null
        val newRoot = rootOf(root) ?: return null
        val oldRoot = rootOf(raw) ?: return null
        if (oldRoot.equals(newRoot, ignoreCase = true)) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val path = uri.rawPath.orEmpty().ifBlank { "/" }
        return buildString {
            append(newRoot).append(path)
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.let { append('#').append(it) }
            append(suffix)
        }
    }

    /** 只改与 oldUrl 同 host 的 URL（CDN 封面/资源不动）。 */
    fun rewriteSameHost(url: String?, oldUrl: String?, root: String?): String? {
        if (hostOf(url) == null || hostOf(url) != hostOf(oldUrl)) return null
        return rewriteToRoot(url, root)
    }

    /** 源当前线路域名列表（去重、按优先级）。 */
    fun currentRoots(source: BookSource, includeSourceUrl: Boolean = true): List<String> {
        val roots = LinkedHashSet<String>()
        // 1) 线路管理变量 *_base：键名从 variableComment 声明里找，
        //    值经 source.get 读取（java.put/source.put 的持久变量）。
        val declaredKeys = Regex("[A-Za-z0-9_]+_base\\b")
            .findAll(source.variableComment.orEmpty())
            .map { it.value }
            .toList()
        for (key in declaredKeys) {
            runCatching { source.get(key) }.getOrNull()
                ?.let { rootOf(it) }?.let { roots.add(it) }
        }
        // 2) 源变量 JSON（putVariable 整串）里的 *_base 值。
        runCatching {
            io.legado.app.utils.GSON.fromJsonObject<Map<String, Any?>>(source.getVariable())
                .getOrNull()?.forEach { (key, value) ->
                    if (key.endsWith("_base")) {
                        rootOf(value?.toString())?.let { roots.add(it) }
                    }
                }
        }
        // 3) loginInfo 里键名像线路/域名的 URL 值（启发式，候选靠失败重试校验）。
        runCatching {
            source.getLoginInfoMap()?.forEach { (key, value) ->
                if (Regex("url|host|domain|base|线路|域名|地址", RegexOption.IGNORE_CASE)
                        .containsMatchIn(key)
                ) {
                    rootOf(value)?.let { roots.add(it) }
                }
            }
        }
        // 4) bookSourceUrl 本身（源更新换域名）。
        if (includeSourceUrl) rootOf(source.bookSourceUrl)?.let { roots.add(it) }
        return roots.toList()
    }

    /** url 按当前线路重写的候选（不同域名才有），最多取第一个。 */
    fun candidateRewrite(
        url: String?,
        source: BookSource,
        proactiveOnly: Boolean = false,
    ): String? {
        // proactiveOnly：只认线路变量（*_base/loginInfo），手动换线路时主动跟随；
        // bookSourceUrl 域名可能与作品域名天然不同，只作失败重试候选不主动抢跑。
        for (root in currentRoots(source, includeSourceUrl = !proactiveOnly)) {
            rewriteToRoot(url, root)?.let { return it }
        }
        return null
    }

    /**
     * origin 精确匹配不到源时的兜底：源 bookSourceUrl 变更（换域名重新导入）
     * 后，按 originName 找同名源；同名多个时优先域名与 origin 同站点的。
     * 只返回唯一确定结果，避免串源。
     */
    fun resolveSource(origin: String?, originName: String?): BookSource? {
        if (origin.isNullOrBlank()) return null
        appDb.bookSourceDao.getBookSource(origin)?.let { return it }
        val name = originName?.trim().orEmpty()
        if (name.isBlank()) return null
        val sameName = appDb.bookSourceDao.all.filter { it.bookSourceName.trim() == name }
        if (sameName.size == 1) return sameName.first()
        if (sameName.isEmpty()) return null
        val originHost = hostOf(origin)
        return sameName.singleOrNull { hostOf(it.bookSourceUrl) == originHost }
    }

    /**
     * 重写成功后把收藏迁移到新 bookUrl：章节外键、缓存目录、搜索记录一并跟随。
     * 必须在 IO 线程调用。oldBook 是迁移前的快照，book 已是新 URL 的对象。
     * 目标 bookUrl 已有另一本书时放弃迁移（不覆盖），返回 false。
     */
    fun migrateBookUrl(oldBook: Book, book: Book, chapters: List<BookChapter>? = null): Boolean {
        val oldUrl = oldBook.bookUrl
        val newUrl = book.bookUrl
        if (oldUrl.isBlank() || newUrl.isBlank() || oldUrl == newUrl) return false
        val existing = appDb.bookDao.getBook(newUrl)
        if (existing != null && existing.origin != book.origin) {
            AppLog.put("线路跟随：新地址已有其他源作品，放弃迁移 $oldUrl -> $newUrl")
            return false
        }
        val oldChapters = chapters ?: appDb.bookChapterDao.getChapterList(oldUrl)
        return runCatching {
            // books 表有 name+author 唯一索引：先删旧书（级联删旧章节，章节已在内存），
            // 再落新书并把章节以新 bookUrl 写回；章节 URL 同步换域名。
            // 任一步失败都尝试恢复旧书+旧章节，不破坏原收藏。
            try {
                if (appDb.bookDao.has(oldUrl)) {
                    appDb.bookDao.delete(oldBook)
                }
                if (existing == null) {
                    appDb.bookDao.insert(book)
                } else {
                    appDb.bookDao.update(book)
                }
            } catch (e: Throwable) {
                runCatching {
                    if (!appDb.bookDao.has(oldUrl)) appDb.bookDao.insert(oldBook)
                    if (oldChapters.isNotEmpty() &&
                        appDb.bookChapterDao.getChapterList(oldUrl).isEmpty()
                    ) {
                        oldChapters.forEach { it.bookUrl = oldUrl }
                        appDb.bookChapterDao.insert(*oldChapters.toTypedArray())
                    }
                }
                throw e
            }
            if (oldChapters.isNotEmpty()) {
                val root = rootOf(newUrl)
                oldChapters.forEach { chapter ->
                    chapter.bookUrl = newUrl
                    rewriteSameHost(chapter.url, oldUrl, root)?.let { chapter.url = it }
                    rewriteSameHost(chapter.baseUrl, oldUrl, root)?.let { chapter.baseUrl = it }
                }
                appDb.bookChapterDao.delByBook(newUrl)
                appDb.bookChapterDao.insert(*oldChapters.toTypedArray())
            }
            // 封面与变量内同 host URL（genreUrl/profileUrl 映射）一并跟随。
            rewriteSameHost(book.coverUrl, oldUrl, rootOf(newUrl))?.let { book.coverUrl = it }
            runCatching {
                val vars = io.legado.app.utils.GSON
                    .fromJsonObject<MutableMap<String, String>>(book.variable).getOrNull()
                if (!vars.isNullOrEmpty()) {
                    var changed = false
                    vars.forEach { (k, v) ->
                        rewriteSameHost(v, oldUrl, rootOf(newUrl))?.let {
                            vars[k] = it; changed = true
                        }
                    }
                    if (changed) book.variable = io.legado.app.utils.GSON.toJson(vars)
                }
            }
            runCatching { appDb.bookDao.update(book) }
            BookHelp.updateCacheFolder(oldBook, book)
            runCatching { CacheManifestHelper.refreshAsync(book) }
            // 搜索记录跟随，避免列表里点旧条目又回到旧域名。
            runCatching {
                appDb.searchBookDao.getSearchBook(oldUrl)?.let { searchBook ->
                    if (searchBook.origin == book.origin) {
                        appDb.searchBookDao.delete(searchBook)
                        searchBook.bookUrl = newUrl
                        rewriteToRoot(searchBook.tocUrl, rootOf(newUrl))?.let {
                            searchBook.tocUrl = it
                        }
                        appDb.searchBookDao.insert(searchBook)
                    }
                }
            }
            AppLog.put("线路跟随：收藏已迁移 $oldUrl -> $newUrl")
            true
        }.onFailure {
            AppLog.put("线路跟随：迁移失败，保留原收藏 $oldUrl", it)
        }.getOrDefault(false)
    }

    /**
     * 按 book.origin 找源；源 bookSourceUrl 已变更时按 originName 兜底匹配，
     * 匹配成功把该源下全部书的 origin 迁移到新地址（与源编辑改地址口径一致）。
     * IO 线程调用。
     */
    fun resolveSourceForBook(book: Book): BookSource? {
        val source = resolveSource(book.origin, book.originName) ?: return null
        if (source.bookSourceUrl != book.origin) {
            val oldOrigin = book.origin
            runCatching { appDb.bookDao.updateOrigin(oldOrigin, source.bookSourceUrl) }
            book.origin = source.bookSourceUrl
            book.originName = source.bookSourceName
            AppLog.put("线路跟随：源地址已变更，origin 迁移 $oldOrigin -> ${source.bookSourceUrl}")
        }
        return source
    }
}
