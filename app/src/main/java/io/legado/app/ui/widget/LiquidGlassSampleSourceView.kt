package io.legado.app.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.ceil

/**
 * Bitmap-backed local sampling target for LiquidGlass.
 *
 * LiquidGlass 1.0.3 records its target ViewGroup on every pre-draw. This view only
 * paints a previously captured bitmap, so those per-instance recordings never walk
 * or redraw the Activity hierarchy.
 */
internal class LiquidGlassSampleSourceView(
    context: Context,
) : FrameLayout(context) {

    private var snapshot: Bitmap? = null
    private var snapshotCanvas: Canvas? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destination = Rect()

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        visibility = View.INVISIBLE
    }

    /**
     * Captures the root hierarchy into this surface's local rectangle.
     * The caller must temporarily exclude excludedSurface and all live surface
     * renderers before invoking this method.
     */
    fun captureSnapshot(root: ViewGroup, excludedSurface: View) {
        val sourceWidth = excludedSurface.width
        val sourceHeight = excludedSurface.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return

        val bitmapWidth = ceil(sourceWidth * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        val bitmapHeight = ceil(sourceHeight * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        ensureBitmap(bitmapWidth, bitmapHeight)

        val bitmap = snapshot ?: return
        val canvas = snapshotCanvas ?: return
        bitmap.eraseColor(Color.TRANSPARENT)

        val rootLocation = IntArray(2)
        val surfaceLocation = IntArray(2)
        root.getLocationInWindow(rootLocation)
        excludedSurface.getLocationInWindow(surfaceLocation)

        val saveCount = canvas.save()
        try {
            canvas.scale(SNAPSHOT_SCALE, SNAPSHOT_SCALE)
            canvas.translate(
                (rootLocation[0] - surfaceLocation[0]).toFloat(),
                (rootLocation[1] - surfaceLocation[1]).toFloat(),
            )
            root.draw(canvas)
        } finally {
            canvas.restoreToCount(saveCount)
        }
        invalidate()
    }

    fun releaseSnapshot() {
        snapshot?.recycle()
        snapshot = null
        snapshotCanvas = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bitmap = snapshot ?: return
        destination.set(0, 0, width, height)
        canvas.drawBitmap(bitmap, null, destination, paint)
    }

    private fun ensureBitmap(width: Int, height: Int) {
        if (snapshot?.width == width && snapshot?.height == height) return
        releaseSnapshot()
        val next = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        snapshot = next
        snapshotCanvas = Canvas(next)
    }

    private companion object {
        const val SNAPSHOT_SCALE = 0.5f
    }
}
