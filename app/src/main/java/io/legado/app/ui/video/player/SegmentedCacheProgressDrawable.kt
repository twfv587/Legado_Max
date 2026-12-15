package io.legado.app.ui.video.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

/**
 * HLS 时间轴缓存进度：灰色为未缓存、蓝色为已完整缓存、主题色为已播放。
 * ranges 使用毫秒时间区间，未知或不完整缓存不会被绘制为蓝色。
 */
class SegmentedCacheProgressDrawable(
    context: Context,
    trackHeightDp: Float,
    private val trackColor: Int,
    private val cachedColor: Int,
    private val playedColor: Int,
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val trackHeight = max(1f, trackHeightDp * density)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cachedRanges = emptyList<Pair<Int, Int>>()

    fun setCachedRanges(ranges: List<Pair<Long, Long>>, durationMs: Long) {
        cachedRanges = if (durationMs <= 0L) {
            emptyList()
        } else {
            ranges.mapNotNull { (startMs, endMs) ->
                if (endMs <= startMs) return@mapNotNull null
                val start = ((startMs.coerceAtLeast(0L) * 10000L) / durationMs)
                    .toInt().coerceIn(0, 10000)
                val end = ((endMs.coerceAtMost(durationMs) * 10000L) / durationMs)
                    .toInt().coerceIn(0, 10000)
                if (end <= start) null else start to end
            }
        }
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val top = bounds.exactCenterY() - trackHeight / 2f
        val bottom = top + trackHeight
        val radius = trackHeight / 2f
        val full = RectF(bounds.left.toFloat(), top, bounds.right.toFloat(), bottom)

        paint.color = trackColor
        canvas.drawRoundRect(full, radius, radius, paint)

        val width = bounds.width().toFloat()
        cachedRanges.forEach { (start, end) ->
            val left = bounds.left + width * start / 10000f
            val right = bounds.left + width * end / 10000f
            if (right > left) {
                paint.color = cachedColor
                canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, paint)
            }
        }

        val playedRight = bounds.left + width * level.coerceIn(0, 10000) / 10000f
        if (playedRight > bounds.left) {
            paint.color = playedColor
            canvas.drawRoundRect(
                RectF(bounds.left.toFloat(), top, min(playedRight, bounds.right.toFloat()), bottom),
                radius,
                radius,
                paint,
            )
        }
    }

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun getIntrinsicHeight(): Int = trackHeight.toInt().coerceAtLeast(1)
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
