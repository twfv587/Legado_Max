package io.legado.app.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import io.legado.app.help.config.AppConfig
import io.legado.app.lib.theme.ThemeStateStore
import io.legado.app.lib.theme.eInkGrayscale
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.utils.ColorUtils

/**
 * Legado 自定义 Compose 主题。
 *
 * 根据当前主题配置（日间/夜间、主色、背景色等）构建 Material3 [ColorScheme]，
 * 并通过 [MaterialTheme] 提供给子组件使用；排版档位经 [rememberAppTypography] 注入，
 * 正文/标签跟随用户「界面字体」设置。
 *
 * ## 主题响应机制
 * 颜色取自 [ThemeStore] 的普通值，本身没有可观察源，因此这里读取 [ThemeStateStore.version]：
 * [io.legado.app.help.config.ThemeConfig.applyTheme] 改完色板会递增该版本号，
 * 读到它的组合立刻重组，不再依赖 Activity `recreate()` 把整棵树重建
 * （重建窗口内、重建请求被回声判定吞掉时都不会再停在旧配色）。
 *
 * ## 使用方式
 * ```kotlin
 * setLegadoContent {
 *     LegadoTheme {
 *         // 你的 Compose 内容
 *     }
 * }
 * ```
 *
 * @param content 子组件内容，可在其中通过 MaterialTheme.colorScheme 获取主题色
 */
@Composable
fun LegadoTheme(
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current

    val isNightTheme = AppConfig.isNightTheme
    val primaryColorValue = ThemeStore.primaryColor(context)
    val accentColor = ThemeStore.accentColor(context)
    val bgColor = ThemeStore.backgroundColor(context)
    val textPrimaryColor = ThemeStore.textColorPrimary(context)
    val textSecondaryColor = ThemeStore.textColorSecondary(context)
    val isBlackGoldTheme = remember(isNightTheme, ThemeStateStore.version) {
        isNightTheme && io.legado.app.help.config.ThemeConfig.getDurConfig(context).themeName == "黑金"
    }

    // 色板版本号既建立重组依赖（见类注释），也作为色板对象的缓存键：
    // 输入没变时不必每次重组都重建整个 ColorScheme
    val colorScheme = remember(
        ThemeStateStore.version,
        isNightTheme,
        primaryColorValue,
        accentColor,
        bgColor,
        textPrimaryColor,
        textSecondaryColor,
        isBlackGoldTheme,
    ) {
        buildLegadoColorScheme(
            isNightTheme = isNightTheme,
            primaryColorValue = primaryColorValue,
            accentColor = accentColor,
            bgColor = bgColor,
            textPrimaryColor = textPrimaryColor,
            textSecondaryColor = textSecondaryColor,
            isBlackGoldTheme = isBlackGoldTheme,
        )
    }

    MaterialTheme(colorScheme = colorScheme, typography = rememberAppTypography()) {
        // 墨水屏渲染的 Compose 侧入口：在这一层的范围内把内容按灰阶合成。
        // 放在 LegadoTheme 里是刻意的——凡是进了 LegadoTheme 的 Compose 内容（页面、
        // 弹窗、底部面板、下拉菜单各自的窗口）都被覆盖，不必逐个控件贴滤镜。
        // propagateMinConstraints 打开：这一层只做合成，不改变子内容的测量约束。
        Box(
            modifier = Modifier.eInkGrayscale(),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}

/** 由主题配置推导 Material3 色板。非 Composable：纯计算，便于被 `remember` 缓存 */
private fun buildLegadoColorScheme(
    isNightTheme: Boolean,
    primaryColorValue: Int,
    accentColor: Int,
    bgColor: Int,
    textPrimaryColor: Int,
    textSecondaryColor: Int,
    isBlackGoldTheme: Boolean,
): ColorScheme {
    // 明暗按背景实际亮度判定，阈值 0.18 是黑/白文字对比度交叉点：
    // 饱和中色（如粉 #FE8383，亮度约 0.39）用浅色方案+深色文字才可读。
    // 旧阈值 0.5 会把这类背景判成深色，与编辑页/卡片预览不一致。
    val bgLuminance = androidx.core.graphics.ColorUtils.calculateLuminance(bgColor)
    val isLight = bgLuminance >= 0.18
    val background = Color(bgColor)
    val primary = Color(accentColor)
    val secondary = Color(primaryColorValue)
    // 文字色与背景明暗不匹配时（如白天主题配深背景）改用对比色，避免同色不可读；
    // 匹配时保留原文字色。编辑页预览的 onBg 用同一阈值。
    val textIsDark = androidx.core.graphics.ColorUtils.calculateLuminance(textPrimaryColor) < 0.18
    val onBackground = if (isLight == textIsDark) Color(textPrimaryColor)
        else if (isLight) Color(0xFF1A1A1A) else Color(0xFFF5F5F5)
    val onBackgroundVariant = if (isLight == textIsDark) Color(textSecondaryColor)
        else onBackground.copy(alpha = 0.7f)

    val surface = when {
        isBlackGoldTheme -> lerp(background, onBackground, 0.06f)
        isLight -> lerp(background, Color.White, 0.04f)
        else -> lerp(background, Color.Black, 0.10f)
    }
    val surfaceVariant = when {
        isBlackGoldTheme -> lerp(background, onBackground, 0.12f)
        isLight -> lerp(background, onBackground, 0.05f)
        else -> lerp(background, onBackground, 0.14f)
    }
    val outline = when {
        isBlackGoldTheme -> lerp(background, onBackground, 0.20f)
        isLight -> lerp(background, onBackground, 0.12f)
        else -> lerp(background, onBackground, 0.24f)
    }
    val onSurfaceVariant = onBackgroundVariant

    // surfaceContainer 系列（DropdownMenu、AlertDialog 等组件的容器色），
    // 由主题背景色推导，保证这些弹层随主题背景颜色自适应，而不是 M3 默认的固定白/黑色
    val elevationTarget = if (isLight) Color.White else if (isBlackGoldTheme) onBackground else Color.Black
    val surfaceContainerLowest = background
    val surfaceContainerLow = lerp(
        background, elevationTarget,
        when {
            isBlackGoldTheme -> 0.035f
            isLight -> 0.025f
            else -> 0.06f
        },
    )
    val surfaceContainer = lerp(
        background, elevationTarget,
        when {
            isBlackGoldTheme -> 0.06f
            isLight -> 0.05f
            else -> 0.12f
        },
    )
    val surfaceContainerHigh = lerp(
        background, elevationTarget,
        when {
            isBlackGoldTheme -> 0.09f
            isLight -> 0.075f
            else -> 0.18f
        },
    )
    val surfaceContainerHighest = lerp(
        background, elevationTarget,
        when {
            isBlackGoldTheme -> 0.12f
            isLight -> 0.10f
            else -> 0.24f
        },
    )

    return if (isLight) {
        lightColorScheme(
            primary = primary,
            secondary = secondary,
            tertiary = secondary,
            background = background,
            surface = surface,
            surfaceVariant = surfaceVariant,
            secondaryContainer = surfaceVariant,
            tertiaryContainer = surfaceVariant,
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.75f),
            onPrimary = if (ColorUtils.isColorLight(accentColor)) Color.Black else Color.White,
            onSecondary = if (ColorUtils.isColorLight(primaryColorValue)) Color.Black else Color.White,
            onBackground = onBackground,
            onSurface = onBackground,
            onSurfaceVariant = onSurfaceVariant,
            error = Color(0xFFE53935),
            onError = Color.White,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
        )
    } else {
        darkColorScheme(
            primary = primary,
            secondary = secondary,
            tertiary = secondary,
            background = background,
            surface = surface,
            surfaceVariant = surfaceVariant,
            secondaryContainer = surfaceVariant,
            tertiaryContainer = surfaceVariant,
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.8f),
            onPrimary = if (ColorUtils.isColorLight(accentColor)) Color.Black else Color.White,
            onSecondary = if (ColorUtils.isColorLight(primaryColorValue)) Color.Black else Color.White,
            onBackground = onBackground,
            onSurface = onBackground,
            onSurfaceVariant = onSurfaceVariant,
            error = Color(0xFFFF5252),
            onError = Color.Black,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
        )
    }
}
