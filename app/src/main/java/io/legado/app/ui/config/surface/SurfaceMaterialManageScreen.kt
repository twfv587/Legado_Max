package io.legado.app.ui.config.surface

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.lib.theme.ThemeStateStore

/**
 * 材质管理（单页）：作品卡片与页面容器统一纯玻璃拟真，
 * 各一个透明度滑杆（0 不透明 → 100 全透明），不分材质、不分日夜。
 * 旧的卡片/容器两个入口合并到这里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurfaceMaterialManageScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    var cardTransparency by remember {
        mutableIntStateOf(
            SurfaceMaterialConfig.transparency(context, SurfaceMaterialConfig.TARGET_CARD)
        )
    }
    var containerTransparency by remember {
        mutableIntStateOf(
            SurfaceMaterialConfig.transparency(context, SurfaceMaterialConfig.TARGET_CONTAINER)
        )
    }

    fun save(target: String, transparency: Int) {
        SurfaceMaterialConfig.setTransparency(context, target, transparency)
        ThemeStateStore.notifyThemeChanged()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("材质管理", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "卡片与容器统一纯玻璃，颜色跟随主题；透明度 0 为不透明，100 为全透明。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TransparencySection(
                title = "作品卡片",
                transparency = cardTransparency,
                onTransparencyChange = { cardTransparency = it },
                onTransparencyChangeFinished = {
                    save(SurfaceMaterialConfig.TARGET_CARD, cardTransparency)
                },
            )
            TransparencySection(
                title = "页面容器",
                transparency = containerTransparency,
                onTransparencyChange = { containerTransparency = it },
                onTransparencyChangeFinished = {
                    save(SurfaceMaterialConfig.TARGET_CONTAINER, containerTransparency)
                },
            )
        }
    }
}

/** 旧入口签名兼容：忽略 target/标题，统一进材质管理单页。 */
@Composable
fun SurfaceMaterialManageScreen(
    @Suppress("UNUSED_PARAMETER") target: String,
    @Suppress("UNUSED_PARAMETER") titleRes: Int,
    @Suppress("UNUSED_PARAMETER") summaryRes: Int,
    @Suppress("UNUSED_PARAMETER") previewRes: Int,
    onBackClick: () -> Unit,
) {
    SurfaceMaterialManageScreen(onBackClick = onBackClick)
}

@Composable
private fun TransparencySection(
    title: String,
    transparency: Int,
    onTransparencyChange: (Int) -> Unit,
    onTransparencyChangeFinished: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "透明度 $transparency%",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.primary,
            )
        }
        // 彩色渐变底上预览纯玻璃，透明度变化直接可见。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFF9C5D5), Color(0xFFFDE8C9), Color(0xFFBFE3D8))
                    )
                )
                .padding(14.dp),
        ) {
            val dark = colors.surface.luminance() < 0.5f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(6.dp, shape, clip = false)
                    .clip(shape)
                    .background(
                        colors.surface.copy(
                            alpha = SurfaceMaterialConfig.alphaForTransparency(transparency)
                        )
                    )
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = if (dark) 0.16f else 0.30f),
                            0.45f to Color.White.copy(alpha = if (dark) 0.05f else 0.10f),
                            1f to Color.Transparent,
                        )
                    )
                    .border(
                        1.dp,
                        Color.White.copy(alpha = if (dark) 0.35f else 0.60f),
                        shape,
                    )
                    .padding(14.dp),
            ) {
                Column {
                    Text(title, fontWeight = FontWeight.Bold, color = colors.onSurface)
                    Text(
                        "纯玻璃预览",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Slider(
            value = transparency.toFloat(),
            onValueChange = { onTransparencyChange(it.toInt().coerceIn(0, 100)) },
            onValueChangeFinished = onTransparencyChangeFinished,
            valueRange = 0f..100f,
            steps = 99,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0 不透明", style = MaterialTheme.typography.bodySmall)
            Text("100 全透明", style = MaterialTheme.typography.bodySmall)
        }
    }
}
