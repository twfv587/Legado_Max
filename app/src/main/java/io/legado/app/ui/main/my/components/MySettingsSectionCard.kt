package io.legado.app.ui.main.my.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.main.my.MySettingsAction
import io.legado.app.ui.main.my.MySettingsRowKind
import io.legado.app.ui.main.my.MySettingsSection
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widget.components.settings.AppSettingsActionRow
import io.legado.app.ui.widget.components.settings.AppSettingsSectionTitle

/**
 * 「我的」页的一个功能分组。
 *
 * 分组背景统一由共享 MaterialSurfaceView 使用页面容器方案绘制；
 * 分组标题、入口行和交互继续由 Compose 组件负责。
 * 各分组各自拥有一个容器实例，材质参数统一读取「页面容器管理」的激活方案。
 */
@Composable
internal fun MySettingsSectionCard(
    section: MySettingsSection,
    themeModeLabel: String,
    webServiceEnabled: Boolean,
    webServiceSummary: String,
    onAction: (MySettingsAction) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppDimens.panelHorizontalPadding)
    ) {
        // 背景层使用共享原生容器；matchParentSize 不参与 Box 测量，
        // 因此分组高度仍完全由实际入口内容决定。
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { context ->
                MaterialSurfaceView(context).apply {
                    setMaterialTarget(SurfaceMaterialConfig.TARGET_CONTAINER)
                }
            }
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            section.titleRes?.let { titleRes ->
                AppSettingsSectionTitle(title = stringResource(titleRes))
            }
            section.rows.forEachIndexed { index, row ->
                val isLastRow = index == section.rows.lastIndex
                val isWebService = row.kind == MySettingsRowKind.WebService
                val summary = when (row.kind) {
                    MySettingsRowKind.ThemeMode -> themeModeLabel
                    MySettingsRowKind.WebService -> webServiceSummary
                    MySettingsRowKind.Action -> row.summaryRes?.let { stringResource(it) }
                }
                AppSettingsActionRow(
                    title = stringResource(row.titleRes),
                    summary = summary,
                    showDivider = !isLastRow,
                    danger = row.danger,
                    leadingIconRes = row.iconRes,
                    onClick = {
                        when (row.kind) {
                            MySettingsRowKind.ThemeMode -> onAction(MySettingsAction.OpenThemeModeDialog)
                            // 整行点击与开关等价，保持旧版 SwitchPreference 点整行即切换的行为
                            MySettingsRowKind.WebService -> onAction(MySettingsAction.ToggleWebService)
                            MySettingsRowKind.Action -> onAction(MySettingsAction.OpenRow(row.key))
                        }
                    },
                    onLongClick = if (isWebService) {
                        { onAction(MySettingsAction.OpenWebServiceActions) }
                    } else {
                        null
                    },
                    trailing = if (isWebService) {
                        {
                            Switch(
                                checked = webServiceEnabled,
                                onCheckedChange = {
                                    onAction(MySettingsAction.SetWebServiceEnabled(it))
                                }
                            )
                        }
                    } else {
                        null
                    }
                )
            }
        }
    }
}
