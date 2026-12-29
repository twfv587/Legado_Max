package io.legado.app.ui.config.theme.manage

import io.legado.app.lib.theme.eInkGrayscale

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.defaultSharedPreferences
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.getPrefString
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.help.config.ThemeConfig
import io.legado.app.ui.config.theme.manage.components.ThemeCard
import io.legado.app.ui.config.theme.manage.components.ThemeEditDialog
import io.legado.app.ui.config.widget.ConfigAddBottomBar
import io.legado.app.ui.config.widget.ConfigList
import io.legado.app.ui.config.widget.ConfigManageScaffold
import io.legado.app.ui.config.widget.ConfigMultiSelectTextAction
import io.legado.app.ui.config.widget.ConfigTab
import io.legado.app.ui.config.widget.DayNightPager
import io.legado.app.ui.config.widget.ImportFromClipboardAction
import io.legado.app.ui.config.widget.rememberSharedConfigManageState
import io.legado.app.ui.widget.components.AppSearchBar
import io.legado.app.ui.widget.components.VerticalScrollbar

@Composable
fun ThemeManageScreen(
    viewModel: ThemeManageViewModel,
    onBackClick: () -> Unit,
    onImportFromClipboard: () -> Unit,
    onImportEmpty: () -> Unit,
    onImportFailed: () -> Unit,
    onSelectImage: () -> Unit,
    onShareJson: (String) -> Unit,
    onDeleteConfirm: () -> Unit,
    onToast: (Int) -> Unit = {},
    onToastMsg: (String) -> Unit = {},
    onColorClick: (colorKey: String, currentColor: String) -> Unit = { _, _ -> },
    onBlurClick: (currentBlur: Int) -> Unit = {},
) {
    val state = rememberSharedConfigManageState()
    var searchQuery by remember { mutableStateOf("") }
    val allItems by viewModel.items.collectAsState()
    val editDraft by viewModel.editDraft.collectAsState()
    val appliedThemeTemplate = stringResource(R.string.applied_theme_config)
    val themeSummary = stringResource(R.string.theme_summary)
    val dayItems = remember(allItems, searchQuery) {
        allItems.filter { !it.config.isNightTheme && it.config.themeName.contains(searchQuery.trim(), ignoreCase = true) }
    }
    val nightItems = remember(allItems, searchQuery) {
        allItems.filter { it.config.isNightTheme && it.config.themeName.contains(searchQuery.trim(), ignoreCase = true) }
    }
    val visibleItems = if (state.tab == ConfigTab.DAY) dayItems else nightItems
    val visibleKeys = remember(visibleItems) { visibleItems.map { it.key } }
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentConfig = remember(allItems, context) {
        ThemeConfig.getDurConfig(context)
    }

    var pendingDeleteItem by remember { mutableStateOf<ThemeItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ThemeEvent.Toast -> onToast(event.resId)
                is ThemeEvent.ToastMsg -> onToastMsg(event.msg)
                is ThemeEvent.ImportSuccess -> onImportFromClipboard()
                is ThemeEvent.ImportEmpty -> onImportEmpty()
                is ThemeEvent.ImportFailed -> onImportFailed()
                is ThemeEvent.ShareJson -> onShareJson(event.json)
                is ThemeEvent.DeleteConfirm -> onDeleteConfirm()
                is ThemeEvent.Applied -> onToastMsg(appliedThemeTemplate.format(event.themeName))
            }
        }
    }

    ConfigManageScaffold(
        title = stringResource(R.string.theme_list),
        isMultiSelectMode = state.isMultiSelectMode,
        selectedCount = state.selectedCount,
        onBackClick = onBackClick,
        onExitMultiSelect = state::exitMultiSelect,
        actions = {
            ImportFromClipboardAction(viewModel::importFromClipboard)
        },
        multiSelectActions = {
            ConfigMultiSelectTextAction(stringResource(R.string.select_all)) {
                state.toggleSelectAllVisible(visibleKeys)
            }
            ConfigMultiSelectTextAction(stringResource(R.string.to_top)) {
                viewModel.toTopSelected(state.multiSelect.selectedKeys.toSet())
                state.exitMultiSelect()
            }
            ConfigMultiSelectTextAction(stringResource(R.string.export)) {
                viewModel.exportSelected(state.multiSelect.selectedKeys.toSet())
                state.exitMultiSelect()
            }
            ConfigMultiSelectTextAction(stringResource(R.string.delete)) {
                viewModel.requestDeleteSelected(state.multiSelect.selectedKeys.toSet())
            }
        },
        bottomBar = {
            ConfigAddBottomBar(
                text = stringResource(R.string.add_theme),
                onClick = {
                    val draft = viewModel.startNew(state.tab.isNight)
                    state.openEditDialog(isNew = true, editingKey = draft.editingKey)
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            GradientSettingsSection(isNight = state.tab.isNight)
            AppSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                hint = stringResource(R.string.search),
            )
            DayNightPager(
                state = state,
                onTabChange = state::switchTab,
                summaryText = themeSummary,
                scrollEnabled = !state.isMultiSelectMode,
                dayContent = {
                    ThemeList(
                        items = dayItems,
                        state = state,
                        currentConfig = currentConfig,
                        onApply = viewModel::applyConfig,
                        onEdit = { item ->
                            val draft = viewModel.startEdit(item)
                            state.openEditDialog(draft.isNew, draft.editingKey)
                        },
                        onShare = viewModel::shareItem,
                        onDelete = { item -> pendingDeleteItem = item },
                        onCopy = viewModel::copyItem,
                        onLongClick = { item -> state.enterMultiSelect(item.key) },
                        onToggleSelect = { item -> state.toggleSelection(item.key) },
                    )
                },
                nightContent = {
                    ThemeList(
                        items = nightItems,
                        state = state,
                        currentConfig = currentConfig,
                        onApply = viewModel::applyConfig,
                        onEdit = { item ->
                            val draft = viewModel.startEdit(item)
                            state.openEditDialog(draft.isNew, draft.editingKey)
                        },
                        onShare = viewModel::shareItem,
                        onDelete = { item -> pendingDeleteItem = item },
                        onCopy = viewModel::copyItem,
                        onLongClick = { item -> state.enterMultiSelect(item.key) },
                        onToggleSelect = { item -> state.toggleSelection(item.key) },
                    )
                },
            )
        }
    }

    if (state.editDialog.visible && editDraft != null) {
        ThemeEditDialog(
            draft = editDraft!!,
            isNew = state.editDialog.isNew,
            onDismiss = {
                state.closeEditDialog()
                viewModel.clearEditDraft()
            },
            onSave = {
                viewModel.saveEditedTheme(state.editDialog.editingKey)
                state.closeEditDialog()
            },
            onSelectImage = onSelectImage,
            onUpdateDraft = viewModel::updateDraftConfig,
            onColorClick = onColorClick,
            onBlurClick = onBlurClick,
        )
    }

    pendingDeleteItem?.let { item ->
        AlertDialog(
            modifier = Modifier.eInkGrayscale(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text(stringResource(R.string.delete)) },
            text = {
                Text(stringResource(R.string.sure_del_any, item.config.themeName))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteItem(item)
                    pendingDeleteItem = null
                }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ThemeList(
    items: List<ThemeItem>,
    state: io.legado.app.ui.config.widget.ConfigManageState,
    currentConfig: ThemeConfig.Config,
    onApply: (ThemeItem) -> Unit,
    onEdit: (ThemeItem) -> Unit,
    onShare: (ThemeItem) -> Unit,
    onDelete: (ThemeItem) -> Unit,
    onCopy: (ThemeItem) -> Unit,
    onLongClick: (ThemeItem) -> Unit,
    onToggleSelect: (ThemeItem) -> Unit,
) {
    val listState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        ConfigList(
            items = items,
            listState = listState,
            itemKey = { it.key },
            itemContent = { item ->
                ThemeCard(
                    item = item,
                    isMultiSelectMode = state.isMultiSelectMode,
                    isSelected = item.key in state.multiSelect.selectedKeys,
                    isCurrent = item.config.themeName == currentConfig.themeName &&
                        item.config.isNightTheme == currentConfig.isNightTheme,
                    onApply = { onApply(item) },
                    onEdit = { onEdit(item) },
                    onShare = { onShare(item) },
                    onDelete = { onDelete(item) },
                    onCopy = { onCopy(item) },
                    onLongClick = { onLongClick(item) },
                    onToggleSelect = { onToggleSelect(item) },
                )
            },
        )
        VerticalScrollbar(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}


/** 背景渐变自定义：开关/光晕色/强度/位置/范围，写入当前日夜主题 prefs 并防抖重建预览。 */
@Composable
private fun GradientSettingsSection(isNight: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val keyEnabled = if (isNight) PreferKey.gradientEnabledN else PreferKey.gradientEnabled
    val keyColor = if (isNight) PreferKey.gradientColorN else PreferKey.gradientColor
    val keyIntensity = if (isNight) PreferKey.gradientIntensityN else PreferKey.gradientIntensity
    val keyPosition = if (isNight) PreferKey.gradientPositionN else PreferKey.gradientPosition
    val keyRange = if (isNight) PreferKey.gradientRangeN else PreferKey.gradientRange
    var enabled by remember(isNight) { mutableStateOf(context.getPrefBoolean(keyEnabled, true)) }
    var color by remember(isNight) { mutableStateOf(context.getPrefString(keyColor)) }
    var intensity by remember(isNight) { mutableFloatStateOf(context.getPrefInt(keyIntensity, 35).toFloat()) }
    var range by remember(isNight) { mutableFloatStateOf(context.getPrefInt(keyRange, 60).toFloat()) }
    var position by remember(isNight) { mutableIntStateOf(context.getPrefInt(keyPosition, 3)) }
    fun save() {
        context.defaultSharedPreferences.edit {
            putBoolean(keyEnabled, enabled)
            putString(keyColor, color)
            putInt(keyIntensity, intensity.toInt())
            putInt(keyRange, range.toInt())
            putInt(keyPosition, position)
        }
        if (isNight == AppConfig.isNightTheme) ThemeConfig.notifyRecreate()
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("背景渐变", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = { enabled = it; save() })
        }
        if (enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("光晕色", style = MaterialTheme.typography.bodyMedium)
                FilterChip(selected = color == null, onClick = { color = null; save() }, label = { Text("跟随主题") })
                listOf("#FF0F766E", "#FFEA580C", "#FF7C3AED", "#FF2563EB", "#FFDB2777").forEach { hex ->
                    Box(
                        modifier = Modifier.size(28.dp).clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .clickable { color = hex; save() }
                    )
                }
            }
            Text("强度 ${intensity.toInt()}", style = MaterialTheme.typography.bodyMedium)
            Slider(value = intensity, onValueChange = { intensity = it }, onValueChangeFinished = { save() }, valueRange = 0f..100f)
            Text("范围 ${range.toInt()}", style = MaterialTheme.typography.bodyMedium)
            Slider(value = range, onValueChange = { range = it }, onValueChangeFinished = { save() }, valueRange = 20f..100f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("左上", "右上", "居中", "双光晕").forEachIndexed { index, label ->
                    FilterChip(selected = position == index, onClick = { position = index; save() }, label = { Text(label) })
                }
            }
        }
    }
}
