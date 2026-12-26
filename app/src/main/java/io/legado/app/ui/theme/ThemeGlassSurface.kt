package io.legado.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * 全主题通用的玻璃容器。
 *
 * 统一承载详情页等内容容器的圆角、主题强调色描边和玻璃表面。
 * 表面材质由 appCardSurface 提供；颜色从当前 Material3 主题读取，
 * 不再以黑金主题名称决定容器是否显示。
 *
 * 注意：此组件当前提供主题化半透明玻璃表面，不代表已经启用实时背景采样模糊。
 */
@Composable
fun ThemeGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.appCardSurface(shape),
        shape = shape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        content = content,
    )
}
