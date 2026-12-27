package io.legado.app.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * Isolated LiquidGlass sampling proxy.
 *
 * LiquidGlass records the supplied ViewGroup by calling draw() on it. A card cannot
 * sample the Activity content root directly because that root contains the card itself.
 * This proxy is hosted inside the surface, but draws the root content with the owning
 * surface and all other live LiquidGlass layers temporarily excluded.
 *
 * The proxy and the glass host share the same bounds. The source root is translated into
 * proxy-local coordinates, so the library records only the region behind this surface.
 */
internal class LiquidGlassSampleSourceView(
    context: Context,
    private val sourceRoot: ViewGroup,
    private val excludedSurface: View,
) : FrameLayout(context) {

    private var sampling = false

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.INVISIBLE
    }

    override fun draw(canvas: Canvas) {
        if (sampling || !isAttachedToWindow || width <= 0 || height <= 0) return

        val sourceLocation = IntArray(2)
        val proxyLocation = IntArray(2)
        sourceRoot.getLocationInWindow(sourceLocation)
        getLocationInWindow(proxyLocation)

        val previousSurfaceVisibility = excludedSurface.visibility
        val hiddenGlassViews = ArrayList<Pair<StableLiquidGlassView, Int>>()
        val saveCount = canvas.save()
        sampling = true
        try {
            // Exclude this surface completely; otherwise its previous frame would feed
            // back into its own refraction texture.
            excludedSurface.visibility = View.INVISIBLE
            hideGlassLayers(sourceRoot, hiddenGlassViews)

            // Map the Activity content root into this surface's local recording area.
            canvas.translate(
                (sourceLocation[0] - proxyLocation[0]).toFloat(),
                (sourceLocation[1] - proxyLocation[1]).toFloat(),
            )
            sourceRoot.draw(canvas)
        } finally {
            canvas.restoreToCount(saveCount)
            hiddenGlassViews.asReversed().forEach { (view, visibility) ->
                view.visibility = visibility
            }
            excludedSurface.visibility = previousSurfaceVisibility
            sampling = false
        }
    }

    private fun hideGlassLayers(
        parent: ViewGroup,
        hidden: MutableList<Pair<StableLiquidGlassView, Int>>,
    ) {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            if (child is StableLiquidGlassView) {
                if (child.visibility != View.INVISIBLE) {
                    hidden += child to child.visibility
                    child.visibility = View.INVISIBLE
                }
            } else if (child is ViewGroup) {
                hideGlassLayers(child, hidden)
            }
        }
    }
}
