package io.legado.app.ui.theme

import android.view.ViewGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.qmdeve.blurview.widget.BlurViewGroup

/**
 * 全主题通用的玻璃容器。
 *
 * 普通容器复用 appCardSurface；开启 backdropBlur 时通过 QmBlurView 从 Activity
 * DecorView 实时采样容器后方内容，并在透明 ComposeView 中绘制清晰前景。
 * 实时采样只用于少量静态/主信息面板，避免滚动列表中多个实例重复捕获整棵视图树。
 */
@Composable
fun ThemeGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    backdropBlur: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val radiusPx = with(density) { 18.dp.toPx() }
    val cornerRadiusPx = with(density) { 22.dp.toPx() }
    val overlayColor = colors.surface.copy(alpha = 0.60f).toArgb()

    if (!backdropBlur) {
        Surface(
            modifier = modifier.appCardSurface(shape),
            shape = shape,
            color = Color.Transparent,
            contentColor = colors.onSurface,
            tonalElevation = 0.dp,
            content = content,
        )
        return
    }

    val parentComposition = rememberCompositionContext()
    val currentContent = rememberUpdatedState(content)
    val currentShape = rememberUpdatedState(shape)

    AndroidView(
        modifier = modifier,
        factory = { context ->
            BlurViewGroup(context, null).apply {
                setBlurRadius(radiusPx)
                setOverlayColor(overlayColor)
                setCornerRadius(cornerRadiusPx)
                setDownsampleFactor(3.2f)

                val foreground = ComposeView(context).apply {
                    setParentCompositionContext(parentComposition)
                    setContent {
                        val activeShape = currentShape.value
                        val activeColors = MaterialTheme.colorScheme
                        val borderBrush = Brush.linearGradient(
                            listOf(
                                activeColors.primary.copy(alpha = 0.72f),
                                activeColors.primary.copy(alpha = 0.48f),
                                activeColors.onSurface.copy(alpha = 0.24f),
                            ),
                        )
                        Surface(
                            modifier = Modifier.clip(activeShape).border(1.15.dp, borderBrush, activeShape),
                            shape = activeShape,
                            color = Color.Transparent,
                            contentColor = activeColors.onSurface,
                            tonalElevation = 0.dp,
                        ) {
                            currentContent.value()
                        }
                    }
                }
                addView(
                    foreground,
                    BlurViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        },
        update = { view ->
            view.setBlurRadius(radiusPx)
            view.setOverlayColor(overlayColor)
            view.setCornerRadius(cornerRadiusPx)
        },
        onRelease = { view ->
            (view.getChildAt(0) as? ComposeView)?.disposeComposition()
            view.release()
        },
    )
}
