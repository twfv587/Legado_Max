package io.legado.app.ui.main.bookshelf.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.theme.rememberIsBlackGoldTheme

private val BOOKSHELF_GRID_COVER_SLOT_HEIGHT = 144.dp

/**
 * 网格书架使用新版作品卡片。
 * 封面槽位高度固定；2:3 与 16:9 封面分别在槽位内按原比例完整显示，不裁切。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookshelfGridItem(
    modifier: Modifier = Modifier,
    bookItem: BookshelfBookItem,
    displayConfig: BookshelfDisplayConfig,
    onClick: (BookshelfBookItem) -> Unit,
    onLongClick: (BookshelfBookItem) -> Unit,
) {
    val (book, workData) = bookItem.toWorkCardModels()
    val isBlackGold = rememberIsBlackGoldTheme()
    val cardModifier = modifier
        .fillMaxWidth()
        .padding(AppDimens.shelfGridItemPadding)
        .then(
            if (isBlackGold) Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.80f),
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f),
                        )
                    )
                )
                .border(
                    width = 0.9.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.32f),
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(6.dp)
            else Modifier
        )
    NewWorkGridCard(
        book = book,
        data = workData,
        modifier = cardModifier,
        coverAspectOverride = workData.coverAspect,
        coverSlotHeight = BOOKSHELF_GRID_COVER_SLOT_HEIGHT,
        showTitleBelow = displayConfig.showBookName == 0,
        overlayTitle = workData.title.takeIf { displayConfig.showBookName == 2 },
        coverOverlay = {
            bookItem.readProgress?.let { progress ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(AppDimens.shelfProgressThickness)
                        .background(
                            MaterialTheme.colorScheme.primary
                                .copy(alpha = AppDimens.SHELF_PROGRESS_TRACK_ALPHA)
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(AppDimens.shelfProgressThickness)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            BookshelfItemStatus(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(AppDimens.shelfBadgeMargin),
                bookItem = bookItem,
                showUnread = displayConfig.showUnread,
                loadingSize = AppDimens.shelfGridLoadingSize,
            )
        },
        onClick = { onClick(bookItem) },
        onLongClick = { onLongClick(bookItem) },
    )
}
