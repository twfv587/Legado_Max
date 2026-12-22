package io.legado.app.ui.book.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.model.webBook.WebBook
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.main.homepage.HomepageContentCategory
import io.legado.app.ui.main.homepage.HomepageDiscoveryConfig
import io.legado.app.ui.main.homepage.HomepageMediaFilter
import io.legado.app.model.VideoPlay
import io.legado.app.ui.widgets.work.WorkCarousel
import io.legado.app.ui.widgets.work.toWorkCardData
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.startActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private data class GlobalSourceResult(
    val source: BookSourcePart,
    val books: List<SearchBook> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val finished: Boolean = false,
)

class GlobalSearchActivity : BaseComposeActivity() {
    private var keyword by mutableStateOf("")
    private var sources by mutableStateOf<List<BookSourcePart>>(emptyList())
    private var selectedSourceUrl by mutableStateOf("")
    private var results by mutableStateOf<List<GlobalSourceResult>>(emptyList())
    private var history by mutableStateOf<List<String>>(emptyList())
    private var searching by mutableStateOf(false)
    private var hasSearched by mutableStateOf(false)
    private var sourceMenuExpanded by mutableStateOf(false)
    private var categoryKey by mutableStateOf<String?>(null)
    private var mediaFilterKey by mutableStateOf(HomepageMediaFilter.All.key)
    private var activeMediaFilter = HomepageMediaFilter.All
    private var scopeLabel by mutableStateOf("全部分类 · 全部类型")

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        keyword = intent.getStringExtra(EXTRA_KEYWORD).orEmpty()
        categoryKey = intent.getStringExtra(EXTRA_CATEGORY_KEY)
        mediaFilterKey = intent.getStringExtra(EXTRA_MEDIA_FILTER_KEY) ?: HomepageMediaFilter.All.key
        val category = HomepageContentCategory.fromKey(categoryKey)
        activeMediaFilter = HomepageMediaFilter.fromKey(mediaFilterKey)
        scopeLabel = "${category?.title ?: "全部分类"} · ${activeMediaFilter.title}"
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                val scopedSources = appDb.bookSourceDao.allEnabledPart.filter { source ->
                    category == null || category in HomepageDiscoveryConfig.categoriesForSource(source.bookSourceUrl)
                }
                scopedSources to appDb.searchKeywordDao.all
            }
            sources = data.first
            history = data.second.sortedByDescending { it.lastUseTime }.take(12).map { it.word }
            if (keyword.isNotBlank()) runSearch()
        }
    }

    private fun runSearch(value: String = keyword) {
        val key = value.trim()
        if (key.isEmpty() || searching) return
        keyword = key
        searching = true
        hasSearched = true
        val targets = sources.filter { selectedSourceUrl.isEmpty() || it.bookSourceUrl == selectedSourceUrl }
        val precision = getPrefBoolean(PreferKey.precisionSearch)
        results = targets.map { GlobalSourceResult(it, loading = true) }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val old = appDb.searchKeywordDao.get(key)
                if (old == null) appDb.searchKeywordDao.insert(SearchKeyword(key, 1))
                else {
                    old.usage += 1
                    old.lastUseTime = System.currentTimeMillis()
                    appDb.searchKeywordDao.update(old)
                }
            }
            history = withContext(Dispatchers.IO) {
                appDb.searchKeywordDao.all.sortedByDescending { it.lastUseTime }.take(12).map { it.word }
            }
            val gate = Semaphore(4)
            targets.mapIndexed { index, part ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        try {
                            val source = withContext(Dispatchers.IO) { part.getBookSource() }
                                ?: throw IllegalStateException("书源不存在或已删除")
                            val books = withTimeout(30_000L) {
                                WebBook.searchBookAwait(
                                    source, key, 1,
                                    filter = { name, author, kind ->
                                        !precision || name.contains(key) || author.contains(key) || kind?.contains(key) == true
                                    },
                                ).filter { activeMediaFilter.matches(it) }
                            }
                            books.forEach { it.releaseHtmlData() }
                            withContext(Dispatchers.Main) {
                                results = results.toMutableList().also {
                                    if (index in it.indices) it[index] = GlobalSourceResult(part, books, finished = true)
                                }
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                results = results.toMutableList().also {
                                    if (index in it.indices) it[index] = GlobalSourceResult(
                                        part, error = e.localizedMessage ?: "搜索失败", finished = true
                                    )
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
            searching = false
        }
    }

    private fun openBook(book: SearchBook) {
        val playlistId = VideoPlay.registerVideoPlaylist(results.flatMap { it.books }, book.bookUrl, book.origin)
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            playlistId?.let { putExtra("videoPlaylistId", it) }
        }
    }

    private fun openSourceSearch(source: BookSourcePart) {
        source.getBookSource()?.let { SearchActivity.start(this, it, keyword) }
    }

    @Composable
    override fun ComposeContent() {
        GlobalSearchScreen(
            keyword, history, sources, selectedSourceUrl, results, searching, hasSearched,
            sourceMenuExpanded, scopeLabel,
            onBack = { finish() },
            onKeywordChange = { keyword = it },
            onSearch = { runSearch() },
            onHistoryClick = { keyword = it; runSearch(it) },
            onClearKeyword = { keyword = "" },
            onSourceMenu = { sourceMenuExpanded = it },
            onSelectSource = { selectedSourceUrl = it; sourceMenuExpanded = false },
            onOpenBook = ::openBook,
            onOpenSourceSearch = ::openSourceSearch,
        )
    }

    companion object {
        private const val EXTRA_KEYWORD = "global_search_keyword"
        private const val EXTRA_CATEGORY_KEY = "global_search_category"
        private const val EXTRA_MEDIA_FILTER_KEY = "global_search_media_filter"

        fun start(
            context: Context,
            keyword: String? = null,
            categoryKey: String? = null,
            mediaFilterKey: String = HomepageMediaFilter.All.key,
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

private fun HomepageMediaFilter.matches(book: SearchBook): Boolean = when (this) {
    HomepageMediaFilter.All -> true
    HomepageMediaFilter.Image -> (book.type and io.legado.app.constant.BookType.image) != 0
    HomepageMediaFilter.Video -> (book.type and io.legado.app.constant.BookType.video) != 0
    HomepageMediaFilter.Voice -> (book.type and io.legado.app.constant.BookType.audio) != 0
    HomepageMediaFilter.Other ->
        (book.type and io.legado.app.constant.BookType.image) == 0 &&
            (book.type and io.legado.app.constant.BookType.video) == 0 &&
            (book.type and io.legado.app.constant.BookType.audio) == 0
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
    onBack: () -> Unit,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onHistoryClick: (String) -> Unit,
    onClearKeyword: () -> Unit,
    onSourceMenu: (Boolean) -> Unit,
    onSelectSource: (String) -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    onOpenSourceSearch: (BookSourcePart) -> Unit,
) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("全局搜索") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("搜索作品、作者或关键词") },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (keyword.isNotEmpty()) IconButton(onClick = onClearKeyword) {
                            Icon(Icons.Default.Clear, contentDescription = "清空")
                        }
                        IconButton(onClick = onSearch, enabled = keyword.isNotBlank() && !searching) {
                            Icon(Icons.Default.Search, contentDescription = "搜索")
                        }
                    }
                },
            )
            Text(
                scopeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("搜索范围", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { onSourceMenu(true) }) {
                    Text(if (selectedSourceUrl.isEmpty()) "全部书源" else sources.firstOrNull { it.bookSourceUrl == selectedSourceUrl }?.bookSourceName ?: "选择书源")
                }
                DropdownMenu(expanded = sourceMenuExpanded, onDismissRequest = { onSourceMenu(false) }) {
                    DropdownMenuItem(text = { Text("全部书源") }, onClick = { onSelectSource("") })
                    sources.forEach { source ->
                        DropdownMenuItem(text = { Text(source.bookSourceName) }, onClick = { onSelectSource(source.bookSourceUrl) })
                    }
                }
                Spacer(Modifier.weight(1f))
                if (searching) Text("搜索中…", color = MaterialTheme.colorScheme.primary)
            }
            if (!hasSearched && history.isNotEmpty()) {
                Text("最近搜索", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                history.forEach { item ->
                    TextButton(onClick = { onHistoryClick(item) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                        Text(item)
                    }
                }
            }
            if (hasSearched) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(results, key = { it.source.bookSourceUrl }) { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(group.source.bookSourceName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        when {
                                            group.loading -> "等待搜索"
                                            group.error != null -> group.error
                                            !group.finished -> "搜索中…"
                                            group.books.isEmpty() -> "没有找到结果"
                                            else -> "找到 " + group.books.size + " 个结果"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (group.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (group.books.isNotEmpty()) {
                                    TextButton(onClick = { onOpenSourceSearch(group.source) }) { Text("全部") }
                                }
                            }
                            if (group.books.isNotEmpty()) {
                                WorkCarousel(
                                    items = group.books.map { it.toWorkCardData() },
                                    onItemClick = { card ->
                                        group.books.firstOrNull { it.bookUrl == card.id }?.let(onOpenBook)
                                    },
                                )
                            } else if (group.loading || !group.finished) {
                                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                                    Text("正在从此书源获取作品…", Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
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
