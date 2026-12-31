package io.legado.app.ui.book.search
import io.legado.app.ui.widget.components.dialog.AppGlassDropdownMenu

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.BookSourceType
import io.legado.app.constant.BookType
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.model.jsSource.JsProfileFilter
import io.legado.app.model.jsSource.JsProfileSortOption
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.book.info.ProfileDetailActivity
import io.legado.app.utils.GSON
import io.legado.app.domain.model.BookShelfState
import io.legado.app.model.VideoPlay
import io.legado.app.model.blockrule.BlockRuleStore
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.book.explore.compose.NewWorkRowCard
import io.legado.app.ui.widgets.work.WorkMediaKind
import io.legado.app.ui.widgets.work.gridAspectFor
import io.legado.app.ui.widgets.work.toWorkCardData
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * 新版站内搜索页。搜索请求、书源范围、历史和分页仍由 Legado 原有 SearchViewModel 处理。
 */
class ModernSourceSearchActivity : BaseComposeActivity(), SearchScopeDialog.Callback {

    private val viewModel by viewModels<SearchViewModel>()

    private var keyword by mutableStateOf("")
    private var books by mutableStateOf<List<SearchBook>>(emptyList())
    private var profiles by mutableStateOf<List<Profile>>(emptyList())
    private var history by mutableStateOf<List<SearchKeyword>>(emptyList())
    private var searching by mutableStateOf(false)
    private var hasMore by mutableStateOf(true)
    private var scopeLabel by mutableStateOf("全部书源")
    private var progressLabel by mutableStateOf("")
    private var layoutMode by mutableIntStateOf(0)
    private var sortMode by mutableIntStateOf(0)
    private var showMoreMenu by mutableStateOf(false)
    private var precisionSearch by mutableStateOf(false)
    private var singleSourceMode by mutableStateOf(false)
    private var searchSortOptions by mutableStateOf<List<JsProfileSortOption>>(emptyList())
    private var searchFilterOptions by mutableStateOf<List<JsProfileFilter>>(emptyList())
    private var selectedSearchSortKey by mutableStateOf<String?>(null)
    private var selectedSearchFilters by mutableStateOf<Map<String, String>>(emptyMap())
    private var selectedBook by mutableStateOf<SearchBook?>(null)
    private var showBookSheet by mutableStateOf(false)
    private var sheetAutoStart by mutableStateOf(false)

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        intent.getStringExtra(EXTRA_SCOPE)?.let {
            viewModel.searchScope.update(it, postValue = false, save = false)
        }
        keyword = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        singleSourceMode = intent.getBooleanExtra(EXTRA_SINGLE_SOURCE, false)
        precisionSearch = getPrefBoolean(PreferKey.precisionSearch)
        scopeLabel = viewModel.searchScope.display
        viewModel.searchSortOptionsLiveData.observe(this) { searchSortOptions = it }
        viewModel.searchFilterOptionsLiveData.observe(this) { searchFilterOptions = it }
        viewModel.searchProfilesLiveData.observe(this) { profiles = it }
        viewModel.searchBookLiveData.observe(this) { result ->
            books = BlockRuleStore.filterSearchBooks(this, result)
            hasMore = viewModel.hasMore
        }
        viewModel.isSearchLiveData.observe(this) { searching = it == true }
        viewModel.searchFinishLiveData.observe(this) { hasMore = viewModel.hasMore }
        viewModel.searchScope.stateLiveData.observe(this) {
            scopeLabel = viewModel.searchScope.display
            if (keyword.isNotBlank()) submitSearch(keyword)
        }
        viewModel.sourceRecordsLiveData.observe(this) { records ->
            val done = records.count { record ->
                record.status == io.legado.app.model.webBook.SourceSearchRecord.Status.SUCCESS ||
                    record.status == io.legado.app.model.webBook.SourceSearchRecord.Status.EMPTY ||
                    record.status == io.legado.app.model.webBook.SourceSearchRecord.Status.FAILED
            }
            val failed = records.count {
                it.status == io.legado.app.model.webBook.SourceSearchRecord.Status.FAILED
            }
            progressLabel = buildString {
                append("结果 ${books.size} · 进度 $done/${records.size}")
                if (failed > 0) append(" · 失败 $failed")
            }
        }
        lifecycleScope.launch {
            appDb.searchKeywordDao.flowByTime().conflate().catch { }.collect { history = it.take(30) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.resume()
                try {
                    awaitCancellation()
                } finally {
                    viewModel.pause()
                }
            }
        }
        if (savedInstanceState == null && keyword.isNotBlank()) {
            submitSearch(keyword)
        }
    }

    private fun submitSearch(value: String) {
        val key = value.trim()
        if (key.isBlank()) return
        keyword = key
        viewModel.saveSearchKey(key)
        viewModel.searchKey = ""
        selectedSearchSortKey = null
        selectedSearchFilters = emptyMap()
        searchSortOptions = emptyList()
        searchFilterOptions = emptyList()
        lifecycleScope.launch {
            if (singleSourceMode) viewModel.loadSearchOptions(key)
            viewModel.searchWithOptions(key, selectedSearchSortKey, selectedSearchFilters)
        }
    }

    private fun applySearchSort(sortKey: String?) {
        selectedSearchSortKey = sortKey
        if (keyword.isNotBlank()) viewModel.searchWithOptions(keyword, selectedSearchSortKey, selectedSearchFilters)
    }

    private fun applySearchFilters(filters: Map<String, String>) {
        selectedSearchFilters = filters
        if (keyword.isNotBlank()) viewModel.searchWithOptions(keyword, selectedSearchSortKey, selectedSearchFilters)
    }

    private fun loadMore() {
        if (!searching && hasMore && viewModel.searchKey.isNotBlank()) {
            viewModel.search("")
        }
    }

    override fun onSearchScopeOk(searchScope: SearchScope) {
        viewModel.searchScope.update(searchScope.toString())
    }

    private fun openScopeDialog() {
        showDialogFragment(SearchScopeDialog())
    }

    private fun openBook(book: SearchBook) {
        val resolvedOrigin = book.origin
        val source = appDb.bookSourceDao.getBookSource(resolvedOrigin)
        val isVideoSource = source?.bookSourceType == BookSourceType.video
        if ((book.type and BookType.video) != 0 || isVideoSource) {
            val playlistBooks = books
                .filter { it.origin == resolvedOrigin }
                .map { item ->
                    item.copy(
                        type = if (isVideoSource) item.type or BookType.video else item.type
                    )
                }
            val playbackBook = book.copy(
                type = if (isVideoSource) book.type or BookType.video else book.type
            )
            VideoPlay.openSearchBook(this, playbackBook, playlistBooks)
        } else {
            val playlistId = VideoPlay.registerVideoPlaylist(books, book.bookUrl, book.origin)
            startActivity<NewBookDetailActivity> {
                putExtra("name", book.name)
                putExtra("author", book.author)
                putExtra("bookUrl", book.bookUrl)
                putExtra("origin", book.origin)
                playlistId?.let { putExtra("videoPlaylistId", it) }
            }
        }
    }

    /** 长按弹窗「查看详情」：始终进详情页，视频也在详情页内再播放。 */
    private fun openBookDetail(book: SearchBook) {
        val playlistId = VideoPlay.registerVideoPlaylist(books, book.bookUrl, book.origin)
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            playlistId?.let { putExtra("videoPlaylistId", it) }
        }
    }

    private fun togglePrecision() {
        precisionSearch = !precisionSearch
        putPrefBoolean(PreferKey.precisionSearch, precisionSearch)
        if (keyword.isNotBlank()) submitSearch(keyword)
    }

    @Composable
    override fun ComposeContent() {
        ModernSourceSearchScreen(
            keyword = keyword,
            books = books,
            profiles = profiles,
            onOpenProfile = { profile ->
                startActivity<ProfileDetailActivity> {
                    putExtra(ProfileDetailActivity.EXTRA_PROFILE, GSON.toJson(profile))
                }
            },
            history = history,
            searching = searching,
            hasMore = hasMore,
            scopeLabel = scopeLabel,
            singleSourceMode = singleSourceMode,
            progressLabel = progressLabel,
            layoutMode = layoutMode,
            sortMode = sortMode,
            searchSortOptions = searchSortOptions,
            searchFilterOptions = searchFilterOptions,
            selectedSearchSortKey = selectedSearchSortKey,
            selectedSearchFilters = selectedSearchFilters,
            onSearchSortChange = ::applySearchSort,
            onSearchFiltersChange = ::applySearchFilters,
            showMoreMenu = showMoreMenu,
            precisionSearch = precisionSearch,
            onBack = { finish() },
            onKeywordChange = { keyword = it },
            onSearch = { submitSearch(keyword) },
            onHistoryClick = { submitSearch(it) },
            onClearHistory = { viewModel.clearHistory() },
            onDeleteHistory = { word -> history.firstOrNull { it.word == word }?.let { viewModel.deleteHistory(it) } },
            onScopeClick = ::openScopeDialog,
            onLayoutChange = { layoutMode = (layoutMode + 1) % 3 },
            onSortChange = { sortMode = it },
            onMoreMenu = { showMoreMenu = it },
            onPrecisionToggle = ::togglePrecision,
            onStop = { viewModel.stop(); searching = false },
            onLoadMore = ::loadMore,
            onOpenBook = { selectedBook = it; sheetAutoStart = false; showBookSheet = true },
            // 长按直接进正文/播放，点击才弹窗口。
            onLongClickBook = { selectedBook = it; sheetAutoStart = true; showBookSheet = true },
        )
        if (showBookSheet) {
            BookBottomSheet(
                show = true,
                book = selectedBook,
                shelfState = selectedBook?.let { viewModel.getBookShelfState(it) } ?: BookShelfState.NOT_IN_SHELF,
                onDismiss = { showBookSheet = false; sheetAutoStart = false },
                autoStart = sheetAutoStart,
                onAddToShelf = { viewModel.addToBookshelf(it) },
                onShowInfo = { showBookSheet = false; openBookDetail(it) },
                onStart = { book ->
                    showBookSheet = false
                    if ((book.type and io.legado.app.constant.BookType.video) != 0) {
                        openBook(book)
                    } else {
                        io.legado.app.ui.widget.components.startBookFromSheet(this, book)
                    }
                },
                enableVideoPreview = true,
            )
        }

    }

    companion object {
        private const val EXTRA_KEYWORD = "key"
        private const val EXTRA_SCOPE = "searchScope"
        private const val EXTRA_SINGLE_SOURCE = "singleSource"

        fun start(context: Context, key: String?, searchScope: String? = null) {
            context.startActivity(
                Intent(context, ModernSourceSearchActivity::class.java)
                    .putExtra(EXTRA_KEYWORD, key)
                    .putExtra(EXTRA_SCOPE, searchScope)
            )
        }

        fun start(context: Context, source: BookSource, key: String? = null) {
            context.startActivity(
                Intent(context, ModernSourceSearchActivity::class.java)
                    .putExtra(EXTRA_KEYWORD, key)
                    .putExtra(EXTRA_SCOPE, SearchScope(source).toString())
                    .putExtra(EXTRA_SINGLE_SOURCE, true)
            )
        }

        fun start(context: Context, source: BookSourcePart, key: String? = null) {
            context.startActivity(
                Intent(context, ModernSourceSearchActivity::class.java)
                    .putExtra(EXTRA_KEYWORD, key)
                    .putExtra(EXTRA_SCOPE, SearchScope(source).toString())
                    .putExtra(EXTRA_SINGLE_SOURCE, true)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernSourceSearchScreen(
    keyword: String,
    books: List<SearchBook>,
    profiles: List<Profile>,
    onOpenProfile: (Profile) -> Unit,
    history: List<SearchKeyword>,
    searching: Boolean,
    hasMore: Boolean,
    scopeLabel: String,
    singleSourceMode: Boolean,
    progressLabel: String,
    layoutMode: Int,
    sortMode: Int,
    searchSortOptions: List<JsProfileSortOption>,
    searchFilterOptions: List<JsProfileFilter>,
    selectedSearchSortKey: String?,
    selectedSearchFilters: Map<String, String>,
    onSearchSortChange: (String?) -> Unit,
    onSearchFiltersChange: (Map<String, String>) -> Unit,
    showMoreMenu: Boolean,
    precisionSearch: Boolean,
    onBack: () -> Unit,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onHistoryClick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteHistory: (String) -> Unit,
    onScopeClick: () -> Unit,
    onLayoutChange: () -> Unit,
    onSortChange: (Int) -> Unit,
    onMoreMenu: (Boolean) -> Unit,
    onPrecisionToggle: () -> Unit,
    onStop: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    onLongClickBook: (SearchBook) -> Unit,
) {
    var showSortDialog by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var historyFocused by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(keyword.isNotBlank()) }
    var selectedKind by remember { mutableStateOf<String?>(null) }
    val kindOptions = remember(books) {
        books.flatMap { book ->
            book.kind.orEmpty().split(',', '，', ';', '；', '|')
                .map(String::trim)
                .filter(String::isNotBlank)
        }.distinct().sorted()
    }
    val filteredBooks = remember(books, selectedKind, searchFilterOptions) {
        if (searchFilterOptions.isNotEmpty()) books else selectedKind?.let { selected ->
            books.filter { book ->
                book.kind.orEmpty().split(',', '，', ';', '；', '|')
                    .map(String::trim).any { it == selected }
            }
        } ?: books
    }
    val sortedBooks = remember(filteredBooks, sortMode, searchSortOptions) {
        if (searchSortOptions.isNotEmpty()) filteredBooks else when (sortMode) {
            1 -> filteredBooks.sortedBy { it.name.lowercase() }
            2 -> filteredBooks.sortedBy { it.author.lowercase() }
            3 -> filteredBooks.sortedByDescending { it.name.lowercase() }
            else -> filteredBooks
        }
    }
    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text("作品排序") },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 0.dp,
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (searchSortOptions.isNotEmpty()) {
                        TextButton(onClick = { onSearchSortChange(null); showSortDialog = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (selectedSearchSortKey == null) "✓ 网站默认" else "网站默认")
                        }
                        searchSortOptions.forEach { option ->
                            TextButton(onClick = { onSearchSortChange(option.key); showSortDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (selectedSearchSortKey == option.key) "✓ " + option.label else option.label)
                            }
                        }
                    } else {
                        listOf("默认", "标题 A-Z", "作者 A-Z", "标题 Z-A").forEachIndexed { index, label ->
                            TextButton(onClick = { onSortChange(index); showSortDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (sortMode == index) "✓ " + label else label)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) { Text("关闭") }
            },
        )
    }
    if (showFilterDialog) {
        AlertDialog(
            onDismissRequest = { showFilterDialog = false },
            title = { Text("作品筛选") },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 0.dp,
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (searchFilterOptions.isNotEmpty()) {
                        var draftFilters by remember(selectedSearchFilters) { mutableStateOf(selectedSearchFilters) }
                        searchFilterOptions.forEach { filter ->
                            val multi = filter.type.equals("multi", true) ||
                                filter.type.equals("multiSelect", true) || filter.type.equals("multiselect", true)
                            val selected = draftFilters[filter.key].orEmpty().split(',').filter(String::isNotBlank).toSet()
                            Text(filter.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            filter.values.forEach { value ->
                                val checked = value in selected || (selected.isEmpty() && (value == "所有" || value == "全部"))
                                TextButton(
                                    onClick = {
                                        if (multi) {
                                            val next = selected.toMutableSet()
                                            if (value == "所有" || value == "全部") next.clear()
                                            else if (!next.add(value)) next.remove(value)
                                            draftFilters = if (next.isEmpty()) draftFilters - filter.key
                                                else draftFilters + (filter.key to filter.values.filter { it in next }.joinToString(","))
                                        } else {
                                            val updated = if (value == "所有" || value == "全部") draftFilters - filter.key
                                                else draftFilters + (filter.key to value)
                                            onSearchFiltersChange(updated)
                                            showFilterDialog = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(if (checked) "✓ " + value else value) }
                            }
                        }
                        if (searchFilterOptions.any { it.type.equals("multi", true) || it.type.equals("multiSelect", true) || it.type.equals("multiselect", true) }) {
                            TextButton(onClick = { onSearchFiltersChange(draftFilters); showFilterDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                Text("应用筛选")
                            }
                        }
                        TextButton(onClick = { onSearchFiltersChange(emptyMap()); showFilterDialog = false }, modifier = Modifier.fillMaxWidth()) { Text("清除全部筛选") }
                    } else {
                        TextButton(onClick = { selectedKind = null; showFilterDialog = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (selectedKind == null) "✓ 全部" else "全部")
                        }
                        kindOptions.forEach { kind ->
                            TextButton(onClick = { selectedKind = kind; showFilterDialog = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (selectedKind == kind) "✓ " + kind else kind)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFilterDialog = false }) { Text("关闭") }
            },
        )
    }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                title = { Text("站内搜索") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { onMoreMenu(true) }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多搜索设置")
                        }
                        AppGlassDropdownMenu(expanded = showMoreMenu, onDismissRequest = { onMoreMenu(false) }) {
                            DropdownMenuItem(
                                text = { Text(if (precisionSearch) "关闭精准搜索" else "开启精准搜索") },
                                onClick = { onPrecisionToggle(); onMoreMenu(false) },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchInputField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier.onFocusChanged { historyFocused = it.isFocused },
                placeholder = "搜索当前书源的作品",
                onSearch = { hasSearched = true; onSearch() },
                onClear = { onKeywordChange("") },
                searchEnabled = keyword.isNotBlank() && !searching,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (singleSourceMode) {
                    Text(scopeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                } else {
                    TextButton(onClick = onScopeClick) {
                        Icon(Icons.Default.FilterList, contentDescription = null)
                        Text(scopeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (searching) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        shadowElevation = 3.dp,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                    ) {
                        IconButton(onClick = onStop, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.Stop,
                                contentDescription = "停止搜索",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
            if (progressLabel.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(progressLabel, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!hasSearched && history.isNotEmpty()) {
                SearchHistorySection(
                    words = history.map { it.word },
                    onWordClick = { hasSearched = true; onHistoryClick(it) },
                    onWordLongClick = onDeleteHistory,
                    onClearHistory = onClearHistory,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            if (hasSearched) {
                ProfileSearchSection(profiles = profiles, onOpenProfile = onOpenProfile)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${sortedBooks.size} 个结果", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.clickable { showSortDialog = true },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Default.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (searchSortOptions.isNotEmpty()) searchSortOptions.firstOrNull { it.key == selectedSearchSortKey }?.label ?: "排序"
                                else listOf("默认", "标题", "作者", "倒序")[sortMode],
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.clickable { showFilterDialog = true },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Default.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(if (searchFilterOptions.isNotEmpty()) {
                                if (selectedSearchFilters.isEmpty()) "筛选" else "已筛选"
                            } else "筛选", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        shadowElevation = 3.dp,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                    ) {
                        IconButton(onClick = onLayoutChange, modifier = Modifier.size(38.dp)) {
                            Icon(
                                when (layoutMode) {
                                    0 -> Icons.Default.GridView
                                    1 -> Icons.Default.ViewList
                                    else -> Icons.Default.Image
                                },
                                contentDescription = "切换布局：" + listOf("网格", "图文", "海报")[layoutMode],
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (sortedBooks.isEmpty() && profiles.isEmpty() && !searching) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            if (keyword.isBlank()) "输入关键词开始搜索" else if (selectedKind != null) "没有符合筛选条件的作品" else "当前搜索范围没有找到结果",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    when (layoutMode) {
                        0 -> SearchGridResults(
                            books = sortedBooks,
                            searching = searching,
                            hasMore = hasMore,
                            posterMode = false,
                            onLoadMore = onLoadMore,
                            onOpenBook = onOpenBook,
                            onLongClickBook = onLongClickBook,
                        )
                        1 -> SearchListResults(
                            books = sortedBooks,
                            searching = searching,
                            hasMore = hasMore,
                            onLoadMore = onLoadMore,
                            onOpenBook = onOpenBook,
                            onLongClickBook = onLongClickBook,
                        )
                        else -> SearchGridResults(
                            books = sortedBooks,
                            searching = searching,
                            hasMore = hasMore,
                            posterMode = true,
                            onLoadMore = onLoadMore,
                            onOpenBook = onOpenBook,
                            onLongClickBook = onLongClickBook,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchGridResults(
    books: List<SearchBook>,
    searching: Boolean,
    hasMore: Boolean,
    posterMode: Boolean,
    onLoadMore: () -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    onLongClickBook: (SearchBook) -> Unit,
) {
    val state = rememberLazyGridState()
    var requestedAt by remember { mutableIntStateOf(-1) }
    val cards = remember(books) { books.map { it.toWorkCardData() } }
    val aspect = gridAspectFor(cards, WorkMediaKind.Other)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        // 卡片自带 7dp 阴影预留，外间距收紧避免间隙叠加。
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(books, key = { index, book -> "${book.origin}_${book.bookUrl}_$index" }) { index, book ->
            NewWorkGridCard(
                book,
                cards[index],
                coverAspectOverride = if (posterMode) 2f / 3f else aspect,
                onClick = { onOpenBook(book) },
                onLongClick = { onLongClickBook(book) },
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SearchLoadMoreFooter(searching, hasMore, onLoadMore)
        }
    }
    LaunchedEffect(state, books.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (books.isNotEmpty() && last >= books.size - 4 && requestedAt != books.size) {
                    requestedAt = books.size
                    onLoadMore()
                }
            }
    }
}

@Composable
private fun SearchListResults(
    books: List<SearchBook>,
    searching: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    onLongClickBook: (SearchBook) -> Unit,
) {
    val state = rememberLazyListState()
    var requestedAt by remember { mutableIntStateOf(-1) }
    val cards = remember(books) { books.map { it.toWorkCardData() } }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(books, key = { index, book -> "${book.origin}_${book.bookUrl}_$index" }) { index, book ->
            NewWorkRowCard(book, cards[index], Modifier.fillMaxWidth(), onClick = { onOpenBook(book) }, onLongClick = { onLongClickBook(book) })
        }
        item { SearchLoadMoreFooter(searching, hasMore, onLoadMore) }
    }
    LaunchedEffect(state, books.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (books.isNotEmpty() && last >= books.size - 4 && requestedAt != books.size) {
                    requestedAt = books.size
                    onLoadMore()
                }
            }
    }
}

@Composable
private fun SearchLoadMoreFooter(searching: Boolean, hasMore: Boolean, onLoadMore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            searching -> Text("正在搜索…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            hasMore -> TextButton(onClick = onLoadMore) { Text("加载更多") }
            else -> Text("已经到底了", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
