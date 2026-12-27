package io.legado.app.ui.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.ceil

/**
 * One shared background capture per window root.
 *
 * All registered material surfaces are temporarily excluded, the root hierarchy is
 * drawn once into a half-resolution bitmap, and each surface receives only its local
 * crop. This replaces N full hierarchy draws per sampling interval with one draw.
 */
internal class MaterialSurfaceSamplingManager private constructor(
    internal val root: ViewGroup,
) {

    private val surfaces = mutableListOf<WeakReference<MaterialSurfaceView>>()
    private var listenerAdded = false
    private var capturing = false
    private var lastCaptureTime = 0L
    private var sharedBitmap: Bitmap? = null
    private var sharedCanvas: Canvas? = null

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
            releaseSharedBitmap()
            synchronized(managers) {
                if (managers[root] === this) managers.remove(root)
            }
        }
    }

    private fun captureVisibleSurfaces() {
        if (capturing || !root.isAttachedToWindow) return
        val now = SystemClock.uptimeMillis()
        if (now - lastCaptureTime < MIN_CAPTURE_INTERVAL_MS) return

        val registeredSurfaces = surfaces.mapNotNull { it.get() }
            .filter { it.isSamplingReady() && it.rootView === root }
        if (registeredSurfaces.isEmpty()) return

        val visibleSurfaces = registeredSurfaces.filter { surface ->
            surface.isShown &&
                surface.width > 0 &&
                surface.height > 0 &&
                surface.getGlobalVisibleRect(visibleRect)
        }
        if (visibleSurfaces.isEmpty()) return

        lastCaptureTime = now
        capturing = true
        val previousVisibility = registeredSurfaces.map { it to it.visibility }

        try {
            // Exclude every glass surface from the common source image. This prevents
            // self-sampling and cross-surface feedback without drawing the root once
            // per card/container.
            registeredSurfaces.forEach { it.visibility = android.view.View.INVISIBLE }

            val bitmap = ensureSharedBitmap(root.width, root.height) ?: return
            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            val canvas = sharedCanvas ?: return
            val saveCount = canvas.save()
            try {
                canvas.scale(SNAPSHOT_SCALE, SNAPSHOT_SCALE)
                root.draw(canvas)
            } finally {
                canvas.restoreToCount(saveCount)
            }

            val rootLocation = IntArray(2)
            root.getLocationInWindow(rootLocation)
            visibleSurfaces.forEach { surface ->
                surface.samplingSource()?.updateFromSharedSnapshot(
                    sharedSnapshot = bitmap,
                    rootLocationInWindow = rootLocation,
                    surface = surface,
                )
            }
        } catch (_: RuntimeException) {
            // Keep each surface's last valid snapshot and its static material tint.
        } finally {
            previousVisibility.forEach { (surface, visibility) ->
                surface.visibility = visibility
            }
            capturing = false
        }
    }

    private fun ensureSharedBitmap(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val bitmapWidth = ceil(width * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        val bitmapHeight = ceil(height * SNAPSHOT_SCALE).toInt().coerceAtLeast(1)
        if (sharedBitmap?.width == bitmapWidth && sharedBitmap?.height == bitmapHeight) {
            return sharedBitmap
        }
        releaseSharedBitmap()
        return runCatching {
            Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888).also {
                sharedBitmap = it
                sharedCanvas = Canvas(it)
            }
        }.getOrNull()
    }

    private fun releaseSharedBitmap() {
        sharedBitmap?.let { if (!it.isRecycled) it.recycle() }
        sharedBitmap = null
        sharedCanvas = null
    }

    internal companion object {
        private const val MIN_CAPTURE_INTERVAL_MS = 50L
        private const val SNAPSHOT_SCALE = 0.5f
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