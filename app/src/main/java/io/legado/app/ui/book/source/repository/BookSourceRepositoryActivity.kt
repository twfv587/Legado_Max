package io.legado.app.ui.book.source.repository

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.legado.app.data.entities.BookSource
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.theme.initLegadoComposeTheme
import io.legado.app.ui.theme.setLegadoContent
import io.legado.app.ui.widget.components.AppPageTopBar
import io.legado.app.ui.widget.components.AppSearchBar
import io.legado.app.ui.widget.components.dialog.AppConfirmDialog
import io.legado.app.ui.widget.components.dialog.AppGlassDropdownMenu
import io.legado.app.ui.widget.components.dialog.AppGlassSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * GitHub 书源仓库：浏览、搜索、导入预览、上传与删除远程书源。
 * 页面为 Compose + 玻璃卡片，数据与缓存逻辑在 [BookSourceRepositoryStore]。
 */
class BookSourceRepositoryActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        initLegadoComposeTheme()
        super.onCreate(savedInstanceState)
        val store = BookSourceRepositoryStore(this)
        setLegadoContent {
            RepositoryScreen(store = store, onFinish = { finish() })
        }
    }
}

private enum class SortMode(val label: String) {
    NAME("名称"), SIZE("大小"), TIME("更新时间")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepositoryScreen(store: BookSourceRepositoryStore, onFinish: () -> Unit) {
    val scope = rememberCoroutineScope()
    val repositories = remember { mutableStateListOf<SourceRepository>() }
    var selectedRepo by remember { mutableStateOf<SourceRepository?>(null) }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var recursive by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(SortMode.NAME) }
    val selectedEntries = remember { mutableStateMapOf<String, RemoteEntry>() }
    val indexMap = remember { mutableStateMapOf<String, FileIndex>() }
    var localSources by remember { mutableStateOf<Map<String, BookSource>>(emptyMap()) }
    var generation by remember { mutableIntStateOf(0) }

    var showRepoEditor by remember { mutableStateOf<SourceRepository?>(null) }
    var repoEditorIsNew by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var confirmDeleteRepo by remember { mutableStateOf<SourceRepository?>(null) }
    var confirmDeleteRemote by remember { mutableStateOf(false) }
    var previewItems by remember { mutableStateOf<List<ImportPreviewItem>?>(null) }
    var previewFailures by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var previewEntries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var result by remember { mutableStateOf<BatchResult?>(null) }
    var resultTitle by remember { mutableStateOf("") }
    var resultRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showUpload by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun refreshLocal() {
        scope.launch { localSources = store.localSources() }
    }

    fun browse(path: String = currentPath, force: Boolean = false, isRefresh: Boolean = false) {
        val repo = selectedRepo ?: return
        val gen = ++generation
        if (isRefresh) refreshing = true else loading = true
        error = null
        scope.launch {
            runCatching {
                if (recursive && query.isNotBlank()) store.searchTree(repo, query)
                else store.listDirectory(repo, path, force)
            }.onSuccess {
                if (gen != generation) return@onSuccess
                entries = it
                status = if (it.isEmpty()) "当前目录没有书源文件"
                else "共 ${it.size} 个项目，点击文件查看导入预览，勾选可批量导入"
            }.onFailure {
                if (gen != generation) return@onFailure
                error = it.message ?: "读取失败"
                entries = emptyList()
            }
            if (gen == generation) {
                loading = false
                refreshing = false
            }
        }
    }

    fun selectRepo(repo: SourceRepository) {
        selectedRepo = repo
        currentPath = ""
        query = ""
        recursive = false
        selectedEntries.clear()
        store.saveRepositories(repositories, repo)
        browse(path = "")
    }

    LaunchedEffect(Unit) {
        repositories.addAll(store.loadRepositories())
        indexMap.putAll(store.loadIndex())
        refreshLocal()
        selectedRepo = store.selectedRepository(repositories)
        if (selectedRepo != null) browse(path = "")
    }

    // 递归搜索：输入停顿后查全仓库
    LaunchedEffect(query, recursive, selectedRepo) {
        if (recursive && query.isNotBlank() && selectedRepo != null) {
            delay(400)
            browse()
        }
    }

    // 后台索引当前列表文件，给出已安装/有更新标记与更新时间
    LaunchedEffect(entries, selectedRepo) {
        val repo = selectedRepo ?: return@LaunchedEffect
        val pending = entries.filter {
            !it.isDir && it.sha.isNotBlank() && it.size in 1..2_000_000 &&
                indexMap[it.sha] == null
        }.take(60)
        for (entry in pending) {
            indexMap[entry.sha] = store.indexFile(repo, entry)
        }
    }

    fun goUp() {
        if (recursive && query.isNotBlank()) {
            query = ""
            recursive = false
            browse()
        } else if (currentPath.isNotEmpty()) {
            currentPath = currentPath.substringBeforeLast('/', "")
            browse(path = currentPath)
        } else {
            onFinish()
        }
    }
    BackHandler { goUp() }

    fun openPreview(targets: List<RemoteEntry>) {
        val repo = selectedRepo ?: return
        if (targets.isEmpty() || busy) return
        busy = true
        status = "正在下载并解析 ${targets.size} 个文件……"
        scope.launch {
            val (items, failures) = store.buildPreview(repo, targets)
            busy = false
            if (items.isEmpty()) {
                resultTitle = "导入预览失败"
                result = BatchResult(failedFiles = failures)
                resultRetry = { openPreview(targets) }
            } else {
                previewEntries = targets
                previewItems = items
                previewFailures = failures
            }
            status = ""
        }
    }

    val visibleEntries = remember(entries, query, recursive, sortMode, indexMap.toMap()) {
        val filtered = if (recursive && query.isNotBlank()) entries
        else if (query.isBlank()) entries
        else entries.filter { entry ->
            entry.name.contains(query, true) || entry.path.contains(query, true) ||
                indexMap[entry.sha]?.sources?.any { it.name.contains(query, true) } == true
        }
        when (sortMode) {
            SortMode.NAME -> filtered.sortedWith(
                compareByDescending<RemoteEntry> { it.isDir }
                    .thenBy { it.name.lowercase() },
            )
            SortMode.SIZE -> filtered.sortedWith(
                compareByDescending<RemoteEntry> { it.isDir }
                    .thenByDescending { it.size },
            )
            SortMode.TIME -> filtered.sortedWith(
                compareByDescending<RemoteEntry> { it.isDir }
                    .thenByDescending { indexMap[it.sha]?.updatedAt ?: 0L },
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppPageTopBar(
            title = "书源仓库",
            subtitle = selectedRepo?.let { "${it.name} · ${it.branch} · /${it.directory}" },
            onBackClick = { goUp() },
            actions = {
                IconButton(onClick = { browse(force = true, isRefresh = true) }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
                IconButton(onClick = {
                    repoEditorIsNew = true
                    showRepoEditor = SourceRepository("", "main", "bookSources")
                }) {
                    Icon(Icons.Filled.Add, contentDescription = "添加仓库")
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    AppGlassDropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("上传本地书源") },
                            onClick = { showOverflow = false; showUpload = true },
                        )
                        DropdownMenuItem(
                            text = { Text("编辑当前仓库") },
                            onClick = {
                                showOverflow = false
                                selectedRepo?.let {
                                    repoEditorIsNew = false
                                    showRepoEditor = it
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除当前仓库配置") },
                            onClick = {
                                showOverflow = false
                                confirmDeleteRepo = selectedRepo
                            },
                        )
                    }
                }
            },
        )

        if (repositories.isEmpty()) {
            EmptyRepoCard(onAdd = {
                repoEditorIsNew = true
                showRepoEditor = SourceRepository("", "main", "bookSources")
            })
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(repositories, key = { it.key }) { repo ->
                    FilterChip(
                        selected = repo.key == selectedRepo?.key,
                        onClick = { if (!loading) selectRepo(repo) },
                        label = { Text(repo.name, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }

            AppSearchBar(
                query = query,
                onQueryChange = { query = it },
                hint = if (recursive) "搜索整个仓库的书源文件" else "搜索当前目录",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = recursive,
                    onClick = {
                        recursive = !recursive
                        if (!recursive) browse()
                    },
                    label = { Text("递归搜索全仓库") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
                SortMode.entries.forEach { mode ->
                    FilterChip(
                        selected = sortMode == mode,
                        onClick = { sortMode = mode },
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }

            if (!(recursive && query.isNotBlank())) {
                Breadcrumb(currentPath) { path ->
                    currentPath = path
                    browse(path = path)
                }
            } else {
                Text(
                    "全仓库搜索结果",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (loading || busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (status.isNotBlank()) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { browse(force = true, isRefresh = true) },
                modifier = Modifier.weight(1f),
            ) {
                when {
                    error != null -> ErrorCard(error!!) { browse(force = true) }
                    !loading && visibleEntries.isEmpty() -> EmptyDirCard {
                        browse(force = true, isRefresh = true)
                    }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(visibleEntries, key = { it.path + it.type }) { entry ->
                            EntryCard(
                                entry = entry,
                                index = indexMap[entry.sha],
                                localSources = localSources,
                                checked = selectedEntries.containsKey(entry.path),
                                enabled = !loading && !busy,
                                onCheckedChange = { checked ->
                                    if (checked) selectedEntries[entry.path] = entry
                                    else selectedEntries.remove(entry.path)
                                },
                                onClick = {
                                    if (entry.isDir) {
                                        currentPath = entry.path
                                        query = ""
                                        recursive = false
                                        browse(path = entry.path)
                                    } else {
                                        openPreview(listOf(entry))
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (selectedEntries.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .appCardSurface(RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "已选 ${selectedEntries.size} 个",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { selectedEntries.clear() }) { Text("清空") }
                    Button(
                        onClick = { openPreview(selectedEntries.values.toList()) },
                        enabled = !busy,
                    ) { Text("导入预览") }
                    Box {
                        IconButton(onClick = { showSelectionMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多操作")
                        }
                        AppGlassDropdownMenu(
                            expanded = showSelectionMenu,
                            onDismissRequest = { showSelectionMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("删除远程文件") },
                                onClick = {
                                    showSelectionMenu = false
                                    confirmDeleteRemote = true
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    showRepoEditor?.let { editing ->
        RepoEditorDialog(
            initial = editing,
            isNew = repoEditorIsNew,
            hasToken = !repoEditorIsNew && store.hasToken(editing),
            existingKeys = repositories
                .filter { repoEditorIsNew || it.key != editing.key }
                .map { it.key }.toSet(),
            onDismiss = { showRepoEditor = null },
            onSave = { repo, token, clearToken ->
                val index = repositories.indexOfFirst { it.key == editing.key }
                if (repoEditorIsNew || index < 0) repositories.add(repo)
                else repositories[index] = repo
                if (clearToken) store.clearToken(editing)
                if (token.isNotBlank()) store.saveToken(repo, token)
                showRepoEditor = null
                selectRepo(repo)
            },
        )
    }

    confirmDeleteRepo?.let { repo ->
        AppConfirmDialog(
            title = "删除仓库配置",
            text = "删除 ${repo.name} 的配置？不会删除 GitHub 上的仓库或文件。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                repositories.remove(repo)
                store.clearToken(repo)
                confirmDeleteRepo = null
                val next = repositories.firstOrNull()
                store.saveRepositories(repositories, next)
                if (next != null) selectRepo(next)
                else {
                    selectedRepo = null
                    entries = emptyList()
                }
            },
            onDismissRequest = { confirmDeleteRepo = null },
        )
    }

    if (confirmDeleteRemote) {
        val targets = selectedEntries.values.toList()
        AppConfirmDialog(
            title = "删除远程文件",
            text = "确定从 GitHub 删除以下 ${targets.size} 个文件？此操作不可撤销。\n\n" +
                targets.joinToString("\n") { it.path },
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                confirmDeleteRemote = false
                val repo = selectedRepo ?: return@AppConfirmDialog
                busy = true
                scope.launch {
                    val batch = store.deleteRemote(repo, targets)
                    busy = false
                    selectedEntries.clear()
                    resultTitle = "删除结果"
                    result = batch
                    resultRetry = null
                    browse(force = true)
                }
            },
            onDismissRequest = { confirmDeleteRemote = false },
        )
    }

    previewItems?.let { items ->
        ImportPreviewDialog(
            items = items,
            failures = previewFailures,
            onDismiss = { previewItems = null },
            onImport = { chosen ->
                previewItems = null
                busy = true
                scope.launch {
                    val count = store.importPreview(chosen)
                    busy = false
                    refreshLocal()
                    selectedEntries.clear()
                    val chosenFiles = chosen.filter { it.checked }.map { it.fileName }.distinct()
                    val skippedFiles = previewEntries.map { it.name }
                        .filter { it !in chosenFiles && previewFailures.none { f -> f.first == it } }
                    resultTitle = "导入结果"
                    result = BatchResult(
                        successFiles = chosenFiles,
                        skippedFiles = skippedFiles,
                        failedFiles = previewFailures,
                        importedCount = count,
                    )
                    val failedEntries = previewEntries.filter { entry ->
                        previewFailures.any { it.first == entry.name }
                    }
                    resultRetry = if (failedEntries.isEmpty()) null
                    else ({ openPreview(failedEntries) })
                }
            },
        )
    }

    result?.let { batch ->
        BatchResultDialog(
            title = resultTitle,
            result = batch,
            onRetry = resultRetry?.let { retry -> { result = null; retry() } },
            onDismiss = { result = null },
        )
    }

    if (showUpload) {
        val repo = selectedRepo
        if (repo == null) {
            showUpload = false
        } else {
            UploadDialog(
                store = store,
                repo = repo,
                onDismiss = { showUpload = false },
                onDone = { batch ->
                    showUpload = false
                    resultTitle = "上传结果"
                    result = batch
                    resultRetry = null
                    browse(force = true)
                },
            )
        }
    }
}

@Composable
private fun Breadcrumb(currentPath: String, onNavigate: (String) -> Unit) {
    val segments = currentPath.split('/').filter { it.isNotBlank() }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            TextButton(onClick = { onNavigate("") }) { Text("根目录") }
        }
        items(segments.indices.toList()) { index ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(
                    onClick = { onNavigate(segments.take(index + 1).joinToString("/")) },
                ) { Text(segments[index]) }
            }
        }
    }
}

@Composable
private fun EmptyRepoCard(onAdd: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.appCardSurface(RoundedCornerShape(20.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("尚未添加仓库", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "添加 GitHub 仓库后即可浏览、搜索和导入书源。公开仓库不用 Token，私有仓库或上传删除才需要。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAdd) { Text("添加仓库") }
        }
    }
}

@Composable
private fun EmptyDirCard(onRefresh: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("这里没有书源文件", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onRefresh) { Text("刷新") }
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.appCardSurface(RoundedCornerShape(20.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("读取失败", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
private fun EntryCard(
    entry: RemoteEntry,
    index: FileIndex?,
    localSources: Map<String, BookSource>,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .appCardSurface(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!entry.isDir) {
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (entry.isDir) "📁 ${entry.name}" else entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!entry.isDir) {
                val badge = installBadge(index, localSources)
                val details = buildList {
                    add(if (entry.name.endsWith(".js", true)) "JS" else "JSON")
                    if (entry.size > 0) add(formatSize(entry.size))
                    index?.let {
                        if (it.error != null) add("解析失败")
                        else {
                            add("${it.sources.size} 条书源")
                            if (it.updatedAt > 0) add(formatTime(it.updatedAt))
                        }
                    }
                    if (entry.path.contains('/')) add(entry.path.substringBeforeLast('/'))
                }
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                index?.sources?.takeIf { it.isNotEmpty() }?.let { sources ->
                    Text(
                        sources.take(3).joinToString("、") { it.name } +
                            if (sources.size > 3) " 等" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (badge != null) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        if (entry.isDir) {
            Text("›", style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun installBadge(index: FileIndex?, local: Map<String, BookSource>): String? {
    if (index == null || index.error != null || index.sources.isEmpty()) return null
    val installed = index.sources.count { local.containsKey(it.url) }
    val updates = index.sources.count {
        val existing = local[it.url]
        existing != null && existing.lastUpdateTime < it.lastUpdateTime
    }
    return when {
        updates > 0 -> "有更新 $updates 条"
        installed == index.sources.size -> "已安装"
        installed > 0 -> "已安装 $installed/${index.sources.size} 条"
        else -> "未安装"
    }
}

private fun formatSize(size: Long): String = when {
    size < 1024 -> "$size B"
    size < 1024 * 1024 -> "%.1f KB".format(size / 1024.0)
    else -> "%.1f MB".format(size / 1024.0 / 1024.0)
}

private fun formatTime(time: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(time))

@Composable
private fun GlassDialog(onDismiss: () -> Unit = {}, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        AppGlassSurface(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .padding(20.dp),
            ) { content() }
        }
    }
}

@Composable
private fun RepoEditorDialog(
    initial: SourceRepository,
    isNew: Boolean,
    hasToken: Boolean,
    existingKeys: Set<String>,
    onDismiss: () -> Unit,
    onSave: (SourceRepository, String, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var branch by remember { mutableStateOf(initial.branch) }
    var directory by remember { mutableStateOf(initial.directory) }
    var token by remember { mutableStateOf("") }
    var clearToken by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    GlassDialog(onDismiss = onDismiss) {
        Text(
            if (isNew) "添加 GitHub 仓库" else "编辑 GitHub 仓库",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("仓库 owner/name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = branch, onValueChange = { branch = it },
            label = { Text("分支") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = directory, onValueChange = { directory = it },
            label = { Text("书源目录") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = token, onValueChange = { token = it },
            label = {
                Text(
                    if (hasToken) "Token（已保存，留空不修改）"
                    else "Token（可选，私有仓库或上传删除需要）",
                )
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (hasToken) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = clearToken,
                    onCheckedChange = { clearToken = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                Text("清除已保存的 Token", style = MaterialTheme.typography.bodyMedium)
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val repo = SourceRepository(
                    name.trim(),
                    branch.trim().ifEmpty { "main" },
                    directory.trim().trim('/'),
                )
                error = when {
                    !repo.name.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) ->
                        "请输入 owner/repository 格式"
                    repo.directory.contains("..") -> "目录格式不正确"
                    repo.key in existingKeys -> "这个仓库已经添加过了"
                    else -> null
                }
                if (error == null) onSave(repo, token, clearToken)
            }) { Text("保存") }
        }
    }
}

@Composable
private fun ImportPreviewDialog(
    items: List<ImportPreviewItem>,
    failures: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onImport: (List<ImportPreviewItem>) -> Unit,
) {
    val states = remember {
        mutableStateListOf<ImportPreviewItem>().apply { addAll(items) }
    }
    GlassDialog(onDismiss = onDismiss) {
        Text("导入预览", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium)
        Text(
            "默认只勾选新增和有更新的书源，导入保留本地启用、分组与排序。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (failures.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "以下文件解析失败，不会导入：\n" +
                    failures.joinToString("\n") { "${it.first}：${it.second}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
            items(states.indices.toList()) { index ->
                val item = states[index]
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { states[index] = item.copy(checked = !item.checked) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { states[index] = item.copy(checked = it) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.source.bookSourceName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${statusLabel(item.status)} · ${item.fileName} · ${item.source.bookSourceUrl}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onImport(states.toList()) },
                enabled = states.any { it.checked },
            ) { Text("导入 ${states.count { it.checked }} 条") }
        }
    }
}

private fun statusLabel(status: ImportStatus): String = when (status) {
    ImportStatus.NEW -> "新增"
    ImportStatus.UPDATE -> "有更新"
    ImportStatus.CURRENT -> "已是最新"
    ImportStatus.DUPLICATE -> "重复（同地址多条）"
}

@Composable
private fun BatchResultDialog(
    title: String,
    result: BatchResult,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    GlassDialog(onDismiss = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            if (result.importedCount > 0) {
                Text("导入书源 ${result.importedCount} 条",
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (result.successFiles.isNotEmpty()) {
                Text(
                    "成功 ${result.successFiles.size} 个文件：\n" +
                        result.successFiles.joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (result.skippedFiles.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "跳过 ${result.skippedFiles.size} 个文件：\n" +
                        result.skippedFiles.joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (result.failedFiles.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "失败 ${result.failedFiles.size} 个文件：\n" +
                        result.failedFiles.joinToString("\n") { "${it.first}：${it.second}" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (onRetry != null) {
                OutlinedButton(onClick = onRetry) { Text("重试失败项") }
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = onDismiss) { Text("知道了") }
        }
    }
}

@Composable
private fun UploadDialog(
    store: BookSourceRepositoryStore,
    repo: SourceRepository,
    onDismiss: () -> Unit,
    onDone: (BatchResult) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var sources by remember { mutableStateOf<List<BookSource>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<String?>(null) }
    var enabledOnly by remember { mutableStateOf(false) }
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    var targetDir by remember { mutableStateOf("Uploaded") }
    var stage by remember { mutableStateOf(0) } // 0 选择 1 预览确认 2 冲突处理
    var conflicts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        sources = store.localSources().values.sortedBy { it.bookSourceName.lowercase() }
        loading = false
    }
    val groups = remember(sources) {
        sources.flatMap { it.bookSourceGroup.orEmpty().split(',') }
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val visible = sources.filter { source ->
        (query.isBlank() || source.bookSourceName.contains(query, true) ||
            source.bookSourceUrl.contains(query, true)) &&
            (group == null || source.bookSourceGroup.orEmpty()
                .split(',').map { it.trim() }.contains(group)) &&
            (!enabledOnly || source.enabled)
    }
    val selected = sources.filter { checked[it.bookSourceUrl] == true }
    val names = remember(selected) { store.assignUploadNames(selected) }

    fun startUpload(overwrite: Set<String>) {
        busy = true
        scope.launch {
            val batch = store.uploadSources(repo, selected, targetDir, overwrite, conflicts)
            busy = false
            onDone(batch)
        }
    }

    GlassDialog(onDismiss = onDismiss) {
        Text("上传本地书源", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium)
        when (stage) {
            0 -> {
                Spacer(Modifier.height(8.dp))
                AppSearchBar(query = query, onQueryChange = { query = it }, hint = "搜索书源")
                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = enabledOnly,
                        onClick = { enabledOnly = !enabledOnly },
                        label = { Text("只看启用") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
                if (groups.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = group == null,
                                onClick = { group = null },
                                label = { Text("全部分组") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            )
                        }
                        items(groups) { item ->
                            FilterChip(
                                selected = group == item,
                                onClick = { group = if (group == item) null else item },
                                label = { Text(item) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            )
                        }
                    }
                }
                if (loading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(visible, key = { it.bookSourceUrl }) { source ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable {
                                        checked[source.bookSourceUrl] =
                                            checked[source.bookSourceUrl] != true
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked[source.bookSourceUrl] == true,
                                    onCheckedChange = { checked[source.bookSourceUrl] = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.primary,
                                    ),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        source.bookSourceName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(
                                            source.bookSourceGroup?.takeIf { it.isNotBlank() },
                                            if (source.enabled) "已启用" else "已禁用",
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { stage = 1 },
                        enabled = selected.isNotEmpty(),
                    ) { Text("预览 ${selected.size} 条") }
                }
            }
            1 -> {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = targetDir, onValueChange = { targetDir = it },
                    label = { Text("目标目录（仓库书源目录下）") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "将上传到 ${repo.name}/${repo.directory}/${targetDir.trim('/')}，文件名如下。" +
                        "上传内容会自动去掉 Cookie、Authorization 等敏感信息。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    selected.forEach { source ->
                        Text(
                            "${names[source.bookSourceUrl]}（${source.bookSourceName}）",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { stage = 0 }, enabled = !busy) { Text("返回") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (!store.hasToken(repo)) {
                                error = "上传需要 Token，请先编辑仓库填写有 Contents 读写权限的 Token"
                                return@Button
                            }
                            busy = true
                            scope.launch {
                                conflicts = store.checkUploadConflicts(repo, selected, targetDir)
                                busy = false
                                if (conflicts.isEmpty()) startUpload(emptySet())
                                else stage = 2
                            }
                        },
                        enabled = !busy,
                    ) { Text(if (busy) "处理中…" else "确认上传") }
                }
            }
            else -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    "以下 ${conflicts.size} 个远程文件已存在：\n" +
                        conflicts.keys.joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { startUpload(conflicts.keys.toSet()) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("全部覆盖更新") }
                    OutlinedButton(
                        onClick = { startUpload(emptySet()) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("跳过已存在的，只上传新的") }
                    TextButton(onClick = { stage = 1 }, enabled = !busy) { Text("返回") }
                }
            }
        }
    }
}
