package io.legado.app.ui.main.explore.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import io.legado.app.constant.BookType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.theme.composePanelShape
import io.legado.app.ui.widget.components.dialog.AppGlassSurface

@Composable
private fun discoveryBackground() = MaterialTheme.colorScheme.background

@Composable
private fun discoverySurface() = MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
private fun discoverySurfaceSoft() = MaterialTheme.colorScheme.surfaceContainerLow

@Composable
private fun discoveryText() = MaterialTheme.colorScheme.onBackground

@Composable
private fun discoveryMuted() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun discoveryLine() = MaterialTheme.colorScheme.outlineVariant

@Composable
private fun discoveryActive() = MaterialTheme.colorScheme.tertiary

@Composable
private fun discoveryOk() = MaterialTheme.colorScheme.primary

@Composable
private fun discoveryWarn() = MaterialTheme.colorScheme.error

// 源卡片底统一走 appCardSurface 纯玻璃（材质透明度可调），不再写死 alpha + 描边，
// 描边与半透底叠加会在浅色下形成内层白框。

private fun sourceTypeLabel(source: BookSourcePart): String = when {
    source.bookSourceType and BookType.video != 0 -> "视频"
    source.bookSourceType and BookType.audio != 0 -> "音频"
    source.bookSourceType and BookType.image != 0 -> "图片"
    else -> "小说"
}

private const val ALL_GROUP_FILTER = "全部分类"
private const val UNGROUPED_FILTER = "未分组"

enum class DiscoverySourceAction { Login, Edit, Search, Refresh, Delete }

/**
 * 发现首页：使用书源作为入口。首页只展示书源本身可确认的状态，
 * 不在这里预判站点健康度，也不虚构榜单、标签或分类数量。
 */
@Composable
internal fun DiscoveryHomePage(
    sources: List<BookSourcePart>,
    selectedSourceUrl: String?,
    recentSourceUrls: List<String>,
    bottomPaddingPx: Int,
    onOpenSource: (BookSourcePart) -> Unit,
    onSourceAction: (BookSourcePart, DiscoverySourceAction) -> Unit,
    onSearchAll: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedGroup by remember { mutableStateOf(ALL_GROUP_FILTER) }
    val recentSources = recentSourceUrls
        .mapNotNull { url -> sources.firstOrNull { it.bookSourceUrl == url } }
        .distinctBy { it.bookSourceUrl }
        .take(3)
    val groupFilters = remember(sources) {
        val namedGroups = sources.mapNotNull { it.bookSourceGroup?.trim()?.takeIf { value -> value.isNotEmpty() } }
            .distinct()
            .sorted()
        buildList {
            add(ALL_GROUP_FILTER)
            addAll(namedGroups)
            if (sources.any { it.bookSourceGroup.isNullOrBlank() }) add(UNGROUPED_FILTER)
        }
    }
    val activeGroup = if (selectedGroup in groupFilters) selectedGroup else ALL_GROUP_FILTER
    val filteredSources = remember(sources, activeGroup) {
        sources.filter { source ->
            val sourceGroup = source.bookSourceGroup?.trim().orEmpty()
            when (activeGroup) {
                ALL_GROUP_FILTER -> true
                UNGROUPED_FILTER -> sourceGroup.isEmpty()
                else -> sourceGroup == activeGroup
            }
        }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(focusManager) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed && !it.previousPressed }) {
                            focusManager.clearFocus()
                        }
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(58.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "发现",
                    style = MaterialTheme.typography.headlineSmall,
                    color = discoveryText(),
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "按书源分组浏览与发现资源",
                    style = MaterialTheme.typography.bodySmall,
                    color = discoveryMuted(),
                )
            }
            Box(
                modifier = Modifier
                    .combinedClickable(onClick = { onSearchAll(null) })
                    .padding(vertical = 8.dp, horizontal = 2.dp),
            ) {
                Text("全源作品搜索", color = discoveryText(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            groupFilters.forEach { group ->
                val count = when (group) {
                    ALL_GROUP_FILTER -> sources.size
                    UNGROUPED_FILTER -> sources.count { it.bookSourceGroup.isNullOrBlank() }
                    else -> sources.count { it.bookSourceGroup?.trim() == group }
                }
                val selected = activeGroup == group
                Box(
                    modifier = Modifier
                        .then(
                            if (selected) Modifier.background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(999.dp),
                            ) else Modifier.appCardSurface(RoundedCornerShape(999.dp))
                        )
                        .combinedClickable(onClick = {
                            focusManager.clearFocus()
                            selectedGroup = group
                        })
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        "$group  $count",
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else discoveryText(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 5.dp,
                bottom = with(androidx.compose.ui.platform.LocalDensity.current) {
                    bottomPaddingPx.toDp() + 18.dp
                },
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (activeGroup == ALL_GROUP_FILTER && recentSources.isNotEmpty()) {
                item(key = "recent-title") {
                    DiscoverySectionTitle("最近使用", "上次打开")
                }
                item(key = "recent-sources") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recentSources.forEach { source ->
                            DiscoveryRecentItem(
                                source = source,
                                isLastOpened = source.bookSourceUrl == selectedSourceUrl,
                                onClick = { onOpenSource(source) },
                                onSourceAction = onSourceAction,
                            )
                        }
                    }
                }
            }

            item(key = "all-title") {
                DiscoverySectionTitle(if (activeGroup == ALL_GROUP_FILTER) "全部书源" else activeGroup, "${filteredSources.size} 个")
            }

            if (filteredSources.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = if (sources.isEmpty()) "暂无可显示的发现源" else "当前分类没有书源",
                        color = discoveryMuted(),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(filteredSources, key = { it.bookSourceUrl }) { source ->
                    DiscoverySourceRow(
                        source = source,
                        onClick = { onOpenSource(source) },
                        onSourceAction = onSourceAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverySectionTitle(title: String, trailing: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 9.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = discoveryText(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Text(trailing, color = discoveryMuted(), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DiscoveryRecentItem(
    source: BookSourcePart,
    isLastOpened: Boolean,
    onClick: () -> Unit,
    onSourceAction: (BookSourcePart, DiscoverySourceAction) -> Unit,
) {
    val typeColor = MaterialTheme.colorScheme.primary
    var menuExpanded by remember(source.bookSourceUrl) { mutableStateOf(false) }
    val cardShape = composePanelShape()
    Box {
        Row(
            modifier = Modifier
                .appCardSurface(cardShape)
                .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true })
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DiscoveryAvatar(source, typeColor, Modifier.size(38.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    source.bookSourceName,
                    color = discoveryText(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 84.dp),
                )
                Text(
                    "${sourceTypeLabel(source)} · ${if (isLastOpened) "上次打开" else "最近使用"}",
                    color = discoveryMuted(),
                    fontSize = 10.sp,
                )
            }
        }
        DiscoverySourceMenu(menuExpanded, { menuExpanded = false }, source, onSourceAction)
    }
}

@Composable
private fun DiscoverySourceRow(
    source: BookSourcePart,
    onClick: () -> Unit,
    onSourceAction: (BookSourcePart, DiscoverySourceAction) -> Unit,
) {
    val typeColor = MaterialTheme.colorScheme.primary
    val enabledColor = if (source.enabled) discoveryOk() else discoveryWarn()
    val secondaryText = source.bookSourceGroup?.takeIf { it.isNotBlank() }
        ?: if (source.enabled) "已启用" else "已停用"
    var menuExpanded by remember(source.bookSourceUrl) { mutableStateOf(false) }
    val cardShape = composePanelShape()

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .appCardSurface(cardShape)
                .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true })
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DiscoveryAvatar(source, typeColor, Modifier.size(40.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(enabledColor, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        source.bookSourceName,
                        color = discoveryText(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )

                }
                Text(
                    secondaryText,
                    color = if (source.enabled) discoveryMuted() else discoveryWarn(),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(typeColor.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(sourceTypeLabel(source), color = typeColor, fontSize = 12.sp)
            }
        }
        DiscoverySourceMenu(menuExpanded, { menuExpanded = false }, source, onSourceAction)
    }
}

@Composable
private fun DiscoveryAvatar(
    source: BookSourcePart,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val palette = listOf(
        Color(0xFF0F766E) to Color(0xFF2DD4BF),
        Color(0xFFF472B6) to Color(0xFFFB923C),
        Color(0xFF6366F1) to Color(0xFFA5B4FC),
        Color(0xFF0EA5E9) to Color(0xFF67E8F9),
    )
    val (start, end) = palette[
        (source.bookSourceName.hashCode() and Int.MAX_VALUE) % palette.size
    ]
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(start, end)),
            RoundedCornerShape(12.dp),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = source.bookSourceName.firstOrNull()?.uppercase() ?: "源",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverySourceMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    source: BookSourcePart,
    onSourceAction: (BookSourcePart, DiscoverySourceAction) -> Unit,
) {
    if (!expanded) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        // 容器透明、无 tonal 阴影：玻璃底只由内层 AppGlassSurface 画一层，避免双层白框重影；
        // 拖拽条改在玻璃内自绘，不再占独立底色区。
        containerColor = Color.Transparent,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        contentColor = discoveryText(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        AppGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally)
                    .padding(top = 2.dp, bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(999.dp),
                    ),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                DiscoveryAvatar(source, MaterialTheme.colorScheme.primary, Modifier.size(46.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        source.bookSourceName,
                        color = discoveryText(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${sourceTypeLabel(source)}源 · ${if (source.enabled) "已启用" else "已停用"}",
                        color = discoveryMuted(),
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            listOf(
                Triple(DiscoverySourceAction.Login, "登录", Icons.Filled.AccountCircle),
                Triple(DiscoverySourceAction.Edit, "编辑", Icons.Filled.Edit),
                Triple(DiscoverySourceAction.Search, "搜索", Icons.Filled.Search),
                Triple(DiscoverySourceAction.Refresh, "刷新", Icons.Filled.Refresh),
                Triple(DiscoverySourceAction.Delete, "删除", Icons.Filled.Delete),
            ).forEach { (action, label, icon) ->
                val itemColor = if (action == DiscoverySourceAction.Delete) {
                    MaterialTheme.colorScheme.error
                } else {
                    discoveryText()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClick = {
                            onDismiss()
                            onSourceAction(source, action)
                        })
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = label, tint = itemColor, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(label, color = itemColor, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        }
    }
}


