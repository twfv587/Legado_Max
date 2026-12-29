package io.legado.app.ui.widgets.work

import java.net.URI
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

/** Optional native grid-card status; shelf-specific overlays are rendered inside the shared card. */
data class WorkGridExtras(
    val showUnread: Boolean = true,
    val unreadCount: Int = 0,
    val hasNewChapter: Boolean = false,
    val isUpdating: Boolean = false,
    val readProgress: Float? = null,
)

/** Optional native row-card details; presentation is rendered by Android Views. */
data class WorkRowExtras(
    val showUnread: Boolean = true,
    val unreadCount: Int = 0,
    val hasNewChapter: Boolean = false,
    val isUpdating: Boolean = false,
    val lastUpdate: String? = null,
    val readingChapter: String? = null,
    val readProgress: Float? = null,
    val chips: List<String> = emptyList(),
    val intro: String? = null,
    val introLines: Int = 2,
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
                    .background(androidx.compose.ui.graphics.Color(0x99000000))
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

