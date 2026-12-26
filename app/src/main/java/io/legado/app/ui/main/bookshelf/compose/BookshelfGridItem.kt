package io.legado.app.ui.main.bookshelf.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box\nimport androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.theme.AppDimens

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
    val cardModifier = modifier
        .fillMaxWidth()
        .padding(AppDimens.shelfGridItemPadding)
    Box(modifier = cardModifier) {
        NewWorkGridCard(
            book = book,
            data = workData,
            modifier = Modifier.fillMaxWidth(),
            coverAspectOverride = workData.coverAspect,
            coverSlotHeight = BOOKSHELF_GRID_COVER_SLOT_HEIGHT,
            showTitleBelow = displayConfig.showBookName == 0,
            overlayTitle = workData.title.takeIf { displayConfig.showBookName == 2 },
            onClick = { onClick(bookItem) },
            onLongClick = { onLongClick(bookItem) },
        )
        Box(
            modifier = Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(BOOKSHELF_GRID_COVER_SLOT_HEIGHT + 12.dp)
        ) {
            bookItem.readProgress?.let { progress ->
                Box(
                    modifier = Modifier.align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(AppDimens.shelfProgressThickness)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = AppDimens.SHELF_PROGRESS_TRACK_ALPHA))
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(AppDimens.shelfProgressThickness)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            BookshelfItemStatus(
                modifier = Modifier.align(Alignment.TopEnd).padding(AppDimens.shelfBadgeMargin),
                bookItem = bookItem,
                showUnread = displayConfig.showUnread,
                loadingSize = AppDimens.shelfGridLoadingSize,
            )
        }
    }
}