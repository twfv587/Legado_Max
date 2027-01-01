package io.legado.app.model.jsSource

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.exception.NoStackTraceException
import io.legado.app.utils.GSON

/** JS 书源可选声明的人物能力；不声明 legado.profile v1 时保持旧书源行为。 */
data class JsProfileCapabilities(
    val protocol: String,
    val version: Int,
    val capabilities: JsProfileCapabilityFlags,
    val directories: List<JsProfileDirectory> = emptyList(),
)

data class JsProfileCapabilityFlags(
    val profileList: Boolean = false,
    val profileDetail: Boolean = false,
    val profileWorks: Boolean = false,
    val profileWorkSorts: Boolean = false,
    val profileWorkFilters: Boolean = false,
    /** 人物搜索：站内/全局搜索时调用 searchProfiles(key, page)。可选，旧源不声明不受影响。 */
    val profileSearch: Boolean = false,
)

data class JsProfileSortOption(
    val key: String,
    val label: String,
    val isDefault: Boolean = false,
)

data class JsProfileDirectory(
    val id: String,
    val title: String,
    val url: String,
    val itemType: String,
    val filters: List<JsProfileFilter> = emptyList(),
)

data class JsProfileFilter(
    val key: String,
    val label: String,
    val type: String,
    val values: List<String> = emptyList(),
)

/**
 * 来源内的人物实体。sourceUrl + sourceProfileId/profileUrl 才能构成人物身份；
 * name 只用于显示，不作为跨来源合并依据。
 */
/** Stable identity shared by persistence, deduplication and Compose list keys. */
fun Profile.favoriteIdentityKey(): String {
    // 身份键不含易变的 sourceUrl/profileUrl 域名：源换线路或 bookSourceUrl
    // 变更后同一人物仍是同一收藏，不产生重复条目。有源内 ID 时用
    // 类型+ID+姓名；没有时用类型+profileUrl 的 path/query（域名可变）。
    val type = profileType.trim().lowercase()
    val id = sourceProfileId?.takeIf(String::isNotBlank)
    return if (id != null) {
        listOf(type, id.trim(), name.trim().lowercase()).joinToString("|")
    } else {
        val path = runCatching {
            val uri = java.net.URI(profileUrl.trim())
            (uri.rawPath.orEmpty()) + (uri.rawQuery?.let { "?$it" } ?: "")
        }.getOrDefault(profileUrl.trim())
        listOf(type, path, name.trim().lowercase()).joinToString("|")
    }
}

/** Consistent human-readable type label for all profile collection surfaces. */
fun Profile.displayTypeLabel(): String = when (profileType.trim().lowercase()) {
    "actor" -> "演员"
    "maker" -> "发行商"
    "author" -> "作者"
    else -> "人物"
}

/** Avoid exposing a long raw source URL in compact profile cards. */
fun Profile.displaySourceLabel(): String = runCatching {
    java.net.URI(sourceUrl.trim()).host?.removePrefix("www.")?.takeIf(String::isNotBlank)
}.getOrNull() ?: sourceUrl.trim().removeSuffix("/").substringAfterLast('/').ifBlank { sourceUrl.trim() }

data class Profile(
    val sourceUrl: String,
    val sourceProfileId: String?,
    val name: String,
    val profileUrl: String,
    val avatarUrl: String? = null,
    val intro: String? = null,
    val workCount: Int? = null,
    val extraInfo: Map<String, String> = emptyMap(),
    /** 人物类型，用于区分同一书源中的作者与演员。 */
    val profileType: String = "author",
)

/** 人物列表或人物作品列表的来源分页结果。 */
data class JsProfilePage<T>(
    val items: List<T>,
    val page: Int,
    val nextPageUrl: String?,
    val hasNext: Boolean,
)

object JsProfileMarshaller {
    const val PROTOCOL = "legado.profile"
    const val VERSION = 1

    fun parseCapabilities(json: String?): JsProfileCapabilities? {
        val root = parseObject(json) ?: return null
        val protocol = root.string("protocol") ?: return null
        val version = root.int("version") ?: return null
        val flags = root.getAsJsonObject("capabilities") ?: return null
        val directories = root.getAsJsonArray("directories")
            ?.mapNotNull { parseDirectory(it as? JsonObject) }
            .orEmpty()
        return JsProfileCapabilities(
            protocol = protocol,
            version = version,
            capabilities = JsProfileCapabilityFlags(
                profileList = flags.boolean("profileList"),
                profileDetail = flags.boolean("profileDetail"),
                profileWorks = flags.boolean("profileWorks"),
                profileWorkSorts = flags.boolean("profileWorkSorts"),
                profileWorkFilters = flags.boolean("profileWorkFilters"),
                profileSearch = flags.boolean("profileSearch"),
            ),
            directories = directories,
        )
    }

    fun parseProfilePage(json: String?, source: BookSource): JsProfilePage<Profile> {
        val root = parsePageRoot(json, "getProfileList")
        val items = root.getAsJsonArray("items")
            ?: throw NoStackTraceException("getProfileList 缺少 items 数组")
        val profiles = items.mapNotNull { parseProfile(it as? JsonObject, source) }
        return JsProfilePage(
            items = profiles,
            page = root.int("page")?.coerceAtLeast(1) ?: 1,
            nextPageUrl = root.string("nextPageUrl")?.takeIf(String::isNotBlank),
            hasNext = root.booleanOrNull("hasNext")
                ?: !root.string("nextPageUrl").isNullOrBlank(),
        )
    }

    /**
     * 人物搜索结果。约定与 getProfileList 相同：{items:[Profile], page, nextPageUrl, hasNext}；
     * 同时容忍直接返回 Profile 数组，方便书源作者复用现有解析函数。
     */
    fun parseProfileSearchPage(json: String?, source: BookSource): JsProfilePage<Profile> {
        val array = if (json.isNullOrBlank()) null else runCatching {
            GSON.fromJson(json, com.google.gson.JsonArray::class.java)
        }.getOrNull()
        if (array != null) {
            return JsProfilePage(
                items = array.mapNotNull { parseProfile(it as? JsonObject, source) },
                page = 1,
                nextPageUrl = null,
                hasNext = false,
            )
        }
        val root = parsePageRoot(json, "searchProfiles")
        val items = root.getAsJsonArray("items")
            ?: throw NoStackTraceException("searchProfiles 缺少 items 数组")
        return JsProfilePage(
            items = items.mapNotNull { parseProfile(it as? JsonObject, source) },
            page = root.int("page")?.coerceAtLeast(1) ?: 1,
            nextPageUrl = root.string("nextPageUrl")?.takeIf(String::isNotBlank),
            hasNext = root.booleanOrNull("hasNext")
                ?: !root.string("nextPageUrl").isNullOrBlank(),
        )
    }

    fun parseProfile(json: String?, source: BookSource): Profile? =
        parseProfile(parseObject(json), source)

    fun parseProfileWorksPage(json: String?, source: BookSource): JsProfilePage<SearchBook> {
        val root = parsePageRoot(json, "getProfileWorks")
        val items = root.getAsJsonArray("items")
            ?: throw NoStackTraceException("getProfileWorks 缺少 items 数组")
        val books = JsSourceMarshaller.parseSearchBooks(GSON.toJson(items), source)
        return JsProfilePage(
            items = books,
            page = root.int("page")?.coerceAtLeast(1) ?: 1,
            nextPageUrl = root.string("nextPageUrl")?.takeIf(String::isNotBlank),
            hasNext = root.booleanOrNull("hasNext")
                ?: !root.string("nextPageUrl").isNullOrBlank(),
        )
    }

    private fun parseProfile(element: JsonObject?, source: BookSource): Profile? {
        element ?: return null
        val name = element.string("name")?.trim().orEmpty()
        val profileUrl = element.string("profileUrl")?.trim().orEmpty()
        if (name.isBlank() || profileUrl.isBlank()) return null
        return Profile(
            sourceUrl = source.bookSourceUrl,
            sourceProfileId = element.string("sourceProfileId")?.takeIf(String::isNotBlank),
            name = name,
            profileUrl = profileUrl,
            avatarUrl = element.string("avatarUrl")?.takeIf(String::isNotBlank),
            intro = element.string("intro")?.takeIf(String::isNotBlank),
            workCount = element.int("workCount")?.takeIf { it >= 0 },
            extraInfo = element.getAsJsonObject("extraInfo")?.entrySet()
                ?.mapNotNull { (key, value) ->
                    value.asSafeString()?.takeIf(String::isNotBlank)?.let { key to it }
                }?.toMap().orEmpty(),
            profileType = (element.string("profileType") ?: element.string("type"))
                ?.takeIf(String::isNotBlank)?.lowercase() ?: "author",
        )
    }

    fun parseProfileWorkSorts(json: String?): List<JsProfileSortOption> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { GSON.fromJson(json, com.google.gson.JsonArray::class.java) }.getOrNull()
            ?: return emptyList()
        return array.mapNotNull { item ->
            val option = item as? JsonObject ?: return@mapNotNull null
            val key = option.string("key")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val label = option.string("label")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            JsProfileSortOption(key, label, option.boolean("default"))
        }
    }

    fun parseProfileWorkFilters(json: String?): List<JsProfileFilter> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { GSON.fromJson(json, com.google.gson.JsonArray::class.java) }.getOrNull()
            ?: return emptyList()
        return array.mapNotNull { parseFilter(it as? JsonObject) }
    }

    private fun parseFilter(filter: JsonObject?): JsProfileFilter? {
        filter ?: return null
        val key = filter.string("key")?.takeIf(String::isNotBlank) ?: return null
        val label = filter.string("label")?.takeIf(String::isNotBlank) ?: return null
        val type = filter.string("type")?.takeIf(String::isNotBlank) ?: return null
        val values = filter.getAsJsonArray("values")?.mapNotNull { it.asSafeString() }.orEmpty()
        return JsProfileFilter(key, label, type, values)
    }

    private fun parseDirectory(element: JsonObject?): JsProfileDirectory? {
        element ?: return null
        val id = element.string("id")?.takeIf(String::isNotBlank) ?: return null
        val title = element.string("title")?.takeIf(String::isNotBlank) ?: return null
        val url = element.string("url")?.takeIf(String::isNotBlank) ?: return null
        val filters = element.getAsJsonArray("filters")
            ?.mapNotNull { parseFilter(it as? JsonObject) }.orEmpty()
        return JsProfileDirectory(
            id = id,
            title = title,
            url = url,
            itemType = element.string("itemType").orEmpty(),
            filters = filters,
        )
    }

    private fun parsePageRoot(json: String?, functionName: String): JsonObject =
        parseObject(json) ?: throw NoStackTraceException("$functionName 返回的数据不是有效对象")

    private fun parseObject(json: String?): JsonObject? {
        if (json.isNullOrBlank()) return null
        return runCatching { GSON.fromJson(json, JsonObject::class.java) }.getOrNull()
    }

    private fun JsonObject.string(key: String): String? =
        get(key)?.asSafeString()

    private fun JsonObject.int(key: String): Int? =
        get(key)?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.boolean(key: String): Boolean =
        booleanOrNull(key) ?: false

    private fun JsonObject.booleanOrNull(key: String): Boolean? =
        get(key)?.let { runCatching { it.asBoolean }.getOrNull() }

    private fun JsonElement.asSafeString(): String? =
        if (isJsonNull || !isJsonPrimitive) null
        else runCatching { asString }.getOrNull()
}
