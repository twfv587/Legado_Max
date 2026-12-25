package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.main.homepage.HomepageBookItemUi
import io.legado.app.ui.widgets.work.toWorkCardData

/** 横向封面模块复用新版发现页网格作品卡片。 */
@Composable
fun BannerModule(
    books: List<HomepageBookItemUi>,
    onClick: (SearchBook, String?) -> Unit,
    onLongClick: ((SearchBook, String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (books.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(books, key = { index, item -> "${item.book.bookUrl}:$index" }) { _, item ->
            NewWorkGridCard(
                book = item.book,
                data = item.book.toWorkCardData(),
                modifier = Modifier.width(112.dp),
                onClick = { onClick(item.book, null) },
                onLongClick = onLongClick?.let { callback -> { callback(item.book, null) } },
            )
        }
    }
}
