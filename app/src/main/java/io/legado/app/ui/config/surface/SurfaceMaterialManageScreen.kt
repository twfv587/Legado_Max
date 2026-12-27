package io.legado.app.ui.config.surface

import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.config.widget.ConfigManageScaffold
import io.legado.app.ui.widget.MaterialSurfaceView

private const val COLOR_BACKGROUND = 1
private const val COLOR_BORDER = 2

@Composable
fun SurfaceMaterialManageScreen(
    onBackClick: () -> Unit,
    onPickColor: (target: Int, currentColor: Int, onSelected: (Int) -> Unit) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var effect by remember {
        mutableStateOf(SurfaceMaterialConfig.effect(context, SurfaceMaterialConfig.TARGET_CONTAINER))
    }
    var opacity by remember {
        mutableIntStateOf(SurfaceMaterialConfig.opacity(context, SurfaceMaterialConfig.TARGET_CONTAINER))
    }
    var backgroundColor by remember {
        mutableStateOf(SurfaceMaterialConfig.backgroundColor(context, SurfaceMaterialConfig.TARGET_CONTAINER))
    }
    var borderColor by remember {
        mutableStateOf(SurfaceMaterialConfig.borderColor(context, SurfaceMaterialConfig.TARGET_CONTAINER))
    }
    val themeColor = MaterialTheme.colorScheme.surface.toArgb()
    val borderThemeColor = MaterialTheme.colorScheme.outline.toArgb()
    val previewTextColor = MaterialTheme.colorScheme.onSurface.toArgb()

    ConfigManageScaffold(
        title = stringResource(R.string.surface_container_manage),
        isMultiSelectMode = false,
        onBackClick = onBackClick,
        onExitMultiSelect = {},
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.surface_container_manage_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.surface_material_mode), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    SurfaceMaterialConfig.EFFECT_SOLID to R.string.surface_material_solid,
                    SurfaceMaterialConfig.EFFECT_GLASS to R.string.surface_material_glass,
                    SurfaceMaterialConfig.EFFECT_FROSTED to R.string.surface_material_frosted,
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = effect == value,
                        onClick = {
                            effect = value
                            SurfaceMaterialConfig.setEffect(context, SurfaceMaterialConfig.TARGET_CONTAINER, value)
                        },
                        label = { Text(stringResource(label)) },
                    )
                }
            }

            Text(stringResource(R.string.surface_background_color), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onPickColor(COLOR_BACKGROUND, backgroundColor ?: themeColor) { color ->
                        backgroundColor = color
                        SurfaceMaterialConfig.setBackgroundColor(context, SurfaceMaterialConfig.TARGET_CONTAINER, color)
                    }
                }) { Text(stringResource(R.string.select_color)) }
                Button(onClick = {
                    backgroundColor = null
                    SurfaceMaterialConfig.setBackgroundColor(context, SurfaceMaterialConfig.TARGET_CONTAINER, null)
                }) { Text(stringResource(R.string.surface_follow_theme)) }
            }
            Text(
                text = backgroundColor?.let { "#%08X".format(it) } ?: stringResource(R.string.surface_follow_theme),
                style = MaterialTheme.typography.bodySmall,
            )

            Text(stringResource(R.string.opacity) + " · $opacity%", style = MaterialTheme.typography.titleMedium)
            Slider(
                value = opacity.toFloat(),
                onValueChange = { opacity = it.toInt().coerceIn(0, 100) },
                onValueChangeFinished = {
                    SurfaceMaterialConfig.setOpacity(context, SurfaceMaterialConfig.TARGET_CONTAINER, opacity)
                },
                valueRange = 0f..100f,
            )

            Text(stringResource(R.string.surface_border_color), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onPickColor(COLOR_BORDER, borderColor ?: borderThemeColor) { color ->
                        borderColor = color
                        SurfaceMaterialConfig.setBorderColor(context, SurfaceMaterialConfig.TARGET_CONTAINER, color)
                    }
                }) { Text(stringResource(R.string.select_color)) }
                Button(onClick = {
                    borderColor = null
                    SurfaceMaterialConfig.setBorderColor(context, SurfaceMaterialConfig.TARGET_CONTAINER, null)
                }) { Text(stringResource(R.string.surface_follow_theme)) }
            }
            Text(
                text = borderColor?.let { "#%08X".format(it) } ?: stringResource(R.string.surface_follow_theme),
                style = MaterialTheme.typography.bodySmall,
            )

            Text(stringResource(R.string.surface_preview), style = MaterialTheme.typography.titleMedium)
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(112.dp),
                factory = { viewContext ->
                    MaterialSurfaceView(viewContext).apply {
                        setMaterialTarget(SurfaceMaterialConfig.TARGET_CONTAINER)
                        setCornerRadiusDp(14f)
                        addView(TextView(viewContext).apply {
                            text = viewContext.getString(R.string.surface_container_preview)
                            gravity = Gravity.CENTER
                            setTextColor(previewTextColor)
                            layoutParams = FrameLayout.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                            )
                            textSize = 16f
                            setPadding(16, 32, 16, 32)
                        })
                    }
                },
                update = { view ->
                    view.refreshMaterial()
                    (view.getChildAt(0) as? TextView)?.setTextColor(previewTextColor)
                },
            )
        }
    }
}
