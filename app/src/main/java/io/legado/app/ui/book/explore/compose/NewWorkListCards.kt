package io.legado.app.ui.book.explore.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.WorkRowExtras
import io.legado.app.ui.widgets.work.WorkGridExtras

/** Shared grid card backed entirely by native Android Views. */
@Composable
fun NewWorkGridCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    coverAspectOverride: Float? = null,
    coverSlotHeight: Dp? = null,
    showTitleBelow: Boolean = true,
    overlayTitle: String? = null,
    extras: WorkGridExtras = WorkGridExtras(),
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    AndroidView(
        modifier = modifier,
        factory = { context -> NativeWorkGridCardView(context) },
        update = { view ->
            view.bind(
                book = book,
                data = data,
                aspectOverride = coverAspectOverride,
                coverSlotHeightDp = coverSlotHeight?.value,
                showTitleBelow = showTitleBelow,
                titleOnCover = overlayTitle,
                extras = extras,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        },
    )
}

/** Shared row card backed entirely by native Android Views. */
@Composable
fun NewWorkRowCard(
    book: SearchBook,
    data: WorkCardData,
    modifier: Modifier = Modifier,
    extras: WorkRowExtras = WorkRowExtras(),
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    // 嵌在外层玻璃容器里时传 false，去掉内层卡底只留一层纯玻璃。
    showCardBackground: Boolean = true,
) {
    AndroidView(
        modifier = modifier,
        factory = { context -> NativeWorkRowCardView(context) },
        update = { view ->
            view.bind(
                book = book,
                data = data,
                extras = extras,
                onClick = onClick,
                onLongClick = onLongClick,
                showBackground = showCardBackground,
            )
        },
    )
}
