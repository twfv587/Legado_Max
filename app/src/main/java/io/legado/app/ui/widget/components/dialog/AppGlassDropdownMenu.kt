package io.legado.app.ui.widget.components.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/** 全工程统一假玻璃下拉菜单，替代默认白板 DropdownMenu。 */
@Composable
fun AppGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = shape,
        // 容器全透明无影，玻璃底只画在内层内容 Column 上一层，
        // 避免 DropdownMenu 容器与内容两层尺寸不一致形成内层白框重影。
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .clip(shape)
                // 实底玻璃：先铺 0.96 不透明底防透字，再叠渐变染色。
                // 染色强度须够明显，否则改强调色后菜单看不出变化。
                .background(scheme.surface.copy(alpha = 0.96f), shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primary.copy(alpha = 0.24f),
                            scheme.primary.copy(alpha = 0.08f),
                            scheme.secondary.copy(alpha = 0.20f),
                        )
                    ),
                    shape,
                )
                .padding(vertical = 4.dp),
            content = content,
        )
    }
}

/**
 * 表单型假玻璃下拉菜单，替代默认白板 ExposedDropdownMenu。
 * 必须在 ExposedDropdownMenuBox 内调用，锚点宽度匹配行为与原组件一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExposedDropdownMenuBoxScope.AppGlassExposedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = shape,
        // 容器全透明无影，玻璃底只画在内层内容 Column 上一层，
        // 避免容器与内容两层尺寸不一致形成内层白框重影。
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                // Exposed 菜单宽度与锚点输入框一致，内层玻璃底须铺满，
                // 否则玻璃框会比菜单窄一圈。
                .fillMaxWidth()
                .clip(shape)
                // 实底玻璃：先铺 0.96 不透明底防透字，再叠渐变染色。
                .background(scheme.surface.copy(alpha = 0.96f), shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primary.copy(alpha = 0.24f),
                            scheme.primary.copy(alpha = 0.08f),
                            scheme.secondary.copy(alpha = 0.20f),
                        )
                    ),
                    shape,
                )
                .padding(vertical = 4.dp),
            content = content,
        )
    }
}
