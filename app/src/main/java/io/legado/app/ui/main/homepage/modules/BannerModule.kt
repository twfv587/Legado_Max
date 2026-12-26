package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.main.homepage.HomepageBookItemUi

/** Banner 作品模块保留横向滚动与紧凑尺寸，卡片主体统一为新版作品卡片。 */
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(books, key = { "${it.book.origin}:${it.book.bookUrl}" }) { item ->
            HomepageNewWorkGridItem(
                item = item,
                modifier = Modifier.width(168.dp),
                onClick = { onClick(item.book, null) },
                onLongClick = onLongClick?.let { callback -> { callback(item.book, null) } },
            )
        }
    }
}
