package io.legado.app.ui.config.surface

import androidx.compose.runtime.Composable
import io.legado.app.base.BaseComposeActivity

/**
 * 材质管理宿主：卡片与容器两个旧入口合并为单页，
 * EXTRA_TARGET 仅为旧跳转兼容保留，不再区分。
 */
class SurfaceMaterialManageActivity : BaseComposeActivity() {

    companion object {
        const val EXTRA_TARGET = "surfaceMaterialTarget"
    }

    @Composable
    override fun ComposeContent() {
        SurfaceMaterialManageScreen(onBackClick = { finish() })
    }
}
