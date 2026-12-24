package io.legado.app.ui.book.info

import android.content.Context
import io.legado.app.model.jsSource.Profile
import io.legado.app.utils.GSON

/**
 * 人物书架独立于普通 Book 书架。
 * 身份由书源、人物类型及书源内人物 ID（缺失时使用主页 URL）共同确定。
 */
object ProfileFavoritesStore {
    private const val PREFS_NAME = "profile_bookshelf"
    private const val KEY_PROFILES = "profiles"

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(context: Context): List<Profile> {
        val json = preferences(context).getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            GSON.fromJson(json, Array<Profile>::class.java)?.toList().orEmpty()
        }.getOrDefault(emptyList())
    }

    fun contains(context: Context, profile: Profile): Boolean {
        val key = identity(profile)
        return all(context).any { identity(it) == key }
    }

    /** 返回更新后的收藏状态。 */
    fun toggle(context: Context, profile: Profile): Boolean {
        val current = all(context).toMutableList()
        val key = identity(profile)
        val existing = current.indexOfFirst { identity(it) == key }
        val saved = existing < 0
        if (saved) current.add(0, profile) else current.removeAt(existing)
        preferences(context).edit().putString(KEY_PROFILES, GSON.toJson(current)).apply()
        return saved
    }

    fun remove(context: Context, profile: Profile) {
        val key = identity(profile)
        val updated = all(context).filterNot { identity(it) == key }
        preferences(context).edit().putString(KEY_PROFILES, GSON.toJson(updated)).apply()
    }

    private fun identity(profile: Profile): String = listOf(
        profile.sourceUrl.trim(),
        profile.profileType.trim().lowercase(),
        profile.sourceProfileId?.takeIf(String::isNotBlank) ?: profile.profileUrl.trim(),
    ).joinToString("|")
}
