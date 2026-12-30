package io.legado.app.ui.main.explore.compose

import io.legado.app.lib.theme.eInkGrayscale

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.theme.composePanelShape
import androidx.compose.ui.graphics.Color
import io.legado.app.ui.theme.pageSecondaryTextColor
import io.legado.app.ui.widget.components.dialog.AppGlassSurface

/**
 * 发现页的书源条目：标题行 + 展开后的分类区。
 *
 * 交互对齐原实现：点击标题行展开 / 折叠（同时会滚到该行位置）、长按弹书源操作菜单、
 * 展开期间标题行尾部显示加载指示器。菜单里的"刷新"由本组件就地转成 [ExploreKindsState.requestReload]，
 * 因为它影响的只是本行的分类区状态。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreSourceRow(
    modifier: Modifier = Modifier,
    sourceItem: ExploreSourceItem,
    expanded: Boolean,
    controller: ExploreKindsController,
    actions: ExploreSourceActions,
) {
    val kindsState = remember(sourceItem.sourceUrl) { ExploreKindsState() }
    var menuExpanded by remember(sourceItem.sourceUrl) { mutableStateOf(false) }
    // 读快照状态建立重组依赖：长按菜单刷新 / 登录后的规则回调会递增它
    val refreshTick = controller.refreshTick(sourceItem.sourceUrl)

    // 分类求值会跑书源规则（@js: 源还会发请求），折叠状态下不预先求值
    LaunchedEffect(sourceItem.sourceUrl, expanded, refreshTick) {
        if (expanded) {
            kindsState.load(controller, sourceItem.sourceUrl, refreshTick)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = AppDimens.exploreRowHorizontalPadding,
                end = AppDimens.exploreRowHorizontalPadding,
                top = AppDimens.exploreRowTopPadding,
                // 底部不留：相邻条目的间距 = 上内边距，与原根布局 padding(16,12,16,0) 一致；
                // 末行与底栏的间隔由列表的 contentPadding 负责
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 纯玻璃一层（材质透明度可调），不再写死 alpha + 描边叠白框。
                    .appCardSurface(composePanelShape())
                    .combinedClickable(
                        onClick = { actions.onToggleExpand(sourceItem) },
                        onLongClick = { menuExpanded = true },
                    )
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .padding(
                        horizontal = AppDimens.exploreTitleHorizontalPadding,
                        vertical = AppDimens.exploreTitleVerticalPadding,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sourceItem.sourceName,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (kindsState.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(AppDimens.exploreTitleIconSize),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = AppDimens.exploreTitleProgressStroke,
                    )
                    Spacer(modifier = Modifier.width(AppDimens.exploreTitleIconSpacing))
                }
                // 展开状态是整行的语义，箭头只是它的视觉表达（装饰图标，不单独播报）
                Image(
                    painter = painterResource(
                        if (expanded) R.drawable.ic_arrow_down else R.drawable.ic_arrow_right,
                    ),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(pageSecondaryTextColor()),
                    modifier = Modifier.size(AppDimens.exploreTitleIconSize),
                )
            }
            if (menuExpanded) {
                ModalBottomSheet(
                    onDismissRequest = { menuExpanded = false },
                    sheetState = rememberModalBottomSheetState(),
                    // 容器透明、无 tonal 阴影：玻璃底只由内层 AppGlassSurface 画一层，避免双层白框重影；
                    // 拖拽条改在玻璃内自绘，不再占独立底色区。
                    containerColor = Color.Transparent,
                    contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    tonalElevation = 0.dp,
                    dragHandle = null,
                ) {
                    AppGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    ) {
                    // 灰阶贴内容根而非 sheet modifier：sheet 宿主带 offset 平移，贴 modifier 会被图层边界裁掉下半截
                    Column(Modifier.fillMaxWidth().eInkGrayscale().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Box(
                            Modifier.align(Alignment.CenterHorizontally)
                                .padding(top = 2.dp, bottom = 10.dp)
                                .size(width = 36.dp, height = 4.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    RoundedCornerShape(999.dp),
                                ),
                        )
                        Text(
                            sourceItem.sourceName,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        ExploreSourceMenuAction.entries.forEach { action ->
                            if (action == ExploreSourceMenuAction.Login && !sourceItem.hasLoginUrl) {
                                return@forEach
                            }
                            val itemColor = if (action == ExploreSourceMenuAction.Delete) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                            val label = stringResource(action.titleRes())
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(onClick = {
                                        menuExpanded = false
                                        if (action == ExploreSourceMenuAction.Refresh) {
                                            controller.requestRefresh(sourceItem.sourceUrl)
                                        } else {
                                            actions.onMenuAction(sourceItem, action)
                                        }
                                    })
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(action.icon(), contentDescription = label, tint = itemColor, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(label, color = itemColor, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    }
                }
            }
        }
        if (expanded) {
            ExploreKindsContent(
                sourceUrl = sourceItem.sourceUrl,
                kindsState = kindsState,
                controller = controller,
                actions = actions,
            )
        }
    }
}

private fun ExploreSourceMenuAction.icon() = when (this) {
    ExploreSourceMenuAction.Edit -> Icons.Filled.Edit
    ExploreSourceMenuAction.ToTop -> Icons.Filled.ArrowUpward
    ExploreSourceMenuAction.Query -> Icons.Filled.Info
    ExploreSourceMenuAction.Login -> Icons.Filled.AccountCircle
    ExploreSourceMenuAction.Search -> Icons.Filled.Search
    ExploreSourceMenuAction.Refresh -> Icons.Filled.Refresh
    ExploreSourceMenuAction.Delete -> Icons.Filled.Delete
}

/** 菜单文案复用 View 版菜单（[R.menu.explore_item]）的同一批字符串资源 */
private fun ExploreSourceMenuAction.titleRes(): Int = when (this) {
    ExploreSourceMenuAction.Edit -> R.string.edit
    ExploreSourceMenuAction.ToTop -> R.string.to_top
    ExploreSourceMenuAction.Query -> R.string.query
    ExploreSourceMenuAction.Login -> R.string.login
    ExploreSourceMenuAction.Search -> R.string.search
    ExploreSourceMenuAction.Refresh -> R.string.refresh
    ExploreSourceMenuAction.Delete -> R.string.delete
}
