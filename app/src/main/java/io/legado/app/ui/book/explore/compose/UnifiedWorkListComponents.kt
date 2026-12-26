package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.widgets.work.WorkCardData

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
    TEXT,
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
        UnifiedWorkLayout.TEXT -> NewWorkTextCard(book, data, modifier, onClick = onClick, onLongClick = onLongClick)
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
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (countText != null) {
                    Text(countText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (showSort) UnifiedListControlButton(Icons.Default.Sort, "排序", onSort)
        if (showFilter) UnifiedListControlButton(Icons.Default.FilterList, "筛选", onFilter)
        if (showLayout) {
            val icon = when (layout) {
                UnifiedWorkLayout.GRID -> Icons.Default.GridView
                UnifiedWorkLayout.ROW -> Icons.Default.ViewList
                UnifiedWorkLayout.TEXT -> Icons.Default.TextFields
                UnifiedWorkLayout.POSTER -> Icons.Default.Image
            }
            UnifiedListControlButton(icon, "切换列表布局", onLayout)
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
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(11.dp),
        modifier = Modifier,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp), tint = Color(0xFF5B7BA8))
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("调整列数", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (1..10).forEach { count ->
                    FilterChip(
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
