package io.legado.app.ui.config.surface

import androidx.compose.runtime.Composable
import com.jaredrummler.android.colorpicker.ColorPickerDialog
import com.jaredrummler.android.colorpicker.ColorPickerDialogListener
import io.legado.app.R
import io.legado.app.base.BaseComposeActivity
import io.legado.app.help.config.SurfaceMaterialConfig

/**
 * 卡片/页面容器材质管理宿主。
 * EXTRA_TARGET 缺省时保持旧入口语义：管理页面容器。
 */
class SurfaceMaterialManageActivity :
    BaseComposeActivity(),
    ColorPickerDialogListener {

    companion object {
        const val EXTRA_TARGET = "surfaceMaterialTarget"
    }

    private var pendingColorTarget: Int? = null
    private var pendingColorCallback: ((Int) -> Unit)? = null

    private val target: String
        get() = intent.getStringExtra(EXTRA_TARGET)
            ?.takeIf { it == SurfaceMaterialConfig.TARGET_CARD || it == SurfaceMaterialConfig.TARGET_CONTAINER }
            ?: SurfaceMaterialConfig.TARGET_CONTAINER

    @Composable
    override fun ComposeContent() {
        val isCard = target == SurfaceMaterialConfig.TARGET_CARD
        SurfaceMaterialManageScreen(
            target = target,
            titleRes = if (isCard) R.string.surface_card_manage else R.string.surface_container_manage,
            summaryRes = if (isCard) R.string.surface_card_manage_summary else R.string.surface_container_manage_summary,
            previewRes = if (isCard) R.string.surface_card_preview else R.string.surface_container_preview,
            onBackClick = { finish() },
            onPickColor = ::showColorPicker,
        )
    }

    private fun showColorPicker(
        target: Int,
        currentColor: Int,
        onSelected: (Int) -> Unit,
    ) {
        pendingColorTarget = target
        pendingColorCallback = onSelected
        val dialog = ColorPickerDialog.newBuilder()
            .setDialogType(ColorPickerDialog.TYPE_CUSTOM)
            .setColor(currentColor)
            .setShowAlphaSlider(true)
            .setAllowPresets(true)
            .setAllowCustom(true)
            .setDialogId(target)
            .create()
        dialog.setColorPickerDialogListener(this)
        supportFragmentManager.beginTransaction()
            .add(dialog, "surface_material_color_$target")
            .commitAllowingStateLoss()
    }

    override fun onColorSelected(dialogId: Int, color: Int) {
        if (pendingColorTarget == dialogId) {
            pendingColorCallback?.invoke(color)
        }
        pendingColorTarget = null
        pendingColorCallback = null
    }

    override fun onDialogDismissed(dialogId: Int) {
        if (pendingColorTarget == dialogId) {
            pendingColorTarget = null
            pendingColorCallback = null
        }
    }
}
