package io.legado.app.ui.book.info

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.favoriteIdentityKey
import io.legado.app.model.jsSource.displayTypeLabel
import io.legado.app.model.jsSource.displaySourceLabel
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.widget.components.AppImage
import io.legado.app.ui.widgets.work.resolveWorkCoverUrl

/** 书架内的人物收藏网格，不把 Profile 转换成普通 Book。 */
@Composable
fun ProfileFavoritesShelfContent(
    profiles: List<Profile>,
    onOpen: (Profile) -> Unit,
    onRemove: (Profile) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (profiles.isEmpty()) {
        Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "还没有收藏人物",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }

    ProfileFavoritesGrid(
        profiles = profiles,
        onOpen = onOpen,
        onRemove = onRemove,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
    )
}

/**
 * 人物收藏网格（书架与独立人物书架页共用）：
 * 圆形头像为主、姓名在下，类型/来源小字一行；列数按宽度自适应，
 * 手机约 4 列、宽屏更多。玻璃卡片走通用 appCardSurface，与作品卡片同材质。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProfileFavoritesGrid(
    profiles: List<Profile>,
    onOpen: (Profile) -> Unit,
    onRemove: (Profile) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 72.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = profiles,
            key = { it.favoriteIdentityKey() },
        ) { profile ->
            val shape = RoundedCornerShape(16.dp)
            var menuExpanded by remember(profile.favoriteIdentityKey()) { mutableStateOf(false) }
            Box(
                Modifier.fillMaxWidth()
                    .appCardSurface(shape)
                    .clip(shape)
                    .combinedClickable(
                        onClick = { onOpen(profile) },
                        onLongClick = { menuExpanded = true },
                    )
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier.size(58.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 首字垫底：头像为空或加载失败时仍有占位，不露空白圆。
                        Text(
                            profile.name.take(1),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (!profile.avatarUrl.isNullOrBlank()) {
                            ProfileAvatarImage(profile, Modifier.fillMaxSize())
                        }
                    }
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "${profile.displayTypeLabel()} · ${profile.displaySourceLabel()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                IconButton(
                    onClick = { onRemove(profile) },
                    modifier = Modifier.align(Alignment.TopEnd).size(30.dp),
                ) {
                    Icon(
                        Icons.Default.BookmarkBorder,
                        contentDescription = "移出人物书架",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                }
                // 长按菜单：单层主题色底、无内层白框；移除入口与右上角图标并存。
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp,
                ) {
                    DropdownMenuItem(
                        text = { Text("查看详情") },
                        onClick = {
                            menuExpanded = false
                            onOpen(profile)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "移出人物书架",
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRemove(profile)
                        },
                    )
                }
            }
        }
    }
}

/**
 * 人物头像统一加载：与详情页一致走带来源的通道（书源请求头/Cookie/图片解码），
 * 相对地址先按人物主页解析；带 ,{...} 请求选项的地址原样交给加载器解析。
 * 之前书架用裸 Glide 加载 avatarUrl，需要来源请求头的头像在书架不显示、详情页却正常。
 */
@Composable
fun ProfileAvatarImage(profile: Profile, modifier: Modifier = Modifier) {
    val raw = profile.avatarUrl?.trim()?.takeIf(String::isNotBlank) ?: return
    val model = if (raw.contains(",{")) raw else resolveWorkCoverUrl(raw, profile.profileUrl) ?: raw
    AppImage(
        modifier = modifier,
        model = model,
        contentDescription = null,
        sourceOrigin = profile.sourceUrl,
    )
}
