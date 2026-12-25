package io.legado.app.ui.main.homepage.modules

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.legado.app.ui.main.homepage.HomepageBookItemUi

/** 瀑布流中的单个作品也使用新版发现页网格卡片，点击和长按行为由调用方传入。 */
@Composable
fun WaterfallItem(
    book: HomepageBookItemUi,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HomepageNewWorkGridItem(
        item = book,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}
