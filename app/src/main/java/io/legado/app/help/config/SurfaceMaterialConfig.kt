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

    const val PREF_PROFILES_CARD = "surfaceCardProfilesV2"
    const val PREF_PROFILES_CONTAINER = "surfaceContainerProfilesV2"
    const val PREF_ACTIVE_CARD_DAY = "surfaceCardActiveDayV2"
    const val PREF_ACTIVE_CARD_NIGHT = "surfaceCardActiveNightV2"
    const val PREF_ACTIVE_CONTAINER_DAY = "surfaceContainerActiveDayV2"
    const val PREF_ACTIVE_CONTAINER_NIGHT = "surfaceContainerActiveNightV2"
    private const val PREF_MIGRATED_CARD = "surfaceCardProfilesMigratedV2"
    private const val PREF_MIGRATED_CONTAINER = "surfaceContainerProfilesMigratedV2"

    const val DEFAULT_OPACITY = 86
    const val DEFAULT_BORDER_ALPHA = 100

    /** 纯玻璃重构：卡片/容器各一个透明度，不分材质、不分日夜。
     * 透明度 0 = 不透明，100 = 全透明，alpha 直接映射 (100 - t) / 100。 */
    const val PREF_CARD_TRANSPARENCY = "surfaceGlassCardTransparency"
    const val PREF_CONTAINER_TRANSPARENCY = "surfaceGlassContainerTransparency"
    private const val PREF_GLASS_MIGRATED = "surfaceGlassTransparencyMigrated"
    private const val PREF_GLASS_DEFAULTS_V2 = "surfaceGlassDefaultsV3"
    // 效果图定版：容器白底 alpha 0.34、卡片 0.40，渐变透出才是玻璃；
    // 旧默认 45/55（alpha 0.55/0.45）浅色下发白成实板。
    const val DEFAULT_CARD_TRANSPARENCY = 60
    const val DEFAULT_CONTAINER_TRANSPARENCY = 66

    /**
     * 材质只保留 effect（玻璃/磨砂/实色）与 opacity。
     * backgroundColor/borderColor/borderAlpha 仅为旧 JSON 兼容保留，
     * 渲染与管理页一律忽略，底色统一弹窗透明玻璃配方跟随主题。
     */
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

    /**
     * 玻璃/磨砂底色不透明度：滑杆 0–100 直接映射到 alpha 0.30–0.98，
     * 拉动变化明显（旧映射只在 0.80–0.98 窄区间，白底上几乎看不出，
     * 用户反馈设置没效果）。默认 86 时卡片约 0.88、容器约 0.91，
     * 磨砂比玻璃高一档。Compose 与 View 渲染共用，预览与实际一致。
     */
    fun glassAlpha(target: String, effect: String, opacity: Int): Float {
        val containerBoost = if (target == TARGET_CONTAINER) 0.03f else 0f
        val frostedBoost = if (effect == EFFECT_FROSTED) 0.06f else 0f
        return (0.30f + 0.68f * opacity.coerceIn(0, 100) / 100f + containerBoost + frostedBoost)
            .coerceIn(0.30f, 0.98f)
    }

    /** 当前透明度 0–100（0 不透明，100 全透明），卡片/容器各一份，不分日夜。 */
    fun transparency(context: Context, target: String): Int {
        requireValidTarget(target)
        migrateGlassIfNeeded(context)
        resetGlassDefaultsOnce(context)
        val fallback = if (target == TARGET_CARD) {
            DEFAULT_CARD_TRANSPARENCY
        } else {
            DEFAULT_CONTAINER_TRANSPARENCY
        }
        return context.defaultSharedPreferences
            .getInt(transparencyKey(target), fallback).coerceIn(0, 100)
    }

    fun setTransparency(context: Context, target: String, transparency: Int) {
        requireValidTarget(target)
        migrateGlassIfNeeded(context)
        context.defaultSharedPreferences.edit {
            putInt(transparencyKey(target), transparency.coerceIn(0, 100))
        }
    }

    /** 透明度直接映射 alpha：0% 透明 → 1，100% 透明 → 0。 */
    fun alphaForTransparency(transparency: Int): Float =
        (100 - transparency.coerceIn(0, 100)) / 100f

    fun alpha(context: Context, target: String): Float =
        alphaForTransparency(transparency(context, target))

    private fun transparencyKey(target: String) =
        if (target == TARGET_CARD) PREF_CARD_TRANSPARENCY else PREF_CONTAINER_TRANSPARENCY

    /**
     * 玻璃定版默认值重置一次（V3）：覆盖此前手动调过的透明度，
     * 卡片 60 / 容器 66 呈现效果图效果；之后用户再调正常保留。
     */
    private fun resetGlassDefaultsOnce(context: Context) {
        val prefs = context.defaultSharedPreferences
        if (prefs.getBoolean(PREF_GLASS_DEFAULTS_V2, false)) return
        prefs.edit(commit = true) {
            putInt(PREF_CARD_TRANSPARENCY, DEFAULT_CARD_TRANSPARENCY)
            putInt(PREF_CONTAINER_TRANSPARENCY, DEFAULT_CONTAINER_TRANSPARENCY)
            putBoolean(PREF_GLASS_DEFAULTS_V2, true)
        }
    }

    /**
     * 旧三材质/日夜方案迁移到新透明度：自定义方案按旧有效 alpha 换算，
     * 保持原观感（实色 → 0 不透明）；从未自定义的内置默认改用新纯玻璃
     * 默认值（卡片 45 / 容器 55，同弹窗半透效果）。旧数据不删。
     */
    private fun migrateGlassIfNeeded(context: Context) {
        val prefs = context.defaultSharedPreferences
        if (prefs.getBoolean(PREF_GLASS_MIGRATED, false)) return
        val values = listOf(TARGET_CARD, TARGET_CONTAINER).associateWith { target ->
            if (prefs.contains(transparencyKey(target))) {
                prefs.getInt(transparencyKey(target), 0).coerceIn(0, 100)
            } else {
                val active = activeConfig(context, target)
                when {
                    active.isBuiltin -> if (target == TARGET_CARD) {
                        DEFAULT_CARD_TRANSPARENCY
                    } else {
                        DEFAULT_CONTAINER_TRANSPARENCY
                    }
                    active.effect == EFFECT_SOLID -> 0
                    else -> ((1f - glassAlpha(target, active.effect, active.opacity)) * 100f + 0.5f)
                        .toInt().coerceIn(0, 100)
                }
            }
        }
        prefs.edit(commit = true) {
            values.forEach { (target, value) -> putInt(transparencyKey(target), value) }
            putBoolean(PREF_GLASS_MIGRATED, true)
        }
    }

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
