package io.legado.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.lib.theme.ThemeStateStore

/**
 * 全主题共享的纯玻璃表面（作品卡片 / 页面容器）：
 * 半透主题 surface 底 + 淡高光渐变（上亮下透）+ 细描边 + 柔阴影，
 * 全部与卡片同 bounds 单层绘制，不内缩、不叠第二层，避免内层白框
 * （此前高光 0.30 + 白描边 0.60 + 内缩叠层形成明显白框，已调淡）。
 *
 * 不再区分玻璃/磨砂/实色，不分日夜：卡片与容器各一个透明度
 * （材质管理页调节，0 不透明 → 100 全透明，alpha 直接映射）。
 * 全部静态绘制，不做实时背景采样模糊，滑动不卡
 * （此前实时采样在 Android 16 触发绘制重入崩溃，不得重新启用）。
 */
@Composable
fun Modifier.appCardSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") effect: String? = null,
    target: String = SurfaceMaterialConfig.TARGET_CARD,
): Modifier {
    if (!enabled) return this
    val colors = MaterialTheme.colorScheme
    // 订阅主题/材质版本：材质管理保存后 notify，Compose 卡片立即重读透明度。
    val themeVersion = ThemeStateStore.version
    check(themeVersion >= 0)
    val alpha = SurfaceMaterialConfig.alpha(LocalContext.current, target)
    // 明暗与 LegadoTheme 同口径（背景相对亮度 0.18），饱和中色按浅色处理。
    val dark = colors.background.luminance() < 0.18f
    // 内外阴影玻璃：底为半透 surface，内层上下淡阴影（顶/底微暗、中间透），
    // 不再向白提亮，避免浅底发白成白板；外层柔阴影做出立体感。
    val innerShadow = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = (if (dark) 0.18f else 0.03f) * alpha),
        0.18f to Color.Transparent,
        0.82f to Color.Transparent,
        1f to Color.Black.copy(alpha = (if (dark) 0.14f else 0.025f) * alpha),
    )
    // 浅色只轻微向白靠拢：向白 0.6 时中心成近白实板、与外圈形成
    // 明显内框；0.3 保留主题色，背景渐变能透出来。深色保持 surface。
    val base = if (dark) colors.surface else lerp(colors.surface, Color.White, 0.3f)
    // 细描边调淡：上亮下淡渐变，同 bounds 不内缩，不勾出内框。
    val edge = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.28f else 0.18f),
            Color.White.copy(alpha = if (dark) 0.10f else 0.07f),
        ),
    )
    return this
        // 不用 Modifier.shadow：半透底下系统阴影透进卡内形成一圈内框
        // （真机作品卡内框主因）。外阴影裁掉内侧、只画卡片外侧。
        .drawBehind {
            if (alpha <= 0f) return@drawBehind
            val radius = 16.dp.toPx()
            val outline = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = 0f, top = 0f, right = size.width, bottom = size.height,
                        cornerRadius = CornerRadius(radius, radius),
                    ),
                )
            }
            clipPath(outline, ClipOp.Difference) {
                val layers = 4
                for (i in layers downTo 1) {
                    val spread = i.dp.toPx()
                    drawRoundRect(
                        color = Color.Black.copy(
                            alpha = (if (dark) 0.08f else 0.045f) *
                                (layers - i + 1) / layers,
                        ),
                        topLeft = Offset(-spread, -spread + 2.dp.toPx()),
                        size = Size(size.width + spread * 2, size.height + spread * 2),
                        cornerRadius = CornerRadius(radius + spread, radius + spread),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        .clip(shape)
        .background(base.copy(alpha = alpha))
        .background(innerShadow)
        .border(width = 1.dp, brush = edge, shape = shape)
}

/**
 * Card 容器本身透明，统一显示 appCardSurface 绘制的纯玻璃表面。
 * defaultColor 保留在签名中，避免现有调用点需要同时迁移。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun appCardContainerColor(defaultColor: Color): Color = Color.Transparent
