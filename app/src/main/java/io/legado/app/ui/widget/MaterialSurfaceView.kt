package io.legado.app.ui.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.utils.defaultSharedPreferences
import kotlin.math.roundToInt

/**
 * Shared pure-glass surface for work cards and page containers:
 * translucent theme surface + obvious top highlight gradient + fine
 * top-bright border + soft shadow, all in the same bounds in one layer
 * (no inset second layer, so no inner white frame). One transparency
 * per target (0 opaque → 100 fully transparent), no material modes,
 * no day/night split. Static drawing only: no snapshots, real-time
 * blur or refraction. Mirrors Compose appCardSurface.
 */
open class MaterialSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var target: String = SurfaceMaterialConfig.TARGET_CARD
    private var previewTransparency: Int? = null
    private var cornerRadiusPx: Float = 14f * resources.displayMetrics.density
    // 外阴影预留空间（见 setShadowInsetDp）：0 时玻璃体铺满 bounds。
    private var shadowInsetPx: Float = 0f

    // 单层同 bounds 绘制：高光渐变底 + 细描边，柔阴影走 elevation。
    private var bodyBase: Int = Color.TRANSPARENT
    private var bodyAlpha: Int = 255
    private var darkBase: Boolean = false
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val drawRect = RectF()
    private var cachedHeight: Int = -1

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == SurfaceMaterialConfig.PREF_CARD_TRANSPARENCY ||
            key == SurfaceMaterialConfig.PREF_CONTAINER_TRANSPARENCY
        ) {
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

    /**
     * 外阴影预留空间：View 的 onDraw 画到 bounds 外会被自身 clipToOutline
     * 与父容器 clipChildren 裁掉（Compose 源卡 drawBehind 不受此限，所以
     * 源卡有阴影、作品卡没有）。把玻璃体按 inset 内缩（走 padding，子内容
     * 同步内缩）、阴影画在预留区域内，阴影才看得见。阴影下移 2dp，
     * 底部多留 2dp、顶部少留 2dp。传 0 恢复铺满（嵌在外层玻璃里关底时）。
     */
    fun setShadowInsetDp(insetDp: Float) {
        val density = resources.displayMetrics.density
        shadowInsetPx = insetDp.coerceAtLeast(0f) * density
        val side = shadowInsetPx.roundToInt()
        val offset = (2f * density).roundToInt()
        setPadding(
            side,
            (side - offset).coerceAtLeast(0),
            side,
            if (side == 0) 0 else side + offset,
        )
        applyMaterial()
    }

    fun refreshMaterial() = applyMaterial()

    /** 材质管理页预览：直接指定透明度，不写配置。 */
    fun setPreviewTransparency(transparency: Int?) {
        previewTransparency = transparency?.coerceIn(0, 100)
        applyMaterial()
    }

    /** 旧预览入口兼容：旧方案不透明度换算成透明度。 */
    fun setPreviewConfig(profile: SurfaceMaterialConfig.Profile?) {
        setPreviewTransparency(profile?.let { 100 - it.opacity.coerceIn(0, 100) })
    }

    private fun applyMaterial() {
        val transparency = previewTransparency
            ?: SurfaceMaterialConfig.transparency(context, target)
        bodyAlpha = (SurfaceMaterialConfig.alphaForTransparency(transparency) * 255f).roundToInt()
        // 底色与 Compose 一致：同 LegadoTheme 的 surface 推导（背景色向白 4% /
        // 向黑 10% / 黑金向文字色 6%），不再用 colorBackground，避免两边观感差一截。
        val bgColor = ThemeStore.backgroundColor(context)
        val isLight = androidx.core.graphics.ColorUtils.calculateLuminance(bgColor) >= 0.18
        val isBlackGold = AppConfig.isNightTheme &&
            ThemeConfig.getDurConfig(context).themeName == "黑金"
        bodyBase = when {
            isBlackGold -> {
                val textPrimary = ThemeStore.textColorPrimary(context)
                val textIsDark =
                    androidx.core.graphics.ColorUtils.calculateLuminance(textPrimary) < 0.18
                val onBackground = if (isLight == textIsDark) textPrimary
                    else if (isLight) 0xFF1A1A1A.toInt() else 0xFFF5F5F5.toInt()
                blendColor(bgColor, onBackground, 0.06f)
            }
            // 浅色只轻微向白靠拢同 Compose：向白 0.65 时中心成近白实板，
            // 与外圈形成明显内框；0.30 保留主题色，背景渐变能透出来。
            isLight -> blendWhite(bgColor, 0.30f)
            else -> blendColor(bgColor, Color.BLACK, 0.10f)
        }
        darkBase = !isLight
        cachedHeight = -1
        background = null
        if (Build.VERSION.SDK_INT >= 21) {
            // 预留阴影空间时不能 clipToOutline：它会把画在玻璃体外侧的
            // 外阴影一起裁掉。子内容已被 padding 内缩，圆角外无内容。
            clipToOutline = shadowInsetPx <= 0f
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    val left = if (shadowInsetPx > 0f) view.paddingLeft else 0
                    val top = if (shadowInsetPx > 0f) view.paddingTop else 0
                    val right = if (shadowInsetPx > 0f) view.paddingRight else 0
                    val bottom = if (shadowInsetPx > 0f) view.paddingBottom else 0
                    outline.setRoundRect(
                        left, top, view.width - right, view.height - bottom,
                        cornerRadiusPx,
                    )
                }
            }
        }
        // 不用 elevation：半透底下系统阴影会透进卡内，在四边形成一圈
        // 内框（真机作品卡内框主因）。外阴影改 onDraw 裁掉内侧只画外侧。
        elevation = 0f
        alpha = 1f
        invalidate()
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shadowPath = android.graphics.Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        // 全透明（嵌在外层玻璃里关底）时连阴影描边一起不画，避免残留内框。
        if (bodyAlpha == 0) return
        val radius = cornerRadiusPx
        // 玻璃体 bounds：预留阴影空间时内缩到 padding 内，阴影画在外侧预留区。
        val bodyLeft = if (shadowInsetPx > 0f) paddingLeft.toFloat() else 0f
        val bodyTop = if (shadowInsetPx > 0f) paddingTop.toFloat() else 0f
        val bodyRight = if (shadowInsetPx > 0f) (width - paddingRight).toFloat() else width.toFloat()
        val bodyBottom = if (shadowInsetPx > 0f) (height - paddingBottom).toFloat() else height.toFloat()
        drawOuterShadow(canvas, radius, bodyLeft, bodyTop, bodyRight, bodyBottom)
        if (cachedHeight != height) {
            cachedHeight = height
            // 内外阴影玻璃：内层上下淡阴影（顶/底微暗、中间透），不再向白提亮。
            val top = blendColor(bodyBase, Color.BLACK, if (darkBase) 0.18f else 0.03f)
            val bottom = blendColor(bodyBase, Color.BLACK, if (darkBase) 0.14f else 0.025f)
            fillPaint.shader = LinearGradient(
                0f, bodyTop, 0f, bodyBottom,
                intArrayOf(
                    withAlpha(top, bodyAlpha),
                    withAlpha(bodyBase, bodyAlpha),
                    withAlpha(bodyBase, bodyAlpha),
                    withAlpha(bottom, bodyAlpha),
                ),
                floatArrayOf(0f, 0.18f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
            // 细描边上亮下淡，同 bounds 不内缩。
            strokePaint.shader = LinearGradient(
                0f, bodyTop, 0f, bodyBottom,
                intArrayOf(
                    // 描边调淡并与 Compose 对齐，避免勾出内框。
                    Color.argb(if (darkBase) 71 else 46, 255, 255, 255),
                    Color.argb(if (darkBase) 26 else 18, 255, 255, 255),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            strokePaint.strokeWidth = resources.displayMetrics.density
        }
        drawRect.set(bodyLeft, bodyTop, bodyRight, bodyBottom)
        canvas.drawRoundRect(drawRect, radius, radius, fillPaint)
        // 描边中心对齐边缘内缩半个线宽，避免外溢裁切（非内层框）。
        val inset = strokePaint.strokeWidth / 2f
        drawRect.inset(inset, inset)
        canvas.drawRoundRect(drawRect, radius, radius, strokePaint)
    }

    /** 外阴影只画卡片外侧：裁掉卡片内部，阴影不透进半透底形成内框。 */
    private fun drawOuterShadow(
        canvas: Canvas, radius: Float,
        bodyLeft: Float, bodyTop: Float, bodyRight: Float, bodyBottom: Float,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val density = resources.displayMetrics.density
        val save = canvas.save()
        shadowPath.reset()
        shadowPath.addRoundRect(
            bodyLeft, bodyTop, bodyRight, bodyBottom, radius, radius,
            android.graphics.Path.Direction.CW,
        )
        canvas.clipOutPath(shadowPath)
        // 多层扩散描边模拟柔阴影，略向下偏移做出立体感；静态绘制。
        val layers = 4
        for (i in layers downTo 1) {
            val spread = i * density
            shadowPaint.strokeWidth = 2f * density
            shadowPaint.color = Color.argb(
                ((if (darkBase) 20 else 12) * (layers - i + 1) / layers),
                0, 0, 0,
            )
            drawRect.set(
                bodyLeft - spread, bodyTop - spread + 2f * density,
                bodyRight + spread, bodyBottom + spread + 2f * density,
            )
            canvas.drawRoundRect(drawRect, radius + spread, radius + spread, shadowPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun blendWhite(color: Int, fraction: Float): Int =
        blendColor(color, Color.WHITE, fraction)

    private fun blendColor(from: Int, to: Int, fraction: Float): Int {
        fun mix(a: Int, b: Int) = (a + (b - a) * fraction).roundToInt().coerceIn(0, 255)
        return Color.rgb(
            mix(Color.red(from), Color.red(to)),
            mix(Color.green(from), Color.green(to)),
            mix(Color.blue(from), Color.blue(to)),
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}
