package io.legado.app.ui.config.surface

import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.config.widget.AppRadioChoiceDialog
import io.legado.app.ui.config.widget.ConfigDialogRow
import io.legado.app.ui.config.widget.ConfigManageScaffold
import io.legado.app.ui.config.widget.ConfigSliderDialog
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widget.components.dialog.AppRadioChoiceDialog as SharedRadioChoiceDialog

private const val COLOR_BACKGROUND = 1
private const val COLOR_BORDER = 2

private enum class MaterialPicker {
    NONE, MODE, BACKGROUND, OPACITY, BORDER
}

/**
 * 作品卡片与页面容器共用同一套材质管理 UI，但配置目标始终独立。
 * 页面只编辑传入的 target，不触碰底栏或另一类表面配置。
 */
@Composable
fun SurfaceMaterialManageScreen(
    target: String,
    titleRes: Int,
    summaryRes: Int,
    previewRes: Int,
    onBackClick: () -> Unit,
    onPickColor: (target: Int, currentColor: Int, onSelected: (Int) -> Unit) -> Unit,
) {
    require(target == SurfaceMaterialConfig.TARGET_CARD || target == SurfaceMaterialConfig.TARGET_CONTAINER)
    val context = LocalContext.current
    var effect by remember(target) {
        mutableStateOf(SurfaceMaterialConfig.effect(context, target))
    }
    var opacity by remember(target) {
        mutableIntStateOf(SurfaceMaterialConfig.opacity(context, target))
    }
    var backgroundColor by remember(target) {
        mutableStateOf(SurfaceMaterialConfig.backgroundColor(context, target))
    }
    var borderColor by remember(target) {
        mutableStateOf(SurfaceMaterialConfig.borderColor(context, target))
    }
    var picker by remember { mutableStateOf(MaterialPicker.NONE) }

    val themeColor = MaterialTheme.colorScheme.surface.toArgb()
    val borderThemeColor = MaterialTheme.colorScheme.outline.toArgb()
    val previewTextColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val followTheme = stringResource(R.string.surface_follow_theme)
    val effectNames = listOf(
        stringResource(R.string.surface_material_solid),
        stringResource(R.string.surface_material_glass),
        stringResource(R.string.surface_material_frosted),
    )
    val effectValues = listOf(
        SurfaceMaterialConfig.EFFECT_SOLID,
        SurfaceMaterialConfig.EFFECT_GLASS,
        SurfaceMaterialConfig.EFFECT_FROSTED,
    )

    ConfigManageScaffold(
        title = stringResource(titleRes),
        isMultiSelectMode = false,
        onBackClick = onBackClick,
        onExitMultiSelect = {},
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            androidx.compose.material3.Text(
                text = stringResource(summaryRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            ConfigDialogRow(
                title = stringResource(R.string.surface_material_mode),
                value = effectNames[effectValues.indexOf(effect).coerceAtLeast(0)],
                onClick = { picker = MaterialPicker.MODE },
            )
            ConfigDialogRow(
                title = stringResource(R.string.surface_background_color),
                value = backgroundColor?.let { "#%08X".format(it) } ?: followTheme,
                colorPreview = Color(backgroundColor ?: themeColor),
                onClick = { picker = MaterialPicker.BACKGROUND },
            )
            ConfigDialogRow(
                title = stringResource(R.string.opacity),
                value = "$opacity%",
                onClick = { picker = MaterialPicker.OPACITY },
            )
            ConfigDialogRow(
                title = stringResource(R.string.surface_border_color),
                value = borderColor?.let { "#%08X".format(it) } ?: followTheme,
                colorPreview = Color(borderColor ?: borderThemeColor),
                onClick = { picker = MaterialPicker.BORDER },
            )

            androidx.compose.material3.Text(
                text = stringResource(R.string.surface_preview),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(112.dp),
                factory = { viewContext ->
                    MaterialSurfaceView(viewContext).apply {
                        setMaterialTarget(target)
                        setCornerRadiusDp(14f)
                        addView(TextView(viewContext).apply {
                            text = viewContext.getString(previewRes)
                            gravity = Gravity.CENTER
                            setTextColor(previewTextColor)
                            val density = resources.displayMetrics.density
                            setPadding(
                                (16 * density).toInt(),
                                (24 * density).toInt(),
                                (16 * density).toInt(),
                                (24 * density).toInt(),
                            )
                            layoutParams = FrameLayout.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                            )
                            textSize = 16f
                        })
                    }
                },
                update = { view ->
                    view.refreshMaterial()
                    (view.getChildAt(0) as? TextView)?.apply {
                        text = context.getString(previewRes)
                        setTextColor(previewTextColor)
                    }
                },
            )
        }
    }

    when (picker) {
        MaterialPicker.NONE -> Unit
        MaterialPicker.MODE -> SharedRadioChoiceDialog(
            title = stringResource(R.string.surface_material_mode),
            options = effectNames,
            selectedIndex = effectValues.indexOf(effect),
            onSelect = { index ->
                effect = effectValues[index]
                SurfaceMaterialConfig.setEffect(context, target, effect)
                picker = MaterialPicker.NONE
            },
            onDismissRequest = { picker = MaterialPicker.NONE },
        )
        MaterialPicker.BACKGROUND -> SharedRadioChoiceDialog(
            title = stringResource(R.string.surface_background_color),
            options = listOf(followTheme, stringResource(R.string.select_color)),
            selectedIndex = if (backgroundColor == null) 0 else 1,
            onSelect = { index ->
                picker = MaterialPicker.NONE
                if (index == 0) {
                    backgroundColor = null
                    SurfaceMaterialConfig.setBackgroundColor(context, target, null)
                } else {
                    onPickColor(COLOR_BACKGROUND, backgroundColor ?: themeColor) { color ->
                        backgroundColor = color
                        SurfaceMaterialConfig.setBackgroundColor(context, target, color)
                    }
                }
            },
            onDismissRequest = { picker = MaterialPicker.NONE },
        )
        MaterialPicker.OPACITY -> ConfigSliderDialog(
            title = stringResource(R.string.opacity),
            value = opacity,
            onConfirm = { value ->
                opacity = value
                SurfaceMaterialConfig.setOpacity(context, target, value)
                picker = MaterialPicker.NONE
            },
            onDismissRequest = { picker = MaterialPicker.NONE },
        )
        MaterialPicker.BORDER -> SharedRadioChoiceDialog(
            title = stringResource(R.string.surface_border_color),
            options = listOf(followTheme, stringResource(R.string.select_color)),
            selectedIndex = if (borderColor == null) 0 else 1,
            onSelect = { index ->
                picker = MaterialPicker.NONE
                if (index == 0) {
                    borderColor = null
                    SurfaceMaterialConfig.setBorderColor(context, target, null)
                } else {
                    onPickColor(COLOR_BORDER, borderColor ?: borderThemeColor) { color ->
                        borderColor = color
                        SurfaceMaterialConfig.setBorderColor(context, target, color)
                    }
                }
            },
            onDismissRequest = { picker = MaterialPicker.NONE },
        )
    }
}
