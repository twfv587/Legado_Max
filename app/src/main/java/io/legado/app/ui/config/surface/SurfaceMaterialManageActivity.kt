package io.legado.app.ui.config.surface

import androidx.compose.runtime.Composable
import com.jaredrummler.android.colorpicker.ColorPickerDialog
import com.jaredrummler.android.colorpicker.ColorPickerDialogListener
import io.legado.app.R
import io.legado.app.base.BaseComposeActivity
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.utils.toastOnUi

/**
 * 页面容器材质管理入口。
 *
 * 仅编辑 TARGET_CONTAINER，不读取或修改作品卡片、底栏配置。
 */
class SurfaceMaterialManageActivity :
    BaseComposeActivity(),
    ColorPickerDialogListener {

    private var pendingColorTarget: Int? = null
    private var pendingColorCallback: ((Int) -> Unit)? = null

    @Composable
    override fun ComposeContent() {
        SurfaceMaterialManageScreen(
            onBackClick = { finish() },
            onPickColor = ::showColorPicker,
            onToast = { toastOnUi(it) },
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
            .add(dialog, "surface_container_color_$target")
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
