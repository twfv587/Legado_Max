package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.legado.app.ui.book.explore.compose.NewWorkRowCard
import io.legado.app.ui.main.homepage.HomepageBookItemUi
import io.legado.app.ui.theme.pageAccentColor
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widgets.work.toWorkCardData

private const val ROWS_PER_PAGE = 5
private val PLACEHOLDER_HEIGHT = 80.dp

/** 分页行为保持不变，排行榜作品行改用新版发现页图文卡片。 */
@Composable
fun GridRankingModule(
    books: List<HomepageBookItemUi>,
    onClick: (HomepageBookItemUi) -> Unit,
    onLongClick: (HomepageBookItemUi) -> Unit,
    onLoadMore: (() -> Unit)? = null,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (books.isEmpty()) return
    val pages = books.chunked(ROWS_PER_PAGE)
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, pages.size - 1),
        pageCount = { pages.size },
    )
    LaunchedEffect(pagerState.currentPage) { onPageChanged(pagerState.currentPage) }
    LaunchedEffect(pagerState.currentPage, pages.size) {
        if (onLoadMore != null && pages.size > 1 && pagerState.currentPage >= pages.lastIndex) onLoadMore()
    }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(end = 100.dp),
        pageSpacing = 12.dp,
        modifier = modifier.fillMaxWidth(),
    ) { pageIndex ->
        val page = pages.getOrNull(pageIndex) ?: return@HorizontalPager
        GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                page.forEachIndexed { rowIndex, item ->
                    val rank = pageIndex * ROWS_PER_PAGE + rowIndex + 1
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = rank.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            fontStyle = if (rank <= 3) FontStyle.Italic else FontStyle.Normal,
                            color = if (rank <= 3) pageAccentColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        // 外层 GlassCard 已是一层纯玻璃，内层作品卡关底，避免双层同底白框。
                        NewWorkRowCard(
                            book = item.book,
                            data = item.book.toWorkCardData(),
                            modifier = Modifier.weight(1f),
                            onClick = { onClick(item) },
                            onLongClick = { onLongClick(item) },
                            showCardBackground = false,
                        )
                    }
                }
                repeat(ROWS_PER_PAGE - page.size) { Spacer(modifier = Modifier.height(PLACEHOLDER_HEIGHT)) }
            }
        }
    }
}
