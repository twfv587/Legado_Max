package io.legado.app.ui.welcome

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

class SplashGlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3200L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(Color.rgb(5, 5, 6))

        paint.shader = LinearGradient(
            0f, 0f, w * 0.3f, h,
            intArrayOf(Color.rgb(24, 18, 12), Color.rgb(7, 7, 8), Color.rgb(4, 4, 5)),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.shader = RadialGradient(
            w * 0.72f, h * 0.34f, w * 0.82f,
            intArrayOf(Color.argb(76, 130, 84, 35), Color.argb(22, 92, 58, 25), Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        val sweep = (w + h * 0.42f) * phase - h * 0.42f
        val beam = android.graphics.Path().apply {
            moveTo(sweep, 0f)
            lineTo(sweep + w * 0.16f, 0f)
            lineTo(sweep - h * 0.30f + w * 0.16f, h)
            lineTo(sweep - h * 0.30f, h)
            close()
        }
        paint.shader = LinearGradient(
            sweep, 0f, sweep + w * 0.16f, h,
            intArrayOf(Color.TRANSPARENT, Color.argb(34, 248, 204, 133), Color.TRANSPARENT),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(beam, paint)

        paint.shader = null
        paint.color = Color.argb(90, 215, 171, 93)
        paint.strokeWidth = resources.displayMetrics.density
        canvas.drawLine(w * 0.12f, h * 0.73f, w * 0.88f, h * 0.73f, paint)
        paint.color = Color.WHITE
        paint.alpha = 18
        canvas.drawCircle(w * (0.76f + 0.025f * kotlin.math.sin(phase * Math.PI * 2).toFloat()), h * 0.29f, w * 0.018f, paint)
        paint.alpha = 255
    }
}
