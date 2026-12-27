package io.legado.app.ui.theme

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.widget.MaterialSurfaceView

/**
 * 全主题通用的页面容器。
 *
 * 容器表面由原生 MaterialSurfaceView 绘制；内部业务内容仍由 Compose 绘制，
 * 通过 ComposeView 作为内容宿主。保留原有调用签名，现有调用方无需逐页改写。
 *
 * 玻璃/磨砂由 MaterialSurfaceView 统一驱动 LiquidGlass；采样通过独立代理视图排除当前容器，避免将容器自身及其内容采入背景。
 */
@Composable
fun ThemeGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    content: @Composable () -> Unit,
) {
    val parentComposition = rememberCompositionContext()
    val contentColor = LocalContentColor.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cornerRadiusDp = remember(shape, density, layoutDirection) {
        val sizePx = with(density) { 100.dp.toPx() }
        when (val outline = shape.createOutline(Size(sizePx, sizePx), layoutDirection, density)) {
            is Outline.Rounded -> with(density) {
                outline.roundRect.topLeftCornerRadius.x.toDp().value
            }
            is Outline.Rectangle -> 0f
            else -> 14f
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            MaterialSurfaceView(context).apply {
                setMaterialTarget(SurfaceMaterialConfig.TARGET_CONTAINER)
                setCornerRadiusDp(cornerRadiusDp)

                val composeContent = ComposeView(context).apply {
                    setParentCompositionContext(parentComposition)
                    setViewCompositionStrategy(
                        ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
                    )
                    setContent {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
                            content()
                        }
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                }
                addView(composeContent)
            }
        },
        update = { surface ->
            surface.setMaterialTarget(SurfaceMaterialConfig.TARGET_CONTAINER)
            surface.setCornerRadiusDp(cornerRadiusDp)
            surface.refreshMaterial()
            (surface.getChildAt(0) as? ComposeView)?.setContent {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    content()
                }
            }
        },
    )
}
