package io.legado.app.help.config

import android.content.Context
import io.legado.app.utils.defaultSharedPreferences

/**
 * 全局表面材质配置入口。
 *
 * 卡片与页面容器分别保存默认材质；底部导航栏继续使用 NavigationBarConfig
 * 中每套日/夜配置的 effectMode，三者在渲染层复用同一组材质语义。
 */
object SurfaceMaterialConfig {
    const val EFFECT_SOLID = "solid"
    const val EFFECT_GLASS = "glass"
    const val EFFECT_FROSTED = "frosted"

    const val PREF_CARD_EFFECT = "surfaceCardEffect"
    const val PREF_CONTAINER_EFFECT = "surfaceContainerEffect"

    fun cardEffect(context: Context): String =
        context.defaultSharedPreferences.getString(PREF_CARD_EFFECT, EFFECT_GLASS)
            .orValidEffect()

    fun containerEffect(context: Context): String =
        context.defaultSharedPreferences.getString(PREF_CONTAINER_EFFECT, EFFECT_GLASS)
            .orValidEffect()

    fun isValidEffect(effect: String?): Boolean =
        effect == EFFECT_SOLID || effect == EFFECT_GLASS || effect == EFFECT_FROSTED

    private fun String?.orValidEffect(): String =
        this?.takeIf { isValidEffect(it) } ?: EFFECT_GLASS
}
