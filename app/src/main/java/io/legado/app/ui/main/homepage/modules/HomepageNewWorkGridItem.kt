package io.legado.app.ui.main.homepage.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.main.homepage.HomepageBookItemUi
import io.legado.app.ui.widgets.work.toWorkCardData

/** 首页所有封面型作品模块共用新版发现页网格卡片及书架状态标记。 */
@Composable
fun HomepageNewWorkGridItem(
    item: HomepageBookItemUi,
    modifier: Modifier = Modifier,
    coverAspectOverride: Float? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Box(modifier = modifier) {
        NewWorkGridCard(
            book = item.book,
            data = item.book.toWorkCardData(),
            modifier = Modifier.fillMaxWidth(),
            coverAspectOverride = coverAspectOverride,
            onClick = onClick,
            onLongClick = onLongClick,
        )
        val shelfIcon = when (item.shelfState) {
            BookShelfState.IN_SHELF -> Icons.Default.Check
            BookShelfState.SAME_NAME_AUTHOR -> Icons.Default.Shuffle
            BookShelfState.NOT_IN_SHELF -> null
        }
        if (shelfIcon != null && AppConfig.bookshelfIconStyle == 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(4.dp),
                    )
                    .padding(2.dp),
            ) {
                Icon(
                    imageVector = shelfIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else if (shelfIcon != null && AppConfig.bookshelfIconStyle == 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}
