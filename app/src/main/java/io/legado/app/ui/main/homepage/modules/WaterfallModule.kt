package io.legado.app.ui.main.homepage.modules

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.main.homepage.HomepageBookItemUi
import io.legado.app.ui.widgets.work.toWorkCardData

/** 瀑布流单项使用新版发现页网格作品卡片，保留外部瀑布流容器的列布局。 */
@Composable
fun WaterfallItem(
    book: HomepageBookItemUi,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NewWorkGridCard(
        book = book.book,
        data = book.book.toWorkCardData(),
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        onLongClick = onLongClick,
    )
}
