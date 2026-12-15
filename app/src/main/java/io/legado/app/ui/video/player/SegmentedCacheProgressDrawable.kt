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
 * HLS 时间轴缓存进度：灰色为未缓存、蓝色为已完整缓存、主题色为未缓存的已播放区域。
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
    private var playedProgress = 0

    /** 使用播放器回调提供的真实播放百分比，避免依赖 Drawable level 的异步同步状态。 */
    fun setPlayedProgress(progressPercent: Long) {
        playedProgress = (progressPercent.coerceIn(0L, 100L) * 100).toInt()
        invalidateSelf()
    }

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

        // 已播放区域使用播放器回调中的真实百分比，不依赖 Drawable level。
        val playedRight = bounds.left + width * playedProgress / 10000f
        if (playedRight > bounds.left) {
            paint.color = playedColor
            canvas.drawRoundRect(
                RectF(bounds.left.toFloat(), top, min(playedRight, bounds.right.toFloat()), bottom),
                radius,
                radius,
                paint,
            )
        }

        // 缓存蓝色只显示在播放头之后；已经播放的部分始终保留主题色。
        // 当缓存区间从 0 开始并覆盖当前播放位置时，裁掉播放头左侧，避免整段变蓝。
        cachedRanges.forEach { (start, end) ->
            val rangeLeft = bounds.left + width * start / 10000f
            val right = bounds.left + width * end / 10000f
            val left = max(rangeLeft, playedRight)
            if (right > left) {
                paint.color = cachedColor
                canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, paint)
            }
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
    /**
     * SeekBar/ProgressBar 会把 progressTintList 转成统一 ColorFilter 下发给 Drawable。
     * 这里的 Drawable 内部已经分别绘制灰色、缓存蓝色和已播放主题色，
     * 不能再接受控件统一 Tint，否则缓存蓝色也会被主题色覆盖。
     */
    override fun setColorFilter(colorFilter: ColorFilter?) {
        // 故意忽略控件级统一滤镜，保留每个区段自己的颜色。
    }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
