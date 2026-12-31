package io.legado.app.ui.book.info

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pages
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.JsProfileFilter
import io.legado.app.model.jsSource.JsProfileSortOption
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isVideo
import io.legado.app.help.glide.CoverLoader
import io.legado.app.ui.book.explore.compose.UnifiedListControlBar
import io.legado.app.ui.book.explore.compose.UnifiedListFilterSheet
import io.legado.app.ui.book.explore.compose.UnifiedColumnCountSheet
import io.legado.app.ui.book.explore.compose.UnifiedListState
import io.legado.app.ui.book.explore.compose.UnifiedWorkCard
import io.legado.app.ui.book.explore.compose.UnifiedWorkLayout
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.ui.widgets.work.resolveWorkCoverUrl
import io.legado.app.ui.widgets.work.toWorkCardData
import io.legado.app.ui.theme.ThemeGlassSurface
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.theme.rememberIsBlackGoldTheme
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged

/** Hentai-Park-inspired information hierarchy, rendered with Legado's Material 3 theme. */
@Composable
internal fun DetailPagesScreen(
    book: Book,
    author: String,
    chapters: List<BookChapter>,
    authorWorks: List<SearchBook>,
    authorWorksLoading: Boolean,
    authorWorksError: String?,
    onRead: () -> Unit,
    onOpenToc: () -> Unit,
    onShelf: () -> Unit,
    inBookshelf: Boolean,
    onDownload: () -> Unit,
    onMore: () -> Unit,
    onRefresh: () -> Unit,
    onLoadAuthorWorks: (String) -> Unit,
    onOpenWork: (SearchBook) -> Unit,
    onSearchAuthor: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenProfile: (String) -> Boolean,
    coverRevision: Int = 0,
    modifier: Modifier = Modifier,
    onOpenChapter: (BookChapter) -> Unit = {},
) {
    var showAuthorProfile by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
    var profileName by rememberSaveable(book.bookUrl) { mutableStateOf("") }
    BackHandler(enabled = showAuthorProfile) { showAuthorProfile = false }
    val openProfileOrFallback: (String) -> Unit = { name ->
        if (!onOpenProfile(name)) {
            profileName = name
            showAuthorProfile = true
            onLoadAuthorWorks(name)
        }
    }

    if (showAuthorProfile) {
        ProfileDetailPage(
            name = profileName,
            works = authorWorks,
            loading = authorWorksLoading,
            error = authorWorksError,
            onBack = { showAuthorProfile = false },
            onRefresh = { onLoadAuthorWorks(profileName) },
            onOpenWork = onOpenWork,
            onSearch = { onSearchAuthor(profileName) },
            onPageChange = {},
            modifier = modifier,
        )
        return
    }

    val listState = rememberLazyListState()
    val compactTitle by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 1 ||
                (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset > 80)
        }
    }
    val typeLabel = when {
        book.isVideo -> "视频"
        book.isImage -> "漫画 / 图片"
        book.isAudio -> "音频"
        else -> "小说"
    }
    val actors = remember(book.kind) {
        val actorText = Regex("(?:演员|女优|Actor)[:：]\\s*([^|;；]+)", RegexOption.IGNORE_CASE)
            .find(book.kind.orEmpty())?.groupValues?.getOrNull(1).orEmpty()
        actorText.split(',', '，', ';', '；')
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
    }
    val tags = remember(book.kind) {
        book.kind.orEmpty().split(',', '，', ';', '；', '|').map(String::trim)
            .filter { it.isNotBlank() && !it.matches(Regex("(?:演员|女优|Actor)[:：].*", RegexOption.IGNORE_CASE)) }
            .distinct()
    }
    val intro = book.getDisplayIntroPlainText().orEmpty()
    var introExpanded by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
    var previewCoverUrl by remember { mutableStateOf<String?>(null) }

    previewCoverUrl?.let { url ->
        ImagePreviewDialog(url = url, sourceOrigin = book.origin, onDismiss = { previewCoverUrl = null })
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 详情背景：作品封面静态模糊铺满 + 主题色渐变罩，信息区玻璃容器透出封面色。
        key(book.bookUrl, book.getDisplayCover(), book.origin, coverRevision) {
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        CoverLoader.load(this, book, fixedRatio = false)
                    }
                },
                update = { },
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f }
                    .blur(48.dp),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                        MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
                    ),
                ),
            ),
        )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        stickyHeader {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = if (compactTitle) 0.92f else 0.55f),
                tonalElevation = if (compactTitle) 2.dp else 0.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp).padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text(
                            if (compactTitle) book.name else "作品详情",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!compactTitle) {
                            Text(
                                "$typeLabel · " + book.originName.ifBlank { "本地 / 未知来源" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新详情")
                    }
                }
            }
        }

        item {
            ThemeGlassSurface(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (book.isVideo) {
                        DetailCover(book, typeLabel, coverRevision, Modifier.fillMaxWidth()) { previewCoverUrl = resolveWorkCoverUrl(book.getDisplayCover(), book.bookUrl) }
                        DetailTitleBlock(book, typeLabel, author) {
                            openProfileOrFallback(firstAuthor(author))
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                            DetailCover(book, typeLabel, coverRevision, Modifier.width(112.dp)) { previewCoverUrl = resolveWorkCoverUrl(book.getDisplayCover(), book.bookUrl) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                DetailTitleBlock(book, typeLabel, author) {
                                    openProfileOrFallback(firstAuthor(author))
                                }
                            }
                        }
                    }
    
                    if (book.isVideo) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onRead,
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(5.dp))
                                Text("立即播放", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(onClick = onShelf, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(if (inBookshelf) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = if (inBookshelf) "已在书架" else "加入书架")
                            }
                            OutlinedButton(onClick = onDownload, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(Icons.Default.Download, contentDescription = "下载")
                            }
                            OutlinedButton(onClick = onMore, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(Icons.Default.MoreHoriz, contentDescription = "更多")
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onRead,
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                            ) {
                                Icon(if (book.isAudio) Icons.Default.PlayArrow else Icons.Default.MenuBook, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (book.isAudio) "播放音频" else "开始阅读", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(onClick = onShelf, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(if (inBookshelf) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = "shelf") }
                            OutlinedButton(onClick = onDownload, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(Icons.Default.Download, contentDescription = "download")
                            }
                            OutlinedButton(onClick = onMore, modifier = Modifier.size(50.dp), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
                                Icon(Icons.Default.MoreHoriz, contentDescription = "more")
                            }
                }
                        }
                    }
            }
        }

        if (intro.isNotBlank()) {
            item {
                DetailSection("作品简介") {
                    Text(
                        intro,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (introExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { introExpanded = !introExpanded }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (introExpanded) "收起" else "展开简介")
                        Icon(if (introExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (actors.isNotEmpty()) {
            item {
                DetailSection("演员") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actors.forEach { actor ->
                            EntityChip(actor) {
                                openProfileOrFallback(actor)
                            }
                        }
                    }
                }
            }
        }
        if (tags.isNotEmpty()) {
            item {
                DetailSection("分类与标签") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { tag -> TagChip(tag) { onOpenGenre(tag) } }
                    }
                }
            }
        }

        if (chapters.isNotEmpty()) {
            item {
                DetailSection(
                    title = if (book.isVideo || book.isAudio) "选集与曲目" else "章节目录",
                    action = "全部",
                    onAction = onOpenToc,
                ) {
                    DetailChapterList(
                        book = book,
                        chapters = chapters,
                        onOpenChapter = onOpenChapter,
                    )
                }
            }
        }

        item {
            DetailSection("来源信息") {
                InfoLine("书源", book.originName.ifBlank { book.origin })
                InfoLine("作品地址", book.bookUrl)
                InfoLine("更新状态", if (book.canUpdate) "允许更新" else "已暂停更新")
            }
        }
    }
    }
}

@Composable
private fun DetailCover(book: Book, label: String, coverRevision: Int, modifier: Modifier = Modifier, onPreview: () -> Unit = {}) {
    val isBlackGold = rememberIsBlackGoldTheme()
    val coverShape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .aspectRatio(if (book.isVideo) 16f / 9f else 0.72f)
            .clip(coverShape)
            // 封面后不铺实色占位，留白透出外层容器玻璃。
            .then(
                if (isBlackGold) Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                    coverShape,
                ) else Modifier,
            )
            .clickable(onClick = onPreview),
        contentAlignment = Alignment.Center,
    ) {
        // Pass the complete Book so CoverLoader can apply sourceOrigin and standard fallback handling.
        key(book.bookUrl, book.getDisplayCover(), book.origin, book.name, book.author, coverRevision) {
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "${label}：${book.name}"
                        CoverLoader.load(this, book, fixedRatio = false)
                    }
                },
                update = { /* key() recreates the view only when the cover identity changes. */ },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ImagePreviewDialog(url: String, sourceOrigin: String, onDismiss: () -> Unit) {
    var scale by remember(url) { mutableStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black), contentAlignment = Alignment.Center) {
            key(url, sourceOrigin) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            CoverLoader.load(this, path = url, sourceOrigin = sourceOrigin, fixedRatio = false)
                        }
                    },
                    update = { /* key() prevents duplicate requests during recomposition. */ },
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)
                        .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                        .pointerInput(url) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                offset = if (nextScale <= 1f) Offset.Zero else offset + pan
                            }
                        },
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                Icon(Icons.Default.Close, contentDescription = "关闭图片预览", tint = androidx.compose.ui.graphics.Color.White)
            }
        }
    }
}

@Composable
private fun DetailTitleBlock(book: Book, typeLabel: String, author: String, onAuthor: () -> Unit) {
    SelectionContainer {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            book.name,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            lineHeight = MaterialTheme.typography.titleLarge.lineHeight * 1.12,
        )
        if (author.isNotBlank()) {
            TagChip("作者：${author}", onAuthor)
        }
        // 来源胶囊透明：已在顶部玻璃容器内，不再叠一层实色底。
        Surface(shape = CircleShape, color = Color.Transparent) {
            Text(
                book.originName.ifBlank { book.origin }.ifBlank { typeLabel },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        book.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
            Text("最新 · $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        book.wordCount?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    }
}

@Composable
internal fun ProfileDetailPage(
    name: String,
    works: List<SearchBook>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenWork: (SearchBook) -> Unit,
    onSearch: () -> Unit,
    onWorkLongClick: (SearchBook) -> Unit = {},
    modifier: Modifier = Modifier,
    profile: Profile? = null,
    hasMore: Boolean = false,
    page: Int = 1,
    onPageChange: (Int) -> Unit,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    backLabel: String = "返回作品",
    sortOptions: List<JsProfileSortOption> = emptyList(),
    filterOptions: List<JsProfileFilter> = emptyList(),
    selectedSortKey: String? = null,
    selectedFilters: Map<String, String> = emptyMap(),
    onWorkQueryChanged: (String?, Map<String, String>) -> Unit = { _, _ -> },
    isFavorited: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
) {
    val isBlackGold = rememberIsBlackGoldTheme()
    var worksLayout by rememberSaveable(profile?.sourceUrl + profile?.sourceProfileId + name) { mutableStateOf("grid") }
    var showSortDialog by remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showPageDialog by remember { mutableStateOf(false) }
    var pageInput by remember(page) { mutableStateOf(page.toString()) }
    var showColumnDialog by remember { mutableStateOf(false) }
    var workColumnCount by rememberSaveable(profile?.sourceUrl + profile?.sourceProfileId + name) { mutableStateOf(2) }
    if (showPageDialog) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 0.dp,
            onDismissRequest = { showPageDialog = false },
            title = { Text("跳转作品页") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { pageInput = it.filter(Char::isDigit).take(6) },
                    label = { Text("页码") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pageInput.toIntOrNull()?.takeIf { it > 0 }?.let(onPageChange)
                    showPageDialog = false
                }) { Text("跳转") }
            },
            dismissButton = { TextButton(onClick = { showPageDialog = false }) { Text("取消") } },
        )
    }
    if (showColumnDialog) {
        UnifiedColumnCountSheet(
            current = workColumnCount,
            description = "选择作品网格每行显示的列数。",
            onDismiss = { showColumnDialog = false },
            onApply = {
                workColumnCount = it
                showColumnDialog = false
            },
        )
    }
    if (showSortDialog) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 0.dp,
            onDismissRequest = { showSortDialog = false },
            title = { Text("作品排序") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = { onWorkQueryChanged(null, selectedFilters); showSortDialog = false }) { Text(if (selectedSortKey == null) "✓ 网站默认" else "网站默认") }
                    sortOptions.forEach { option ->
                        TextButton(onClick = { onWorkQueryChanged(option.key, selectedFilters); showSortDialog = false }) {
                            Text(if (selectedSortKey == option.key) "✓ ${option.label}" else option.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSortDialog = false }) { Text("关闭") } },
        )
    }
    if (showFilterDialog) {
        var draftFilters by remember(selectedFilters) { mutableStateOf(selectedFilters) }
        UnifiedListFilterSheet(
            title = "筛选作品",
            description = "筛选条件由当前人物资料页提供，应用后会重新加载作品列表。",
            onDismiss = { showFilterDialog = false },
            content = {
                filterOptions.forEach { filter ->
                    val current = draftFilters[filter.key].orEmpty()
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(filter.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = current.isBlank(),
                                onClick = { draftFilters = draftFilters - filter.key },
                                label = { Text("全部") },
                            )
                            filter.values.filterNot { it == "所有" || it == "全部" }.forEach { value ->
                                FilterChip(
                                    selected = current == value,
                                    onClick = {
                                        draftFilters = if (current == value) draftFilters - filter.key
                                            else draftFilters + (filter.key to value)
                                    },
                                    label = { Text(value, maxLines = 1) },
                                )
                            }
                        }
                    }
                }
            },
            actions = {
                TextButton(onClick = { draftFilters = emptyMap() }) { Text("重置") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { showFilterDialog = false }) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    onWorkQueryChanged(selectedSortKey, draftFilters)
                    showFilterDialog = false
                }) { Text("应用") }
            },
        )
    }
    val worksListState = rememberLazyListState()
    LaunchedEffect(worksListState, hasMore, loadingMore, works.size) {
        snapshotFlow {
            val layout = worksListState.layoutInfo
            (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
        }.distinctUntilChanged().collect { (lastVisible, totalItems) ->
            if (works.isNotEmpty() && hasMore && !loadingMore && lastVisible >= (totalItems - 3).coerceAtLeast(0)) {
                onLoadMore?.invoke()
            }
        }
    }
    LazyColumn(
        state = worksListState,
        modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        stickyHeader {
            // 顶栏假玻璃融入渐变，不再白底；吸顶时文字仍清晰。
            ThemeGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel, modifier = Modifier.size(24.dp)) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                profile?.profileType == "maker" -> "发行商作品"
                                profile == null -> "作者详情"
                                else -> "人物主页"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                }
            }
        }
        if (profile?.profileType != "maker") item {
            ThemeGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val profileCover = profile?.avatarUrl?.takeIf(String::isNotBlank)
                        ?: works.firstNotNullOfOrNull { work -> resolveWorkCoverUrl(work.coverUrl, work.bookUrl) }
                    // 头像后不铺实色占位，透出外层容器玻璃。
                    Box(Modifier.width(164.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        if (profileCover != null) {
                            ProfileCoverImage(profileCover, profile?.sourceUrl.orEmpty(), Modifier.fillMaxSize(), RoundedCornerShape(12.dp))
                        } else {
                            Text(name.take(1).ifBlank { "?" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text(if (profile == null) "作者资料" else "人物主页", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (profile == null) "${works.size} 部已获取作品" else "${(profile.workCount ?: works.size)} 部作品",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (profile == null) {
                            // 旧书源没有稳定人物实体，只保留原有本地收藏行为，不伪造人物书架条目。
                            val context = LocalContext.current
                            val prefs = remember(context) { context.getSharedPreferences("detail_author_favorites", android.content.Context.MODE_PRIVATE) }
                            val favoriteKey = "author_" + name.trim().lowercase()
                            var legacyFavorited by rememberSaveable(favoriteKey) { mutableStateOf(prefs.getBoolean(favoriteKey, false)) }
                            FilledTonalButton(
                                onClick = {
                                    legacyFavorited = !legacyFavorited
                                    prefs.edit().putBoolean(favoriteKey, legacyFavorited).apply()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(if (legacyFavorited) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (legacyFavorited) "已收藏作者" else "收藏作者")
                            }
                        }
                    }
                }
            }
        }
        profile?.intro?.takeIf(String::isNotBlank)?.let { introText ->
            item {
                ThemeGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        introText,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        profile?.extraInfo?.takeIf { it.isNotEmpty() }?.let { extra ->
            item {
                ThemeGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        extra.forEach { (label, value) -> InfoLine(label, value) }
                    }
                }
            }
        }
        item {
            // 按钮行不再套玻璃容器：按钮自身已是一层底，套壳会形成内层白框。
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                    if (profile == null || profile.profileType != "maker") {
                        Button(onClick = onSearch, modifier = Modifier.weight(1f)) { Text("搜索相关作品") }
                    }
                    if (profile != null) {
                        OutlinedButton(
                            onClick = { onToggleFavorite?.invoke() },
                            modifier = Modifier.weight(1f),
                            enabled = onToggleFavorite != null,
                        ) {
                            Icon(
                                if (isFavorited) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    isFavorited -> if (profile.profileType == "maker") "已收藏发行商" else "已收藏人物"
                                    profile.profileType == "maker" -> "收藏发行商"
                                    else -> "收藏人物"
                                },
                            )
                        }
                    } else {
                        OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) { Text("刷新资料") }
                    }
            }
        }
        stickyHeader {
            // 全部作品按钮行假玻璃，不再白框；按钮本身已是玻璃钮。
            ThemeGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            UnifiedListControlBar(
                modifier = Modifier.fillMaxWidth(),
                sortActive = selectedSortKey != null,
                filterActive = selectedFilters.isNotEmpty(),
                title = if (profile?.profileType == "maker") "发行商作品" else "全部作品",
                showSort = sortOptions.isNotEmpty(),
                showFilter = filterOptions.isNotEmpty(),
                showLayout = true,
                showColumns = true,
                layout = when (worksLayout) {
                    "grid" -> UnifiedWorkLayout.GRID
                    "poster", "text" -> UnifiedWorkLayout.POSTER
                    else -> UnifiedWorkLayout.ROW
                },
                onSort = { showSortDialog = true },
                onFilter = { showFilterDialog = true },
                onLayout = {
                    worksLayout = when (worksLayout) {
                        "grid" -> "list"
                        "list", "text" -> "poster"
                        else -> "grid"
                    }
                },
                onColumns = { showColumnDialog = true },
                trailingContent = {
                    TextButton(
                        onClick = {
                            pageInput = page.toString()
                            showPageDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("第 $page 页")
                    }
                },
            )
            }
        }
        when {
            loading && works.isEmpty() -> item { UnifiedListState(loading = true, error = null, emptyMessage = "") }
            works.isEmpty() && error != null -> item { UnifiedListState(loading = false, error = error, emptyMessage = "", onRetry = onRefresh) }
            works.isEmpty() -> item { UnifiedListState(loading = false, error = null, emptyMessage = "暂时没有获取到其他作品") }
            worksLayout == "grid" || worksLayout == "poster" || worksLayout == "text" -> itemsIndexed(
                works.chunked(workColumnCount.coerceIn(1, 10)),
                key = { index, row -> index.toString() + "_" + row.joinToString("|") { it.origin + it.bookUrl } },
            ) { _, row ->
                if (workColumnCount == 1) {
                    // 单列模式使用更宽的卡片并居中，避免卡片仍缩在双列宽度内。
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { work ->
                            UnifiedWorkCard(
                                book = work,
                                data = work.toWorkCardData(),
                                layout = if (worksLayout == "poster") UnifiedWorkLayout.POSTER else UnifiedWorkLayout.GRID,
                                modifier = Modifier.fillMaxWidth(0.72f),
                                onClick = { onOpenWork(work) },
                                onLongClick = { onWorkLongClick(work) },
                            )
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { work ->
                            UnifiedWorkCard(
                                book = work,
                                data = work.toWorkCardData(),
                                layout = if (worksLayout == "poster") UnifiedWorkLayout.POSTER else UnifiedWorkLayout.GRID,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenWork(work) },
                                onLongClick = { onWorkLongClick(work) },
                            )
                        }
                    }
                }
            }
            else -> itemsIndexed(works, key = { index, work -> index.toString() + "_" + work.origin + work.bookUrl }) { _, work ->
                UnifiedWorkCard(
                    book = work,
                    data = work.toWorkCardData(),
                    layout = UnifiedWorkLayout.ROW,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenWork(work) },
                    onLongClick = { onWorkLongClick(work) },
                )
            }
        }
        if (works.isNotEmpty() && error != null) {
            item { Text(error, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/**
 * 详情页章节目录：超过 8 章时在限高区域内上下滑动查看全部章节，
 * 不再只固定显示前 8 章；8 章以内直接铺开不占额外高度。
 * 内层 LazyColumn 有固定高度，与外层详情页 LazyColumn 嵌套滚动互不冲突。
 */
@Composable
private fun DetailChapterList(
    book: Book,
    chapters: List<BookChapter>,
    onOpenChapter: (BookChapter) -> Unit,
) {
    val chapterListState = rememberLazyListState()
    if (chapters.size > 8) {
        LazyColumn(
            state = chapterListState,
            modifier = Modifier.fillMaxWidth().height(368.dp),
        ) {
            itemsIndexed(chapters, key = { index, _ -> index }) { index, chapter ->
                DetailChapterRow(
                    book = book,
                    index = index,
                    chapter = chapter,
                    showDivider = index != chapters.lastIndex,
                    onOpenChapter = onOpenChapter,
                )
            }
        }
    } else {
        chapters.forEachIndexed { index, chapter ->
            DetailChapterRow(
                book = book,
                index = index,
                chapter = chapter,
                showDivider = index != chapters.lastIndex,
                onOpenChapter = onOpenChapter,
            )
        }
    }
}

@Composable
private fun DetailChapterRow(
    book: Book,
    index: Int,
    chapter: BookChapter,
    showDivider: Boolean,
    onOpenChapter: (BookChapter) -> Unit,
) {
    // 章节行不铺实色底：DetailSection 容器已是一层玻璃，内层只留分隔线，
    // 否则每行都是容器里的内层白框。
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onOpenChapter(chapter) }
            .padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text((index + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(chapter.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(
            if (book.isVideo) Icons.Default.PlayArrow else Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
    if (showDivider) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun DetailSection(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    refreshAction: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    ThemeGlassSurface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        shape = RoundedCornerShape(18.dp),
    ) {
        SelectionContainer {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (action != null && onAction != null) {
                    TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
                        Text(action)
                        Icon(
                            if (refreshAction) Icons.Default.Refresh else Icons.Default.ChevronRight,
                            contentDescription = if (refreshAction) "重新加载作者其他作品" else null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
        }
    }
}

@Composable
private fun EntityChip(name: String, onClick: () -> Unit) {
    val isBlackGold = rememberIsBlackGoldTheme()
    // 芯片透明：已在玻璃容器内，去实色底只留细描边保留可点感。
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (isBlackGold) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Text(name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TagChip(name: String, onClick: () -> Unit) {
    val isBlackGold = rememberIsBlackGoldTheme()
    // 芯片透明：已在玻璃容器内，去实色底只留细描边保留可点感。
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (isBlackGold) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Text(
            name,
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ProfileCoverImage(url: String, sourceOrigin: String, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape) {
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { image ->
            val requestKey = "$sourceOrigin|$url"
            if (image.tag != requestKey) {
                image.tag = requestKey
                CoverLoader.load(image, path = url, sourceOrigin = sourceOrigin, fixedRatio = false)
            }
        },
        modifier = modifier.clip(shape),
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyProfileState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().appCardSurface(RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
    ) {
        Text(message, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun DetailPageLoadingState() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator()
            Text("正在加载作品详情…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun DetailPageErrorState(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.appCardSurface(RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        ) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("详情加载失败", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRetry) { Text("重新加载") }
            }
        }
    }
}

private fun firstAuthor(author: String): String =
    author.substringBefore(',').substringBefore('，').trim()
