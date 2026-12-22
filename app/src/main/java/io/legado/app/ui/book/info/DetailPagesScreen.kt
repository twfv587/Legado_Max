package io.legado.app.ui.book.info

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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

/**
 * 新版作品详情与人物资料页面。
 *
 * 页面只展示 Book / BookChapter / SearchBook 当前确实提供的数据；
 * 演员资料通过书源扩展接口接入前不推断、不伪造演员姓名和作品。
 */
@OptIn(ExperimentalMaterial3Api::class)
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
            onRefresh = {
                if (profileType == DetailProfileType.Author) onLoadAuthorWorks()
            },
            onOpenWork = onOpenWork,
            onSearch = { onSearchAuthor(profileName) },
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val typeLabel = when {
        book.isVideo -> "视频"
        book.isImage -> "漫画 / 图片"
        book.isAudio -> "音频"
        else -> "小说"
    }
    val actors = remember(book.kind) {
        Regex("(?:演员|女优|Actor)[:：]\\s*([^,，;；|]+)", RegexOption.IGNORE_CASE)
            .findAll(book.kind.orEmpty())
            .map { it.groupValues[1].trim() }
            .filter(String::isNotBlank)
            .distinct()
            .toList()
    }
    val tags = remember(book.kind) {
        book.kind.orEmpty().split(',', '，', ';', '；', '|')
            .map(String::trim)
            .filter { it.isNotBlank() && !it.matches(Regex("(?:演员|女优|Actor)[:：].*", RegexOption.IGNORE_CASE)) }
            .distinct()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("作品详情", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(typeLabel + " · " + book.originName.ifBlank { "本地 / 未知来源" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = onRefresh) { Text("刷新") }
            }
        }
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                        if (!book.isVideo) {
                            if (!book.getDisplayCover().isNullOrBlank()) {
                                AndroidView(
                                    factory = { ctx ->
                                        ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                                    },
                                    update = { image -> Glide.with(context).load(book.getDisplayCover()).centerCrop().into(image) },
                                    modifier = Modifier.width(116.dp).aspectRatio(0.72f).clip(RoundedCornerShape(16.dp)),
                                )
                            } else {
                                CoverPlaceholder(typeLabel, Modifier.width(116.dp).aspectRatio(0.72f))
                            }
                        } else {
                            if (!book.getDisplayCover().isNullOrBlank()) {
                                AndroidView(
                                    factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                                    update = { image -> Glide.with(context).load(book.getDisplayCover()).centerCrop().into(image) },
                                    modifier = Modifier.weight(1f).aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
                                )
                            } else {
                                CoverPlaceholder(typeLabel, Modifier.weight(1f).aspectRatio(16f / 9f))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(book.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (book.author.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        profileName = book.author.substringBefore(',').substringBefore('，').trim()
                                        profileType = DetailProfileType.Author
                                        onLoadAuthorWorks()
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text("作者：${book.author}", maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            }
                            Text("来源：${book.originName.ifBlank { book.origin }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            book.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
                                Text("最新：$it", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            book.wordCount?.takeIf(String::isNotBlank)?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onRead, modifier = Modifier.weight(1f)) {
                            Text(when {
                                book.isVideo -> "播放"
                                book.isAudio -> "播放音频"
                                book.isImage -> "开始阅读"
                                else -> "开始阅读"
                            })
                        }
                        FilledTonalButton(onClick = onShelf, modifier = Modifier.weight(1f)) { Text("书架管理") }
                    }
                    OutlinedButton(onClick = onOpenToc, modifier = Modifier.fillMaxWidth()) {
                        Text(if (book.isVideo || book.isAudio) "查看选集 / 曲目" else "查看目录")
                    }
                }
            }
        }
        book.getDisplayIntroPlainText().takeIf(String::isNotBlank)?.let { intro ->
            item {
                DetailSection("作品简介") {
                    Text(intro, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (book.author.isNotBlank()) {
            item {
                DetailSection("作者") {
                    EntityChip(book.author) {
                        profileName = book.author.substringBefore(',').substringBefore('，').trim()
                        profileType = DetailProfileType.Author
                        onLoadAuthorWorks()
                    }
                }
            }
        }
        if (actors.isNotEmpty()) {
            item {
                DetailSection("演员") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag -> TagChip(tag) }
                    }
                }
            }
        }
        if (chapters.isNotEmpty()) {
            item {
                DetailSection("章节 / 选集", action = "全部", onAction = onOpenToc) {
                    chapters.take(8).forEachIndexed { index, chapter ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenToc).padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text((index + 1).toString().padStart(2, '0'),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(chapter.title, style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (book.author.isNotBlank()) {
            item {
                DetailSection("作者其他作品", action = "进入作者页", onAction = {
                    profileName = book.author.substringBefore(',').substringBefore('，').trim()
                    profileType = DetailProfileType.Author
                    onLoadAuthorWorks()
                }) {
                    when {
                        authorWorksLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        authorWorksError != null -> Text(authorWorksError, color = MaterialTheme.colorScheme.error)
                        authorWorks.isEmpty() -> Text("尚未获取到其他作品，可进入作者页刷新。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                        else -> authorWorks.take(6).forEach { work -> WorkRow(work, onOpenWork) }
                    }
                }
            }
        }
        item {
            DetailSection("更多信息") {
                InfoLine("书源", book.originName.ifBlank { book.origin })
                InfoLine("作品地址", book.bookUrl)
                InfoLine("更新状态", if (book.canUpdate) "允许更新" else "已暂停更新")
            }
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
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ 返回作品") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onRefresh) { Text("刷新") }
            }
        }
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(88.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name.take(1).ifBlank { "?" }, style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (isActor) "演员资料" else "作者资料",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (isActor) "演员作品将由书源人物接口提供" else "${works.size} 部已获取作品",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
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
        item {
            Text(if (isActor) "出演作品" else "全部作品",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (isActor) {
            item { EmptyProfileState("当前书源尚未提供演员作品数据接口") }
        } else when {
            loading -> item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            error != null -> item { Text(error, color = MaterialTheme.colorScheme.error) }
            works.isEmpty() -> item { EmptyProfileState("暂时没有获取到其他作品") }
            else -> items(works, key = { it.bookUrl.ifBlank { it.name + it.author } }) {
                WorkRow(it, onOpenWork)
            }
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
        }
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun EntityChip(name: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TagChip(name: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(name, Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WorkRow(work: SearchBook, onClick: (SearchBook) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .clickable { onClick(work) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 58.dp, height = 76.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(work.name.take(1), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(work.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(work.author, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            work.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        Text("›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun CoverPlaceholder(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyProfileState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Text(message, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


@Composable
internal fun DetailPageLoadingState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator()
            Text("正在加载作品详情…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun DetailPageErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("详情加载失败", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRetry) { Text("重新加载") }
            }
        }
    }
}
