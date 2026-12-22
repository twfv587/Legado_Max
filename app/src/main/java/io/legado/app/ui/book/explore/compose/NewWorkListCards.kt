package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import android.view.ViewGroup
import io.legado.app.help.glide.CoverLoader
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.WorkMediaKind
import io.legado.app.ui.widgets.work.defaultWorkCoverAspect

private fun SearchBook.workMediaLabel(): String = when {
    (type and io.legado.app.constant.BookType.video) != 0 -> "视频"
    (type and io.legado.app.constant.BookType.audio) != 0 -> "音频"
    (type and io.legado.app.constant.BookType.image) != 0 -> "图集"
    (type and io.legado.app.constant.BookType.text) != 0 -> "小说"
    else -> "作品"
}

@Composable
private fun NewWorkCover(book: SearchBook, data: WorkCardData, modifier: Modifier = Modifier) {
    val aspect = data.coverAspect?.takeIf { it in 0.5f..1.9f } ?: defaultWorkCoverAspect(data.mediaKind)
    Box(
        modifier = modifier
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { image ->
                val key = book.origin + "|" + book.bookUrl + "|" + book.coverUrl
                if (image.tag != key) {
                    image.tag = key
                    CoverLoader.load(image, book, fixedRatio = false)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** 新版网格卡片：封面完整展示，信息区独立排版，不继承旧列表卡片布局。 */
@Composable
fun NewWorkGridCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val aspect = data.coverAspect?.takeIf { it in 0.5f..1.9f } ?: defaultWorkCoverAspect(data.mediaKind)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            NewWorkCover(book, data, Modifier.fillMaxWidth())
            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.68f),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    book.workMediaLabel(),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (data.mediaKind == WorkMediaKind.Video) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.48f))
                        .padding(5.dp),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        }
        Text(
            data.title,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        data.subtitle?.takeIf(String::isNotBlank)?.let {
            Text(
                it,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 新版图文卡片：封面、作者、简介和最新章节分层显示。 */
@Composable
fun NewWorkRowCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NewWorkCover(book, data, Modifier.width(116.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(5.dp)) {
                    Text(
                        book.workMediaLabel(),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Text(
                    data.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            data.subtitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            data.summary?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            book.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
                Text("更新：$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 纯文字卡片：为不需要封面的来源提供紧凑信息流。 */
@Composable
fun NewWorkTextCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(data.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(book.workMediaLabel(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            data.subtitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        data.summary?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        book.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
            Spacer(Modifier.height(1.dp))
            Text("更新：$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
