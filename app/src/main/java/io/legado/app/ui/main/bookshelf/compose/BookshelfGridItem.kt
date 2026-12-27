package io.legado.app.ui.main.bookshelf.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.widgets.work.WorkGridExtras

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
    NewWorkGridCard(
        book = book,
        data = workData,
        modifier = cardModifier,
        coverAspectOverride = workData.coverAspect,
        coverSlotHeight = BOOKSHELF_GRID_COVER_SLOT_HEIGHT,
        showTitleBelow = displayConfig.showBookName == 0,
        overlayTitle = workData.title.takeIf { displayConfig.showBookName == 2 },
        extras = WorkGridExtras(
            showUnread = displayConfig.showUnread,
            unreadCount = bookItem.unreadCount,
            hasNewChapter = bookItem.hasNewChapter,
            isUpdating = bookItem.isUpdating,
            readProgress = bookItem.readProgress,
        ),
        onClick = { onClick(bookItem) },
        onLongClick = { onLongClick(bookItem) },
    )
}