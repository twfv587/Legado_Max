package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.theme.GradientGlowCanvas
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.widgets.work.WorkCardData

/** 作品列表右上角更多菜单：假玻璃圆角底 + 主题色渐变，替代默认白板 DropdownMenu。 */
@Composable
internal fun UnifiedGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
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

/** 玻璃菜单的紧凑行：行高和字号小于默认 DropdownMenuItem。 */
@Composable
internal fun UnifiedGlassDropdownMenuItem(text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 40.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    )
}

/** 列表工具栏的统一外观容器；各页面通过 slot 保留自己的业务按钮与回调。 */
@Composable
internal fun UnifiedListToolbar(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        content = content,
    )
}

internal enum class UnifiedWorkLayout {
    GRID,
    ROW,
    POSTER,
}

/** 所有作品列表入口共用的卡片分发器，作品数据和角标仍由 WorkCardData 提供。 */
@Composable
internal fun UnifiedWorkCard(
    book: SearchBook,
    data: WorkCardData,
    layout: UnifiedWorkLayout,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    coverAspectOverride: Float? = null,
) {
    when (layout) {
        UnifiedWorkLayout.GRID -> NewWorkGridCard(book, data, modifier, coverAspectOverride = coverAspectOverride, onClick = onClick, onLongClick = onLongClick)
        UnifiedWorkLayout.POSTER -> NewWorkGridCard(book, data, modifier, coverAspectOverride = coverAspectOverride ?: (2f / 3f), onClick = onClick, onLongClick = onLongClick)
        UnifiedWorkLayout.ROW -> NewWorkRowCard(book, data, modifier, onClick = onClick, onLongClick = onLongClick)
    }
}

/** 人物目录的专用卡片：只显示头像和姓名，不附加作品数量等作品维度信息。 */
@Composable
internal fun ProfileAvatarCard(
    profile: Profile,
    onClick: () -> Unit,
    avatar: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        avatar()
        Text(
            text = profile.name,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}


/** 所有新版列表统一使用的顶部控制栏；页面只决定哪些能力可用。 */
@Composable
internal fun UnifiedListControlBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    countText: String? = null,
    showSort: Boolean = false,
    showFilter: Boolean = false,
    showLayout: Boolean = false,
    showColumns: Boolean = false,
    sortActive: Boolean = false,
    filterActive: Boolean = false,
    layout: UnifiedWorkLayout = UnifiedWorkLayout.GRID,
    onSort: () -> Unit = {},
    onFilter: () -> Unit = {},
    onLayout: () -> Unit = {},
    onColumns: () -> Unit = {},
    trailingContent: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                if (countText != null) {
                    Text(countText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (showSort) UnifiedListControlButton(Icons.Default.Sort, "排序", onSort, selected = sortActive)
        if (showFilter) UnifiedListControlButton(Icons.Default.FilterList, "筛选", onFilter, selected = filterActive)
        if (showLayout) {
            val icon = when (layout) {
                UnifiedWorkLayout.GRID -> Icons.Default.GridView
                UnifiedWorkLayout.ROW -> Icons.Default.ViewList
                UnifiedWorkLayout.POSTER -> Icons.Default.Image
            }
            UnifiedListControlButton(icon, "切换列表布局", onLayout, selected = true)
        }
        if (showColumns) UnifiedListControlButton(Icons.Default.ViewColumn, "设置列数", onColumns)
        trailingContent()
    }
}

@Composable
private fun UnifiedListControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    // 单层假玻璃圆角钮，避免 Surface+IconButton 叠层重影；激活态用主题强调色填充。
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = Modifier.size(40.dp)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                shape,
            )
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else Color.White.copy(alpha = 0.55f),
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(19.dp),
            tint = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.primary,
        )
    }
}

/** 弹窗选项 chip：未选中假玻璃，选中主题强调色填充。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedGlassFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        shape = RoundedCornerShape(999.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Color.White.copy(alpha = 0.55f),
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

/** 底部弹窗统一外壳：透明容器 + 渐变光晕假玻璃底 + 自绘拖拽条。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedGlassSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Box(
            Modifier.fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.45f), shape),
        ) {
            GradientGlowCanvas(Modifier.matchParentSize())
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            RoundedCornerShape(999.dp),
                        ),
                )
                content()
            }
        }
    }
}

/** 各列表共用同一筛选弹窗外壳，具体筛选项由当前列表提供。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedListFilterSheet(
    title: String,
    description: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    UnifiedGlassSheet(onDismiss = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                .heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, content = actions)
    }
}


/** 所有新版列表共用的列数选择弹窗。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedColumnCountSheet(
    current: Int,
    description: String,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    val draft = androidx.compose.runtime.remember(current) {
        androidx.compose.runtime.mutableIntStateOf(current.coerceIn(1, 10))
    }
    UnifiedGlassSheet(onDismiss = onDismiss) {
        Text("调整列数", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (1..10).forEach { count ->
                UnifiedGlassFilterChip(
                    selected = draft.intValue == count,
                    onClick = { draft.intValue = count },
                    label = { Text("${count}列") },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
            Button(onClick = { onApply(draft.intValue) }) { Text("应用") }
        }
    }
}

/** 统一初始加载、空结果与错误状态的展示。 */
@Composable
internal fun UnifiedListState(
    loading: Boolean,
    error: String?,
    emptyMessage: String,
    onRetry: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator()
            error != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(error, color = MaterialTheme.colorScheme.error)
                if (onRetry != null) {
                    Button(onClick = onRetry) { Text("重试") }
                }
            }
            else -> Text(
                emptyMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}
