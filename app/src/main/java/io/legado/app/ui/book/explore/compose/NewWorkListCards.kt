package io.legado.app.ui.book.explore.compose

import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.combinedClickable\nimport androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width\nimport androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.help.glide.CoverLoader
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.defaultWorkCoverAspect
import io.legado.app.ui.widgets.work.WorkCoverBadges
import io.legado.app.ui.theme.appCardSurface

private fun SearchBook.workMediaLabel(): String = when {
    (type and io.legado.app.constant.BookType.video) != 0 -> "视频"
    (type and io.legado.app.constant.BookType.audio) != 0 -> "音频"
    (type and io.legado.app.constant.BookType.image) != 0 -> "图集"
    (type and io.legado.app.constant.BookType.text) != 0 -> "小说"
    else -> "作品"
}

@Composable
private fun NewWorkCover(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    aspectOverride: Float? = null,
    coverSlotHeight: Dp? = null,
    overlayTitle: String? = null,
    coverOverlay: @Composable BoxScope.() -> Unit = {},
) {
    val aspect = aspectOverride?.takeIf { it in 0.5f..1.9f }
        ?: data.coverAspect?.takeIf { it in 0.5f..1.9f }
        ?: defaultWorkCoverAspect(data.mediaKind)
    Box(
        modifier = modifier
            .then(if (coverSlotHeight == null) Modifier.aspectRatio(aspect) else Modifier.height(coverSlotHeight))
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val imageModifier = if (coverSlotHeight == null) Modifier.fillMaxSize() else {
                val imageWidth = minOf(maxWidth, maxHeight * aspect)
                Modifier.width(imageWidth).height(imageWidth / aspect)
            }
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = true
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { image ->
                    val key = listOf(book.origin, book.bookUrl, book.coverUrl, book.name, book.author).joinToString("|")
                    if (image.tag != key) {
                        image.tag = key
                        CoverLoader.load(image, book, fixedRatio = false)
                    }
                },
                modifier = imageModifier,
            )
        }
        overlayTitle?.takeIf(String::isNotBlank)?.let {
            Text(
                it,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to androidx.compose.ui.graphics.Color.Transparent,
                        1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.68f),
                    )).padding(horizontal = 7.dp, vertical = 6.dp),
                color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        coverOverlay()
        WorkCoverBadges(
            category = data.coverBadge,
            duration = data.duration,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** 网格作品卡片主体使用原生 Android View；书架/首页等宿主可在卡片外叠加业务状态标记。 */
@Composable
fun NewWorkGridCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    coverAspectOverride: Float? = null,
    coverSlotHeight: Dp? = null,
    showTitleBelow: Boolean = true,
    overlayTitle: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    AndroidView(
        modifier = modifier,
        factory = { context -> NativeWorkGridCardView(context) },
        update = { view ->
            view.bind(
                book = book,
                data = data,
                aspectOverride = coverAspectOverride,
                coverSlotHeightDp = coverSlotHeight?.value,
                showTitleBelow = showTitleBelow,
                titleOnCover = overlayTitle,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        },
    )
}

/** 新版图文行卡片暂保留原扩展插槽；下一阶段将书架状态与扩展信息一并迁移为原生子 View。 */
@Composable
fun NewWorkRowCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    coverOverlay: @Composable BoxScope.() -> Unit = {},
    extraContent: @Composable ColumnScope.() -> Unit = {},
    glassSurface: Boolean = true,
) {
    val rowShape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .appCardSurface(rowShape, enabled = glassSurface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NewWorkCover(book, data, Modifier.width(116.dp), coverOverlay = coverOverlay)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
            data.summary?.takeIf { it.isNotBlank() && it != book.latestChapterTitle }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            book.latestChapterTitle?.takeIf(String::isNotBlank)?.let {
                Text("更新：$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            extraContent()
        }
    }
}
