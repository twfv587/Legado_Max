package io.legado.app.ui.main.my.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.main.my.MySettingsAction
import io.legado.app.ui.main.my.MySettingsRowKind
import io.legado.app.ui.main.my.MySettingsSection
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.theme.appCardSurface
import io.legado.app.ui.theme.composePanelShape
import io.legado.app.ui.widget.components.settings.AppSettingsActionRow
import io.legado.app.ui.widget.components.settings.AppSettingsSectionTitle

/**
 * 「我的」页的一个功能分组。
 *
 * 分组背景统一由 appCardSurface 纯玻璃绘制（页面容器透明度）；
 * 分组标题、入口行和交互继续由 Compose 组件负责。
 */
@Composable
internal fun MySettingsSectionCard(
    section: MySettingsSection,
    themeModeLabel: String,
    webServiceEnabled: Boolean,
    webServiceSummary: String,
    onAction: (MySettingsAction) -> Unit
) {
    // 单层 Compose 玻璃：此前 AndroidView(MaterialSurfaceView) 半透底 +
    // elevation 阴影会透过底色在内侧形成一圈内框、整体发白；改与
    // AppSettingsPanel 同一 appCardSurface，一层绘制无内框。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppDimens.panelHorizontalPadding)
            .appCardSurface(
                shape = composePanelShape(),
                target = SurfaceMaterialConfig.TARGET_CONTAINER
            )
    ) {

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
