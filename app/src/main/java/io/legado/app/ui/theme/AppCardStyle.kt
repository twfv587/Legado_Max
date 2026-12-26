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

/** 黑金主题下共享的深色渐变卡片表面；其他主题不改变原有样式。 */
@Composable
fun Modifier.appCardSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
): Modifier {
    if (!enabled || !rememberIsBlackGoldTheme()) return this
    val colors = MaterialTheme.colorScheme
    return this
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(
                    colors.surfaceContainerHigh.copy(alpha = 0.82f),
                    colors.surfaceContainerLow.copy(alpha = 0.66f),
                ),
            ),
        )
        .border(
            width = 0.9.dp,
            color = colors.primary.copy(alpha = 0.34f),
            shape = shape,
        )
}

/** 黑金主题下让 Card/Surface 容器透明，以显示统一渐变材质。 */
@Composable
fun appCardContainerColor(defaultColor: Color): Color =
    if (rememberIsBlackGoldTheme()) Color.Transparent else defaultColor
