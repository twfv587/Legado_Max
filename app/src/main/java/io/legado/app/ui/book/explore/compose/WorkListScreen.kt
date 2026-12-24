package io.legado.app.ui.book.explore.compose

import androidx.compose.material.icons.filled.Person
import com.bumptech.glide.Glide
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.main.explore.compose.ExploreKindsController
import io.legado.app.ui.main.explore.compose.charsOrDefault
import io.legado.app.ui.main.explore.compose.rememberKindName
import io.legado.app.domain.model.BookShelfState
import io.legado.app.ui.widget.components.AppPageTopBar
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.BlockProgressChip
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.ui.widget.components.EmptyContent
import io.legado.app.ui.widget.components.FlexWrapItemSpec
import io.legado.app.ui.widget.components.FlexWrapLayout
import io.legado.app.ui.widget.components.LoadMoreFooter
import io.legado.app.ui.widget.components.navigationBarBottomInset
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.toWorkCardData
import kotlinx.coroutines.flow.distinctUntilChanged

/** 全新作品列表 UI：只读取书源运行层返回的数据与分页状态，不使用旧列表 View/Adapter。 */
@Composable
fun WorkListContent(
    controller: ExploreShowController,
    onOpenBook: (SearchBook) -> Unit,
    onOpenProfile: (Profile) -> Unit = {},
    onBookLongClick: (SearchBook) -> Unit,
    onShowBlockRuleClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    bottomPaddingPx: Int = 0,
    showToolbar: Boolean = true,
    showBlockProgress: Boolean = true,
    filterKinds: List<ExploreKind>,
    filterSourceUrl: String,
    filterScope: String? = null,
    kindsController: ExploreKindsController,
    filterKindsLoading: Boolean = false,
    filterKindsError: String? = null,
) {
    var sortMode by remember { mutableIntStateOf(0) }
    var showSortDialog by remember { mutableStateOf(false) }
    var activeFilterKey by remember { mutableStateOf<String?>(null) }
    val selectKinds = remember(filterKinds) {
        filterKinds.filter { it.type == ExploreKind.Type.select || it.type == ExploreKind.Type.multiSelect }
    }
    val infoMap = remember(filterSourceUrl, filterScope, kindsController) {
        kindsController.infoMap(filterSourceUrl, filterScope)
    }
    val defaultFilterValues = remember(selectKinds) {
        selectKinds.associate { kind ->
            val options = kind.charsOrDefault()
            val fallback = kind.default?.takeIf { it in options } ?: options.firstOrNull().orEmpty()
            kind.title to if (kind.type == ExploreKind.Type.multiSelect) {
                kind.default.orEmpty().split(',').map(String::trim).filter { it in options }
                    .distinct().joinToString(",").ifEmpty { fallback.takeIf { kind.default != null }.orEmpty() }
            } else {
                fallback
            }
        }
    }
    var selectedFilterValues by remember(filterSourceUrl, filterScope, selectKinds) {
        mutableStateOf(selectKinds.associate { kind ->
            val options = kind.charsOrDefault()
            val stored = infoMap[kind.title].orEmpty()
            val value = if (kind.type == ExploreKind.Type.multiSelect) {
                stored.split(',').map(String::trim).filter { it in options }
                    .distinct().joinToString(",").ifEmpty { defaultFilterValues[kind.title].orEmpty() }
            } else {
                stored.takeIf { it in options } ?: defaultFilterValues[kind.title].orEmpty()
            }
            kind.title to value
        })
    }
    var multiFilterDraft by remember { mutableStateOf("") }
    val activeFilter = selectKinds.firstOrNull { it.title == activeFilterKey }
    val sortedBooks = remember(controller.books, sortMode) {
        when (sortMode) {
            1 -> controller.books.sortedBy { it.name.lowercase() }
            2 -> controller.books.sortedBy { it.author.lowercase() }
            3 -> controller.books.sortedByDescending { it.name.lowercase() }
            else -> controller.books
        }
    }
    val cards = remember(sortedBooks) { sortedBooks.map { it.toWorkCardData() } }
    val extraBottomPadding = with(LocalDensity.current) { bottomPaddingPx.toDp() }
    val bottomInset = maxOf(navigationBarBottomInset, extraBottomPadding)

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (showToolbar && !controller.isProfileDirectory) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selectKinds.isNotEmpty()) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        selectKinds.forEach { kind ->
                            val title by rememberKindName(filterSourceUrl, kind, kindsController, filterScope)
                            val current = selectedFilterValues[kind.title].orEmpty()
                            val displayValue = current.takeIf { it.isNotBlank() }
                                ?: defaultFilterValues[kind.title].orEmpty().takeIf { it.isNotBlank() }
                                ?: "全部"
                            TextButton(
                                onClick = {
                                    activeFilterKey = kind.title
                                    multiFilterDraft = current
                                },
                                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    "$title：$displayValue",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        if (filterKindsLoading) "正在读取筛选项…" else "暂无筛选项",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.clickable { showSortDialog = true },
                ) {
                    Row(
                        Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Default.Sort, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            when (sortMode) { 1 -> "标题 A-Z"; 2 -> "作者 A-Z"; 3 -> "标题 Z-A"; else -> "排序" },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(11.dp)) {
                    IconButton(onClick = { controller.switchLayout() }) {
                        Icon(
                            when (controller.layoutMode) {
                                EXPLORE_LAYOUT_GRID -> Icons.Default.GridView
                                EXPLORE_LAYOUT_TEXT -> Icons.Default.TextFields
                                else -> Icons.Default.ViewList
                            },
                            contentDescription = "切换布局",
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("作品", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (controller.books.isEmpty()) "正在加载或暂无内容" else "已加载 ${controller.books.size} 项",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                    TextButton(onClick = {
                        controller.selectColumnCount(if (controller.columnGrid >= 5) 2 else controller.columnGrid + 1)
                    }) { Text("${controller.columnGrid} 列") }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (controller.isProfileDirectory) {
                ProfileDirectoryList(
                    profiles = controller.profiles,
                    directoryUrl = controller.currentExploreUrl.orEmpty(),
                    filters = controller.kinds.getOrNull(controller.currentCategoryIndex)?.profileFilters.orEmpty(),
                    pageState = controller.profilePageState,
                    onOpenProfile = onOpenProfile,
                    onApplyFilters = controller::applyProfileFilters,
                    onLoadMore = controller::loadNextProfilePage,
                )
            } else when (controller.layoutMode) {
                EXPLORE_LAYOUT_GRID -> NewWorkGridContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset)
                EXPLORE_LAYOUT_TEXT -> NewWorkRowsContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset, true)
                else -> NewWorkRowsContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset, false)
            }
            if (!controller.isProfileDirectory && controller.books.isEmpty() && !controller.footer.isLoading && !controller.footer.isError) EmptyContent()
            if (!controller.isProfileDirectory && showBlockProgress && controller.showBlockProgress && controller.blockedCount > 0) {
                BlockProgressChip(blockedCount = controller.blockedCount, onClick = onShowBlockRuleClick, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
        }
    }

    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("作品排序") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("默认顺序", "标题 A-Z", "作者 A-Z", "标题 Z-A").forEachIndexed { index, label ->
                        TextButton(
                            onClick = {
                                sortMode = index
                                showSortDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (sortMode == index) "✓ $label" else label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) { Text("关闭") }
            },
        )
    }
    if (activeFilter != null) {
        val options = activeFilter.charsOrDefault()
        val title by rememberKindName(filterSourceUrl, activeFilter, kindsController, filterScope)
        val isMultiSelect = activeFilter.type == ExploreKind.Type.multiSelect
        val selectedSet = multiFilterDraft.split(',').map(String::trim).filter(String::isNotBlank).toSet()
        AlertDialog(
            onDismissRequest = { activeFilterKey = null },
            title = { Text(title) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = {
                            val updated = selectedFilterValues + (activeFilter.title to defaultFilterValues[activeFilter.title].orEmpty())
                            selectedFilterValues = updated
                            kindsController.applySelectFilters(
                                sourceUrl = filterSourceUrl,
                                scope = filterScope,
                                kinds = selectKinds,
                                values = updated,
                            )
                            activeFilterKey = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("全部 / 清除")
                    }
                    options.forEach { option ->
                        val selected = if (isMultiSelect) option in selectedSet
                            else option == selectedFilterValues[activeFilter.title]
                        TextButton(
                            onClick = {
                                if (isMultiSelect) {
                                    val next = selectedSet.toMutableSet()
                                    val defaultOption = activeFilter.default?.takeIf { it in options }
                                    if (option == defaultOption) {
                                        next.clear()
                                        next.add(option)
                                    } else if (option in next) {
                                        next.remove(option)
                                        if (next.isEmpty()) defaultOption?.let(next::add)
                                    } else {
                                        defaultOption?.let(next::remove)
                                        next.add(option)
                                    }
                                    multiFilterDraft = options.filter { it in next }.joinToString(",")
                                } else {
                                    val updated = selectedFilterValues + (activeFilter.title to option)
                                    selectedFilterValues = updated
                                    kindsController.applySelectFilters(
                                        sourceUrl = filterSourceUrl,
                                        scope = filterScope,
                                        kinds = selectKinds,
                                        values = updated,
                                    )
                                    activeFilterKey = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (selected) "✓ $option" else option)
                        }
                    }
                }
            },
            confirmButton = {
                if (isMultiSelect) {
                    TextButton(
                        onClick = {
                            val updated = selectedFilterValues + (activeFilter.title to multiFilterDraft)
                            selectedFilterValues = updated
                            kindsController.applySelectFilters(
                                sourceUrl = filterSourceUrl,
                                scope = filterScope,
                                kinds = selectKinds,
                                values = updated,
                            )
                            activeFilterKey = null
                        },
                    ) { Text("确定") }
                } else {
                    TextButton(onClick = { activeFilterKey = null }) { Text("关闭") }
                }
            },
            dismissButton = {
                if (isMultiSelect) {
                    TextButton(onClick = { activeFilterKey = null }) { Text("取消") }
                }
            },
        )
    }
}


@Composable
private fun ProfileDirectoryList(
    profiles: List<Profile>,
    directoryUrl: String,
    filters: List<io.legado.app.data.entities.rule.ExploreProfileFilter>,
    pageState: io.legado.app.ui.book.explore.ExploreShowViewModel.ProfilePageState,
    onOpenProfile: (Profile) -> Unit,
    onApplyFilters: (Map<String, String>) -> Unit,
    onLoadMore: () -> Unit,
) {
    var selected by remember(directoryUrl, filters) { mutableStateOf(emptyMap<String, String>()) }
    var filtersExpanded by remember(directoryUrl) { mutableStateOf(true) }

    // 筛选区、人物标题、头像网格和分页入口共用一个 LazyVerticalGrid，
    // 避免筛选区固定在顶部而人物网格单独滚动。
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 92.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (filters.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_filters") {
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "筛选条件",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { filtersExpanded = !filtersExpanded }) {
                            Text(if (filtersExpanded) "收起筛选 －" else "展开筛选 ＋")
                        }
                    }
                    if (filtersExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            filters.forEach { filter ->
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        filter.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        filter.values.forEach { value ->
                                            val multi = filter.type.equals("multiselect", true) ||
                                                filter.type.equals("multi", true)
                                            val selectedValues = selected[filter.key]
                                                .orEmpty()
                                                .split(',')
                                                .filter(String::isNotBlank)
                                                .toSet()
                                            FilterChip(
                                                selected = value in selectedValues,
                                                onClick = {
                                                    val next = if (multi) {
                                                        val values = selectedValues.toMutableSet()
                                                        if (value in values) values.remove(value) else values.add(value)
                                                        values.joinToString(",")
                                                    } else {
                                                        if (selected[filter.key] == value) "" else value
                                                    }
                                                    val updated = selected.toMutableMap()
                                                    if (next.isBlank()) updated.remove(filter.key)
                                                    else updated[filter.key] = next
                                                    selected = updated
                                                    onApplyFilters(updated)
                                                },
                                                label = { Text(value) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_header") {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("人物", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    "已加载 ${profiles.size} 位",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (profiles.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_empty") {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        pageState.loading -> CircularProgressIndicator()
                        pageState.error != null -> Text(
                            pageState.error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                        )
                        else -> EmptyContent()
                    }
                }
            }
        } else {
            itemsIndexed(
                profiles,
                key = { index, item ->
                    item.sourceProfileId ?: item.profileUrl.ifBlank { "${item.name}_$index" }
                },
            ) { _, profile ->
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onOpenProfile(profile) }
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    ProfileDirectoryAvatar(
                        imageUrl = profile.avatarUrl,
                        modifier = Modifier.size(76.dp),
                    )
                    Text(
                        text = profile.name,
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }

        pageState.error?.takeIf { profiles.isNotEmpty() }?.let { message ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_error") {
                Text(
                    message,
                    Modifier.fillMaxWidth().padding(12.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (pageState.hasNext) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_load_more") {
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !pageState.loading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (pageState.loading) "正在加载…" else "加载更多人物")
                }
            }
        }
    }
}

@Composable
private fun ProfileDirectoryAvatar(
    imageUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                },
                update = { image ->
                    if (image.tag != imageUrl) {
                        image.tag = imageUrl
                        Glide.with(context)
                            .load(imageUrl)
                            .circleCrop()
                            .placeholder(android.R.drawable.ic_menu_myplaces)
                            .error(android.R.drawable.ic_menu_myplaces)
                            .into(image)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkListFilterSheet(
    kinds: List<ExploreKind>,
    sourceUrl: String,
    scope: String?,
    kindsController: ExploreKindsController,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val infoMap = remember(sourceUrl, scope, kindsController) { kindsController.infoMap(sourceUrl, scope) }
    val defaultValues = remember(kinds) {
        kinds.associate { kind ->
            val options = kind.charsOrDefault()
            val fallback = kind.default?.takeIf { it in options } ?: options.first()
            kind.title to if (kind.type == ExploreKind.Type.multiSelect) {
                kind.default.orEmpty().split(',').map { it.trim() }.filter { it in options }.distinct().joinToString(",")
                    .ifEmpty { fallback.takeIf { kind.default != null }.orEmpty() }
            } else {
                fallback
            }
        }
    }
    var selectedValues by remember(sourceUrl, scope, kinds) {
        mutableStateOf(
            kinds.associate { kind ->
                val options = kind.charsOrDefault()
                val stored = infoMap[kind.title].orEmpty()
                val value = if (kind.type == ExploreKind.Type.multiSelect) {
                    stored.split(',').map { it.trim() }.filter { it in options }.distinct().joinToString(",")
                        .ifEmpty { defaultValues.getValue(kind.title) }
                } else {
                    stored.takeIf { it in options } ?: defaultValues.getValue(kind.title)
                }
                kind.title to value
            }
        )
    }
    var query by remember(sourceUrl, scope, kinds) { mutableStateOf("") }

    val visibleKinds = remember(kinds, query) {
        val term = query.trim()
        kinds.mapNotNull { kind ->
            val options = kind.charsOrDefault()
            val filteredOptions = if (term.isBlank() || kind.title.contains(term, ignoreCase = true)) {
                options
            } else {
                options.filter { it.contains(term, ignoreCase = true) }
            }
            if (term.isBlank() || kind.title.contains(term, ignoreCase = true) || filteredOptions.isNotEmpty()) {
                kind to filteredOptions
            } else {
                null
            }
        }
    }

    fun resetFilters() {
        selectedValues = defaultValues
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "筛选条件",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (kinds.isEmpty()) "当前分类没有可用筛选项" else "选择条件后统一应用到当前作品列表",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!isLoading && errorMessage == null && kinds.isNotEmpty()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("搜索筛选项或筛选词条") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "清除搜索")
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                )
            }

            when {
                isLoading -> {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.width(12.dp))
                        Text("正在读取当前书源的筛选配置…")
                    }
                }
                errorMessage != null -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            "筛选配置读取失败：$errorMessage",
                            Modifier.fillMaxWidth().padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                kinds.isEmpty() -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            "当前分类没有声明可用的筛选项。",
                            Modifier.fillMaxWidth().padding(18.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                visibleKinds.isEmpty() -> {
                    Text(
                        "没有找到匹配的筛选项或词条",
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        visibleKinds.forEach { (kind, options) ->
                            val title by rememberKindName(sourceUrl, kind, kindsController, scope)
                            Column(
                                Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val multiSelect = kind.type == ExploreKind.Type.multiSelect
                                val selectedSet = selectedValues[kind.title].orEmpty()
                                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                                FlexWrapLayout(
                                    modifier = Modifier.fillMaxWidth(),
                                    items = options.map { FlexWrapItemSpec(style = kind.style()) },
                                    horizontalSpacing = 8.dp,
                                    verticalSpacing = 8.dp,
                                ) { index ->
                                    val option = options[index]
                                    FilterChip(
                                        selected = if (multiSelect) option in selectedSet
                                            else option == selectedValues[kind.title],
                                        onClick = {
                                            val nextValue = if (multiSelect) {
                                                val next = selectedSet.toMutableSet()
                                                val defaultOption = kind.default?.takeIf { it in options }
                                                if (option == defaultOption) {
                                                    next.clear()
                                                    next.add(option)
                                                } else if (option in next) {
                                                    next.remove(option)
                                                    if (next.isEmpty()) defaultOption?.let(next::add)
                                                } else {
                                                    defaultOption?.let(next::remove)
                                                    next.add(option)
                                                }
                                                options.filter { it in next }.joinToString(",")
                                            } else {
                                                option
                                            }
                                            selectedValues = selectedValues + (kind.title to nextValue)
                                        },
                                        label = { Text(option, style = MaterialTheme.typography.labelLarge) },
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }

            if (!isLoading && errorMessage == null && kinds.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = ::resetFilters,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("重置筛选")
                    }
                    Button(
                        onClick = {
                            kindsController.applySelectFilters(
                                sourceUrl = sourceUrl,
                                scope = scope,
                                kinds = kinds,
                                values = selectedValues,
                            )
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("应用筛选")
                    }
                }
            }
        }
    }
}

@Composable
private fun NewWorkRowsContent(
    controller: ExploreShowController,
    books: List<SearchBook>,
    cards: List<WorkCardData>,
    onOpenBook: (SearchBook) -> Unit,
    onBookLongClick: (SearchBook) -> Unit,
    bottomInset: Dp,
    textOnly: Boolean,
) {
    val state = rememberLazyListState()
    val empty = books.isEmpty() && !controller.footer.isLoading && !controller.footer.isError
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 13.dp, end = 13.dp, top = 5.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (controller.topFooter.visible) {
            item(key = "new_work_top_footer") {
                LoadMoreFooter(controller.topFooter.isLoading, controller.topFooter.hasMore, controller.topFooter.message, controller.topFooter.isError)
            }
        }
        itemsIndexed(books, key = { index, _ -> controller.bookKey(index) }) { index, book ->
            if (textOnly) NewWorkTextCard(book, cards[index], Modifier.fillMaxWidth(), { onOpenBook(book) }, { onBookLongClick(book) })
            else NewWorkRowCard(book, cards[index], Modifier.fillMaxWidth(), { onOpenBook(book) }, { onBookLongClick(book) })
        }
        if (!empty) {
            item(key = "new_work_bottom_footer") {
                LoadMoreFooter(
                    controller.footer.isLoading, controller.footer.hasMore, controller.footer.message, controller.footer.isError,
                    onClick = { controller.requestLoadNext(forceLoad = true) },
                )
            }
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow {
            val info = state.layoutInfo
            listOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.lastOrNull()?.index ?: 0, info.totalItemsCount)
        }.distinctUntilChanged().collect { value -> controller.reportViewport(value[0], value[1], value[2], value[3]) }
    }
    WorkListScrollEffect(controller) { index, offset ->
        state.scrollToItem(index.coerceIn(0, (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)), offset)
    }
}

@Composable
private fun NewWorkGridContent(
    controller: ExploreShowController,
    books: List<SearchBook>,
    cards: List<WorkCardData>,
    onOpenBook: (SearchBook) -> Unit,
    onBookLongClick: (SearchBook) -> Unit,
    bottomInset: Dp,
) {
    val state = rememberLazyGridState()
    val empty = books.isEmpty() && !controller.footer.isLoading && !controller.footer.isError
    LazyVerticalGrid(
        columns = GridCells.Fixed(controller.columnGrid.coerceIn(1, 8)),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 10.dp, top = 6.dp, end = 10.dp, bottom = bottomInset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (controller.topFooter.visible) {
            item(key = "new_work_grid_top_footer", span = { GridItemSpan(maxLineSpan) }) {
                LoadMoreFooter(controller.topFooter.isLoading, controller.topFooter.hasMore, controller.topFooter.message, controller.topFooter.isError)
            }
        }
        itemsIndexed(books, key = { index, _ -> controller.bookKey(index) }) { index, book ->
            NewWorkGridCard(book, cards[index], onClick = { onOpenBook(book) }, onLongClick = { onBookLongClick(book) })
        }
        if (!empty) {
            item(key = "new_work_grid_bottom_footer", span = { GridItemSpan(maxLineSpan) }) {
                LoadMoreFooter(
                    controller.footer.isLoading, controller.footer.hasMore, controller.footer.message, controller.footer.isError,
                    onClick = { controller.requestLoadNext(forceLoad = true) },
                )
            }
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow {
            val info = state.layoutInfo
            listOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.lastOrNull()?.index ?: 0, info.totalItemsCount)
        }.distinctUntilChanged().collect { value -> controller.reportViewport(value[0], value[1], value[2], value[3]) }
    }
    WorkListScrollEffect(controller) { index, offset ->
        state.scrollToItem(index.coerceIn(0, (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)), offset)
    }
}

@Composable
private fun WorkListScrollEffect(controller: ExploreShowController, scrollTo: suspend (Int, Int) -> Unit) {
    val command = controller.scrollCommand
    LaunchedEffect(command, controller.books.size) {
        when (val current = command) {
            is ExploreScrollCommand.SkipPageTop -> scrollTo(if (controller.topFooter.visible) 1 else 0, 0)
            is ExploreScrollCommand.RestoreCategory -> {
                val saved = controller.cachedScrollSnapshot(current.url)
                if (saved != null) scrollTo(saved.index, saved.offset) else scrollTo(0, 0)
            }
            is ExploreScrollCommand.PrependAnchor -> scrollTo(current.anchorIndex, 0)
            is ExploreScrollCommand.RestoreIndex -> scrollTo(current.index, 0)
            null -> return@LaunchedEffect
        }
        controller.consumeScrollCommand()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkListScreen(
    controller: ExploreShowController,
    actions: ExploreShowActions,
    sourceName: String,
    sourceUrl: String,
    kindsController: ExploreKindsController,
) {
    var sourceKinds by remember(sourceUrl) { mutableStateOf<List<ExploreKind>>(emptyList()) }
    var sourceKindsLoading by remember(sourceUrl) { mutableStateOf(true) }
    var sourceKindsError by remember(sourceUrl) { mutableStateOf<String?>(null) }
    val refreshTick = kindsController.refreshTick(sourceUrl)
    LaunchedEffect(sourceUrl, refreshTick) {
        sourceKindsLoading = true
        sourceKindsError = null
        runCatching {
            if (refreshTick == 0) kindsController.loadKinds(sourceUrl)
            else kindsController.reloadKinds(sourceUrl)
        }.onSuccess { loaded ->
            sourceKinds = loaded
            if (refreshTick > 0) controller.updateKindsAfterRuleAction(loaded)
        }.onFailure { error ->
            sourceKindsError = error.localizedMessage ?: error.toString()
        }
        sourceKindsLoading = false
    }
    var showMore by remember { mutableStateOf(false) }
    var showBookSheet by remember { mutableStateOf(false) }
    var selectedBook by remember { mutableStateOf<SearchBook?>(null) }
    var selectedShelfState by remember { mutableStateOf(BookShelfState.NOT_IN_SHELF) }

    AppScaffold(topBar = {
        AppPageTopBar(
            title = sourceName,
            onBackClick = actions.onBackClick,
            actions = {
                IconButton(onClick = actions.onSearchClick) { Icon(Icons.Default.Search, contentDescription = "搜索") }
                if (!controller.isProfileDirectory) {
                    TextButton(onClick = { actions.onPagePick(controller.currentPage) { controller.skipPageTo(it) } }) {
                        Text("${controller.currentPage} 页")
                    }
                }
                IconButton(onClick = { controller.refreshCurrent() }) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                Box {
                    IconButton(onClick = { showMore = true }) { Text("⋮") }
                    DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                        if (!controller.isProfileDirectory) {
                            DropdownMenuItem(text = { Text("添加当前页全部作品到书架") }, onClick = { showMore = false; actions.onAddAllToShelfClick() })
                        }
                        if (!controller.isProfileDirectory) {
                            DropdownMenuItem(text = { Text("切换布局") }, onClick = { showMore = false; controller.switchLayout() })
                        }
                        if (!controller.isProfileDirectory && controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                            DropdownMenuItem(text = { Text("调整网格列数") }, onClick = {
                                showMore = false
                                actions.onColumnPick(controller.columnGrid) { controller.selectColumnCount(it) }
                            })
                        }
                        if (!controller.isProfileDirectory) {
                            DropdownMenuItem(text = { Text("屏蔽规则") }, onClick = { showMore = false; actions.onShowBlockRuleClick() })
                        }
                    }
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val actionKinds = sourceKinds.filter { it.type == ExploreKind.Type.button && !it.action.isNullOrBlank() }
            if (actionKinds.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    actionKinds.forEach { kind ->
                        AssistChip(
                            onClick = { kindsController.evalAction(sourceUrl, kind.action!!, kind.title) },
                            label = { Text(kind.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            if (controller.kinds.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    controller.kinds.forEachIndexed { index, kind ->
                        FilterChip(
                            selected = controller.currentCategoryIndex == index,
                            onClick = { controller.selectCategory(index) },
                            label = { Text(kind.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            WorkListContent(
                controller = controller,
                onOpenBook = actions.onOpenBook,
                onOpenProfile = actions.onOpenProfile,
                filterKinds = sourceKinds,
                filterSourceUrl = sourceUrl,
                kindsController = kindsController,
                filterKindsLoading = sourceKindsLoading,
                filterKindsError = sourceKindsError,
                onBookLongClick = { book ->
                    selectedBook = book
                    selectedShelfState = controller.getBookShelfState(book)
                    showBookSheet = true
                },
                onShowBlockRuleClick = actions.onShowBlockRuleClick,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showBookSheet) {
        BookBottomSheet(
            show = true,
            book = selectedBook,
            shelfState = selectedShelfState,
            onDismiss = { showBookSheet = false },
            onAddToShelf = actions.addToShelf,
            onShowInfo = actions.onShowBookInfo,
        )
    }
}
