package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
 * Glass/frosted surfaces use a static layered treatment only. No window snapshots,
 * bitmap crops, periodic invalidation, real-time blur, or refraction renderer.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewProfile: SurfaceMaterialConfig.Profile? = null
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density
    private var activeEffect: String = SurfaceMaterialConfig.EFFECT_GLASS
    private var highlightAlpha: Int = 0
    private var edgeAlpha: Int = 0

    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    private val surfaceRect = RectF()

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in materialPreferenceKeys()) post { refreshMaterial() }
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

    fun refreshMaterial() = applyMaterial()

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

        // A static accent blend gives the surface a restrained color body without
        // sampling or filtering the wallpaper/content behind it.
        val uncorrectedBase = customBackground ?: themeSurface
        val saturationTint = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.075f
            else -> 0.11f
        }
        val base = blend(uncorrectedBase, themeAccent, saturationTint)

        val fillAlpha = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> (opacity * 255f / 100f).roundToInt()
            SurfaceMaterialConfig.EFFECT_FROSTED ->
                ((25f + opacity / 100f * 13f) * 255f / 100f).roundToInt()
            else -> ((12f + opacity / 100f * 8f) * 255f / 100f).roundToInt()
        }.coerceIn(0, 255)

        val topTint = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> base
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(base, Color.WHITE, 0.10f)
            else -> blend(base, Color.WHITE, 0.12f)
        }
        val bottomTint = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> base
            SurfaceMaterialConfig.EFFECT_FROSTED -> blend(base, Color.BLACK, 0.045f)
            else -> blend(base, Color.BLACK, 0.04f)
        }

        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val borderStrength = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.72f
            else -> 0.86f
        }
        val border = withAlpha(
            borderBase,
            (Color.alpha(borderBase) * borderStrength * configuredBorderAlpha)
                .roundToInt().coerceIn(0, 255),
        )

        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(topTint, fillAlpha),
                withAlpha(base, (fillAlpha * 0.96f).roundToInt()),
                withAlpha(bottomTint, (fillAlpha * 0.88f).roundToInt()),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke((1.25f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1), border)
        }

        activeEffect = effect
        highlightAlpha = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0
            SurfaceMaterialConfig.EFFECT_FROSTED -> 30
            else -> 48
        }
        edgeAlpha = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0
            SurfaceMaterialConfig.EFFECT_FROSTED -> 24
            else -> 38
        }

        if (Build.VERSION.SDK_INT >= 21) {
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                }
            }
        }
        elevation = 0f
        alpha = 1f
        invalidate()
    }

    /**
     * Draws two restrained static edge treatments after the content. The strokes stay
     * within the surface bounds and add no extra child views or off-screen layers.
     */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (width <= 0 || height <= 0 || (highlightAlpha == 0 && edgeAlpha == 0)) return

        val density = resources.displayMetrics.density
        val halfStroke = density * 0.5f
        surfaceRect.set(
            halfStroke,
            halfStroke,
            width.toFloat() - halfStroke,
            height.toFloat() - halfStroke,
        )
        if (edgeAlpha > 0) {
            edgePaint.color = Color.argb(edgeAlpha, 0, 0, 0)
            edgePaint.strokeWidth = density * 2f
            canvas.drawRoundRect(
                surfaceRect,
                (cornerRadiusPx - density).coerceAtLeast(0f),
                (cornerRadiusPx - density).coerceAtLeast(0f),
                edgePaint,
            )
        }
        if (highlightAlpha > 0) {
            highlightPaint.color = Color.argb(highlightAlpha, 255, 255, 255)
            highlightPaint.strokeWidth = density
            canvas.drawRoundRect(
                surfaceRect,
                (cornerRadiusPx - halfStroke).coerceAtLeast(0f),
                (cornerRadiusPx - halfStroke).coerceAtLeast(0f),
                highlightPaint,
            )
        }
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
