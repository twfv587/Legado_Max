package io.legado.app.ui.book.explore.compose

import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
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
import io.legado.app.ui.widget.components.LoadMoreFooter
import io.legado.app.ui.widget.components.navigationBarBottomInset
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.toWorkCardData
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 全新作品列表 UI：只读取书源运行层返回的数据与分页状态，不使用旧列表 View/Adapter。 */
@OptIn(ExperimentalMaterial3Api::class)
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
    onPagePick: ((Int) -> Unit)? = null,
) {
    var showSortDialog by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showPageSheet by remember { mutableStateOf(false) }
    var showColumnSheet by remember { mutableStateOf(false) }
    var columnDraft by remember(controller.columnGrid) { mutableIntStateOf(controller.columnGrid) }
    var pageDraft by remember(controller.currentPage) { mutableStateOf(controller.currentPage.toString()) }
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
    // 排序只使用书源声明的服务端选项；没有真实排序能力时保持网站原始顺序。
    val sortedBooks = controller.books
    val cards = remember(sortedBooks) { sortedBooks.map { it.toWorkCardData() } }
    val extraBottomPadding = with(LocalDensity.current) { bottomPaddingPx.toDp() }
    val bottomInset = maxOf(navigationBarBottomInset, extraBottomPadding)

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (showToolbar && !controller.isProfileDirectory) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (controller.exploreSortOptions.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.clickable { showSortDialog = true },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Default.Sort, null, modifier = Modifier.size(15.dp), tint = Color(0xFF5B7BA8))
                            Text(
                                controller.exploreSortOptions.firstOrNull {
                                    it.key == controller.selectedExploreSortKey
                                }?.label ?: "排序",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFF2D3643),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (controller.exploreFilterOptions.isNotEmpty() || selectKinds.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.clickable { showFilterDialog = true },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Default.FilterList, null, modifier = Modifier.size(15.dp), tint = Color(0xFF5B7BA8))
                            Text("筛选", style = MaterialTheme.typography.labelLarge, color = Color(0xFF2D3643), maxLines = 1)
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.clickable { controller.switchLayout() },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 7.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            when (controller.layoutMode) {
                                EXPLORE_LAYOUT_GRID -> Icons.Default.GridView
                                EXPLORE_LAYOUT_TEXT -> Icons.Default.TextFields
                                else -> Icons.Default.ViewList
                            },
                            contentDescription = "切换作品展示模式",
                            modifier = Modifier.size(17.dp),
                            tint = Color(0xFF5B7BA8),
                        )
                        Text(
                            when (controller.layoutMode) {
                                EXPLORE_LAYOUT_GRID -> "网格"
                                EXPLORE_LAYOUT_TEXT -> "文字"
                                else -> "列表"
                            },
                            modifier = Modifier.padding(start = 5.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF2D3643),
                        )
                        if (controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                            TextButton(onClick = {
                                columnDraft = controller.columnGrid
                                showColumnSheet = true
                            }) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        Icons.Default.ViewColumn,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = Color(0xFF5B7BA8),
                                    )
                                    Text(
                                        "${controller.columnGrid}列",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(0xFF2D3643),
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.width(5.dp))
                        }
                    }
                }
            }
            if (filterKindsError != null) {
                Text(
                    "筛选项读取失败：$filterKindsError",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (showToolbar && !controller.isProfileDirectory) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 1.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "作品 · 已加载 ${controller.books.size} 项",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (onPagePick != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.clickable {
                            pageDraft = controller.currentPage.toString()
                            showPageSheet = true
                        },
                    ) {
                        Text(
                            "页数 ${controller.currentPage}",
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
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
                    columnCount = controller.columnGrid,
                    onColumnPick = {
                        columnDraft = controller.columnGrid
                        showColumnSheet = true
                    },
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
        ModalBottomSheet(
            onDismissRequest = { showSortDialog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("作品排序", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "排序方式由当前书源提供，选择后重新请求作品列表。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = controller.selectedExploreSortKey == null,
                        onClick = {
                            controller.applyExploreQuery(null, controller.selectedExploreFilters)
                            showSortDialog = false
                        },
                        label = { Text("网站默认") },
                    )
                    controller.exploreSortOptions.forEach { option ->
                        FilterChip(
                            selected = controller.selectedExploreSortKey == option.key,
                            onClick = {
                                controller.applyExploreQuery(option.key, controller.selectedExploreFilters)
                                showSortDialog = false
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                TextButton(
                    onClick = { showSortDialog = false },
                    modifier = Modifier.align(Alignment.End),
                ) { Text("关闭") }
            }
        }
    }

    if (showFilterDialog) {
        var draftValues by remember(selectedFilterValues) { mutableStateOf(selectedFilterValues) }
        var draftExploreFilters by remember(controller.selectedExploreFilters) {
            mutableStateOf(controller.selectedExploreFilters)
        }
        ModalBottomSheet(
            onDismissRequest = { showFilterDialog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("筛选作品", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "筛选条件由当前书源提供，应用后会重新加载结果。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        .heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (controller.exploreFilterOptions.isNotEmpty()) {
                        controller.exploreFilterOptions.forEach { filter ->
                            val isMultiSelect = filter.type.equals("multiselect", true) ||
                                filter.type.equals("multi", true)
                            val current = draftExploreFilters[filter.key].orEmpty()
                            val selectedSet = current.split(',').map(String::trim)
                                .filter(String::isNotBlank).toSet()
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(
                                    filter.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    filter.values.forEach { value ->
                                        val isAll = value == "所有" || value == "全部"
                                        val selected = if (isMultiSelect) value in selectedSet
                                            else if (isAll) current.isBlank() else value == current
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                if (isAll) {
                                                    draftExploreFilters = draftExploreFilters - filter.key
                                                } else if (isMultiSelect) {
                                                    val next = selectedSet.toMutableSet()
                                                    if (value in next) next.remove(value) else next.add(value)
                                                    draftExploreFilters = if (next.isEmpty()) {
                                                        draftExploreFilters - filter.key
                                                    } else {
                                                        draftExploreFilters + (
                                                            filter.key to filter.values.filter { it in next }.joinToString(",")
                                                        )
                                                    }
                                                } else {
                                                    draftExploreFilters = draftExploreFilters + (filter.key to value)
                                                }
                                            },
                                            label = { Text(value, maxLines = 1) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        selectKinds.forEach { kind ->
                            val title by rememberKindName(filterSourceUrl, kind, kindsController, filterScope)
                            val options = kind.charsOrDefault()
                            val isMultiSelect = kind.type == ExploreKind.Type.multiSelect
                            val current = draftValues[kind.title].orEmpty()
                            val selectedSet = current.split(',').map(String::trim)
                                .filter(String::isNotBlank).toSet()
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChip(
                                        selected = current == defaultFilterValues[kind.title].orEmpty(),
                                        onClick = {
                                            draftValues = draftValues + (
                                                kind.title to defaultFilterValues[kind.title].orEmpty()
                                            )
                                        },
                                        label = { Text("全部 / 默认") },
                                    )
                                    options.forEach { option ->
                                        val selected = if (isMultiSelect) option in selectedSet else option == current
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                if (isMultiSelect) {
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
                                                    draftValues = draftValues + (
                                                        kind.title to options.filter { it in next }.joinToString(",")
                                                    )
                                                } else {
                                                    draftValues = draftValues + (kind.title to option)
                                                }
                                            },
                                            label = { Text(option, maxLines = 1) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        if (controller.exploreFilterOptions.isNotEmpty()) {
                            draftExploreFilters = emptyMap()
                        } else {
                            draftValues = defaultFilterValues
                        }
                    }) { Text("重置") }
                    TextButton(onClick = { showFilterDialog = false }) { Text("取消") }
                    Button(onClick = {
                        if (controller.exploreFilterOptions.isNotEmpty()) {
                            controller.applyExploreQuery(
                                controller.selectedExploreSortKey, draftExploreFilters
                            )
                        } else {
                            selectedFilterValues = draftValues
                            kindsController.applySelectFilters(
                                sourceUrl = filterSourceUrl,
                                scope = filterScope,
                                kinds = selectKinds,
                                values = draftValues,
                            )
                        }
                        showFilterDialog = false
                    }) { Text("应用筛选") }
                }
            }
        }
    }
    if (showColumnSheet) {
        ColumnCountBottomSheet(
            current = columnDraft,
            description = "选择作品网格每行显示的列数。",
            onDismiss = { showColumnSheet = false },
            onApply = {
                controller.selectColumnCount(it)
                showColumnSheet = false
            },
        )
    }
    if (onPagePick != null && showPageSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPageSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("跳转页数", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "当前第 ${controller.currentPage} 页",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pageDraft,
                    onValueChange = { pageDraft = it.filter(Char::isDigit).take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("输入目标页数") },
                    placeholder = { Text("例如：12") },
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { showPageSheet = false }) { Text("取消") }
                    Button(
                        enabled = pageDraft.toIntOrNull()?.let { it > 0 } == true,
                        onClick = {
                            pageDraft.toIntOrNull()?.takeIf { it > 0 }?.let { onPagePick?.invoke(it) }
                            showPageSheet = false
                        },
                    ) { Text("跳转") }
                }
            }
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnCountBottomSheet(
    current: Int,
    description: String,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    var draft by remember(current) { mutableIntStateOf(current.coerceIn(1, 10)) }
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
                        selected = draft == count,
                        onClick = { draft = count },
                        label = { Text("${count}列") },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Button(onClick = { onApply(draft) }) { Text("应用") }
            }
        }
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
    columnCount: Int,
    onColumnPick: (() -> Unit)?,
) {
    var selected by remember(directoryUrl, filters) { mutableStateOf(emptyMap<String, String>()) }
    var filtersExpanded by remember(directoryUrl) { mutableStateOf(false) }

    // 筛选区、人物标题、头像网格和分页状态共用一个 LazyVerticalGrid。
    // 接近底部时自动请求下一页，触发阈值与详情作品列表保持一致。
    val gridState = rememberLazyGridState()
    LaunchedEffect(gridState, pageState.hasNext, pageState.loading, pageState.error, profiles.size) {
        snapshotFlow {
            val layout = gridState.layoutInfo
            (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
        }.distinctUntilChanged().collect { (lastVisible, totalItems) ->
            if (
                profiles.isNotEmpty() &&
                pageState.hasNext &&
                !pageState.loading &&
                pageState.error == null &&
                lastVisible >= (totalItems - 3).coerceAtLeast(0)
            ) {
                onLoadMore()
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount.coerceIn(1, 10)),
        state = gridState,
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
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                                label = { Text(value, maxLines = 1) },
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
                if (onColumnPick != null) {
                    TextButton(onClick = onColumnPick) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("${columnCount}列")
                        }
                    }
                }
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
                    "${item.sourceUrl}|${item.profileType}|" +
                        (item.sourceProfileId?.takeIf(String::isNotBlank)
                            ?: item.profileUrl.ifBlank { "${item.name}_$index" })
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
                    if (profile.profileType == "maker" && profile.workCount != null) {
                        Text(
                            text = "${profile.workCount} 条影片",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        pageState.error?.takeIf { profiles.isNotEmpty() }?.let { message ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_error") {
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onLoadMore) { Text("重试加载") }
                }
            }
        }

        if (pageState.loading && profiles.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "profile_directory_loading") {
                Box(
                    Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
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
        columns = GridCells.Fixed(controller.columnGrid.coerceIn(1, 10)),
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
    onOpenCurrentAddress: () -> Unit,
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
    var showColumnSheet by remember { mutableStateOf(false) }
    var columnDraft by remember(controller.columnGrid) { mutableIntStateOf(controller.columnGrid) }
    var showBookSheet by remember { mutableStateOf(false) }
    var selectedBook by remember { mutableStateOf<SearchBook?>(null) }
    var selectedShelfState by remember { mutableStateOf(BookShelfState.NOT_IN_SHELF) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !controller.isProfileDirectory,
        drawerContent = {
            if (!controller.isProfileDirectory) {
                ModalDrawerSheet(
                    modifier = Modifier.widthIn(max = 308.dp).fillMaxHeight(),
                    drawerShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "网站分类",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            drawerScope.launch { drawerState.close() }
                            actions.onBackClick()
                        }) { Text("返回") }
                    }
                    if (sourceKindsLoading && sourceKinds.isEmpty()) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    }
                    if (sourceKindsError != null && sourceKinds.isEmpty()) {
                        Text(
                            text = sourceKindsError.orEmpty(),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    ) {
                        ExploreCategoryGroups(
                            sourceUrl = sourceUrl,
                            sourceKinds = sourceKinds,
                            selectableKinds = controller.kinds,
                            selectedIndex = controller.currentCategoryIndex,
                            onCategorySelected = { index ->
                                drawerScope.launch { drawerState.close() }
                                controller.selectCategory(index)
                            },
                            modifier = Modifier.padding(bottom = 16.dp),
                        )
                    }
                }
            }
        },
    ) {
        AppScaffold(topBar = {
            AppPageTopBar(
                title = sourceName,
                onBackClick = {
                    if (!controller.isProfileDirectory) drawerScope.launch { drawerState.open() }
                    else actions.onBackClick()
                },
                backIcon = if (!controller.isProfileDirectory) Icons.Default.Menu else Icons.AutoMirrored.Filled.ArrowBack,
                backContentDescription = if (!controller.isProfileDirectory) "打开网站分类" else "返回",
                actions = {
                    IconButton(onClick = actions.onSearchClick) { Icon(Icons.Default.Search, contentDescription = "搜索") }
                    if (controller.isProfileDirectory) {
                        TextButton(onClick = {
                            actions.onPagePick(controller.profilePageState.page) { controller.skipProfilePageTo(it) }
                        }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.ViewList, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("${controller.profilePageState.page} 页")
                            }
                        }
                    } else {
                        TextButton(onClick = { actions.onPagePick(controller.currentPage) { controller.skipPageTo(it) } }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.ViewList, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("${controller.currentPage} 页")
                            }
                        }
                    }
                    IconButton(onClick = { controller.refreshCurrent() }) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                    Box {
                        IconButton(onClick = { showMore = true }) { Text("⋮") }
                        DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                            if (!controller.isProfileDirectory) {
                                DropdownMenuItem(text = { Text("添加当前页全部作品到书架") }, onClick = { showMore = false; actions.onAddAllToShelfClick() })
                            }
                            DropdownMenuItem(
                                text = { Text("跳转当前URL") },
                                onClick = { showMore = false; onOpenCurrentAddress() },
                            )
                            if (!controller.isProfileDirectory) {
                                DropdownMenuItem(text = { Text("切换布局") }, onClick = { showMore = false; controller.switchLayout() })
                            }
                            if (controller.isProfileDirectory || controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                                DropdownMenuItem(
                                    text = { Text(if (controller.isProfileDirectory) "调整目录列数" else "调整网格列数") },
                                    onClick = {
                                        showMore = false
                                        columnDraft = controller.columnGrid
                                        showColumnSheet = true
                                    },
                                )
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
                    onColumnPick = {
                        columnDraft = controller.columnGrid
                        showColumnSheet = true
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showColumnSheet) {
        ColumnCountBottomSheet(
            current = columnDraft,
            description = if (controller.isProfileDirectory) "选择人物目录每行显示的列数。" else "选择作品网格每行显示的列数。",
            onDismiss = { showColumnSheet = false },
            onApply = {
                controller.selectColumnCount(it)
                showColumnSheet = false
            },
        )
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
