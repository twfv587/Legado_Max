package io.legado.app.ui.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.getPrefString

/**
 * 背景渐变光晕：静态径向渐变绘制，禁止实时模糊（性能）。
 * 配置存主题 prefs（日/夜分开），随主题保存/应用。
 * position: 0 左上 1 右上 2 居中 3 双光晕；intensity 0-100 对比度；range 20-100 范围。
 */
object GradientBackground {

    data class Config(
        val glowColor: Int,
        val intensity: Int,
        val position: Int,
        val range: Int,
    )

    /** 当前主题渐变配置；未开启/墨水屏/强度为 0 时返回 null。Compose 与 View 共用。 */
    fun config(context: Context, accentColor: Int): Config? {
        if (AppConfig.isEInkMode) return null
        val night = AppConfig.isNightTheme
        val enabled = context.getPrefBoolean(
            if (night) PreferKey.gradientEnabledN else PreferKey.gradientEnabled, true
        )
        if (!enabled) return null
        val custom = context.getPrefString(
            if (night) PreferKey.gradientColorN else PreferKey.gradientColor
        )
        val glow = runCatching { custom?.toColorInt() }.getOrNull() ?: accentColor
        val intensity = context.getPrefInt(
            if (night) PreferKey.gradientIntensityN else PreferKey.gradientIntensity, 35
        ).coerceIn(0, 100)
        val position = context.getPrefInt(
            if (night) PreferKey.gradientPositionN else PreferKey.gradientPosition, 3
        ).coerceIn(0, 3)
        val range = context.getPrefInt(
            if (night) PreferKey.gradientRangeN else PreferKey.gradientRange, 60
        ).coerceIn(20, 100)
        if (intensity == 0) return null
        return Config(glow, intensity, position, range)
    }

    fun isEnabled(context: Context, accentColor: Int): Boolean = config(context, accentColor) != null

    fun drawable(context: Context, backgroundColor: Int, accentColor: Int): Drawable? {
        val cfg = config(context, accentColor) ?: return null
        return GlowDrawable(backgroundColor, cfg.glowColor, cfg.intensity, cfg.position, cfg.range)
    }

    private class GlowDrawable(
        private val bg: Int,
        private val glow: Int,
        private val intensity: Int,
        private val position: Int,
        private val range: Int,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawColor(bg)
            val alpha = (intensity * 255 / 100 * 0.45f).toInt().coerceIn(0, 255)
            val color = ColorUtils.setAlphaComponent(glow, alpha)
            val transparent = ColorUtils.setAlphaComponent(glow, 0)
            val radius = maxOf(b.width(), b.height()) * range / 100f
            fun halo(cx: Float, cy: Float, c: Int) {
                paint.shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(c, transparent),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(b, paint)
            }
            when (position) {
                0 -> halo(b.width() * 0.15f, b.height() * 0.08f, color)
                1 -> halo(b.width() * 0.88f, b.height() * 0.10f, color)
                2 -> halo(b.width() * 0.5f, b.height() * 0.28f, color)
                else -> {
                    halo(b.width() * 0.12f, b.height() * 0.06f, color)
                    val second = ColorUtils.setAlphaComponent(glow, (alpha * 0.7f).toInt())
                    halo(b.width() * 0.92f, b.height() * 0.32f, second)
                }
            }
            paint.shader = null
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}
