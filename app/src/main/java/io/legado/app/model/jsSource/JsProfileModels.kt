package io.legado.app.model.jsSource

import com.google.gson.JsonArray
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
data class Profile(
    val sourceUrl: String,
    val sourceProfileId: String?,
    val name: String,
    val profileUrl: String,
    val avatarUrl: String? = null,
    val intro: String? = null,
    val workCount: Int? = null,
    val extraInfo: Map<String, String> = emptyMap(),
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
        )
    }

    private fun parseDirectory(element: JsonObject?): JsProfileDirectory? {
        element ?: return null
        val id = element.string("id")?.takeIf(String::isNotBlank) ?: return null
        val title = element.string("title")?.takeIf(String::isNotBlank) ?: return null
        val url = element.string("url")?.takeIf(String::isNotBlank) ?: return null
        val filters = element.getAsJsonArray("filters")
            ?.mapNotNull { item ->
                val filter = item as? JsonObject ?: return@mapNotNull null
                val key = filter.string("key") ?: return@mapNotNull null
                val label = filter.string("label") ?: return@mapNotNull null
                val type = filter.string("type") ?: return@mapNotNull null
                val values = filter.getAsJsonArray("values")
                    ?.mapNotNull { it.asSafeString() }.orEmpty()
                JsProfileFilter(key, label, type, values)
            }.orEmpty()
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
