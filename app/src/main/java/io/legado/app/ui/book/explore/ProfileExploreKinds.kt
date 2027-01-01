package io.legado.app.ui.book.explore

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.data.entities.rule.ExploreProfileFilter
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.Debug
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.isJsSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private data class DynamicKindsCacheEntry(val kinds: List<ExploreKind>, val time: Long)

private val dynamicKindsCache = ConcurrentHashMap<String, DynamicKindsCacheEntry>()

/** 同一书源分类的在途加载锁：发现页多处同时要分类时只跑一次 JS，其余等缓存。 */
private val dynamicKindsMutexes = ConcurrentHashMap<String, Mutex>()

/** 过期缓存后台刷新中的 key，避免重复刷新。 */
private val dynamicKindsRefreshing = ConcurrentHashMap.newKeySet<String>()

private val dynamicKindsRefreshScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

private const val DYNAMIC_KINDS_CACHE_TTL_MS = 30 * 60 * 1000L

/** 清掉动态发现分类缓存（长按刷新时调用）。 */
internal fun clearDynamicExploreKindsCache(sourceUrl: String) {
    dynamicKindsCache.keys.removeAll { it.startsWith("$sourceUrl#") }
}

/**
 * 将纯 JS 书源动态发现分类及其明确声明的人物目录合并进发现分类。
 *
 * getExploreCategories() 是可选接口；旧 JSON、旧纯 JS 未实现时继续使用原有 exploreUrl。
 * 人物目录仍必须明确声明 legado.profile v1/profileList，不能把普通分类伪装成人物目录。
 *
 * 性能：JS 求值是同步阻塞的（Rhino 执行 + 脚本内网络请求），必须在 IO 线程跑，
 * 调用方多为 Compose LaunchedEffect（主线程），直接调用会把界面冻住到脚本跑完。
 * 结果缓存 30 分钟；过期先返回旧分类、后台刷新，下次进入即为新分类，
 * 不让用户等脚本；长按刷新清缓存后则同步等待新结果。
 */
/**
 * 静态分类过滤：保留带 url 的分类，以及整行 text 分组标题
 * （type=text 且 layout_flexBasisPercent>=0.95、无 url）。
 * 分组标题被滤掉的话，JSON 源 exploreUrl 的分组折叠在弹窗里会消失、只剩平铺。
 */
private fun List<ExploreKind>.filterUsableKinds(): List<ExploreKind> = filter { kind ->
    !kind.url.isNullOrBlank() ||
        (kind.type == ExploreKind.Type.text &&
            kind.style().layout_flexBasisPercent >= 0.95f)
}

internal suspend fun BookSource.exploreKindsWithProfiles(): List<ExploreKind> {
    if (!isJsSource()) {
        return withContext(Dispatchers.IO) {
            exploreKinds().filterUsableKinds()
        }
    }

    // 动态分类要跑 JS 解析网站菜单，每次打开都重跑会卡；缓存 30 分钟，源脚本变化自动失效。
    val cacheKey = "$bookSourceUrl#${mainJs?.hashCode() ?: 0}#${exploreUrl?.hashCode() ?: 0}"
    dynamicKindsCache[cacheKey]?.let { entry ->
        if (System.currentTimeMillis() - entry.time < DYNAMIC_KINDS_CACHE_TTL_MS) {
            return entry.kinds
        }
        // 过期不阻塞：先用旧分类渲染，后台刷新缓存
        refreshDynamicKindsInBackground(cacheKey)
        return entry.kinds
    }
    return loadDynamicKinds(cacheKey)
}

/** 后台刷新过期缓存；同一 key 同时只刷新一次，失败保留旧缓存。 */
private fun BookSource.refreshDynamicKindsInBackground(cacheKey: String) {
    if (!dynamicKindsRefreshing.add(cacheKey)) return
    val source = this
    dynamicKindsRefreshScope.launch {
        try {
            source.loadDynamicKinds(cacheKey, forceReload = true)
        } catch (e: Exception) {
            Debug.log(
                source.bookSourceUrl,
                "⇒动态发现分类后台刷新失败，继续使用旧分类：${e.localizedMessage}",
            )
        } finally {
            dynamicKindsRefreshing.remove(cacheKey)
        }
    }
}

/**
 * 真正加载动态分类：同 key 并发调用只执行一次，其余调用等锁后命中缓存。
 * 全程 IO 线程，JS 同步求值不阻塞主线程。
 */
private suspend fun BookSource.loadDynamicKinds(
    cacheKey: String,
    forceReload: Boolean = false,
): List<ExploreKind> {
    val mutex = dynamicKindsMutexes.putIfAbsent(cacheKey, Mutex())
        ?: dynamicKindsMutexes.getValue(cacheKey)
    return mutex.withLock {
        if (!forceReload) {
            dynamicKindsCache[cacheKey]?.let { entry ->
                if (System.currentTimeMillis() - entry.time < DYNAMIC_KINDS_CACHE_TTL_MS) {
                    return@withLock entry.kinds
                }
            }
        }
        val result = withContext(Dispatchers.IO) {
            val configuredKinds = exploreKinds().filterUsableKinds()
            loadExploreKindsWithProfiles(configuredKinds)
        }
        dynamicKindsCache[cacheKey] =
            DynamicKindsCacheEntry(result, System.currentTimeMillis())
        result
    }
}

private suspend fun BookSource.loadExploreKindsWithProfiles(
    configuredKinds: List<ExploreKind>,
): List<ExploreKind> = coroutineScope {
    // 动态分类与人物能力互不依赖，并行执行：各自都要建 JS 作用域求值主脚本，
    // 串行等于把等待时间翻倍。
    val dynamicKindsDeferred = async(Dispatchers.IO) {
        runCatching {
            JsSourceBook.getExploreCategoriesAwait(this@loadExploreKindsWithProfiles)
        }.onFailure {
            Debug.log(
                bookSourceUrl,
                "⇒getExploreCategories 执行失败，继续使用原有发现分类：${it.localizedMessage}",
            )
        }.getOrDefault(emptyList())
    }
    val capabilitiesDeferred = async(Dispatchers.IO) {
        JsSourceBook.getProfileCapabilitiesAwait(this@loadExploreKindsWithProfiles)
    }

    // 先保留书源原有分类，再追加动态菜单项；相同 URL 只保留原有配置项。
    val dynamicKinds = dynamicKindsDeferred.await()
    val kinds = configuredKinds + dynamicKinds.filterNot { dynamic ->
        // 分组标题 url 为空，不能按 url 去重，否则静态标题会把动态标题全挡掉
        !dynamic.url.isNullOrBlank() &&
            configuredKinds.any { it.url == dynamic.url }
    }

    val capabilities = capabilitiesDeferred.await() ?: return@coroutineScope kinds
    if (!capabilities.capabilities.profileList) return@coroutineScope kinds

    val profileKinds = capabilities.directories
        .filter { it.itemType == "profile" && it.url.isNotBlank() }
        .map { directory ->
            ExploreKind(
                title = directory.title,
                url = directory.url,
                type = ExploreKind.Type.url,
                itemType = "profile",
                profileDirectoryId = directory.id,
                profileFilters = directory.filters.map {
                    ExploreProfileFilter(it.key, it.label, it.type, it.values)
                },
            )
        }
    kinds + profileKinds.filterNot { profile -> kinds.any { it.url == profile.url } }
}
