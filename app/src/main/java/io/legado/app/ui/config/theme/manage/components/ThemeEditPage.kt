package io.legado.app.ui.config.theme.manage.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.toColorInt
import io.legado.app.R
import io.legado.app.help.config.ThemeConfig
import io.legado.app.lib.theme.eInkGrayscale
import io.legado.app.ui.theme.GradientBackground
import io.legado.app.ui.widget.components.dialog.AppColorPickerDialog
import io.legado.app.utils.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 主题编辑页（替代旧编辑弹窗）：全屏页，顶部实时预览所见即所得，
 * 名称/模式/颜色点选/背景图片/顶栏透明/背景渐变卡片一页改完，
 * 保存走原 ViewModel.saveEditedTheme，日夜独立（draft.isNightTheme）。
 * 渐变设置绑 draft 的 gradient* 字段，随主题保存，应用主题时写入 prefs；
 * 不再像旧列表卡片那样直接改当前模式 prefs（改非当前主题会串）。
 */
@Composable
fun ThemeEditPage(
    draft: ThemeConfig.Config?,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onSelectImage: () -> Unit,
    onUpdateDraft: ((ThemeConfig.Config) -> ThemeConfig.Config) -> Unit,
) {
    val config = draft ?: return
    var pickingKey by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .eInkGrayscale(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "←",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(
                    text = stringResource(if (isNew) R.string.add_theme else R.string.edit_theme),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                val canSave = config.themeName.isNotBlank()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (canSave) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable(enabled = canSave, onClick = onSave)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "保存",
                        color = if (canSave) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ThemeLivePreview(config)

                EditCard {
                    OutlinedTextField(
                        value = config.themeName,
                        onValueChange = { name ->
                            onUpdateDraft { cfg -> cfg.copy(themeName = name) }
                        },
                        label = { Text(stringResource(R.string.theme_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("模式", style = MaterialTheme.typography.bodyMedium)
                        FilterChip(
                            selected = !config.isNightTheme,
                            onClick = {
                                onUpdateDraft { cfg -> cfg.copy(isNightTheme = false) }
                            },
                            label = { Text(stringResource(R.string.day)) },
                        )
                        FilterChip(
                            selected = config.isNightTheme,
                            onClick = {
                                onUpdateDraft { cfg -> cfg.copy(isNightTheme = true) }
                            },
                            label = { Text(stringResource(R.string.night)) },
                        )
                    }
                }

                EditCard {
                    Text(
                        "颜色",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    ColorDotRow(
                        title = stringResource(R.string.accent_color),
                        hexColor = config.accentColor,
                        onClick = { pickingKey = "accentColor" },
                    )
                    ColorDotRow(
                        title = stringResource(R.string.background_color),
                        hexColor = config.backgroundColor,
                        onClick = { pickingKey = "backgroundColor" },
                    )
                    ColorDotRow(
                        title = stringResource(R.string.primary),
                        hexColor = config.primaryColor,
                        onClick = { pickingKey = "primaryColor" },
                    )
                    ColorDotRow(
                        title = stringResource(R.string.bottom_background_color),
                        hexColor = config.bottomBackground,
                        onClick = { pickingKey = "bottomBackground" },
                    )
                }

                GradientEditCard(config = config, onUpdateDraft = onUpdateDraft)

                EditCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.top_bar_transparent),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                stringResource(R.string.top_bar_transparent_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = config.transparentNavBar,
                            onCheckedChange = { checked ->
                                onUpdateDraft { cfg -> cfg.copy(transparentNavBar = checked) }
                            },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    BackgroundImageRow(
                        path = config.backgroundImgPath,
                        onClick = onSelectImage,
                        onClear = {
                            onUpdateDraft { cfg ->
                                cfg.copy(backgroundImgPath = null, backgroundImgBlur = 0)
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${stringResource(R.string.background_image_blurring)} ${config.backgroundImgBlur}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = config.backgroundImgBlur.toFloat(),
                        onValueChange = { blur ->
                            onUpdateDraft { cfg -> cfg.copy(backgroundImgBlur = blur.toInt()) }
                        },
                        valueRange = 0f..25f,
                        colors = sliderColors(),
                    )
                }
            }
        }
    }

    pickingKey?.let { key ->
        val currentHex = when (key) {
            "accentColor" -> config.accentColor
            "backgroundColor" -> config.backgroundColor
            "primaryColor" -> config.primaryColor
            else -> config.bottomBackground
        }
        AppColorPickerDialog(
            initialColor = parseColor(currentHex, 0xFF0F766E.toInt()),
            onDismiss = { pickingKey = null },
            onConfirm = { color ->
                val hex = "#%08X".format(color)
                onUpdateDraft { cfg ->
                    when (key) {
                        "accentColor" -> cfg.copy(accentColor = hex)
                        "backgroundColor" -> cfg.copy(backgroundColor = hex)
                        "primaryColor" -> cfg.copy(primaryColor = hex)
                        else -> cfg.copy(bottomBackground = hex)
                    }
                }
                pickingKey = null
            },
        )
    }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = MaterialTheme.colorScheme.primary,
    activeTrackColor = MaterialTheme.colorScheme.primary,
    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
)

@Composable
private fun EditCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
    ) {
        content()
    }
}

private fun parseColor(hex: String, default: Int): Int =
    runCatching { hex.toColorInt() }.getOrDefault(default)

/**
 * 实时预览：背景色实底 + 与实际背景同一公式的径向光晕（alpha=强度×球强度×0.55%），
 * 所见即所得；旧编辑弹窗无预览、主题卡预览曾把颜色球原色铺满导致背景色不准。
 * 有背景图时显示图片（虚化在应用时生效，预览不渲染虚化）。
 */
@Composable
private fun ThemeLivePreview(config: ThemeConfig.Config) {
    val bg = Color(parseColor(config.backgroundColor, 0xFFF5F5F5.toInt()))
    val accent = Color(parseColor(config.accentColor, 0xFF0F766E.toInt()))
    val bottom = Color(parseColor(config.bottomBackground, 0xFFF5F5F5.toInt()))
    // 与 LegadoTheme 同一对比度阈值 0.18：饱和中色背景配深色文字
    val onBg = if (bg.luminance() >= 0.18f) Color(0xFF222222) else Color.White
    val thumbnail: ImageBitmap? by produceState<ImageBitmap?>(
        initialValue = null, config.backgroundImgPath,
    ) {
        value = withContext(Dispatchers.IO) {
            val path = config.backgroundImgPath
            if (path.isNullOrBlank()) null
            else runCatching { BitmapUtils.decodeBitmap(path, 512)?.asImageBitmap() }
                .getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                RoundedCornerShape(16.dp),
            ),
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (config.gradientEnabled && config.gradientIntensity > 0) {
            GradientHaloCanvas(config, accent, Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "书架",
                color = onBg,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(
                        "全部",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(
                        "小说",
                        color = onBg,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(bottom),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(5) { index ->
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == 1) accent
                            else onBg.copy(alpha = 0.35f)
                        ),
                )
            }
        }
    }
}

/** 与 GradientBackground.GlowDrawable / ThemeCard 预览同一公式的光晕绘制。 */
@Composable
private fun GradientHaloCanvas(
    config: ThemeConfig.Config,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val balls = remember(config.gradientBalls) {
        GradientBackground.decodeBalls(config.gradientBalls)
    }
    val glowColor = remember(config.gradientColor, accent) {
        config.gradientColor?.let { runCatching { Color(it.toColorInt()) }.getOrNull() }
            ?: accent
    }
    Canvas(modifier = modifier) {
        // 预览框是整屏的等比缩影：实际半径按屏幕高度（约 2.17 倍宽）算，
        // 预览若按框宽算半径会小 2.17 倍，光晕过浓、颜色比实际饱和得多。
        val baseRadius = size.width * 2.17f *
            config.gradientRange.coerceIn(20, 100) / 100f
        fun halo(cx: Float, cy: Float, color: Color, radius: Float) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius.coerceAtLeast(1f),
                ),
            )
        }
        if (config.gradientMode == 1) {
            balls.forEach { ball ->
                val (fx, fy) = GradientBackground.ballCenter(ball.position)
                val alpha = config.gradientIntensity / 100f *
                    ball.intensity / 100f * 0.55f
                halo(
                    size.width * fx, size.height * fy,
                    Color(ball.color).copy(alpha = alpha),
                    baseRadius * ball.size / 60f,
                )
            }
        } else {
            val alpha = config.gradientIntensity / 100f * 0.45f
            val centers = when (config.gradientPosition) {
                0 -> listOf(0.15f to 0.08f)
                1 -> listOf(0.88f to 0.10f)
                2 -> listOf(0.5f to 0.28f)
                else -> listOf(0.12f to 0.06f, 0.92f to 0.32f)
            }
            centers.forEachIndexed { index, (fx, fy) ->
                halo(
                    size.width * fx, size.height * fy,
                    glowColor.copy(alpha = if (index == 0) alpha else alpha * 0.7f),
                    baseRadius,
                )
            }
        }
    }
}

@Composable
private fun ColorDotRow(title: String, hexColor: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(parseColor(hexColor, 0xFF808080.toInt())))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            hexColor.uppercase(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BackgroundImageRow(path: String?, onClick: () -> Unit, onClear: () -> Unit) {
    val fileName = remember(path) {
        path?.substringAfterLast('/')?.substringAfterLast('\\')?.ifBlank { path }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.background_image),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = fileName ?: stringResource(R.string.select_image),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f),
        )
        if (path != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.clear),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * 背景渐变设置卡片（原主题列表卡片原样移入编辑页）：
 * 开关、多色拼接/单色光晕、实时预览、预设、颜色球增删（最多6）、
 * 光晕色（跟随主题/自定义调色板）、位置、总强度/范围滑杆。
 * 全部绑 draft，保存随主题落盘。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GradientEditCard(
    config: ThemeConfig.Config,
    onUpdateDraft: ((ThemeConfig.Config) -> ThemeConfig.Config) -> Unit,
) {
    var editingBall by remember { mutableStateOf<Int?>(null) }
    var pickingGlow by remember { mutableStateOf(false) }
    val balls = remember(config.gradientBalls) {
        GradientBackground.decodeBalls(config.gradientBalls)
    }
    fun updateBalls(next: List<GradientBackground.Ball>) {
        onUpdateDraft { cfg -> cfg.copy(gradientBalls = GradientBackground.encodeBalls(next)) }
    }

    EditCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "背景渐变",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = config.gradientEnabled,
                onCheckedChange = { enabled ->
                    onUpdateDraft { cfg -> cfg.copy(gradientEnabled = enabled) }
                },
            )
        }
        if (config.gradientEnabled) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = config.gradientMode == 1,
                    onClick = { onUpdateDraft { cfg -> cfg.copy(gradientMode = 1) } },
                    label = { Text("多色拼接") },
                )
                FilterChip(
                    selected = config.gradientMode == 0,
                    onClick = { onUpdateDraft { cfg -> cfg.copy(gradientMode = 0) } },
                    label = { Text("单色光晕") },
                )
            }
            Spacer(Modifier.height(10.dp))
            // 卡片内实时预览：底色用主题背景色，与顶部预览/实际背景一致
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(parseColor(config.backgroundColor, 0xFFF5F5F5.toInt()))),
            ) {
                GradientHaloCanvas(
                    config = config,
                    accent = Color(parseColor(config.accentColor, 0xFF0F766E.toInt())),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(10.dp))
            if (config.gradientMode == 1) {
                Text("预设", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientBackground.presets().forEach { (name, preset) ->
                        FilterChip(
                            selected = balls == preset,
                            onClick = { updateBalls(preset) },
                            label = { Text(name) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "颜色球（点按编辑，长按删除，＋添加，最多6个）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    balls.forEachIndexed { index, ball ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(ball.color))
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                .combinedClickable(
                                    onClick = { editingBall = index },
                                    onLongClick = {
                                        if (balls.size > 1) {
                                            updateBalls(
                                                balls.filterIndexed { i, _ -> i != index }
                                            )
                                            editingBall = null
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${index + 1}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    if (balls.size < 6) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                )
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    CircleShape,
                                )
                                .clickable {
                                    val palette = listOf(
                                        0xFFF472B6, 0xFFFB923C, 0xFF14B8A6,
                                        0xFF818CF8, 0xFF22D3EE, 0xFFF59E0B,
                                    )
                                    updateBalls(
                                        balls + GradientBackground.Ball(
                                            palette[balls.size % palette.size].toInt(),
                                            (balls.size * 2) % 9, 70, 70,
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "＋",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("光晕色", style = MaterialTheme.typography.bodyMedium)
                    FilterChip(
                        selected = config.gradientColor == null,
                        onClick = {
                            onUpdateDraft { cfg -> cfg.copy(gradientColor = null) }
                        },
                        label = { Text("跟随主题") },
                    )
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                Color(
                                    config.gradientColor?.let {
                                        parseColor(it, 0xFF0F766E.toInt())
                                    } ?: parseColor(config.accentColor, 0xFF0F766E.toInt())
                                )
                            )
                            .border(
                                if (config.gradientColor != null) 2.dp else 1.dp,
                                MaterialTheme.colorScheme.primary,
                                CircleShape,
                            )
                            .clickable { pickingGlow = true },
                    )
                    Text(
                        "自定义",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("左上", "右上", "居中", "双光晕").forEachIndexed { index, label ->
                        FilterChip(
                            selected = config.gradientPosition == index,
                            onClick = {
                                onUpdateDraft { cfg -> cfg.copy(gradientPosition = index) }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("总强度 ${config.gradientIntensity}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = config.gradientIntensity.toFloat(),
                onValueChange = { intensity ->
                    onUpdateDraft { cfg -> cfg.copy(gradientIntensity = intensity.toInt()) }
                },
                valueRange = 0f..100f,
                colors = sliderColors(),
            )
            Text("范围 ${config.gradientRange}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = config.gradientRange.toFloat(),
                onValueChange = { range ->
                    onUpdateDraft { cfg -> cfg.copy(gradientRange = range.toInt()) }
                },
                valueRange = 20f..100f,
                colors = sliderColors(),
            )
        }
    }

    editingBall?.takeIf { it in balls.indices }?.let { index ->
        BallEditDialog(
            ball = balls[index],
            onDismiss = { editingBall = null },
            onChange = { updated ->
                updateBalls(balls.toMutableList().also { it[index] = updated })
            },
        )
    }
    if (pickingGlow) {
        AppColorPickerDialog(
            initialColor = config.gradientColor?.let { parseColor(it, 0xFF0F766E.toInt()) }
                ?: parseColor(config.accentColor, 0xFF0F766E.toInt()),
            onDismiss = { pickingGlow = false },
            onConfirm = { color ->
                onUpdateDraft { cfg -> cfg.copy(gradientColor = "#%08X".format(color)) }
                pickingGlow = false
            },
        )
    }
}

/** 颜色球编辑：颜色走统一调色板，位置九宫格，大小/强度滑杆。 */
@Composable
private fun BallEditDialog(
    ball: GradientBackground.Ball,
    onDismiss: () -> Unit,
    onChange: (GradientBackground.Ball) -> Unit,
) {
    var current by remember(ball) { mutableStateOf(ball) }
    var picking by remember { mutableStateOf(false) }
    fun update(updated: GradientBackground.Ball) {
        current = updated
        onChange(updated)
    }
    AlertDialog(
        modifier = Modifier.eInkGrayscale(),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        onDismissRequest = onDismiss,
        title = { Text("编辑颜色球") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "颜色",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(current.color))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                            .clickable { picking = true },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "#%06X".format(current.color and 0x00FFFFFF),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text("位置（九宫格）", style = MaterialTheme.typography.bodyMedium)
                for (row in 0..2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (col in 0..2) {
                            val pos = row * 3 + col
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (current.position == pos)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable { update(current.copy(position = pos)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (current.position == pos) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(current.color)),
                                    )
                                }
                            }
                        }
                    }
                }
                Text("大小 ${current.size}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = current.size.toFloat(),
                    onValueChange = { update(current.copy(size = it.toInt())) },
                    valueRange = 20f..100f,
                    colors = sliderColors(),
                )
                Text("强度 ${current.intensity}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = current.intensity.toFloat(),
                    onValueChange = { update(current.copy(intensity = it.toInt())) },
                    valueRange = 0f..100f,
                    colors = sliderColors(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
        },
    )
    if (picking) {
        AppColorPickerDialog(
            initialColor = current.color,
            onDismiss = { picking = false },
            onConfirm = { color ->
                update(current.copy(color = color))
                picking = false
            },
        )
    }
}
