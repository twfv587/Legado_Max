package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.utils.defaultSharedPreferences
import kotlin.math.roundToInt

/**
 * Shared native Android surface for work cards and page containers.
 *
 * Glass/frosted modes receive a local crop from one shared, downsampled window snapshot.
 * MaterialSurfaceSamplingManager captures the root hierarchy once per sampling interval,
 * with all material surfaces excluded, then distributes local bitmap crops to LiquidGlass.
 * No individual card/container triggers a full Activity hierarchy draw.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewProfile: SurfaceMaterialConfig.Profile? = null
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density

    private var samplingManager: MaterialSurfaceSamplingManager? = null
    private var glassRenderer: StableLiquidGlassView? = null
    private var glassSampleSource: LiquidGlassSampleSourceView? = null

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
        releaseGlassRenderer()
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

        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val borderStrength = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.68f
            else -> 0.82f
        }
        val border = (borderBase and 0x00FFFFFF) or
            ((Color.alpha(borderBase) * borderStrength * configuredBorderAlpha)
                .toInt().coerceIn(0, 255) shl 24)

        // Keep a subtle material tint beneath the real-time refraction layer.
        val fillAlphaFactor = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 1f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.34f
            else -> 0.18f
        }
        val fillAlpha = (opacity * fillAlphaFactor * 255 / 100).toInt().coerceIn(0, 255)
        val fill = (base and 0x00FFFFFF) or (fillAlpha shl 24)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(fill)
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
        alpha = 1f
        updateGlassRenderer(effect, opacity, base)
        invalidate()
    }

    private fun updateGlassRenderer(effect: String, opacity: Int, tint: Int) {
        if (
            effect == SurfaceMaterialConfig.EFFECT_SOLID ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            !isAttachedToWindow
        ) {
            releaseGlassRenderer()
            return
        }

        val root = rootView as? ViewGroup ?: run {
            releaseGlassRenderer()
            return
        }
        if (samplingManager?.root !== root) {
            releaseGlassRenderer()
            samplingManager = MaterialSurfaceSamplingManager.register(root, this)
        }

        var sampleSource = glassSampleSource
        var renderer = glassRenderer
        if (sampleSource == null || renderer == null) {
            sampleSource = LiquidGlassSampleSourceView(context).apply {
                visibility = View.INVISIBLE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(
                sampleSource,
                childCount,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
            )

            renderer = StableLiquidGlassView(context)
            addView(
                renderer,
                0,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
            )
            glassSampleSource = sampleSource
            glassRenderer = renderer
        }

        val density = resources.displayMetrics.density
        val frosted = effect == SurfaceMaterialConfig.EFFECT_FROSTED
        renderer.beginBatchUpdate()
        try {
            renderer.setCornerRadius(cornerRadiusPx)
            renderer.setRefractionHeight((if (frosted) 30f else 20f) * density)
            renderer.setRefractionOffset((if (frosted) 52f else 72f) * density)
            renderer.setBlurRadius((if (frosted) 18f else 6f) * density)
            renderer.setDispersion(if (frosted) 0.10f else 0.42f)
            renderer.setTintAlpha((opacity / 100f) * if (frosted) 0.20f else 0.08f)
            renderer.setTintColorRed(Color.red(tint) / 255f)
            renderer.setTintColorGreen(Color.green(tint) / 255f)
            renderer.setTintColorBlue(Color.blue(tint) / 255f)
        } finally {
            renderer.endBatchUpdate()
        }
        if (renderer.parent == null) addView(renderer, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (renderer.isReleased()) renderer.bind(sampleSource)
        else if (glassRenderer === renderer && sampleSource === glassSampleSource && renderer.childCount == 0) {
            renderer.bind(sampleSource)
        }
    }

    private fun releaseGlassRenderer() {
        samplingManager?.let { MaterialSurfaceSamplingManager.unregister(it, this) }
        samplingManager = null

        glassRenderer?.let { renderer ->
            renderer.release()
            removeView(renderer)
        }
        glassRenderer = null

        glassSampleSource?.let { source ->
            source.releaseSnapshot()
            removeView(source)
        }
        glassSampleSource = null
    }

    internal fun isSamplingReady(): Boolean =
        glassRenderer != null && glassSampleSource != null && isAttachedToWindow

    internal fun samplingRenderer(): StableLiquidGlassView? = glassRenderer

    internal fun samplingSource(): LiquidGlassSampleSourceView? = glassSampleSource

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
}
