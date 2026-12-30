package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.book.explore.compose.NewWorkRowCard
import io.legado.app.ui.main.homepage.HomepageBookItemUi
import io.legado.app.ui.theme.pageAccentColor
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widgets.work.toWorkCardData

private const val INITIAL_COUNT = 5
private const val MAX_COUNT = 20

/** 排行榜沿用排名语义，作品主体统一使用新版发现页图文卡片。 */
@Composable
fun RankingModule(
    books: List<HomepageBookItemUi>,
    onClick: (SearchBook, String?) -> Unit,
    onLongClick: ((SearchBook, String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var visibleCount by rememberSaveable { mutableIntStateOf(INITIAL_COUNT) }
    val displayBooks = books.take(visibleCount)
    GlassCard(modifier = modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Column(modifier = Modifier.padding(top = 12.dp)) {
            displayBooks.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        fontStyle = if (index < 3) FontStyle.Italic else FontStyle.Normal,
                        color = if (index < 3) pageAccentColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    // 外层 GlassCard 已是一层纯玻璃，内层作品卡关底，避免双层同底白框。
                    NewWorkRowCard(
                        book = item.book,
                        data = item.book.toWorkCardData(),
                        modifier = Modifier.weight(1f),
                        onClick = { onClick(item.book, null) },
                        onLongClick = onLongClick?.let { callback -> { callback(item.book, null) } },
                        showCardBackground = false,
                    )
                }
            }
            if (books.size > INITIAL_COUNT) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        visibleCount = if (visibleCount == INITIAL_COUNT) MAX_COUNT else INITIAL_COUNT
                    }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val expanded = visibleCount > INITIAL_COUNT
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = if (expanded) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (expanded) stringResource(R.string.homepage_collapse) else stringResource(R.string.homepage_expand_all),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (expanded) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}
