package io.legado.app.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.data.entities.BookChapter
import kotlinx.coroutines.launch

/** NG-style episode drawer, adapted to Max's existing VideoPlay chapter model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoEpisodeSheet(
    groups: List<VideoEpisodeGroup<BookChapter>>,
    currentVolume: Int,
    currentEpisode: Int,
    currentDuration: Long,
    onSelect: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var browsingVolume by remember { mutableIntStateOf(currentVolume) }
    var query by remember { mutableStateOf("") }
    var descending by remember { mutableStateOf(false) }
    val groupIndex = browsingVolume.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    val episodes = remember(groups, groupIndex, query, descending) {
        filterVideoEpisodes(groups, groupIndex, query, descending) { it.title }
    }
    val current = groups.getOrNull(currentVolume)?.items?.firstOrNull { it.episodeIndex == currentEpisode }
    val dark = isSystemInDarkTheme()
    val surface = if (dark) Color(0xFF17191C) else Color.White
    val cell = if (dark) Color(0xFF25282D) else Color(0xFFF3F4F6)
    val ink = if (dark) Color(0xFFF4F4F5) else Color(0xFF202124)
    val muted = if (dark) Color(0xFF9AA0A6) else Color(0xFF73777D)
    val accent = MaterialTheme.colorScheme.primary
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surface,
        contentColor = ink,
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(muted.copy(alpha = .45f)))
            }
        }
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.82f)) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("选集", color = ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("  ${episodes.size}集", color = muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { descending = !descending }) { Text(if (descending) "倒序" else "正序", color = accent) }
            }
            if (groups.size > 1) {
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(groups) { index, group ->
                        val selected = index == groupIndex
                        Text(group.volume?.title ?: "分卷${index + 1}",
                            Modifier.clip(RoundedCornerShape(18.dp)).background(if (selected) accent.copy(alpha = .16f) else cell)
                                .clickable { browsingVolume = index }.padding(horizontal = 16.dp, vertical = 10.dp),
                            color = if (selected) accent else muted, fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(10.dp)).background(cell).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("⌕", color = muted, fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                BasicTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = ink, fontSize = 14.sp),
                    decorationBox = { inner -> Box {
                        if (query.isEmpty()) Text("搜索集名或集数", color = muted, fontSize = 14.sp)
                        inner()
                    } })
                if (query.isNotEmpty()) Text("清空", Modifier.clickable { query = "" }, color = accent, fontSize = 12.sp)
            }
            if (episodes.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("暂无可播放剧集", color = muted, fontSize = 14.sp)
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(episodes, key = { "${it.chapter.index}:${it.chapter.url}" }) { item ->
                        val selected = item.volumeIndex == currentVolume && item.episodeIndex == currentEpisode
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (selected) accent.copy(alpha = .15f) else cell)
                            .clickable {
                                scope.launch {
                                    sheetState.hide()
                                    onSelect(item.volumeIndex, item.episodeIndex)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((item.episodeIndex + 1).toString().padStart(2, '0'),
                                color = if (selected) accent else muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(14.dp))
                            Text(item.chapter.title, Modifier.weight(1f), color = ink, fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (selected) Text("正在播放", color = accent, fontSize = 11.sp)
                        }
                    }
                }
            }
            if (current != null) {
                HorizontalDivider(color = muted.copy(alpha = .16f))
                Text("当前：第${currentEpisode + 1}集 · ${current.chapter.title}" +
                    if (currentDuration > 0) "  ${currentDuration / 60000}:${(currentDuration / 1000) % 60}" else "",
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
