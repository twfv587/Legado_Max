package io.legado.app.ui.main.bookshelf.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.ui.theme.rememberIsBlackGoldTheme

/** 书架内容切换：普通作品与已收藏人物使用各自的数据模型。 */
@Composable
fun BookshelfContentSwitcher(
    showProfiles: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBlackGold = rememberIsBlackGoldTheme()
    val switcherSurface = if (isBlackGold) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Row(
        // ComposeView 在 XML 里 match_parent 会给根节点精确宽度约束，
        // 不 wrap 的话背景条拉满整行、看起来像分段条；强制自适应左对齐。
        modifier = modifier
            .wrapContentWidth(Alignment.Start)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (isBlackGold) Modifier.background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f),
                        )
                    )
                ) else Modifier.background(switcherSurface)
            )
            .then(
                if (isBlackGold) Modifier.border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(999.dp),
                ) else Modifier
            )
            .padding(3.dp),
    ) {
        SwitchItem(
            text = "作品",
            selected = !showProfiles,
            modifier = Modifier,
            onClick = { onSelect(false) },
            isBlackGold = isBlackGold,
        )
        SwitchItem(
            text = "人物",
            selected = showProfiles,
            modifier = Modifier,
            onClick = { onSelect(true) },
            isBlackGold = isBlackGold,
        )
    }
}

@Composable
private fun SwitchItem(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    isBlackGold: Boolean,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else if (isBlackGold) MaterialTheme.colorScheme.surfaceContainerLow
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .then(
                if (selected && isBlackGold) Modifier.border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(999.dp),
                ) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
