package io.legado.app.ui.main.homepage

import io.legado.app.utils.GSON
import io.legado.app.utils.defaultSharedPreferences
import io.legado.app.utils.fromJsonObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import splitties.init.appCtx

/**
 * Homepage discovery taxonomy adapted from Hentai-Park stable-v0.15.6.
 *
 * Content dimensions (2D / 3D) are intentionally not represented here.
 * A source may belong to more than one content category.
 */
enum class HomepageContentCategory(
    val key: String,
    val title: String,
    val mediaKey: String,
) {
    Feed("feed", "吃瓜", "other"),
    Doujin("doujin", "本子", "image"),
    Anime("anime", "里番", "video"),
    AiDrama("aiDrama", "AI短剧", "video"),
    Jav("jav", "JAV", "video"),
    Adult("adult", "成人视频", "video"),
    ShortVideo("shortvideo", "短视频", "video"),
    Recording("recording", "录播", "video"),
    Gallery("gallery", "三次元美图", "image"),
    Illustration("illustration", "二次元美图", "image"),
    Game("game", "游戏资源", "other"),
    OnlineGame("onlineGame", "在线游戏", "other"),
    Other("other", "创作社区", "other"),
    Live("live", "直播", "video"),
    Novel("novel", "小说", "other"),
    Tavern("tavern", "酒馆", "other"),
    Asmr("asmr", "音声", "voice"),
    Uncategorized("uncategorized", "未分类", "other");

    companion object {
        fun fromKey(key: String?): HomepageContentCategory? =
            entries.firstOrNull { it.key == key }
    }
}

/** Media filter only; the excluded content-dimension filter is deliberately absent. */
enum class HomepageMediaFilter(
    val key: String,
    val title: String,
) {
    All("all", "全部类型"),
    Image("image", "图片"),
    Video("video", "视频"),
    Voice("voice", "音声"),
    Other("other", "其他");

    fun includes(category: HomepageContentCategory): Boolean =
        this == All || category.mediaKey == key

    companion object {
        fun fromKey(key: String?): HomepageMediaFilter =
            entries.firstOrNull { it.key == key } ?: All
    }
}

/**
 * Persistent discovery settings. Source taxonomy is deliberately independent from
 * BookSource.bookSourceGroup: the latter remains a source-management grouping only.
 */
object HomepageDiscoveryConfig {
    private const val KEY_MEDIA_FILTER = "homepage_discovery_media_filter"
    private const val KEY_SOURCE_CATEGORIES = "homepage_discovery_source_categories"
    private const val KEY_CATEGORY_SOURCE_ORDER = "homepage_discovery_category_source_order"
    private const val KEY_PREFERRED_SOURCES = "homepage_discovery_preferred_sources"
    private const val KEY_HIDDEN_SOURCES = "homepage_discovery_hidden_sources"
    private const val KEY_EXPANDED_CATEGORIES = "homepage_discovery_expanded_categories"

    private val preferences get() = appCtx.defaultSharedPreferences
    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    var mediaFilter: HomepageMediaFilter
        get() = HomepageMediaFilter.fromKey(
            preferences.getString(KEY_MEDIA_FILTER, HomepageMediaFilter.All.key),
        )
        set(value) {
            preferences.edit().putString(KEY_MEDIA_FILTER, value.key).apply()
            changed()
        }

    /**
     * 未手动归类的书源默认进入“未分类”，确保新书源接入后立即有内容可浏览。
     * 不根据书源名称或 URL 猜测内容类型；用户仍可在需要时自行调整分类。
     */
    fun categoriesForSource(sourceUrl: String): Set<HomepageContentCategory> =
        readStringListMap(KEY_SOURCE_CATEGORIES)[sourceUrl]
            ?.mapNotNull { HomepageContentCategory.fromKey(it) }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf(HomepageContentCategory.Uncategorized)

    fun setCategoriesForSource(
        sourceUrl: String,
        categories: Set<HomepageContentCategory>,
    ) {
        val values = readStringListMap(KEY_SOURCE_CATEGORIES).toMutableMap()
        if (categories.isEmpty()) values.remove(sourceUrl)
        else values[sourceUrl] = categories.map { it.key }.sorted()
        writeStringListMap(KEY_SOURCE_CATEGORIES, values)
        changed()
    }

    fun sourceOrder(category: HomepageContentCategory): List<String> =
        readStringListMap(KEY_CATEGORY_SOURCE_ORDER)[category.key].orEmpty()

    fun setSourceOrder(category: HomepageContentCategory, sourceUrls: List<String>) {
        val values = readStringListMap(KEY_CATEGORY_SOURCE_ORDER).toMutableMap()
        values[category.key] = sourceUrls.distinct()
        writeStringListMap(KEY_CATEGORY_SOURCE_ORDER, values)
        changed()
    }

    fun preferredSource(category: HomepageContentCategory): String? =
        readStringMap(KEY_PREFERRED_SOURCES)[category.key]

    fun setPreferredSource(category: HomepageContentCategory, sourceUrl: String?) {
        val values = readStringMap(KEY_PREFERRED_SOURCES).toMutableMap()
        if (sourceUrl.isNullOrBlank()) values.remove(category.key)
        else values[category.key] = sourceUrl
        writeStringMap(KEY_PREFERRED_SOURCES, values)
        changed()
    }

    fun isSourceHidden(sourceUrl: String): Boolean =
        sourceUrl in readStringList(KEY_HIDDEN_SOURCES)

    fun setSourceHidden(sourceUrl: String, hidden: Boolean) {
        val values = readStringList(KEY_HIDDEN_SOURCES).toMutableSet()
        if (hidden) values.add(sourceUrl) else values.remove(sourceUrl)
        writeStringList(KEY_HIDDEN_SOURCES, values.toList())
        changed()
    }

    fun isCategoryExpanded(category: HomepageContentCategory): Boolean =
        category.key in readStringList(KEY_EXPANDED_CATEGORIES)

    fun setCategoryExpanded(category: HomepageContentCategory, expanded: Boolean) {
        val values = readStringList(KEY_EXPANDED_CATEGORIES).toMutableSet()
        if (expanded) values.add(category.key) else values.remove(category.key)
        writeStringList(KEY_EXPANDED_CATEGORIES, values.toList())
        changed()
    }

    private fun readStringList(key: String): List<String> =
        GSON.fromJsonObject<List<String>>(preferences.getString(key, null))
            .getOrNull()
            .orEmpty()

    private fun writeStringList(key: String, values: List<String>) {
        preferences.edit().putString(key, GSON.toJson(values.distinct())).apply()
    }

    private fun readStringMap(key: String): Map<String, String> =
        GSON.fromJsonObject<Map<String, String>>(preferences.getString(key, null))
            .getOrNull()
            .orEmpty()

    private fun writeStringMap(key: String, values: Map<String, String>) {
        preferences.edit().putString(key, GSON.toJson(values)).apply()
    }

    private fun readStringListMap(key: String): Map<String, List<String>> =
        GSON.fromJsonObject<Map<String, List<String>>>(preferences.getString(key, null))
            .getOrNull()
            .orEmpty()

    private fun writeStringListMap(key: String, values: Map<String, List<String>>) {
        preferences.edit().putString(key, GSON.toJson(values)).apply()
    }

    private fun changed() {
        _revision.value += 1
    }
}
