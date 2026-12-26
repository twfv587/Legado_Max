package io.legado.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.SurfaceMaterialConfig

/**
 * 全主题通用的玻璃容器。
 *
 * 通过共享卡片材质提供半透明表面、主题强调色描边和层次感。
 * 不执行实时背景采样或模糊，避免跨 Android View/Compose 绘制层级带来的递归绘制风险。
 */
@Composable
fun ThemeGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val effect = SurfaceMaterialConfig.containerEffect(LocalContext.current)
    Surface(
        modifier = modifier.appCardSurface(shape, effect = effect),
        shape = shape,
        color = Color.Transparent,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        content = content,
    )
}
