package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.widgets.work.WorkCardData

/** 列表工具栏的统一外观容器；各页面通过 slot 保留自己的业务按钮与回调。 */
@Composable
internal fun UnifiedListToolbar(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        content = content,
    )
}

internal enum class UnifiedWorkLayout {
    GRID,
    ROW,
    TEXT,
}

/** 所有作品列表入口共用的卡片分发器，作品数据和角标仍由 WorkCardData 提供。 */
@Composable
internal fun UnifiedWorkCard(
    book: SearchBook,
    data: WorkCardData,
    layout: UnifiedWorkLayout,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    when (layout) {
        UnifiedWorkLayout.GRID -> NewWorkGridCard(book, data, modifier, onClick = onClick, onLongClick = onLongClick)
        UnifiedWorkLayout.TEXT -> NewWorkTextCard(book, data, modifier, onClick = onClick, onLongClick = onLongClick)
        UnifiedWorkLayout.ROW -> NewWorkRowCard(book, data, modifier, onClick = onClick, onLongClick = onLongClick)
    }
}

/** 人物目录的专用卡片：只显示头像和姓名，不附加作品数量等作品维度信息。 */
@Composable
internal fun ProfileAvatarCard(
    profile: Profile,
    onClick: () -> Unit,
    avatar: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        avatar()
        Text(
            text = profile.name,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** 统一初始加载、空结果与错误状态的展示。 */
@Composable
internal fun UnifiedListState(
    loading: Boolean,
    error: String?,
    emptyMessage: String,
    onRetry: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator()
            error != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(error, color = MaterialTheme.colorScheme.error)
                if (onRetry != null) {
                    Button(onClick = onRetry) { Text("重试") }
                }
            }
            else -> Text(
                emptyMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}
