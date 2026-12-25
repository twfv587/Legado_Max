package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.weight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.main.homepage.HomepageBookItemUi

/** 网格模块：统一使用新版发现页网格作品卡片。 */
@Composable
fun GridModule(
    books: List<HomepageBookItemUi>,
    onClick: (SearchBook, String?) -> Unit,
    onLongClick: ((SearchBook, String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    maxRows: Int? = null,
) {
    if (books.isEmpty() || columns <= 0) return
    var rows = books.chunked(columns)
    if (maxRows != null) rows = rows.take(maxRows)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { item ->
                    HomepageNewWorkGridItem(
                        item = item,
                        modifier = Modifier.weight(1f),
                        onClick = { onClick(item.book, null) },
                        onLongClick = onLongClick?.let { callback -> { callback(item.book, null) } },
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
