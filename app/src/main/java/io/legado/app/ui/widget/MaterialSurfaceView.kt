package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.utils.defaultSharedPreferences

/**
 * Native Android View surface for cards and page containers. It observes only the
 * preference keys belonging to its active target and refreshes while attached.
 *
 * This view deliberately renders a static material surface. It never binds a
 * page/decor view as a blur source, so it cannot recursively sample itself.
 * Real-time LiquidGlass is not enabled for scrolling surfaces until an isolated
 * sampling pipeline is available and verified on Android 16.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in materialPreferenceKeys()) {
            post { refreshMaterial() }
        }
    }

    init {
        clipChildren = true
        clipToPadding = true
        setWillNotDraw(false)
        applyMaterial()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.defaultSharedPreferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        refreshMaterial()
    }

    override fun onDetachedFromWindow() {
        context.defaultSharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        super.onDetachedFromWindow()
    }

    private fun materialPreferenceKeys(): Set<String> = when (target) {
        SurfaceMaterialConfig.TARGET_CARD -> setOf(
            SurfaceMaterialConfig.PREF_CARD_EFFECT,
            SurfaceMaterialConfig.PREF_CARD_BACKGROUND,
            SurfaceMaterialConfig.PREF_CARD_OPACITY,
            SurfaceMaterialConfig.PREF_CARD_BORDER,
        )
        else -> setOf(
            SurfaceMaterialConfig.PREF_CONTAINER_EFFECT,
            SurfaceMaterialConfig.PREF_CONTAINER_BACKGROUND,
            SurfaceMaterialConfig.PREF_CONTAINER_OPACITY,
            SurfaceMaterialConfig.PREF_CONTAINER_BORDER,
        )
    }

    /** Selects the independent card or page-container configuration. */
    fun setMaterialTarget(value: String) {
        require(
            value == SurfaceMaterialConfig.TARGET_CARD ||
                value == SurfaceMaterialConfig.TARGET_CONTAINER,
        ) { "Unsupported material target: $value" }
        if (target != value) {
            target = value
            applyMaterial()
        }
    }

    fun setCornerRadiusDp(radius: Float) {
        cornerRadiusPx = radius.coerceAtLeast(0f) * resources.displayMetrics.density
        applyMaterial()
    }

    /** Re-read preferences after a settings change or theme transition. */
    fun refreshMaterial() {
        applyMaterial()
    }

    private fun applyMaterial() {
        val effect = SurfaceMaterialConfig.effect(context, target)
        val opacity = SurfaceMaterialConfig.opacity(context, target)
        val customBackground = SurfaceMaterialConfig.backgroundColor(context, target)
        val customBorder = SurfaceMaterialConfig.borderColor(context, target)

        val themeSurface = resolveThemeColor(android.R.attr.colorBackground, Color.DKGRAY)
        val themeAccent = resolveThemeColor(android.R.attr.colorAccent, Color.WHITE)
        val base = customBackground ?: when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> themeSurface
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(themeSurface, themeAccent, 0.035f)
            else -> blend(themeSurface, themeAccent, 0.075f)
        }
        val fillAlpha = (opacity * 255 / 100).coerceIn(0, 255)
        val fill = (base and 0x00FFFFFF) or (fillAlpha shl 24)

        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val borderAlpha = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.68f
            else -> 0.82f
        }
        val border = (borderBase and 0x00FFFFFF) or
            ((Color.alpha(borderBase) * borderAlpha).toInt().coerceIn(0, 255) shl 24)

        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(fill)
            setStroke((resources.displayMetrics.density).coerceAtLeast(1f).toInt(), border)
        }
        background = drawable
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            clipToOutline = true
            outlineProvider = ViewOutlineProviderCompat.roundRect(cornerRadiusPx)
        }
        // Distinguish static material treatments without claiming background blur:
        // glass is more transparent; frosted is more opaque and softly tinted.
        alpha = 1f
        invalidate()
    }

    private fun resolveThemeColor(attribute: Int, fallback: Int): Int {
        val value = android.util.TypedValue()
        return if (context.theme.resolveAttribute(attribute, value, true)) {
            when {
                value.resourceId != 0 -> runCatching {
                    androidx.core.content.ContextCompat.getColor(context, value.resourceId)
                }.getOrDefault(fallback)
                value.type in android.util.TypedValue.TYPE_FIRST_COLOR_INT..android.util.TypedValue.TYPE_LAST_COLOR_INT ->
                    value.data
                else -> fallback
            }
        } else fallback
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        val amount = fraction.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) * (1f - amount) + Color.red(to) * amount).toInt(),
            (Color.green(from) * (1f - amount) + Color.green(to) * amount).toInt(),
            (Color.blue(from) * (1f - amount) + Color.blue(to) * amount).toInt(),
        )
    }

    private object ViewOutlineProviderCompat {
        fun roundRect(radius: Float): ViewOutlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
    }
}
