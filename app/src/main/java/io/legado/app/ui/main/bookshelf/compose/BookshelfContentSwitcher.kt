package io.legado.app.ui.main.bookshelf.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.ui.theme.rememberIsBlackGoldTheme
import io.legado.app.utils.DevicePerformanceUtils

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
    val useLiveGlass = isBlackGold && !showProfiles && DevicePerformanceUtils.supportsRealtimeGlass
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (useLiveGlass) Modifier
                else Modifier.background(switcherSurface)
            )
            .then(
                if (isBlackGold) Modifier.border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(12.dp),
                ) else Modifier
            )
            .padding(3.dp),
    ) {
        SwitchItem(
            text = "作品",
            selected = !showProfiles,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(false) },
            isBlackGold = isBlackGold,
            useLiveGlass = useLiveGlass,
        )
        SwitchItem(
            text = "人物",
            selected = showProfiles,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(true) },
            isBlackGold = isBlackGold,
            useLiveGlass = useLiveGlass,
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
    useLiveGlass: Boolean,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else if (useLiveGlass) MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.24f)
                else if (isBlackGold) MaterialTheme.colorScheme.surfaceContainerLow
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .then(
                if (selected && isBlackGold) Modifier.border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(9.dp),
                ) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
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
