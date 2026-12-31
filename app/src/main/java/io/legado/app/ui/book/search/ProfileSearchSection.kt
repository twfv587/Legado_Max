package io.legado.app.ui.book.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.displaySourceLabel
import io.legado.app.model.jsSource.displayTypeLabel
import io.legado.app.model.jsSource.favoriteIdentityKey
import io.legado.app.ui.book.info.ProfileAvatarImage
import io.legado.app.ui.theme.appCardSurface

/**
 * 搜索结果顶部的人物区：横排头像卡，点击进人物详情。
 * 只在书源声明 profileSearch 且返回人物时出现；旧书源不显示此区。
 */
@Composable
fun ProfileSearchSection(
    profiles: List<Profile>,
    onOpenProfile: (Profile) -> Unit,
    modifier: Modifier = Modifier,
    showSourceLabel: Boolean = true,
) {
    if (profiles.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "人物",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
        ) {
            items(profiles, key = { it.favoriteIdentityKey() }) { profile ->
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier.width(84.dp)
                        .appCardSurface(shape)
                        .clip(shape)
                        .clickable { onOpenProfile(profile) }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 首字垫底：头像为空或加载失败时不露空白圆。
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
                        if (showSourceLabel) {
                            "${profile.displayTypeLabel()} · ${profile.displaySourceLabel()}"
                        } else {
                            profile.displayTypeLabel()
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
