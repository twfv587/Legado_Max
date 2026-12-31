package io.legado.app.ui.book.info

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.favoriteIdentityKey
import io.legado.app.model.jsSource.displayTypeLabel
import io.legado.app.model.jsSource.displaySourceLabel
import io.legado.app.ui.widget.components.AppImage
import io.legado.app.ui.widgets.work.resolveWorkCoverUrl

/** 书架内的人物收藏列表，不把 Profile 转换成普通 Book。 */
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = profiles,
            key = { it.favoriteIdentityKey() },
        ) { profile ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(profile) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${profile.displayTypeLabel()} · ${profile.displaySourceLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onRemove(profile) }) {
                        Icon(
                            Icons.Default.BookmarkBorder,
                            contentDescription = "移出人物书架",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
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
