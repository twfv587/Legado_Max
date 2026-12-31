package io.legado.app.ui.book.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.PreferKey
import io.legado.app.constant.BookSourceType
import io.legado.app.constant.BookType
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.model.webBook.WebBook
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.isJsSource
import io.legado.app.ui.book.info.ProfileDetailActivity
import io.legado.app.utils.GSON
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.model.VideoPlay
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.widgets.work.toWorkCardData
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.lib.theme.accentColor
import io.legado.app.ui.theme.GradientBackground
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.startActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private data class GlobalSourceResult(
    val source: BookSourcePart,
    val books: List<SearchBook> = emptyList(),
    val profiles: List<Profile> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val finished: Boolean = false,
)

class GlobalSearchActivity : BaseComposeActivity() {
    private var keyword by mutableStateOf("")
    private var sources by mutableStateOf<List<BookSourcePart>>(emptyList())
    private var selectedSourceUrl by mutableStateOf("")
    private var selectedScopeMode by mutableStateOf("all")
    private var selectedSourceType by mutableIntStateOf(BookSourceType.default)
    private var selectedGroup by mutableStateOf("")
    private var sourceGroups by mutableStateOf<List<String>>(emptyList())
    private var precisionSearch by mutableStateOf(false)
    private var results by mutableStateOf<List<GlobalSourceResult>>(emptyList())
    private var history by mutableStateOf<List<String>>(emptyList())
    private var searching by mutableStateOf(false)
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var hasSearched by mutableStateOf(false)
    private var sourceMenuExpanded by mutableStateOf(false)
    private var historyFocused by mutableStateOf(false)
    private var categoryKey by mutableStateOf<String?>(null)
    private var mediaFilterKey by mutableStateOf("all")
    private var selectedBook by mutableStateOf<SearchBook?>(null)
    private var showBookSheet by mutableStateOf(false)
    private var sheetAutoStart by mutableStateOf(false)
    private var scopeLabel by mutableStateOf("全部分类 · 全部类型")

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        keyword = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        categoryKey = intent.getStringExtra(EXTRA_CATEGORY_KEY)
        mediaFilterKey = intent.getStringExtra(EXTRA_MEDIA_FILTER_KEY) ?: "all"
        // 全局搜索独立于已移除的新版首页分类配置；保留类型筛选参数的兼容入口。
        scopeLabel = "全部书源 · ${mediaFilterTitle(mediaFilterKey)}"
        precisionSearch = getPrefBoolean(PreferKey.precisionSearch)
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                Triple(appDb.bookSourceDao.allEnabledPart, appDb.searchKeywordDao.all, appDb.bookSourceDao.allEnabledGroups())
            }
            sources = data.first
            history = data.second.sortedByDescending { it.lastUseTime }.take(30).map { it.word }
            sourceGroups = data.third
            if (keyword.isNotBlank()) runSearch()
        }
    }

    private fun runSearch(value: String = keyword) {
        val key = value.trim()
        if (key.isEmpty()) return

        // 新搜索优先：取消上一轮，避免旧请求继续占用资源或覆盖新结果。
        searchJob?.cancel()
        val generation = ++searchGeneration
        keyword = key
        searching = true
        hasSearched = true
        val targets = sources.filter { part ->
            when (selectedScopeMode) {
                "source" -> part.bookSourceUrl == selectedSourceUrl
                "type" -> part.bookSourceType == selectedSourceType
                "group" -> part.bookSourceGroup.orEmpty().split(Regex("[,，;；、]")).map(String::trim).contains(selectedGroup)
                else -> true
            }
        }
        val precision = precisionSearch
        val filterKey = mediaFilterKey
        results = targets.map { GlobalSourceResult(it, loading = true) }
        searchJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val old = appDb.searchKeywordDao.get(key)
                    if (old == null) appDb.searchKeywordDao.insert(SearchKeyword(key, 1))
                    else {
                        old.usage += 1
                        old.lastUseTime = System.currentTimeMillis()
                        appDb.searchKeywordDao.update(old)
                    }
                }
                if (generation != searchGeneration) return@launch
                history = withContext(Dispatchers.IO) {
                    appDb.searchKeywordDao.all.sortedByDescending { it.lastUseTime }.take(30).map { it.word }
                }
                val gate = Semaphore(4)
                targets.mapIndexed { index, part ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            try {
                                val source = withContext(Dispatchers.IO) { part.getBookSource() }
                                    ?: throw IllegalStateException("书源不存在或已删除")
                                // 人物搜索与作品并行；未声明 profileSearch 的源不调用，
                                // 失败/超时只丢人物，不影响作品结果。
                                val profilesDeferred = async {
                                    if (!source.isJsSource()) emptyList()
                                    else runCatching {
                                        withTimeout(20_000L) {
                                            JsSourceBook.searchProfilesAwait(source, key, 1)
                                        }
                                    }.getOrDefault(emptyList())
                                }
                                val books = withTimeout(30_000L) {
                                    WebBook.searchBookAwait(
                                        source, key, 1,
                                        filter = { name, author, kind ->
                                            !precision || name.contains(key) || author.contains(key) || kind?.contains(key) == true
                                        },
                                    ).filter { filterKey.matches(it) }
                                }
                                books.forEach { it.releaseHtmlData() }
                                val profiles = profilesDeferred.await()
                                withContext(Dispatchers.Main) {
                                    if (generation == searchGeneration) {
                                        results = results.toMutableList().also {
                                            if (index in it.indices) it[index] = GlobalSourceResult(
                                                part, books, profiles = profiles, finished = true
                                            )
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    if (generation == searchGeneration) {
                                        results = results.toMutableList().also {
                                            if (index in it.indices) it[index] = GlobalSourceResult(
                                                part, error = e.localizedMessage ?: "搜索失败", finished = true
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == searchGeneration) {
                    // 历史记录或调度环节异常时，也不能让搜索按钮永久处于忙碌状态。
                    android.util.Log.e("GlobalSearch", "Global search failed", e)
                }
            } finally {
                if (generation == searchGeneration) {
                    searching = false
                    searchJob = null
                }
            }
        }
    }
    private fun openBook(book: SearchBook) {
        val resolvedOrigin = book.origin
        val source = appDb.bookSourceDao.getBookSource(resolvedOrigin)
        val isVideoSource = source?.bookSourceType == BookSourceType.video
        if ((book.type and BookType.video) != 0 || isVideoSource) {
            // 全局搜索可能混合多个书源，只把当前视频书源的结果加入播放队列。
            val playlistBooks = results.flatMap { it.books }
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
            val playlistId = VideoPlay.registerVideoPlaylist(
                results.flatMap { it.books }, book.bookUrl, book.origin
            )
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
        val playlistId = VideoPlay.registerVideoPlaylist(
            results.flatMap { it.books }, book.bookUrl, book.origin
        )
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            playlistId?.let { putExtra("videoPlaylistId", it) }
        }
    }

    private fun openSourceSearch(source: BookSourcePart) {
        source.getBookSource()?.let { ModernSourceSearchActivity.start(this, it, keyword) }
    }

    @Composable
    override fun ComposeContent() {
        GlobalSearchScreen(
            keyword, history, sources, selectedSourceUrl, results, searching, hasSearched,
            sourceMenuExpanded, scopeLabel, selectedScopeMode, selectedSourceType, selectedGroup,
            sourceGroups, precisionSearch, historyFocused,
            onBack = { finish() },
            onKeywordChange = { keyword = it },
            onSearch = { runSearch() },
            onHistoryClick = { keyword = it; runSearch(it) },
            onClearKeyword = { keyword = "" },
            onSourceMenu = { sourceMenuExpanded = it },
            onSelectScope = { mode, value ->
                selectedScopeMode = mode
                when (mode) {
                    "source" -> selectedSourceUrl = value
                    "type" -> selectedSourceType = value.toIntOrNull() ?: BookSourceType.default
                    "group" -> selectedGroup = value
                }
                sourceMenuExpanded = false
            },
            onPrecisionToggle = {
                precisionSearch = !precisionSearch
                putPrefBoolean(PreferKey.precisionSearch, precisionSearch)
            },
            onHistoryFocus = { historyFocused = it },
            onClearHistory = {
                lifecycleScope.launch(Dispatchers.IO) { appDb.searchKeywordDao.deleteAll() }
                history = emptyList()
            },
            onDeleteHistory = { word ->
                history = history - word
                lifecycleScope.launch(Dispatchers.IO) {
                    appDb.searchKeywordDao.get(word)?.let { appDb.searchKeywordDao.delete(it) }
                }
            },
            onOpenBook = { selectedBook = it; sheetAutoStart = false; showBookSheet = true },
            onOpenProfile = { profile ->
                startActivity<ProfileDetailActivity> {
                    putExtra(ProfileDetailActivity.EXTRA_PROFILE, GSON.toJson(profile))
                }
            },
            onOpenSourceSearch = ::openSourceSearch,
            // 长按直接进正文/播放，点击才弹窗口。
            onLongClickBook = { selectedBook = it; sheetAutoStart = true; showBookSheet = true },
        )
        if (showBookSheet) {
            BookBottomSheet(
                show = true,
                book = selectedBook,
                shelfState = selectedBook?.let { BookshelfMatcher.getState(it.name, it.author, it.bookUrl) } ?: BookShelfState.NOT_IN_SHELF,
                onDismiss = { showBookSheet = false; sheetAutoStart = false },
                autoStart = sheetAutoStart,
                onAddToShelf = { book -> lifecycleScope.launch(Dispatchers.IO) { appDb.bookDao.insert(book.toBook()) } },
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
        private const val EXTRA_KEYWORD = "global_search_keyword"
        private const val EXTRA_CATEGORY_KEY = "global_search_category"
        private const val EXTRA_MEDIA_FILTER_KEY = "global_search_media_filter"

        fun start(
            context: Context,
            keyword: String? = null,
            categoryKey: String? = null,
            mediaFilterKey: String = "all",
        ) {
            context.startActivity(
                Intent(context, GlobalSearchActivity::class.java)
                    .putExtra(EXTRA_KEYWORD, keyword)
                    .putExtra(EXTRA_CATEGORY_KEY, categoryKey)
                    .putExtra(EXTRA_MEDIA_FILTER_KEY, mediaFilterKey),
            )
        }
    }
}

private fun mediaFilterTitle(key: String): String = when (key.lowercase()) {
    "image" -> "图片"
    "video" -> "视频"
    "voice", "audio" -> "音频"
    "other" -> "其他"
    else -> "全部类型"
}

private fun String.matches(book: SearchBook): Boolean = when (lowercase()) {
    "image" -> (book.type and io.legado.app.constant.BookType.image) != 0
    "video" -> (book.type and io.legado.app.constant.BookType.video) != 0
    "voice", "audio" -> (book.type and io.legado.app.constant.BookType.audio) != 0
    "other" ->
        (book.type and io.legado.app.constant.BookType.image) == 0 &&
            (book.type and io.legado.app.constant.BookType.video) == 0 &&
            (book.type and io.legado.app.constant.BookType.audio) == 0
    else -> true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlobalSearchScreen(
    keyword: String,
    history: List<String>,
    sources: List<BookSourcePart>,
    selectedSourceUrl: String,
    results: List<GlobalSourceResult>,
    searching: Boolean,
    hasSearched: Boolean,
    sourceMenuExpanded: Boolean,
    scopeLabel: String,
    selectedScopeMode: String,
    selectedSourceType: Int,
    selectedGroup: String,
    sourceGroups: List<String>,
    precisionSearch: Boolean,
    historyFocused: Boolean,
    onBack: () -> Unit,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onHistoryClick: (String) -> Unit,
    onClearKeyword: () -> Unit,
    onSourceMenu: (Boolean) -> Unit,
    onSelectScope: (String, String) -> Unit,
    onPrecisionToggle: () -> Unit,
    onHistoryFocus: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteHistory: (String) -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    onOpenProfile: (Profile) -> Unit,
    onOpenSourceSearch: (BookSourcePart) -> Unit,
    onLongClickBook: (SearchBook) -> Unit,
) {
    val typeOptions = listOf(
        BookSourceType.default to "文本书源",
        BookSourceType.audio to "音频书源",
        BookSourceType.image to "图片/漫画书源",
        BookSourceType.file to "文件书源",
        BookSourceType.video to "视频书源",
    )
    val scopeTitle = when (selectedScopeMode) {
        "source" -> sources.firstOrNull { it.bookSourceUrl == selectedSourceUrl }?.bookSourceName ?: "单个书源"
        "type" -> typeOptions.firstOrNull { it.first == selectedSourceType }?.second ?: "书源分类"
        "group" -> selectedGroup.ifBlank { "书源分组" }
        else -> "全部书源"
    }
    Scaffold(containerColor = Color.Transparent, topBar = {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
            title = { Text("全局搜索") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                Box(
                    modifier = Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (precisionSearch) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                        .clickable(onClick = onPrecisionToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.GpsFixed,
                        contentDescription = if (precisionSearch) "精确搜索：开" else "精确搜索",
                        tint = if (precisionSearch) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SearchInputField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier.onFocusChanged { onHistoryFocus(it.isFocused) },
                placeholder = "搜索作品、作者或关键词",
                onSearch = onSearch,
                onClear = onClearKeyword,
                searchEnabled = keyword.isNotBlank() && !searching,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("搜索范围", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(8.dp))
                Box {
                    Surface(
                        modifier = Modifier.clickable { onSourceMenu(true) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            scopeTitle,
                            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    if (sourceMenuExpanded) {
                        ModalBottomSheet(
                            onDismissRequest = { onSourceMenu(false) },
                            containerColor = Color.Transparent,
                            dragHandle = null,
                            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                        ) {
                            val scopeContext = LocalContext.current
                            val scopeGlow = remember(scopeContext) {
                                GradientBackground.config(scopeContext, scopeContext.accentColor)
                            }
                            Box(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.55f),
                                        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                    )
                            ) {
                                if (scopeGlow != null) {
                                    Canvas(Modifier.matchParentSize()) {
                                        val radius = maxOf(size.width, size.height) * scopeGlow.range / 100f
                                        if (scopeGlow.mode == 1) {
                                            scopeGlow.balls.forEach { ball ->
                                                val (fx, fy) = GradientBackground.ballCenter(ball.position)
                                                val a = scopeGlow.intensity / 100f * ball.intensity / 100f * 0.55f
                                                drawRect(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(Color(ball.color).copy(alpha = a), Color.Transparent),
                                                        center = Offset(size.width * fx, size.height * fy),
                                                        radius = (radius * ball.size / 60f).coerceAtLeast(1f),
                                                    )
                                                )
                                            }
                                        } else {
                                            val alpha = scopeGlow.intensity / 100f * 0.45f
                                            val color = Color(scopeGlow.glowColor).copy(alpha = alpha)
                                            fun halo(cx: Float, cy: Float, c: Color) {
                                                drawRect(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(c, Color.Transparent),
                                                        center = Offset(cx, cy),
                                                        radius = radius,
                                                    )
                                                )
                                            }
                                            when (scopeGlow.position) {
                                                0 -> halo(size.width * 0.15f, size.height * 0.08f, color)
                                                1 -> halo(size.width * 0.88f, size.height * 0.10f, color)
                                                2 -> halo(size.width * 0.5f, size.height * 0.28f, color)
                                                else -> {
                                                    halo(size.width * 0.12f, size.height * 0.06f, color)
                                                    halo(size.width * 0.92f, size.height * 0.32f, color.copy(alpha = alpha * 0.7f))
                                                }
                                            }
                                        }
                                    }
                                }
                            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier.width(36.dp).height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                    )
                                }
                                Text("搜索范围", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item { ScopeOptionRow("全部书源", selectedScopeMode == "all") { onSelectScope("all", "") } }
                                    item { Text("按分类", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
                                    items(typeOptions) { (type, label) ->
                                        ScopeOptionRow(label, selectedScopeMode == "type" && selectedSourceType == type) { onSelectScope("type", type.toString()) }
                                    }
                                    if (sourceGroups.isNotEmpty()) {
                                        item { Text("按分组", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
                                        items(sourceGroups) { group ->
                                            ScopeOptionRow(group, selectedScopeMode == "group" && selectedGroup == group) { onSelectScope("group", group) }
                                        }
                                    }
                                    item { Text("按书源", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
                                    items(sources, key = { it.bookSourceUrl }) { source ->
                                        ScopeOptionRow(source.bookSourceName, selectedScopeMode == "source" && selectedSourceUrl == source.bookSourceUrl) { onSelectScope("source", source.bookSourceUrl) }
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (searching) Text("搜索中…", color = MaterialTheme.colorScheme.primary)
            }
            if (!hasSearched && history.isNotEmpty()) {
                SearchHistorySection(
                    words = history,
                    onWordClick = onHistoryClick,
                    onWordLongClick = onDeleteHistory,
                    onClearHistory = onClearHistory,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            if (hasSearched) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(results, key = { it.source.bookSourceUrl }) { group ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(group.source.bookSourceName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            when {
                                                group.loading -> "等待搜索"
                                                group.error != null -> group.error
                                                !group.finished -> "搜索中…"
                                                group.books.isEmpty() && group.profiles.isEmpty() -> "没有找到结果"
                                                else -> "找到 " + group.books.size + " 个结果" +
                                                    if (group.profiles.isNotEmpty()) " · " + group.profiles.size + " 位人物" else ""
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (group.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (group.books.isNotEmpty() || group.profiles.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier.size(36.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                                                .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                                                .clickable { onOpenSourceSearch(group.source) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = "查看全部",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                }
                                if (group.profiles.isNotEmpty()) {
                                    ProfileSearchSection(
                                        profiles = group.profiles,
                                        onOpenProfile = onOpenProfile,
                                        showSourceLabel = false,
                                    )
                                }
                                if (group.books.isNotEmpty()) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 2.dp),
                                        // 卡片自带 7dp 阴影预留，外间距收紧避免间隙叠加。
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        items(group.books, key = { "${it.origin}_${it.bookUrl}" }) { book ->
                                            NewWorkGridCard(
                                                book = book,
                                                data = book.toWorkCardData(),
                                                modifier = Modifier.width(162.dp),
                                                onClick = { onOpenBook(book) },
                                                onLongClick = { onLongClickBook(book) },
                                            )
                                        }
                                    }
                                } else if (group.loading || !group.finished) {
                                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                                        Text("正在从此书源获取作品…", Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    if (results.isEmpty()) item {
                        Text("没有可用的启用书源", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else Color.White.copy(alpha = 0.55f),
        ),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}
