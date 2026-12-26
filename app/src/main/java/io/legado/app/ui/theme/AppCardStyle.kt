package io.legado.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * 全主题共享的强调色玻璃卡片表面。
 *
 * 主题表面色负责玻璃主体，primary 强调色负责轻微染色、边缘轮廓和高光。
 * primary 来自当前 LegadoTheme 的 accentColor，因此黑金使用香槟金，
 * 其他主题和用户自定义主题继续使用自己的强调色。
 */
@Composable
fun Modifier.appCardSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary

    // 只把少量强调色混入表面色，避免整张卡片变成高饱和纯色块。
    val glassTop = lerp(colors.surfaceContainerHigh, accent, 0.10f)
    val glassMiddle = lerp(colors.surfaceContainerLow, accent, 0.08f)
    val glassBottom = lerp(colors.surface, accent, 0.06f)

    return this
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
                    accent.copy(alpha = 0.72f),
                    accent.copy(alpha = 0.48f),
                    colors.onSurface.copy(alpha = 0.24f),
                ),
            ),
            shape = shape,
        )
}

/**
 * Card 容器本身透明，统一显示 appCardSurface 绘制的主题化玻璃表面。
 * defaultColor 保留在签名中，避免现有调用点需要同时迁移。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun appCardContainerColor(defaultColor: Color): Color = Color.Transparent
