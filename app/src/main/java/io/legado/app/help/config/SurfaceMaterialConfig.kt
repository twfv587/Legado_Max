package io.legado.app.help.config

import android.content.Context
import androidx.core.content.edit
import com.google.gson.reflect.TypeToken
import io.legado.app.utils.GSON
import io.legado.app.utils.defaultSharedPreferences
import java.util.UUID

/**
 * Independent material-profile stores for shared work cards and page containers.
 *
 * Existing single-value preferences are migrated once into a named profile for the
 * currently active theme. Bottom navigation deliberately remains on NavigationBarConfig.
 */
object SurfaceMaterialConfig {
    const val EFFECT_SOLID = "solid"
    const val EFFECT_GLASS = "glass"
    const val EFFECT_FROSTED = "frosted"

    const val TARGET_CARD = "card"
    const val TARGET_CONTAINER = "container"

    const val PREF_CARD_EFFECT = "surfaceCardEffect"
    const val PREF_CONTAINER_EFFECT = "surfaceContainerEffect"
    const val PREF_CARD_BACKGROUND = "surfaceCardBackground"
    const val PREF_CONTAINER_BACKGROUND = "surfaceContainerBackground"
    const val PREF_CARD_OPACITY = "surfaceCardOpacity"
    const val PREF_CONTAINER_OPACITY = "surfaceContainerOpacity"
    const val PREF_CARD_BORDER = "surfaceCardBorder"
    const val PREF_CONTAINER_BORDER = "surfaceContainerBorder"

    private const val PREF_PROFILES_CARD = "surfaceCardProfilesV2"
    private const val PREF_PROFILES_CONTAINER = "surfaceContainerProfilesV2"
    private const val PREF_ACTIVE_CARD_DAY = "surfaceCardActiveDayV2"
    private const val PREF_ACTIVE_CARD_NIGHT = "surfaceCardActiveNightV2"
    private const val PREF_ACTIVE_CONTAINER_DAY = "surfaceContainerActiveDayV2"
    private const val PREF_ACTIVE_CONTAINER_NIGHT = "surfaceContainerActiveNightV2"
    private const val PREF_MIGRATED_CARD = "surfaceCardProfilesMigratedV2"
    private const val PREF_MIGRATED_CONTAINER = "surfaceContainerProfilesMigratedV2"

    const val DEFAULT_OPACITY = 86
    const val DEFAULT_BORDER_ALPHA = 100

    data class Profile(
        var id: String,
        var name: String,
        var target: String,
        var isNight: Boolean,
        var isBuiltin: Boolean = false,
        var effect: String = EFFECT_GLASS,
        var backgroundColor: Int? = null,
        var opacity: Int = DEFAULT_OPACITY,
        var borderColor: Int? = null,
        var borderAlpha: Int = DEFAULT_BORDER_ALPHA,
        var updatedAt: Long = System.currentTimeMillis(),
    )

    fun cardEffect(context: Context): String = effect(context, TARGET_CARD)
    fun containerEffect(context: Context): String = effect(context, TARGET_CONTAINER)

    fun effect(context: Context, target: String): String = activeConfig(context, target).effect

    fun backgroundColor(context: Context, target: String): Int? =
        activeConfig(context, target).backgroundColor

    fun opacity(context: Context, target: String): Int =
        activeConfig(context, target).opacity.coerceIn(0, 100)

    fun borderColor(context: Context, target: String): Int? =
        activeConfig(context, target).borderColor

    fun borderAlpha(context: Context, target: String): Int =
        activeConfig(context, target).borderAlpha.coerceIn(0, 100)

    fun setEffect(context: Context, target: String, effect: String) {
        requireValidTarget(target)
        require(isValidEffect(effect)) { "Unsupported surface effect: $effect" }
        updateActive(context, target) { it.copy(effect = effect) }
    }

    fun setBackgroundColor(context: Context, target: String, color: Int?) {
        updateActive(context, target) { it.copy(backgroundColor = color) }
    }

    fun setOpacity(context: Context, target: String, opacity: Int) {
        updateActive(context, target) { it.copy(opacity = opacity.coerceIn(0, 100)) }
    }

    fun setBorderColor(context: Context, target: String, color: Int?) {
        updateActive(context, target) { it.copy(borderColor = color) }
    }

    fun setBorderAlpha(context: Context, target: String, alpha: Int) {
        updateActive(context, target) { it.copy(borderAlpha = alpha.coerceIn(0, 100)) }
    }

    fun loadConfigs(context: Context, target: String): MutableList<Profile> {
        requireValidTarget(target)
        migrateLegacyIfNeeded(context, target)
        val prefs = context.defaultSharedPreferences
        val stored = prefs.getString(profilesKey(target), null)
        val custom = runCatching {
            GSON.fromJson<List<Profile>>(
                stored,
                object : TypeToken<List<Profile>>() {}.type,
            ).orEmpty()
        }.getOrDefault(emptyList())
        return mutableListOf(defaultDay(target), defaultNight(target)).apply {
            addAll(custom.filter { it.target == target && !it.isBuiltin && isValidEffect(it.effect) })
        }
    }

    fun saveConfigs(context: Context, target: String, configs: List<Profile>) {
        requireValidTarget(target)
        context.defaultSharedPreferences.edit(commit = true) {
            putString(
                profilesKey(target),
                GSON.toJson(configs.filter { it.target == target && !it.isBuiltin }),
            )
        }
    }

    fun activeId(context: Context, target: String, isNight: Boolean): String? {
        requireValidTarget(target)
        return context.defaultSharedPreferences.getString(activeKey(target, isNight), null)
    }

    fun setActiveId(context: Context, target: String, isNight: Boolean, id: String?) {
        requireValidTarget(target)
        context.defaultSharedPreferences.edit(commit = true) {
            putString(activeKey(target, isNight), id.orEmpty())
        }
    }

    fun activeConfig(
        context: Context,
        target: String,
        isNight: Boolean = AppConfig.isNightTheme,
    ): Profile {
        val configs = loadConfigs(context, target)
        val active = activeId(context, target, isNight)
        return configs.firstOrNull { it.isNight == isNight && it.id == active }
            ?: configs.first { it.isNight == isNight }
    }

    fun applyConfig(context: Context, config: Profile) {
        requireValidTarget(config.target)
        require(isValidEffect(config.effect))
        setActiveId(context, config.target, config.isNight, config.id)
    }

    fun createDefault(target: String, isNight: Boolean, name: String): Profile {
        requireValidTarget(target)
        return Profile(
            id = "surface_${UUID.randomUUID()}",
            name = name.trim(),
            target = target,
            isNight = isNight,
            effect = EFFECT_GLASS,
            opacity = DEFAULT_OPACITY,
        )
    }

    fun isValidEffect(effect: String?): Boolean =
        effect == EFFECT_SOLID || effect == EFFECT_GLASS || effect == EFFECT_FROSTED

    private fun updateActive(context: Context, target: String, transform: (Profile) -> Profile) {
        val night = AppConfig.isNightTheme
        val configs = loadConfigs(context, target)
        val current = activeConfig(context, target, night)
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        if (updated.isBuiltin) {
            val custom = updated.copy(
                id = "surface_${UUID.randomUUID()}",
                name = if (target == TARGET_CARD) "默认卡片" else "默认容器",
                isBuiltin = false,
            )
            configs.add(custom)
            saveConfigs(context, target, configs)
            applyConfig(context, custom)
        } else {
            val index = configs.indexOfFirst { it.id == updated.id }
            if (index >= 0) configs[index] = updated
            saveConfigs(context, target, configs)
        }
    }

    private fun migrateLegacyIfNeeded(context: Context, target: String) {
        val prefs = context.defaultSharedPreferences
        val migratedKey = if (target == TARGET_CARD) PREF_MIGRATED_CARD else PREF_MIGRATED_CONTAINER
        if (prefs.getBoolean(migratedKey, false)) return
        val configs = mutableListOf(defaultDay(target), defaultNight(target))
        val isNight = AppConfig.isNightTheme
        val legacy = Profile(
            id = "surface_legacy_${target}_${if (isNight) "night" else "day"}",
            name = if (target == TARGET_CARD) "旧版卡片设置" else "旧版容器设置",
            target = target,
            isNight = isNight,
            effect = legacyEffect(prefs, target),
            backgroundColor = legacyColor(prefs, backgroundKey(target)),
            opacity = prefs.getInt(opacityKey(target), DEFAULT_OPACITY).coerceIn(0, 100),
            borderColor = legacyColor(prefs, borderKey(target)),
            borderAlpha = DEFAULT_BORDER_ALPHA,
        )
        val hasLegacy = listOf(effectKey(target), backgroundKey(target), opacityKey(target), borderKey(target))
            .any(prefs::contains)
        if (hasLegacy) {
            configs.add(legacy)
            setActiveId(context, target, isNight, legacy.id)
        } else {
            setActiveId(context, target, false, defaultDay(target).id)
            setActiveId(context, target, true, defaultNight(target).id)
        }
        saveConfigs(context, target, configs)
        prefs.edit(commit = true) { putBoolean(migratedKey, true) }
    }

    private fun legacyEffect(prefs: android.content.SharedPreferences, target: String): String =
        prefs.getString(effectKey(target), EFFECT_GLASS)?.takeIf(::isValidEffect) ?: EFFECT_GLASS

    private fun legacyColor(prefs: android.content.SharedPreferences, key: String): Int? =
        if (prefs.contains(key)) prefs.getInt(key, 0) else null

    private fun defaultDay(target: String) = Profile(
        id = "builtin_${target}_day",
        name = if (target == TARGET_CARD) "默认卡片" else "默认容器",
        target = target,
        isNight = false,
        isBuiltin = true,
        effect = EFFECT_GLASS,
    )

    private fun defaultNight(target: String) = Profile(
        id = "builtin_${target}_night",
        name = if (target == TARGET_CARD) "默认卡片" else "默认容器",
        target = target,
        isNight = true,
        isBuiltin = true,
        effect = EFFECT_GLASS,
    )

    private fun profilesKey(target: String) =
        if (target == TARGET_CARD) PREF_PROFILES_CARD else PREF_PROFILES_CONTAINER

    private fun activeKey(target: String, night: Boolean): String = when (target) {
        TARGET_CARD -> if (night) PREF_ACTIVE_CARD_NIGHT else PREF_ACTIVE_CARD_DAY
        else -> if (night) PREF_ACTIVE_CONTAINER_NIGHT else PREF_ACTIVE_CONTAINER_DAY
    }

    private fun effectKey(target: String) =
        if (target == TARGET_CARD) PREF_CARD_EFFECT else PREF_CONTAINER_EFFECT

    private fun backgroundKey(target: String) =
        if (target == TARGET_CARD) PREF_CARD_BACKGROUND else PREF_CONTAINER_BACKGROUND

    private fun opacityKey(target: String) =
        if (target == TARGET_CARD) PREF_CARD_OPACITY else PREF_CONTAINER_OPACITY

    private fun borderKey(target: String) =
        if (target == TARGET_CARD) PREF_CARD_BORDER else PREF_CONTAINER_BORDER

    private fun requireValidTarget(target: String) {
        require(target == TARGET_CARD || target == TARGET_CONTAINER) {
            "Unsupported surface target: $target"
        }
    }
}
