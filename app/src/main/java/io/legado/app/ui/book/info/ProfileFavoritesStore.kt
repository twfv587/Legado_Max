package io.legado.app.ui.book.info

import android.content.Context
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.favoriteIdentityKey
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
                .distinctBy(Profile::favoriteIdentityKey)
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

    /**
     * 人物详情拉到更新资料后回写已收藏条目：收藏时头像可能为空（列表条目没给头像、
     * 或在详情加载完成前就收藏），详情页能显示而书架一直空白。只合并非空新值，
     * 不覆盖已有资料；未收藏时不新增。
     */
    fun updateIfPresent(context: Context, profile: Profile): Boolean {
        val current = all(context).toMutableList()
        val index = current.indexOfFirst { identity(it) == identity(profile) }
        if (index < 0) return false
        val old = current[index]
        val merged = old.copy(
            // 线路跟随：详情已用新域名打开成功时，收藏的 sourceUrl/profileUrl 一并更新。
            sourceUrl = profile.sourceUrl.ifBlank { old.sourceUrl },
            profileUrl = profile.profileUrl.ifBlank { old.profileUrl },
            sourceProfileId = profile.sourceProfileId?.takeIf(String::isNotBlank)
                ?: old.sourceProfileId,
            name = profile.name.ifBlank { old.name },
            avatarUrl = profile.avatarUrl?.takeIf(String::isNotBlank) ?: old.avatarUrl,
            intro = profile.intro?.takeIf(String::isNotBlank) ?: old.intro,
            workCount = profile.workCount ?: old.workCount,
            extraInfo = profile.extraInfo.ifEmpty { old.extraInfo },
        )
        if (merged != old) {
            current[index] = merged
            preferences(context).edit().putString(KEY_PROFILES, GSON.toJson(current)).apply()
        }
        return true
    }

    fun remove(context: Context, profile: Profile) {
        val key = identity(profile)
        val updated = all(context).filterNot { identity(it) == key }
        preferences(context).edit().putString(KEY_PROFILES, GSON.toJson(updated)).apply()
    }

    private fun identity(profile: Profile): String = profile.favoriteIdentityKey()
}
