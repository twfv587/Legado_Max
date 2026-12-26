package io.legado.app.help.config

import android.content.Context
import io.legado.app.utils.defaultSharedPreferences

/**
 * 全局表面材质配置入口。
 *
 * 卡片与页面容器分别保存材质模式、背景色、不透明度和边框色。
 * 颜色为 null 时跟随当前主题色板；显式设置颜色后优先使用用户颜色。
 * 底部导航栏继续使用 NavigationBarConfig，不共享本配置的持久化键。
 *
 * 注意：这里仅负责配置存取，不代表 Compose 卡片已迁移为 Android View，
 * 也不负责实时背景采样。实时玻璃采样必须由具备安全采样隔离的 View 实现。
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

    const val DEFAULT_OPACITY = 86

    fun cardEffect(context: Context): String = getEffect(context, TARGET_CARD)

    fun containerEffect(context: Context): String = getEffect(context, TARGET_CONTAINER)

    fun effect(context: Context, target: String): String {
        requireValidTarget(target)
        return getEffect(context, target)
    }

    fun backgroundColor(context: Context, target: String): Int? {
        requireValidTarget(target)
        val prefs = context.defaultSharedPreferences
        val key = if (target == TARGET_CARD) PREF_CARD_BACKGROUND else PREF_CONTAINER_BACKGROUND
        return if (prefs.contains(key)) prefs.getInt(key, 0) else null
    }

    fun opacity(context: Context, target: String): Int {
        requireValidTarget(target)
        val prefs = context.defaultSharedPreferences
        val key = if (target == TARGET_CARD) PREF_CARD_OPACITY else PREF_CONTAINER_OPACITY
        return prefs.getInt(key, DEFAULT_OPACITY).coerceIn(0, 100)
    }

    fun borderColor(context: Context, target: String): Int? {
        requireValidTarget(target)
        val prefs = context.defaultSharedPreferences
        val key = if (target == TARGET_CARD) PREF_CARD_BORDER else PREF_CONTAINER_BORDER
        return if (prefs.contains(key)) prefs.getInt(key, 0) else null
    }

    fun setEffect(context: Context, target: String, effect: String) {
        requireValidTarget(target)
        require(isValidEffect(effect)) { "Unsupported surface effect: $effect" }
        context.defaultSharedPreferences.edit()
            .putString(effectKey(target), effect)
            .apply()
    }

    fun setBackgroundColor(context: Context, target: String, color: Int?) {
        requireValidTarget(target)
        val editor = context.defaultSharedPreferences.edit()
        val key = if (target == TARGET_CARD) PREF_CARD_BACKGROUND else PREF_CONTAINER_BACKGROUND
        if (color == null) editor.remove(key) else editor.putInt(key, color)
        editor.apply()
    }

    fun setOpacity(context: Context, target: String, opacity: Int) {
        requireValidTarget(target)
        val key = if (target == TARGET_CARD) PREF_CARD_OPACITY else PREF_CONTAINER_OPACITY
        context.defaultSharedPreferences.edit()
            .putInt(key, opacity.coerceIn(0, 100))
            .apply()
    }

    fun setBorderColor(context: Context, target: String, color: Int?) {
        requireValidTarget(target)
        val editor = context.defaultSharedPreferences.edit()
        val key = if (target == TARGET_CARD) PREF_CARD_BORDER else PREF_CONTAINER_BORDER
        if (color == null) editor.remove(key) else editor.putInt(key, color)
        editor.apply()
    }

    fun isValidEffect(effect: String?): Boolean =
        effect == EFFECT_SOLID || effect == EFFECT_GLASS || effect == EFFECT_FROSTED

    private fun getEffect(context: Context, target: String): String {
        val effect = context.defaultSharedPreferences.getString(effectKey(target), EFFECT_GLASS)
        return effect?.takeIf(::isValidEffect) ?: EFFECT_GLASS
    }

    private fun effectKey(target: String): String =
        if (target == TARGET_CARD) PREF_CARD_EFFECT else PREF_CONTAINER_EFFECT

    private fun requireValidTarget(target: String) {
        require(target == TARGET_CARD || target == TARGET_CONTAINER) {
            "Unsupported surface target: $target"
        }
    }
}
