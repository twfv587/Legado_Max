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
 * mode 0 单色光晕（position 0左上 1右上 2居中 3双光晕）；
 * mode 1 多色拼接：1-6 个颜色球（默认3，可增删），各自颜色/九宫格位置(0-8)/大小/强度。
 * 配置存主题 prefs（日/夜分开），随主题保存/应用。旧配置无新字段时默认多色预设。
 */
object GradientBackground {

    data class Ball(val color: Int, val position: Int, val size: Int, val intensity: Int)

    data class Config(
        val glowColor: Int,
        val intensity: Int,
        val position: Int,
        val range: Int,
        val mode: Int = 1,
        val balls: List<Ball> = defaultBalls(),
    )

    fun defaultBalls(): List<Ball> = presets()[0].second

    /** 预设：名称 to 3 球（颜色,九宫格位置,大小,强度） */
    fun presets(): List<Pair<String, List<Ball>>> = listOf(
        "粉橙绿" to listOf(
            Ball(0xFFF472B6.toInt(), 0, 75, 75),
            Ball(0xFFFB923C.toInt(), 2, 70, 70),
            Ball(0xFF14B8A6.toInt(), 7, 80, 70),
        ),
        "蓝紫粉" to listOf(
            Ball(0xFF818CF8.toInt(), 0, 75, 75),
            Ball(0xFFF472B6.toInt(), 2, 70, 70),
            Ball(0xFF22D3EE.toInt(), 7, 80, 65),
        ),
        "墨绿金" to listOf(
            Ball(0xFF2DD4BF.toInt(), 0, 75, 70),
            Ball(0xFFF59E0B.toInt(), 2, 65, 65),
            Ball(0xFF34D399.toInt(), 7, 80, 70),
        ),
    )

    fun encodeBalls(balls: List<Ball>): String =
        balls.joinToString(";") { "#%08X,%d,%d,%d".format(it.color, it.position, it.size, it.intensity) }

    fun decodeBalls(raw: String?): List<Ball> {
        if (raw.isNullOrBlank()) return defaultBalls()
        val list = raw.split(";").mapNotNull { part ->
            val p = part.split(",")
            if (p.size != 4) return@mapNotNull null
            val color = runCatching { p[0].trim().toColorInt() }.getOrNull() ?: return@mapNotNull null
            Ball(
                color,
                p[1].trim().toIntOrNull()?.coerceIn(0, 8) ?: 0,
                p[2].trim().toIntOrNull()?.coerceIn(20, 100) ?: 70,
                p[3].trim().toIntOrNull()?.coerceIn(0, 100) ?: 70,
            )
        }
        return if (list.isNotEmpty()) list.take(6) else defaultBalls()
    }

    /** 九宫格中心比例 */
    fun ballCenter(position: Int): Pair<Float, Float> {
        val xs = floatArrayOf(0.15f, 0.5f, 0.85f)
        val ys = floatArrayOf(0.08f, 0.45f, 0.92f)
        val p = position.coerceIn(0, 8)
        return xs[p % 3] to ys[p / 3]
    }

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
        val mode = context.getPrefInt(
            if (night) PreferKey.gradientModeN else PreferKey.gradientMode, 1
        ).coerceIn(0, 1)
        val balls = decodeBalls(
            context.getPrefString(if (night) PreferKey.gradientBallsN else PreferKey.gradientBalls)
        )
        if (intensity == 0) return null
        return Config(glow, intensity, position, range, mode, balls)
    }

    fun isEnabled(context: Context, accentColor: Int): Boolean = config(context, accentColor) != null

    fun drawable(context: Context, backgroundColor: Int, accentColor: Int): Drawable? {
        val cfg = config(context, accentColor) ?: return null
        return GlowDrawable(backgroundColor, cfg)
    }

    private class GlowDrawable(
        private val bg: Int,
        private val cfg: Config,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawColor(bg)
            fun halo(cx: Float, cy: Float, colorInt: Int, alpha: Int, radius: Float) {
                val c = ColorUtils.setAlphaComponent(colorInt, alpha.coerceIn(0, 255))
                val transparent = ColorUtils.setAlphaComponent(colorInt, 0)
                paint.shader = RadialGradient(
                    cx, cy, radius.coerceAtLeast(1f),
                    intArrayOf(c, transparent), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(b, paint)
            }
            val baseRadius = maxOf(b.width(), b.height()) * cfg.range / 100f
            if (cfg.mode == 1) {
                cfg.balls.forEach { ball ->
                    val (fx, fy) = ballCenter(ball.position)
                    val alpha = (cfg.intensity * ball.intensity / 100f * 255 / 100 * 0.55f).toInt()
                    halo(b.width() * fx, b.height() * fy, ball.color, alpha, baseRadius * ball.size / 60f)
                }
            } else {
                val alpha = (cfg.intensity * 255 / 100 * 0.45f).toInt()
                when (cfg.position) {
                    0 -> halo(b.width() * 0.15f, b.height() * 0.08f, cfg.glowColor, alpha, baseRadius)
                    1 -> halo(b.width() * 0.88f, b.height() * 0.10f, cfg.glowColor, alpha, baseRadius)
                    2 -> halo(b.width() * 0.5f, b.height() * 0.28f, cfg.glowColor, alpha, baseRadius)
                    else -> {
                        halo(b.width() * 0.12f, b.height() * 0.06f, cfg.glowColor, alpha, baseRadius)
                        halo(b.width() * 0.92f, b.height() * 0.32f, cfg.glowColor, (alpha * 0.7f).toInt(), baseRadius)
                    }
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
