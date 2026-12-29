package io.legado.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.SurfaceMaterialConfig

/**
 * 全主题共享的表面材质入口。
 *
 * Solid 使用不透明主题表面；Glass 使用强调色染色、渐变与高光描边；
 * Frosted 使用更高不透明度的柔和层叠表面模拟磨砂观感。
 *
 * Frosted 当前不做实时背景采样模糊：此前 DecorView/Compose 嵌套采样
 * 在 Android 16 设备上触发绘制重入崩溃，未完成安全隔离前不得重新启用。
 */
@Composable
fun Modifier.appCardSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
    effect: String? = null,
): Modifier {
    if (!enabled) return this
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val material = effect ?: SurfaceMaterialConfig.cardEffect(LocalContext.current)

    return when (material) {
        SurfaceMaterialConfig.EFFECT_SOLID -> this
            .shadow(3.dp, shape, clip = false)
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .border(0.8.dp, colors.outlineVariant.copy(alpha = 0.72f), shape)

        SurfaceMaterialConfig.EFFECT_FROSTED -> {
            val top = lerp(colors.surfaceContainerHigh, accent, 0.035f)
            val middle = lerp(colors.surfaceContainerLow, accent, 0.025f)
            this
                .shadow(4.dp, shape, clip = false)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            top.copy(alpha = 0.97f),
                            middle.copy(alpha = 0.95f),
                            colors.surface.copy(alpha = 0.96f),
                        ),
                    ),
                )
                .border(
                    0.95.dp,
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.48f),
                            colors.outlineVariant.copy(alpha = 0.72f),
                            accent.copy(alpha = 0.24f),
                        ),
                    ),
                    shape,
                )
        }

        else -> {
            // Glass：只把少量强调色混入表面色，避免整张卡片变成高饱和纯色块。
            val glassTop = lerp(colors.surfaceContainerHigh, accent, 0.10f)
            val glassMiddle = lerp(colors.surfaceContainerLow, accent, 0.08f)
            val glassBottom = lerp(colors.surface, accent, 0.06f)
            this
                .shadow(5.dp, shape, clip = false)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            glassTop.copy(alpha = 0.90f),
                            glassMiddle.copy(alpha = 0.86f),
                            glassBottom.copy(alpha = 0.88f),
                        ),
                    ),
                )
                .border(
                    width = 1.15.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            colors.onSurface.copy(alpha = 0.28f),
                            accent.copy(alpha = 0.42f),
                            colors.onSurface.copy(alpha = 0.10f),
                        ),
                    ),
                    shape = shape,
                )
        }
    }
}

/**
 * Card 容器本身透明，统一显示 appCardSurface 绘制的主题化玻璃表面。
 * defaultColor 保留在签名中，避免现有调用点需要同时迁移。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun appCardContainerColor(defaultColor: Color): Color = Color.Transparent
