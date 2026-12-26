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
import androidx.compose.ui.unit.dp

/**
 * 全主题共享的玻璃质感卡片表面。
 *
 * 形状、半透明层次和边缘高光统一；具体色相完全来自当前 MaterialTheme，
 * 因此黑金、普通深色、浅色及用户自定义主题均保留各自配色。
 */
@Composable
fun Modifier.appCardSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val colors = MaterialTheme.colorScheme
    return this
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(
                    colors.surfaceContainerHigh.copy(alpha = 0.82f),
                    colors.surfaceContainerLow.copy(alpha = 0.74f),
                    colors.surface.copy(alpha = 0.78f),
                ),
            ),
        )
        .border(
            width = 0.9.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    colors.onSurface.copy(alpha = 0.16f),
                    colors.outlineVariant.copy(alpha = 0.52f),
                    colors.onSurface.copy(alpha = 0.08f),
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
