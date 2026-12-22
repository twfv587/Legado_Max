package io.legado.app.ui.main.homepage

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.ui.widgets.work.WorkCover
import io.legado.app.ui.widgets.work.toWorkCardData

/**
 * Compact continue-reading/playing card matching Hentai-Park's recent-history shelf.
 * Playback percentage is intentionally omitted until a reliable normalized progress value
 * is available for every media type; chapter index is not a playback percentage.
 */
@Composable
internal fun HomepageContinueCard(
    book: Book,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val data = book.toSearchBook().toWorkCardData()
    val sourceName = book.originName.trim().ifBlank { book.origin }
    val actionLabel = when {
        (book.type and BookType.video) != 0 || (book.type and BookType.audio) != 0 -> "继续播放"
        else -> "继续阅读"
    }

    Row(
        modifier = Modifier
            .width(width)
            .heightIn(min = 116.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WorkCover(
            item = data,
            modifier = Modifier.width(48.dp),
            aspectRatio = 0.72f,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = book.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "$sourceName · $actionLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
