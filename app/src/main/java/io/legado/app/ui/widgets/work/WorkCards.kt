package io.legado.app.ui.widgets.work

import android.widget.ImageView
import java.net.URI
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells as LazyGridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import io.legado.app.data.entities.SearchBook
import io.legado.app.constant.BookType

/** Media-aware display metadata shared by discovery, home, search, profiles and detail pages. */
enum class WorkMediaKind { Video, Audio, Manga, Novel, Article, Other }

data class WorkCardData(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val coverAspect: Float? = null,
    val mediaKind: WorkMediaKind = WorkMediaKind.Other,
    val subtitle: String? = null,
    val summary: String? = null,
    val badge: String? = null,
    val coverBadge: String? = null,
    val duration: String? = null,
    val progress: Float? = null,
)

fun resolveWorkCoverUrl(rawUrl: String?, pageUrl: String): String? {
    val raw = rawUrl?.trim()?.takeIf(String::isNotBlank) ?: return null
    return runCatching {
        val candidate = if (raw.startsWith("//")) "https:$raw" else raw
        URI(pageUrl).resolve(candidate).toString()
    }.getOrElse { raw }
}

fun SearchBook.toWorkCardData(mediaKind: WorkMediaKind? = null): WorkCardData = WorkCardData(
    id = bookUrl.ifBlank { name + origin },
    title = name,
    coverUrl = resolveWorkCoverUrl(coverUrl, bookUrl),
    mediaKind = mediaKind ?: when {
        (type and BookType.video) != 0 -> WorkMediaKind.Video
        (type and BookType.audio) != 0 -> WorkMediaKind.Audio
        (type and BookType.image) != 0 -> WorkMediaKind.Manga
        (type and BookType.text) != 0 -> WorkMediaKind.Novel
        else -> WorkMediaKind.Other
    },
    subtitle = author.takeIf(String::isNotBlank),
    summary = latestChapterTitle?.takeIf(String::isNotBlank) ?: intro?.takeIf(String::isNotBlank),
    coverBadge = coverBadge?.trim()?.takeIf(String::isNotBlank),
    duration = duration?.trim()?.takeIf(String::isNotBlank),
)

fun defaultWorkCoverAspect(kind: WorkMediaKind): Float = when (kind) {
    WorkMediaKind.Video, WorkMediaKind.Audio, WorkMediaKind.Article -> 16f / 9f
    WorkMediaKind.Novel, WorkMediaKind.Manga -> 0.72f
    WorkMediaKind.Other -> 0.9f
}

fun gridAspectFor(items: List<WorkCardData>, fallback: WorkMediaKind): Float {
    val values = items.map { it.coverAspect?.takeIf { ratio -> ratio in 0.5f..1.9f } ?: defaultWorkCoverAspect(it.mediaKind) }.sorted()
    return if (values.isEmpty()) defaultWorkCoverAspect(fallback) else values[values.size / 2]
}

/** 封面双角标：左下角分类、右下角视频时长。空字段分别隐藏。 */
@Composable
fun WorkCoverBadges(
    category: String?,
    duration: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxSize().padding(6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        category?.trim()?.takeIf(String::isNotEmpty)?.let {
            Text(
                it,
                modifier = Modifier.clip(RoundedCornerShape(5.dp))
                    .background(androidx.compose.ui.graphics.Color(0xCC1976D2))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } ?: Spacer(Modifier)
        duration?.trim()?.takeIf(String::isNotEmpty)?.let {
            Text(
                it,
                modifier = Modifier.clip(RoundedCornerShape(5.dp))
                    .background(androidx.compose.ui.graphics.Color(0xB3000000))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

/** Image always uses contain: portrait covers letterbox instead of being cropped. */
@Composable
fun WorkCover(
    item: WorkCardData,
    modifier: Modifier = Modifier,
    aspectRatio: Float = item.coverAspect?.takeIf { it in 0.5f..1.9f }
        ?: defaultWorkCoverAspect(item.mediaKind),
) {
    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val url = item.coverUrl?.takeIf(String::isNotBlank)
        if (url != null) {
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = true
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { image ->
                    Glide.with(image.context).load(url).fitCenter().into(image)
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(item.title.take(1).ifBlank { "?" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item.progress?.coerceIn(0f, 1f)?.let { progress ->
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).background(MaterialTheme.colorScheme.primary))
            }
        }
        WorkCoverBadges(
            category = item.coverBadge,
            duration = item.duration,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        item.badge?.takeIf(String::isNotBlank)?.let { badge ->
            Text(
                badge,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun WorkGridCard(
    item: WorkCardData,
    modifier: Modifier = Modifier,
    aspectRatio: Float = item.coverAspect?.takeIf { it in 0.5f..1.9f }
        ?: defaultWorkCoverAspect(item.mediaKind),
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(7.dp),
    ) {
        WorkCover(item, Modifier.fillMaxWidth(), aspectRatio)
        Spacer(Modifier.height(9.dp))
        Text(item.title, Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        item.subtitle?.takeIf(String::isNotBlank)?.let {
            Text(it, Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WorkListCard(
    item: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 9.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WorkCover(
            item,
            Modifier.width(112.dp),
            item.coverAspect?.takeIf { it in 0.5f..1.9f } ?: defaultWorkCoverAspect(item.mediaKind),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.subtitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            item.summary?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun WorkTextCard(
    item: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.subtitle?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item.summary?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun WorkGrid(
    items: List<WorkCardData>,
    modifier: Modifier = Modifier,
    fallbackKind: WorkMediaKind = WorkMediaKind.Other,
    onItemClick: (WorkCardData) -> Unit,
) {
    val aspect = gridAspectFor(items, fallbackKind)
    LazyVerticalGrid(
        columns = LazyGridCells.Adaptive(148.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items, key = { it.id }) { item ->
            WorkGridCard(
                item = item,
                aspectRatio = item.coverAspect?.takeIf { it in 0.5f..1.9f } ?: aspect,
                onClick = { onItemClick(item) },
            )
        }
    }
}

@Composable
fun WorkCarousel(
    items: List<WorkCardData>,
    modifier: Modifier = Modifier,
    onItemClick: (WorkCardData) -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { item ->
            WorkGridCard(
                item = item,
                modifier = Modifier.width(148.dp),
                aspectRatio = item.coverAspect?.takeIf { it in 0.5f..1.9f }
                    ?: defaultWorkCoverAspect(item.mediaKind),
                onClick = { onItemClick(item) },
            )
        }
    }
}
