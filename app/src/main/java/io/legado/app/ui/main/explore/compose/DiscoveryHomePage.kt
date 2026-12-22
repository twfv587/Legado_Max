package io.legado.app.ui.main.explore.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import io.legado.app.data.entities.BookSourcePart

@Composable
private fun discoveryBackground() = MaterialTheme.colorScheme.background

@Composable
private fun discoverySurface() = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)

@Composable
private fun discoverySurfaceSoft() = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)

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
    var query by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf(ALL_GROUP_FILTER) }
    var searchEnabled by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchEnabled) {
        if (searchEnabled) focusRequester.requestFocus()
    }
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
    val filteredSources = remember(sources, query, activeGroup) {
        sources.filter { source ->
            val sourceGroup = source.bookSourceGroup?.trim().orEmpty()
            val matchesGroup = when (activeGroup) {
                ALL_GROUP_FILTER -> true
                UNGROUPED_FILTER -> sourceGroup.isEmpty()
                else -> sourceGroup == selectedGroup
            }
            val key = query.trim()
            val matchesQuery = key.isBlank() ||
                source.bookSourceName.contains(key, ignoreCase = true) ||
                source.bookSourceUrl.contains(key, ignoreCase = true) ||
                sourceGroup.contains(key, ignoreCase = true)
            matchesGroup && matchesQuery
        }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(discoveryBackground())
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
                .background(discoveryBackground())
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
                    .combinedClickable(onClick = { onSearchAll(query.takeIf { it.isNotBlank() }) })
                    .padding(vertical = 8.dp, horizontal = 2.dp),
            ) {
                Text("全源作品搜索", color = discoveryText(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(52.dp)
                .background(discoverySurface(), RoundedCornerShape(18.dp))
                .border(1.dp, discoveryLine().copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("搜索书源名称、网址或分组", color = discoveryMuted(), fontSize = 12.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = discoveryText(),
                        fontSize = 13.sp,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { onSearchAll(query.takeIf { it.isNotBlank() }) },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .focusProperties { canFocus = searchEnabled }
                        .combinedClickable(onClick = { searchEnabled = true }),
                )
            }
            Box(
                modifier = Modifier
                    .combinedClickable(onClick = {
                        focusManager.clearFocus()
                        onSearchAll(query.takeIf { it.isNotBlank() })
                    })
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Text("搜索", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else discoverySurfaceSoft(),
                            RoundedCornerShape(18.dp),
                        )
                        .border(
                            if (selected) 0.dp else 1.dp,
                            if (selected) Color.Transparent else discoveryLine(),
                            RoundedCornerShape(18.dp),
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
            if (query.isBlank() && activeGroup == ALL_GROUP_FILTER && recentSources.isNotEmpty()) {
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
                        text = if (sources.isEmpty()) "暂无可显示的发现源" else "没有匹配的书源",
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
    Box {
        Row(
            modifier = Modifier
                .background(discoverySurface(), RoundedCornerShape(18.dp))
                .border(1.dp, discoveryLine(), RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true })
                .padding(horizontal = 9.dp, vertical = 7.dp),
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
                    if (isLastOpened) "上次打开" else "最近使用",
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

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(discoverySurface(), RoundedCornerShape(18.dp))
                .border(1.dp, discoveryLine(), RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true })
                .padding(horizontal = 11.dp, vertical = 9.dp),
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
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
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
            Text("›", color = Color(0xFF7A907D), fontSize = 19.sp)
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
    Box(
        modifier = modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = source.bookSourceName.firstOrNull()?.uppercase() ?: discoveryTypeLabel(source.bookSourceType).take(1),
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun DiscoverySourceMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    source: BookSourcePart,
    onSourceAction: (BookSourcePart, DiscoverySourceAction) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        listOf(
            DiscoverySourceAction.Login to "登录",
            DiscoverySourceAction.Edit to "编辑",
            DiscoverySourceAction.Search to "搜索",
            DiscoverySourceAction.Refresh to "刷新",
            DiscoverySourceAction.Delete to "删除",
        ).forEach { (action, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    onDismiss()
                    onSourceAction(source, action)
                },
            )
        }
    }
}


