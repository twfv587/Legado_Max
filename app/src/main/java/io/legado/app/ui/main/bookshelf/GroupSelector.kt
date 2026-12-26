package io.legado.app.ui.main.bookshelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.ui.theme.rememberIsBlackGoldTheme

/**
 * 分组选择器，横向滚动列表展示所有分组。
 */
@Composable
internal fun GroupSelector(
    groups: List<BookshelfTagGroupUi>,
    selectedGroupId: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.groupId }) { group ->
            val selected = group.groupId == selectedGroupId
            val isBlackGoldTheme = rememberIsBlackGoldTheme()
            val shape = RoundedCornerShape(12.dp)
            Surface(
                modifier = Modifier.clickable { onSelect(group.groupId) }.then(
                    if (isBlackGoldTheme) {
                        Modifier.border(
                            BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(
                                    alpha = if (selected) 0.34f else 0.18f,
                                ),
                            ),
                            shape,
                        )
                    } else {
                        Modifier
                    },
                ),
                shape = shape,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                Text(
                    text = "${group.groupName} · ${group.tags.size}",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
