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
 * The window root is captured once by MaterialSurfaceSamplingManager. This view
 * receives only its local crop, so LiquidGlass never redraws the Activity hierarchy.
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
     * Copies this surface's local region from the already captured shared root bitmap.
     * The shared bitmap is half resolution, so the crop translation uses the same scale.
     */
    fun updateFromSharedSnapshot(
        sharedSnapshot: Bitmap,
        rootLocationInWindow: IntArray,
        surface: View,
    ) {
        val sourceWidth = surface.width
        val sourceHeight = surface.height
        if (sourceWidth <= 0 || sourceHeight <= 0 || sharedSnapshot.isRecycled) return

        val bitmapWidth = ceil(sourceWidth * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        val bitmapHeight = ceil(sourceHeight * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        ensureBitmap(bitmapWidth, bitmapHeight)

        val bitmap = snapshot ?: return
        val canvas = snapshotCanvas ?: return
        bitmap.eraseColor(Color.TRANSPARENT)

        val surfaceLocation = IntArray(2)
        surface.getLocationInWindow(surfaceLocation)
        val saveCount = canvas.save()
        try {
            canvas.translate(
                (rootLocationInWindow[0] - surfaceLocation[0]) * SNAPSHOT_SCALE,
                (rootLocationInWindow[1] - surfaceLocation[1]) * SNAPSHOT_SCALE,
            )
            canvas.drawBitmap(sharedSnapshot, 0f, 0f, paint)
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