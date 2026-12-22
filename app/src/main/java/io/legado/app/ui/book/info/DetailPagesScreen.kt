package io.legado.app.ui.book.info

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isVideo

private enum class DetailProfileType { Author, Actor }

/** Hentai-Park-inspired information hierarchy, rendered with Legado's Material 3 theme. */
@Composable
internal fun DetailPagesScreen(
    book: Book,
    chapters: List<BookChapter>,
    authorWorks: List<SearchBook>,
    authorWorksLoading: Boolean,
    authorWorksError: String?,
    onRead: () -> Unit,
    onOpenToc: () -> Unit,
    onShelf: () -> Unit,
    onDownload: () -> Unit,
    onMore: () -> Unit,
    onRefresh: () -> Unit,
    onLoadAuthorWorks: () -> Unit,
    onOpenWork: (SearchBook) -> Unit,
    onSearchAuthor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var profileType by rememberSaveable(book.bookUrl) { mutableStateOf<DetailProfileType?>(null) }
    var profileName by rememberSaveable(book.bookUrl) { mutableStateOf("") }
    BackHandler(enabled = profileType != null) { profileType = null }

    if (profileType != null) {
        ProfileDetailPage(
            type = profileType!!,
            name = profileName,
            works = if (profileType == DetailProfileType.Author) authorWorks else emptyList(),
            loading = if (profileType == DetailProfileType.Author) authorWorksLoading else false,
            error = if (profileType == DetailProfileType.Author) authorWorksError else null,
            onBack = { profileType = null },
            onRefresh = { if (profileType == DetailProfileType.Author) onLoadAuthorWorks() },
            onOpenWork = onOpenWork,
            onSearch = { onSearchAuthor(profileName) },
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
        Regex("(?:演员|女优|Actor)[:：]\\s*([^,，;；|]+)", RegexOption.IGNORE_CASE)
            .findAll(book.kind.orEmpty()).map { it.groupValues[1].trim() }
            .filter(String::isNotBlank).distinct().toList()
    }
    val tags = remember(book.kind) {
        book.kind.orEmpty().split(',', '，', ';', '；', '|').map(String::trim)
            .filter { it.isNotBlank() && !it.matches(Regex("(?:演员|女优|Actor)[:：].*", RegexOption.IGNORE_CASE)) }
            .distinct()
    }
    val intro = book.getDisplayIntroPlainText().orEmpty()
    var introExpanded by rememberSaveable(book.bookUrl) { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        stickyHeader {
            Surface(color = MaterialTheme.colorScheme.background, tonalElevation = if (compactTitle) 2.dp else 0.dp) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp).padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text(
                            if (compactTitle) book.name else "作品详情",
                            style = MaterialTheme.typography.titleMedium,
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
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (book.isVideo) {
                    DetailCover(book, typeLabel, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    DetailTitleBlock(book, typeLabel) {
                        profileName = firstAuthor(book.author)
                        profileType = DetailProfileType.Author
                        onLoadAuthorWorks()
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                        DetailCover(book, typeLabel, Modifier.width(112.dp).aspectRatio(0.72f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            DetailTitleBlock(book, typeLabel) {
                                profileName = firstAuthor(book.author)
                                profileType = DetailProfileType.Author
                                onLoadAuthorWorks()
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onRead,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(
                            if (book.isVideo || book.isAudio) Icons.Default.PlayArrow else Icons.Default.MenuBook,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                book.isVideo -> "立即播放"
                                book.isAudio -> "播放音频"
                                book.isImage -> "开始阅读"
                                else -> "开始阅读"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = onShelf,
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        Icon(Icons.Default.Bookmark, contentDescription = "书架管理")
                    }
                    FilledTonalButton(
                        onClick = onDownload,
                        modifier = Modifier.size(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "下载")
                    }
                    FilledTonalButton(
                        onClick = onMore,
                        modifier = Modifier.size(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(Icons.Default.MoreHoriz, contentDescription = "更多")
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
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        actors.forEach { actor ->
                            EntityChip(actor) {
                                profileName = actor
                                profileType = DetailProfileType.Actor
                            }
                        }
                    }
                }
            }
        }
        if (tags.isNotEmpty()) {
            item {
                DetailSection("分类与标签") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { TagChip(it) }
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
                    chapters.take(8).forEachIndexed { index, chapter ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenToc).padding(horizontal = 8.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text((index + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Text(chapter.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(
                                if (book.isVideo) Icons.Default.PlayArrow else Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (index != chapters.take(8).lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }

        if (book.author.isNotBlank()) {
            item {
                DetailSection(
                    title = "作者其他作品",
                    action = "作者主页",
                    onAction = {
                        profileName = firstAuthor(book.author)
                        profileType = DetailProfileType.Author
                        onLoadAuthorWorks()
                    },
                ) {
                    when {
                        authorWorksLoading -> Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        authorWorksError != null -> Text(authorWorksError, color = MaterialTheme.colorScheme.error)
                        authorWorks.isEmpty() -> Text(
                            "暂时没有获取到其他作品，可进入作者主页刷新。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        else -> authorWorks.take(6).forEach { WorkRow(it, onOpenWork) }
                    }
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

@Composable
private fun DetailCover(book: Book, label: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cover = book.getDisplayCover()
    Box(
        modifier.shadow(18.dp, RoundedCornerShape(14.dp), clip = false)
            .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!cover.isNullOrBlank()) {
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                update = { image -> Glide.with(context).load(cover).centerCrop().into(image) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (book.isVideo) Icons.Default.VideoLibrary else Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DetailTitleBlock(book: Book, typeLabel: String, onAuthor: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            book.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            lineHeight = MaterialTheme.typography.titleLarge.lineHeight * 1.12,
        )
        if (book.author.isNotBlank()) {
            TextButton(onClick = onAuthor, contentPadding = PaddingValues(0.dp)) {
                Text("作者：${book.author}", maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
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

@Composable
private fun ProfileDetailPage(
    type: DetailProfileType,
    name: String,
    works: List<SearchBook>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenWork: (SearchBook) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActor = type == DetailProfileType.Actor
    LazyColumn(
        modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        stickyHeader {
            Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("‹ 返回作品") }
                    Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "刷新") }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val profileCover = if (!isActor) works.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) } else null
                    Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        if (profileCover != null) {
                            ProfileCoverImage(profileCover, Modifier.fillMaxSize(), RoundedCornerShape(12.dp))
                        } else {
                            Text(name.take(1).ifBlank { "?" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (isActor) "演员资料" else "作者资料", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (isActor) "演员作品将由书源人物接口提供" else works.size.toString() + " 部已获取作品", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (!isActor) {
                            val context = LocalContext.current
                            val prefs = remember(context) { context.getSharedPreferences("detail_author_favorites", android.content.Context.MODE_PRIVATE) }
                            val favoriteKey = "author_" + name.trim().lowercase()
                            var isFavorited by rememberSaveable(favoriteKey) { mutableStateOf(prefs.getBoolean(favoriteKey, false)) }
                            FilledTonalButton(
                                onClick = {
                                    isFavorited = !isFavorited
                                    prefs.edit().putBoolean(favoriteKey, isFavorited).apply()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(if (isFavorited) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isFavorited) "已收藏作者" else "收藏作者")
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onSearch, modifier = Modifier.weight(1f)) { Text("搜索相关作品") }
                OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) { Text("刷新资料") }
            }
        }
        item { Text(if (isActor) "出演作品" else "全部作品", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        if (isActor) {
            item { EmptyProfileState("当前书源尚未提供演员作品数据接口") }
        } else when {
            loading -> item { Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            error != null -> item { Text(error, color = MaterialTheme.colorScheme.error) }
            works.isEmpty() -> item { EmptyProfileState("暂时没有获取到其他作品") }
            else -> items(works, key = { it.bookUrl.ifBlank { it.name + it.author } }) { WorkRow(it, onOpenWork) }
        }
    }
}

@Composable
private fun DetailSection(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (action != null && onAction != null) {
                TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
                    Text(action)
                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun EntityChip(name: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TagChip(name: String) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(name, Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileCoverImage(url: String, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape) {
    val context = LocalContext.current
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { image -> Glide.with(context).load(url).fitCenter().into(image) },
        modifier = modifier.clip(shape),
    )
}

@Composable
private fun WorkRow(work: SearchBook, onClick: (SearchBook) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick(work) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            val cover = work.coverUrl?.takeIf(String::isNotBlank)
            if (cover != null) {
                ProfileCoverImage(cover, Modifier.fillMaxSize(), RoundedCornerShape(9.dp))
            } else {
                Text(work.name.take(1), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(work.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (work.author.isNotBlank()) Text(work.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            work.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(message, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun DetailPageLoadingState() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator()
            Text("正在加载作品详情…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun DetailPageErrorState(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), contentAlignment = Alignment.Center) {
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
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
