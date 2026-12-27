package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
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
 * Glass/frosted surfaces use independent static drawable layers. No window snapshots,
 * bitmap crops, periodic invalidation, real-time blur, or refraction renderer is used.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewProfile: SurfaceMaterialConfig.Profile? = null
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density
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
        val base = blend(
            customBackground ?: themeSurface,
            themeAccent,
            when (effect) {
                SurfaceMaterialConfig.EFFECT_SOLID -> 0f
                SurfaceMaterialConfig.EFFECT_FROSTED -> 0.075f
                else -> 0.11f
            },
        )
        val density = resources.displayMetrics.density
        val radius = cornerRadiusPx
        val borderColor = createBorderColor(
            customBorder, themeSurface, themeAccent, effect, configuredBorderAlpha,
        )

        if (effect == SurfaceMaterialConfig.EFFECT_SOLID) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(withAlpha(base, (opacity * 255f / 100f).roundToInt()))
                setStroke((1.25f * density).roundToInt().coerceAtLeast(1), borderColor)
            }
            highlightAlpha = 0
            edgeAlpha = 0
        } else {
            val frosted = effect == SurfaceMaterialConfig.EFFECT_FROSTED
            val bodyAlpha = if (frosted) 0.30f + opacity / 100f * 0.16f
                else 0.16f + opacity / 100f * 0.12f
            val mistAlpha = if (frosted) 0.10f + opacity / 100f * 0.07f
                else 0.035f + opacity / 100f * 0.035f
            val highlightStrength = if (frosted) 0.12f else 0.20f
            val shadeStrength = if (frosted) 0.075f else 0.13f
            val inset = density.roundToInt().coerceAtLeast(1)

            val shadowLayer = roundedGradient(
                intArrayOf(
                    withAlpha(Color.BLACK, if (frosted) 15 else 22),
                    withAlpha(Color.BLACK, if (frosted) 25 else 34),
                ), radius,
            )
            val bodyLayer = roundedGradient(
                intArrayOf(
                    withAlpha(blend(base, Color.WHITE, if (frosted) 0.13f else 0.18f), (bodyAlpha * 255f).roundToInt()),
                    withAlpha(base, (bodyAlpha * 0.94f * 255f).roundToInt()),
                    withAlpha(blend(base, Color.BLACK, if (frosted) 0.055f else 0.075f), (bodyAlpha * 0.88f * 255f).roundToInt()),
                ), radius,
            )
            val mistLayer = roundedGradient(
                intArrayOf(
                    withAlpha(Color.WHITE, 0),
                    withAlpha(blend(base, Color.WHITE, 0.72f), (mistAlpha * 255f).roundToInt()),
                    withAlpha(Color.WHITE, (mistAlpha * 0.35f * 255f).roundToInt()),
                    withAlpha(Color.WHITE, 0),
                ), radius,
            )
            val highlightLayer = roundedGradient(
                intArrayOf(
                    withAlpha(Color.WHITE, (highlightStrength * 255f).roundToInt()),
                    withAlpha(Color.WHITE, (highlightStrength * 0.42f * 255f).roundToInt()),
                    withAlpha(Color.WHITE, 0),
                ), radius,
            )
            val bottomShadeLayer = roundedGradient(
                intArrayOf(
                    withAlpha(Color.BLACK, 0),
                    withAlpha(Color.BLACK, (shadeStrength * 255f).roundToInt()),
                ), radius,
            )
            val borderLayer = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(Color.TRANSPARENT)
                setStroke((1.1f * density).roundToInt().coerceAtLeast(1), borderColor)
            }

            background = LayerDrawable(
                arrayOf(shadowLayer, bodyLayer, mistLayer, highlightLayer, bottomShadeLayer, borderLayer),
            ).apply {
                setLayerInset(0, 0, 0, 0, 0)
                setLayerInset(1, 0, 0, 0, inset)
                setLayerInset(2, inset, inset, inset, inset)
                setLayerInset(3, inset, inset, inset, inset)
                setLayerInset(4, inset, inset, inset, inset)
                setLayerInset(5, 0, 0, 0, 0)
            }
            highlightAlpha = if (frosted) 24 else 42
            edgeAlpha = if (frosted) 22 else 34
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

    private fun roundedGradient(colors: IntArray, radius: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
        }

    private fun createBorderColor(
        customBorder: Int?,
        themeSurface: Int,
        themeAccent: Int,
        effect: String,
        configuredAlpha: Float,
    ): Int {
        val borderBase = customBorder ?: blend(themeSurface, themeAccent, 0.32f)
        val strength = when (effect) {
            SurfaceMaterialConfig.EFFECT_SOLID -> 0.42f
            SurfaceMaterialConfig.EFFECT_FROSTED -> 0.72f
            else -> 0.86f
        }
        return withAlpha(
            borderBase,
            (Color.alpha(borderBase) * strength * configuredAlpha).roundToInt().coerceIn(0, 255),
        )
    }

    /** Draw edge accents after children so full-bleed content cannot cover them. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (width <= 0 || height <= 0 || (highlightAlpha == 0 && edgeAlpha == 0)) return

        val density = resources.displayMetrics.density
        val halfStroke = density * 0.5f
        surfaceRect.set(halfStroke, halfStroke, width.toFloat() - halfStroke, height.toFloat() - halfStroke)
        if (edgeAlpha > 0) {
            edgePaint.color = Color.argb(edgeAlpha, 0, 0, 0)
            edgePaint.strokeWidth = density * 1.5f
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
