package io.legado.app.ui.widget

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * One frame sampler per window root.
 *
 * It captures only visible MaterialSurfaceView bounds into downsampled local bitmaps.
 * During capture, the current surface is excluded and other card/container LiquidGlass
 * layers are hidden, preventing feedback between independently rendered surfaces.
 */
internal class MaterialSurfaceSamplingManager private constructor(
    internal val root: ViewGroup,
) {

    private val surfaces = mutableListOf<WeakReference<MaterialSurfaceView>>()
    private var listenerAdded = false
    private var capturing = false
    private var lastCaptureTime = 0L

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        captureVisibleSurfaces()
        true
    }

    private fun add(surface: MaterialSurfaceView) {
        surfaces.removeAll { it.get() == null || it.get() === surface }
        surfaces += WeakReference(surface)
        if (!listenerAdded && root.viewTreeObserver.isAlive) {
            root.viewTreeObserver.addOnPreDrawListener(preDrawListener)
            listenerAdded = true
        }
    }

    private fun remove(surface: MaterialSurfaceView) {
        surfaces.removeAll { it.get() == null || it.get() === surface }
        if (surfaces.none { it.get() != null }) {
            if (listenerAdded && root.viewTreeObserver.isAlive) {
                root.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            listenerAdded = false
            synchronized(managers) {
                if (managers[root] === this) managers.remove(root)
            }
        }
    }

    private fun captureVisibleSurfaces() {
        if (capturing || !root.isAttachedToWindow) return
        val now = SystemClock.uptimeMillis()
        if (now - lastCaptureTime < MIN_CAPTURE_INTERVAL_MS) return

        val visibleSurfaces = surfaces.mapNotNull { it.get() }
            .filter { surface ->
                surface.isSamplingReady() &&
                    surface.isShown &&
                    surface.width > 0 &&
                    surface.height > 0 &&
                    surface.getGlobalVisibleRect(visibleRect)
            }
        if (visibleSurfaces.isEmpty()) return

        lastCaptureTime = now
        capturing = true
        val renderers = visibleSurfaces.mapNotNull { it.samplingRenderer() }.distinct()
        val previousRendererVisibility = renderers.map { it to it.visibility }

        try {
            // Remove all live glass layers from the source image. Their static
            // MaterialSurfaceView backgrounds and normal content remain available.
            renderers.forEach { it.visibility = View.INVISIBLE }

            visibleSurfaces.forEach { surface ->
                val source = surface.samplingSource() ?: return@forEach
                val previousSurfaceVisibility = surface.visibility
                try {
                    surface.visibility = View.INVISIBLE
                    source.captureSnapshot(root, surface)
                } catch (_: RuntimeException) {
                    // Keep the last valid snapshot and let the static tint remain visible.
                } finally {
                    surface.visibility = previousSurfaceVisibility
                }
            }
        } finally {
            previousRendererVisibility.forEach { (renderer, visibility) ->
                renderer.visibility = visibility
            }
            capturing = false
        }
    }

    internal companion object {
        private const val MIN_CAPTURE_INTERVAL_MS = 50L
        private val managers = WeakHashMap<ViewGroup, MaterialSurfaceSamplingManager>()
        private val visibleRect = Rect()

        fun register(root: ViewGroup, surface: MaterialSurfaceView): MaterialSurfaceSamplingManager {
            val manager = synchronized(managers) {
                managers[root] ?: MaterialSurfaceSamplingManager(root).also {
                    managers[root] = it
                }
            }
            manager.add(surface)
            return manager
        }

        fun unregister(manager: MaterialSurfaceSamplingManager, surface: MaterialSurfaceView) {
            manager.remove(surface)
        }
    }
}
