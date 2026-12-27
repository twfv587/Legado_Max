package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.utils.DevicePerformanceUtils
import io.legado.app.utils.defaultSharedPreferences
import kotlin.math.roundToInt

/**
 * Shared native Android surface for work cards and page containers.
 *
 * Glass/frosted modes use the same LiquidGlass engine and parameter curve as the bottom
 * navigation. A per-surface sampling proxy excludes the owning surface and live glass
 * overlays from the sampled root, preventing recursive visual feedback.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewProfile: SurfaceMaterialConfig.Profile? = null
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density
    private val liquidGlassView = StableLiquidGlassView(context)
    private var sampleSourceView: LiquidGlassSampleSourceView? = null

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in materialPreferenceKeys()) {
            post { refreshMaterial() }
        }
    }

    init {
        clipChildren = true
        clipToPadding = true
        setWillNotDraw(false)
        liquidGlassView.visibility = View.INVISIBLE
        addView(
            liquidGlassView,
            0,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        applyMaterial()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.defaultSharedPreferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        ensureSampleSource()
        refreshMaterial()
    }

    override fun onDetachedFromWindow() {
        context.defaultSharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        liquidGlassView.release()
        sampleSourceView?.let(::removeView)
        sampleSourceView = null
        super.onDetachedFromWindow()
    }

    private fun ensureSampleSource() {
        if (!DevicePerformanceUtils.supportsRealtimeGlass || sampleSourceView != null) return
        val contentRoot = rootView.findViewById<View>(android.R.id.content) as? ViewGroup ?: return
        if (contentRoot === this) return

        val proxy = LiquidGlassSampleSourceView(context, contentRoot, this)
        sampleSourceView = proxy
        addView(
            proxy,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        liquidGlassView.bind(proxy)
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
        val configuredBorderAlpha = (preview?.borderAlpha ?: active!!.borderAlpha).coerceIn(0, 100) / 100f

        val themeSurface = resolveThemeColor(android.R.attr.colorBackground, Color.DKGRAY)
        val themeAccent = resolveThemeColor(android.R.attr.colorAccent, Color.WHITE)
        val base = customBackground ?: when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> themeSurface
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(themeSurface, themeAccent, 0.035f)
            else -> blend(themeSurface, themeAccent, 0.075f)
        }

        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val borderAlpha = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.68f
            else -> 0.82f
        }
        val border = (borderBase and 0x00FFFFFF) or
            ((Color.alpha(borderBase) * borderAlpha * configuredBorderAlpha)
                .toInt().coerceIn(0, 255) shl 24)
        val borderDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(Color.TRANSPARENT)
            setStroke(resources.displayMetrics.density.roundToInt().coerceAtLeast(1), border)
        }

        val canRenderRealtime = effect != SurfaceMaterialConfig.EFFECT_SOLID &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            DevicePerformanceUtils.supportsRealtimeGlass &&
            sampleSourceView != null

        if (canRenderRealtime) {
            background = ColorDrawable(Color.TRANSPARENT)
            foreground = borderDrawable
            liquidGlassView.visibility = View.VISIBLE
            configureLiquidGlass(effect, opacity, base)
            sampleSourceView?.let(liquidGlassView::bind)
        } else {
            liquidGlassView.release()
            liquidGlassView.visibility = View.INVISIBLE
            foreground = null
            val fillAlpha = (opacity * 255 / 100).coerceIn(0, 255)
            val fill = (base and 0x00FFFFFF) or (fillAlpha shl 24)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusPx
                setColor(fill)
                setStroke(resources.displayMetrics.density.roundToInt().coerceAtLeast(1), border)
            }
        }

        if (Build.VERSION.SDK_INT >= 21) {
            clipToOutline = true
            outlineProvider = ViewOutlineProviderCompat.roundRect(cornerRadiusPx)
        }
        alpha = 1f
        invalidate()
    }

    /**
     * Keep the same parameter curve used by MainActivity.setupBottomLiquidGlass().
     * The surface tint comes from its own theme/custom background, while refraction,
     * dispersion and blur follow the bottom navigation's glass/frosted settings.
     */
    private fun configureLiquidGlass(effect: String, opacity: Int, baseColor: Int) {
        val level = opacity.coerceIn(0, 100) / 100f
        val frosted = effect == SurfaceMaterialConfig.EFFECT_FROSTED
        val density = resources.displayMetrics.density
        val tintAlpha = if (frosted) 0.012f + level * 0.268f else 0.004f + level * 0.156f
        val tintRed = Color.red(baseColor) / 255f
        val tintGreen = Color.green(baseColor) / 255f
        val tintBlue = Color.blue(baseColor) / 255f

        liquidGlassView.beginBatchUpdate()
        liquidGlassView.setCornerRadius(cornerRadiusPx)
        // StableLiquidGlassView clamps refraction height to >= 12dp, matching the
        // effective value of the bottom bar's 10dp frosted setting.
        liquidGlassView.setRefractionHeight(
            (if (frosted) 12f else 14f + level * 10f) * density,
        )
        liquidGlassView.setRefractionOffset(
            (if (frosted) 30f else 42f + level * 18f) * density,
        )
        liquidGlassView.setBlurRadius(if (frosted) 22f + level * 20f else 8f + level * 14f)
        liquidGlassView.setDispersion(if (frosted) 0.06f else 0.24f + level * 0.24f)
        liquidGlassView.setTintAlpha(tintAlpha)
        liquidGlassView.setTintColorRed(tintRed)
        liquidGlassView.setTintColorGreen(tintGreen)
        liquidGlassView.setTintColorBlue(tintBlue)
        liquidGlassView.setDraggableEnabled(false)
        liquidGlassView.setElasticEnabled(false)
        liquidGlassView.setTouchEffectEnabled(false)
        liquidGlassView.endBatchUpdate()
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
