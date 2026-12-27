package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.utils.defaultSharedPreferences
import kotlin.math.roundToInt

/**
 * Shared lightweight material surface for work cards and page containers.
 *
 * Glass and frosted modes are deliberately static: no window snapshots, bitmap crops,
 * periodic invalidation, real-time blur, or refraction renderer. The visual treatment
 * is built from a translucent gradient, a subtle border, and a rounded outline.
 * Card/container profiles and their day/night settings remain fully independent.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewProfile: SurfaceMaterialConfig.Profile? = null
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
            SurfaceMaterialConfig.PREF_PROFILES_CARD,
            SurfaceMaterialConfig.PREF_ACTIVE_CARD_DAY,
            SurfaceMaterialConfig.PREF_ACTIVE_CARD_NIGHT,
        )
        else -> setOf(
            SurfaceMaterialConfig.PREF_CONTAINER_EFFECT,
            SurfaceMaterialConfig.PREF_CONTAINER_BACKGROUND,
            SurfaceMaterialConfig.PREF_CONTAINER_OPACITY,
            SurfaceMaterialConfig.PREF_CONTAINER_BORDER,
            SurfaceMaterialConfig.PREF_PROFILES_CONTAINER,
            SurfaceMaterialConfig.PREF_ACTIVE_CONTAINER_DAY,
            SurfaceMaterialConfig.PREF_ACTIVE_CONTAINER_NIGHT,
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

    /**
     * Applies a local-only profile preview. It never writes preferences or changes the
     * active profile, so an editor can render an unsaved draft safely.
     */
    fun setPreviewConfig(profile: SurfaceMaterialConfig.Profile?) {
        require(profile == null || profile.target == target) {
            "Preview profile target does not match surface target"
        }
        previewProfile = profile
        applyMaterial()
    }

    private fun applyMaterial() {
        val preview = previewProfile
        val active = if (preview == null) SurfaceMaterialConfig.activeConfig(context, target) else null
        val effect = preview?.effect ?: active!!.effect
        val opacity = (preview?.opacity ?: active!!.opacity).coerceIn(0, 100)
        val customBackground = preview?.backgroundColor ?: active?.backgroundColor
        val customBorder = preview?.borderColor ?: active?.borderColor
        val configuredBorderAlpha =
            (preview?.borderAlpha ?: active!!.borderAlpha).coerceIn(0, 100) / 100f

        val themeSurface = resolveThemeColor(android.R.attr.colorBackground, Color.DKGRAY)
        val themeAccent = resolveThemeColor(android.R.attr.colorAccent, Color.WHITE)
        val base = customBackground ?: when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> themeSurface
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(themeSurface, themeAccent, 0.035f)
            else -> blend(themeSurface, themeAccent, 0.075f)
        }

        val alphaFactor = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 1f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.76f
            else -> 0.54f
        }
        val fillAlpha = (opacity * alphaFactor * 255f / 100f).roundToInt().coerceIn(0, 255)
        val topTint = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> base
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(base, Color.WHITE, 0.10f)
            else -> blend(base, Color.WHITE, 0.14f)
        }
        val bottomTint = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> base
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(base, Color.BLACK, 0.035f)
            else -> blend(base, Color.BLACK, 0.055f)
        }

        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val borderStrength = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.68f
            else -> 0.82f
        }
        val border = withAlpha(
            borderBase,
            (Color.alpha(borderBase) * borderStrength * configuredBorderAlpha)
                .roundToInt().coerceIn(0, 255),
        )

        val topColor = withAlpha(topTint, fillAlpha)
        val bottomColor = withAlpha(bottomTint, (fillAlpha * 0.88f).roundToInt())
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(topColor, bottomColor),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(resources.displayMetrics.density.roundToInt().coerceAtLeast(1), border)
        }
        foreground = null

        if (Build.VERSION.SDK_INT >= 21) {
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
        }
        // Avoid per-card elevation shadows; the gradient and border provide the depth cue.
        elevation = 0f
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
            (Color.red(from) * (1f - amount) + Color.red(to) * amount).roundToInt(),
            (Color.green(from) * (1f - amount) + Color.green(to) * amount).roundToInt(),
            (Color.blue(from) * (1f - amount) + Color.blue(to) * amount).roundToInt(),
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}
