package io.legado.app.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.widget.image.CoverImageView
import io.legado.app.data.entities.BookChapter

/**
 * 视频播放详情区。
 * 这里只负责排版，所有弹窗仍由 Max 原有 Activity / GSY 播放器处理。
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun VideoInfoPanel(
    title: String,
    author: String,
    volumes: List<BookChapter>,
    episodes: List<BookChapter>,
    currentVolume: Int,
    currentEpisode: Int,
    qualityLabel: String,
    speedLabel: String,
    timerLabel: String,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onPortrait: () -> Unit,
    onFloat: () -> Unit,
    onTimer: () -> Unit,
    onVolume: (Int) -> Unit,
    onEpisode: (Int) -> Unit,
    onAllEpisodes: () -> Unit,
    onRefreshToc: () -> Unit = {},
    onLoadMorePlaylist: () -> Unit = {},
    isRefreshingToc: Boolean = false,
    isLoadingMorePlaylist: Boolean = false,
    playlist: List<SearchBook> = emptyList(),
    currentPlaylistIndex: Int = -1,
    onPlaylistClick: (Int) -> Unit = {},
    onPlaylistLongClick: (SearchBook) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .background(colors.background)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)
    ) {
        Text(
            title,
            color = colors.onBackground,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (author.isNotBlank()) {
            Text(
                author,
                Modifier.padding(top = 5.dp),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            InfoAction("画质", qualityLabel, onQuality)
            InfoAction("倍速", speedLabel, onSpeed)
            InfoAction("竖屏", "全屏播放", onPortrait)
            InfoAction("小窗", "悬浮播放", onFloat)
            InfoAction("定时", timerLabel, onTimer)
        }

        if (volumes.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("分卷", color = colors.onBackground, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    volumes.forEachIndexed { index, item ->
                        ChapterChip(item.title, index == currentVolume) { onVolume(index) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (episodes.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "选集 · ${episodes.size}",
                    Modifier.weight(1f),
                    color = colors.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "刷新目录",
                    Modifier.clickable(enabled = !isRefreshingToc, onClick = onRefreshToc).padding(8.dp),
                    color = if (isRefreshingToc) colors.onSurfaceVariant else colors.primary,
                    fontSize = 13.sp
                )
                Text(
                    "全部",
                    Modifier.clickable(onClick = onAllEpisodes).padding(8.dp),
                    color = colors.primary,
                    fontSize = 13.sp
                )
            }
            val episodeListState = rememberLazyListState()
            LaunchedEffect(currentVolume, currentEpisode, episodes.size) {
                if (episodes.isNotEmpty()) {
                    episodeListState.animateScrollToItem(currentEpisode.coerceIn(0, episodes.lastIndex))
                }
            }
            LazyRow(
                state = episodeListState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(episodes) { index, item ->
                    ChapterChip(item.title, index == currentEpisode) { onEpisode(index) }
                }
            }
        }

        if (playlist.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "列表选集 · ${playlist.size}",
                    Modifier.weight(1f),
                    color = colors.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    if (isLoadingMorePlaylist) "加载中…" else "加载更多",
                    Modifier.clickable(enabled = !isLoadingMorePlaylist, onClick = onLoadMorePlaylist).padding(8.dp),
                    color = if (isLoadingMorePlaylist) colors.onSurfaceVariant else colors.primary,
                    fontSize = 13.sp
                )
            }
            val playlistState = rememberLazyListState()
            LaunchedEffect(currentPlaylistIndex, playlist.size) {
                if (currentPlaylistIndex in playlist.indices) {
                    playlistState.animateScrollToItem(currentPlaylistIndex)
                }
            }
            LazyRow(
                state = playlistState,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(playlist, key = { _, item -> item.origin + item.bookUrl }) { index, item ->
                    PlaylistBookCard(
                        book = item,
                        selected = index == currentPlaylistIndex,
                        onClick = { onPlaylistClick(index) },
                        onLongClick = { onPlaylistLongClick(item) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistBookCard(
    book: SearchBook,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.width(148.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.10f) else colors.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AndroidView(
                modifier = Modifier.width(48.dp).height(64.dp).clip(RoundedCornerShape(6.dp)),
                factory = { ctx -> CoverImageView(ctx).apply { load(book, AppConfig.loadCoverOnlyWifi) } },
                update = { it.load(book, AppConfig.loadCoverOnlyWifi) }
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.name,
                    color = if (selected) colors.primary else colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (book.author.isNotBlank()) {
                    Text(
                        book.author,
                        Modifier.padding(top = 4.dp),
                        color = colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Text(
            if (selected) "正在播放" else book.originName,
            Modifier.padding(top = 6.dp),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RowScope.InfoAction(label: String, detail: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = colors.onBackground, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, Modifier.padding(top = 3.dp), color = colors.onSurfaceVariant, fontSize = 9.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChapterChip(title: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.widthIn(min = 88.dp, max = 112.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            title,
            color = if (selected) androidx.compose.ui.graphics.Color.White else colors.onSurface,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
