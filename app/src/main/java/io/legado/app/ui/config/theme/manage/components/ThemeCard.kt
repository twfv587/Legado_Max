package io.legado.app.ui.config.theme.manage.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import io.legado.app.R
import io.legado.app.ui.config.theme.manage.ThemeItem
import io.legado.app.ui.config.widget.ConfigActionButton
import io.legado.app.ui.config.widget.ConfigBadge
import io.legado.app.ui.theme.GradientBackground
import io.legado.app.ui.theme.appCardContainerColor
import io.legado.app.ui.theme.appCardSurface

private fun parseColorOrDefault(hex: String, default: Int): Int =
    runCatching { hex.toColorInt() }.getOrDefault(default)

/** A版主题卡片：假玻璃 + 渐变预览条 + 已应用强调色描边，功能保留应用/编辑/复制/导出(分享)/删除。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThemeCard(
    item: ThemeItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isCurrent: Boolean = false,
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit,
) {
    val config = item.config
    val accentColor = remember(config.accentColor) {
        parseColorOrDefault(config.accentColor, 0xFF8BC34A.toInt())
    }
    val backgroundColor = remember(config.backgroundColor) {
        parseColorOrDefault(config.backgroundColor, 0xFFF5F5F5.toInt())
    }
    // 预览必须复刻实际背景：主题 backgroundColor 实底 + 低透明度径向光晕。
    // 旧版把颜色球原色做线性渐变铺满，饱和度远高于实际（实际 alpha 仅约强度*球强度*0.55%），故不准。
    val previewBalls = remember(config.gradientBalls) {
        GradientBackground.decodeBalls(config.gradientBalls)
    }
    val previewGlowColor = remember(config.gradientColor, accentColor) {
        config.gradientColor?.let { runCatching { it.toColorInt() }.getOrNull() } ?: accentColor
    }
    val onColor = MaterialTheme.colorScheme.onSurface
    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    val shape = RoundedCornerShape(16.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .appCardSurface(shape)
            .then(
                if (isCurrent) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            ),
        shape = shape,
        color = appCardContainerColor(MaterialTheme.colorScheme.surface),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (isMultiSelectMode) onToggleSelect() },
                    onLongClick = { if (!isMultiSelectMode) onLongClick() },
                )
                .padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(backgroundColor))
            ) {
                if (config.gradientEnabled && config.gradientIntensity > 0) {
                    Canvas(Modifier.fillMaxSize()) {
                        // 预览条是整屏等比缩影：半径按屏幕高宽比 2.17 换算，
                        // 否则光晕比实际浓 2 倍多（见 ThemeEditPage.GradientHaloCanvas）
                        val radius = size.width * 2.17f *
                            config.gradientRange.coerceIn(20, 100) / 100f
                        fun halo(cx: Float, cy: Float, color: Color, r: Float = radius) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(color, Color.Transparent),
                                    center = Offset(cx, cy),
                                    radius = r.coerceAtLeast(1f),
                                )
                            )
                        }
                        if (config.gradientMode == 1) {
                            previewBalls.forEach { ball ->
                                val (fx, fy) = GradientBackground.ballCenter(ball.position)
                                val alpha = config.gradientIntensity / 100f *
                                    ball.intensity / 100f * 0.55f
                                halo(
                                    size.width * fx, size.height * fy,
                                    Color(ball.color).copy(alpha = alpha),
                                    radius * ball.size / 60f,
                                )
                            }
                        } else {
                            val alpha = config.gradientIntensity / 100f * 0.45f
                            val color = Color(previewGlowColor).copy(alpha = alpha)
                            when (config.gradientPosition) {
                                0 -> halo(size.width * 0.15f, size.height * 0.08f, color)
                                1 -> halo(size.width * 0.88f, size.height * 0.10f, color)
                                2 -> halo(size.width * 0.5f, size.height * 0.28f, color)
                                else -> {
                                    halo(size.width * 0.12f, size.height * 0.06f, color)
                                    halo(
                                        size.width * 0.92f, size.height * 0.32f,
                                        color.copy(alpha = alpha * 0.7f),
                                    )
                                }
                            }
                        }
                    }
                }
                if (isMultiSelectMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = config.themeName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = onColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isCurrent) {
                    Spacer(Modifier.width(8.dp))
                    ConfigBadge(text = stringResource(R.string.applied), highlighted = true)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (config.isNightTheme) stringResource(R.string.night) else stringResource(R.string.day),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConfigActionButton(
                    text = stringResource(R.string.apply_theme),
                    onClick = onApply,
                    highlighted = isCurrent,
                )
                ConfigActionButton(text = stringResource(R.string.edit_theme), onClick = onEdit)
                ConfigActionButton(text = stringResource(R.string.copy), onClick = onCopy)
                Spacer(Modifier.weight(1f))
                if (!isMultiSelectMode) {
                    IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = stringResource(R.string.share),
                            modifier = Modifier.size(18.dp),
                            tint = iconTint,
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            modifier = Modifier.size(18.dp),
                            tint = iconTint,
                        )
                    }
                }
            }
        }
    }
}
