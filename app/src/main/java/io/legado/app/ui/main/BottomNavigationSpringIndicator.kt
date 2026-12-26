package io.legado.app.ui.main

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import com.google.android.material.bottomnavigation.BottomNavigationView
import androidx.core.animation.doOnEnd
import kotlin.math.max

/**
 * 极简底栏弹线指示器。
 *
 * 作为独立透明覆盖层绘制，不参与导航点击分发，也不改变 BottomNavigationView
 * 的菜单、图标或页面切换行为。
 */
class BottomNavigationSpringIndicator @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2f * density
    }
    private var navigationView: BottomNavigationView? = null
    private var indicatorColor: Int = Color.WHITE
    private var currentX = Float.NaN
    private var startX = 0f
    private var targetX = 0f
    private var progress = 1f
    private var landingScale = 0f
    private var animator: ValueAnimator? = null

    fun bind(view: BottomNavigationView) {
        navigationView = view
        post { syncToCheckedItem(animate = false) }
    }

    fun setIndicatorColor(color: Int) {
        indicatorColor = color
        invalidate()
    }

    fun syncToCheckedItem(animate: Boolean = true) {
        val nav = navigationView ?: return
        val menuView = nav.getChildAt(0) as? android.view.ViewGroup ?: return
        val visibleItems = (0 until nav.menu.size()).map { nav.menu.getItem(it) }.filter { it.isVisible }
        val selectedIndex = visibleItems.indexOfFirst { it.isChecked }
        if (selectedIndex < 0 || selectedIndex >= menuView.childCount) return
        val item = menuView.getChildAt(selectedIndex)
        val destination = nav.left + menuView.left + item.left + item.width / 2f
        if (!destination.isFinite()) return

        if (currentX.isNaN() || !animate) {
            animator?.cancel()
            currentX = destination
            startX = destination
            targetX = destination
            progress = 1f
            landingScale = 0f
            invalidate()
            return
        }
        if (kotlin.math.abs(destination - currentX) < 0.5f) return

        animator?.cancel()
        startX = currentX
        targetX = destination
        progress = 0f
        landingScale = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 430L
            interpolator = OvershootInterpolator(1.15f)
            addUpdateListener {
                progress = it.animatedValue as Float
                currentX = startX + (targetX - startX) * progress
                // 落点圆点在动画尾段轻弹出现，再自然收敛。
                val linear = it.animatedFraction
                landingScale = when {
                    linear < 0.72f -> 0f
                    linear < 0.86f -> (linear - 0.72f) / 0.14f
                    else -> max(0f, 1f - (linear - 0.86f) / 0.14f)
                }
                invalidate()
            }
            doOnEnd {
                currentX = targetX
                landingScale = 0f
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (currentX.isNaN() || width == 0 || height == 0) return

        val baseline = height * 0.77f
        paint.color = indicatorColor
        paint.alpha = 230
        paint.strokeWidth = 2f * density
        val halfLine = 9f * density
        canvas.drawLine(currentX - halfLine, baseline, currentX + halfLine, baseline, paint)

        if (landingScale > 0f) {
            paint.style = Paint.Style.FILL
            paint.alpha = (235 * landingScale).toInt().coerceIn(0, 235)
            canvas.drawCircle(
                currentX,
                baseline + 4f * density,
                2.2f * density * landingScale,
                paint,
            )
            paint.style = Paint.Style.STROKE
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
