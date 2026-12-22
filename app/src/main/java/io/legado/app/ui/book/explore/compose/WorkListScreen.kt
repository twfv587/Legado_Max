package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.ui.widget.components.AppPageTopBar
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.BlockProgressChip
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.ui.widget.components.EmptyContent
import io.legado.app.ui.widget.components.LoadMoreFooter
import io.legado.app.ui.widget.components.navigationBarBottomInset
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.WorkGridCard
import io.legado.app.ui.widgets.work.WorkListCard
import io.legado.app.ui.widgets.work.WorkMediaKind
import io.legado.app.ui.widgets.work.WorkTextCard
import io.legado.app.ui.widgets.work.gridAspectFor
import io.legado.app.ui.widgets.work.toWorkCardData
import kotlinx.coroutines.flow.distinctUntilChanged

/** 全新作品列表内容区：只复用书源请求和分页状态，列表 UI 与旧实现完全分离。 */
@Composable
fun WorkListContent(
    controller: ExploreShowController,
    onOpenBook: (SearchBook) -> Unit,
    onBookLongClick: (SearchBook) -> Unit,
    onShowBlockRuleClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    bottomPaddingPx: Int = 0,
    showToolbar: Boolean = true,
    showBlockProgress: Boolean = true,
) {
    var sortMode by remember { mutableIntStateOf(0) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showFilterInfo by remember { mutableStateOf(false) }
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
        if (showToolbar) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showFilterInfo = true }) {
                    Icon(Icons.Default.FilterList, contentDescription = null)
                    Text("筛选")
                }
                Box {
                    TextButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.Default.Sort, contentDescription = null)
                        Text(when (sortMode) { 1 -> "标题"; 2 -> "作者"; 3 -> "标题倒序"; else -> "排序" })
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        listOf("默认顺序", "标题 A-Z", "作者 A-Z", "标题 Z-A").forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                sortMode = index
                                showSortMenu = false
                            })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { controller.switchLayout() }) {
                    val label = when (controller.layoutMode) {
                        EXPLORE_LAYOUT_GRID -> "网格"
                        EXPLORE_LAYOUT_TEXT -> "文字"
                        else -> "图文"
                    }
                    Icon(
                        when (controller.layoutMode) {
                            EXPLORE_LAYOUT_GRID -> Icons.Default.GridView
                            EXPLORE_LAYOUT_TEXT -> Icons.Default.TextFields
                            else -> Icons.Default.ViewList
                        },
                        contentDescription = null,
                    )
                    Text(label)
                }
                if (controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                    TextButton(onClick = {
                        controller.selectColumnCount(if (controller.columnGrid >= 5) 2 else controller.columnGrid + 1)
                    }) { Text("${controller.columnGrid}列") }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            when (controller.layoutMode) {
                EXPLORE_LAYOUT_GRID -> WorkGridContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset)
                EXPLORE_LAYOUT_TEXT -> WorkRowsContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset, textOnly = true)
                else -> WorkRowsContent(controller, sortedBooks, cards, onOpenBook, onBookLongClick, bottomInset, textOnly = false)
            }
            if (controller.books.isEmpty() && !controller.footer.isLoading && !controller.footer.isError) {
                EmptyContent()
            }
            if (showBlockProgress && controller.showBlockProgress && controller.blockedCount > 0) {
                BlockProgressChip(
                    blockedCount = controller.blockedCount,
                    onClick = onShowBlockRuleClick,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
    }

    if (showFilterInfo) {
        AlertDialog(
            onDismissRequest = { showFilterInfo = false },
            title = { Text("筛选功能") },
            text = { Text("动态筛选控件将在后续接入新版书源能力接口后，根据书源声明自动生成。当前先保留入口，不做本地假筛选。") },
            confirmButton = { TextButton(onClick = { showFilterInfo = false }) { Text("知道了") } },
        )
    }
}

@Composable
private fun WorkRowsContent(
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
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(if (textOnly) 8.dp else 4.dp),
    ) {
        if (controller.topFooter.visible) {
            item(key = "work_top_footer") {
                LoadMoreFooter(controller.topFooter.isLoading, controller.topFooter.hasMore, controller.topFooter.message, controller.topFooter.isError)
            }
        }
        itemsIndexed(books, key = { index, book -> "${book.origin}_${book.bookUrl}_$index" }) { index, book ->
            if (textOnly) {
                WorkTextCard(cards[index], Modifier.fillMaxWidth(), onClick = { onOpenBook(book) }, onLongClick = { onBookLongClick(book) })
            } else {
                WorkListCard(cards[index], Modifier.fillMaxWidth(), onClick = { onOpenBook(book) }, onLongClick = { onBookLongClick(book) })
            }
        }
        if (!empty) {
            item(key = "work_bottom_footer") {
                LoadMoreFooter(
                    controller.footer.isLoading,
                    controller.footer.hasMore,
                    controller.footer.message,
                    controller.footer.isError,
                    onClick = { controller.requestLoadNext(forceLoad = true) },
                )
            }
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow {
            val info = state.layoutInfo
            listOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.lastOrNull()?.index ?: 0, info.totalItemsCount)
        }.distinctUntilChanged().collect { value ->
            controller.reportViewport(value[0], value[1], value[2], value[3])
        }
    }
    WorkListScrollEffect(controller) { index, offset ->
        val maxIndex = (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
        state.scrollToItem(index.coerceIn(0, maxIndex), offset)
    }
}

@Composable
private fun WorkGridContent(
    controller: ExploreShowController,
    books: List<SearchBook>,
    cards: List<WorkCardData>,
    onOpenBook: (SearchBook) -> Unit,
    onBookLongClick: (SearchBook) -> Unit,
    bottomInset: Dp,
) {
    val state = rememberLazyGridState()
    val empty = books.isEmpty() && !controller.footer.isLoading && !controller.footer.isError
    val aspect = gridAspectFor(cards, WorkMediaKind.Other)
    LazyVerticalGrid(
        columns = GridCells.Fixed(controller.columnGrid.coerceIn(1, 8)),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 10.dp, top = 10.dp, end = 10.dp, bottom = bottomInset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (controller.topFooter.visible) {
            item(key = "grid_top_footer", span = { GridItemSpan(maxLineSpan) }) {
                LoadMoreFooter(controller.topFooter.isLoading, controller.topFooter.hasMore, controller.topFooter.message, controller.topFooter.isError)
            }
        }
        itemsIndexed(books, key = { index, book -> "${book.origin}_${book.bookUrl}_$index" }) { index, book ->
            WorkGridCard(cards[index], aspectRatio = aspect, onClick = { onOpenBook(book) }, onLongClick = { onBookLongClick(book) })
        }
        if (!empty) {
            item(key = "grid_bottom_footer", span = { GridItemSpan(maxLineSpan) }) {
                LoadMoreFooter(
                    controller.footer.isLoading,
                    controller.footer.hasMore,
                    controller.footer.message,
                    controller.footer.isError,
                    onClick = { controller.requestLoadNext(forceLoad = true) },
                )
            }
        }
    }
    LaunchedEffect(controller) {
        snapshotFlow {
            val info = state.layoutInfo
            listOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.lastOrNull()?.index ?: 0, info.totalItemsCount)
        }.distinctUntilChanged().collect { value ->
            controller.reportViewport(value[0], value[1], value[2], value[3])
        }
    }
    WorkListScrollEffect(controller) { index, offset ->
        val maxIndex = (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
        state.scrollToItem(index.coerceIn(0, maxIndex), offset)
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
fun WorkListScreen(controller: ExploreShowController, actions: ExploreShowActions, sourceName: String) {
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
                TextButton(onClick = { actions.onPagePick(controller.currentPage) { controller.skipPageTo(it) } }) {
                    Text("第${controller.currentPage}页")
                }
                IconButton(onClick = { controller.refreshCurrent() }) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                Box {
                    IconButton(onClick = { showMore = true }) { Text("⋮") }
                    DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                        DropdownMenuItem(text = { Text("添加当前页全部作品到书架") }, onClick = { showMore = false; actions.onAddAllToShelfClick() })
                        DropdownMenuItem(text = { Text("切换布局") }, onClick = { showMore = false; controller.switchLayout() })
                        if (controller.layoutMode == EXPLORE_LAYOUT_GRID) {
                            DropdownMenuItem(text = { Text("调整网格列数") }, onClick = {
                                showMore = false
                                actions.onColumnPick(controller.columnGrid) { controller.selectColumnCount(it) }
                            })
                        }
                        DropdownMenuItem(text = { Text("屏蔽规则") }, onClick = { showMore = false; actions.onShowBlockRuleClick() })
                    }
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (controller.kinds.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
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
