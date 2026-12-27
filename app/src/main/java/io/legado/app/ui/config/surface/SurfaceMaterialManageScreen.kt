package io.legado.app.ui.config.surface

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.config.widget.ConfigActionButton
import io.legado.app.ui.config.widget.ConfigAddBottomBar
import io.legado.app.ui.config.widget.ConfigItemMoreButton
import io.legado.app.ui.config.widget.ConfigList
import io.legado.app.ui.config.widget.ConfigManageCard
import io.legado.app.ui.config.widget.ConfigManageScaffold
import io.legado.app.ui.config.widget.ConfigManageState
import io.legado.app.ui.config.widget.ConfigMenuItem
import io.legado.app.ui.config.widget.ConfigMultiSelectTextAction
import io.legado.app.ui.config.widget.ConfigNameDialog
import io.legado.app.ui.config.widget.DayNightPager
import io.legado.app.ui.config.widget.ImportFromClipboardAction
import io.legado.app.ui.config.widget.rememberSharedConfigManageState
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widget.components.dialog.AppConfirmDialog
import com.google.gson.JsonParser
import io.legado.app.utils.GSON
import io.legado.app.utils.getClipText

/**
 * 卡片/容器共用的方案管理页。管理布局、日夜分页、多选和配置卡片直接复用底栏管理组件；
 * 配置库与激活状态仍由 SurfaceMaterialConfig 按 target 独立保存。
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
    val state = rememberSharedConfigManageState()
    val configs = remember(target) { mutableStateListOf<SurfaceMaterialConfig.Profile>() }
    var activeId by remember(target, state.tab) { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<SurfaceMaterialConfig.Profile?>(null) }
    var naming by remember { mutableStateOf<SurfaceMaterialConfig.Profile?>(null) }
    var pendingDelete by remember { mutableStateOf<List<SurfaceMaterialConfig.Profile>>(emptyList()) }

    fun reload() {
        configs.clear()
        configs.addAll(SurfaceMaterialConfig.loadConfigs(context, target))
        activeId = SurfaceMaterialConfig.activeId(context, target, state.tab.isNight)
    }
    LaunchedEffect(target, state.tab) { reload() }

    fun persist(next: List<SurfaceMaterialConfig.Profile>) {
        SurfaceMaterialConfig.saveConfigs(context, target, next)
        reload()
    }
    fun moveProfilesToTop(selected: List<SurfaceMaterialConfig.Profile>) {
        val movable = selected.filterNot { it.isBuiltin }
        if (movable.isEmpty()) return
        val ids = movable.map { it.id }.toSet()
        val reordered = configs.toMutableList().apply { removeAll { it.id in ids } }
        val night = movable.first().isNight
        val insertionIndex = reordered.indexOfLast {
            it.isBuiltin && it.target == target && it.isNight == night
        }.let { if (it < 0) 0 else it + 1 }
        reordered.addAll(insertionIndex, movable.map { it.copy(updatedAt = System.currentTimeMillis()) })
        persist(reordered)
    }
    fun apply(profile: SurfaceMaterialConfig.Profile) {
        SurfaceMaterialConfig.applyConfig(context, profile)
        activeId = profile.id
        Toast.makeText(context, context.getString(R.string.applied), Toast.LENGTH_SHORT).show()
    }
    fun export(items: List<SurfaceMaterialConfig.Profile>) {
        if (items.isEmpty()) return
        val json = GSON.toJson(items)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_SUBJECT, "界面材质配置")
            putExtra(Intent.EXTRA_TEXT, json)
        }
        context.startActivity(Intent.createChooser(sendIntent, "导出界面材质配置"))
    }
    fun importClipboard() {
        val raw = context.getClipText()
        if (raw.isNullOrBlank()) {
            Toast.makeText(context, context.getString(R.string.clipboard_empty), Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val root = JsonParser().parse(raw)
            require(root.isJsonArray || root.isJsonObject)
            val parsed = if (root.isJsonArray) {
                val type = object : com.google.gson.reflect.TypeToken<List<SurfaceMaterialConfig.Profile>>() {}.type
                GSON.fromJson<List<SurfaceMaterialConfig.Profile>>(root, type)
            } else {
                listOf(GSON.fromJson(root, SurfaceMaterialConfig.Profile::class.java))
            }
            require(parsed.isNotEmpty())
            val imported = parsed.map {
                require(SurfaceMaterialConfig.isValidEffect(it.effect))
                it.copy(
                    id = "surface_import_${java.util.UUID.randomUUID()}",
                    target = target,
                    isNight = state.tab.isNight,
                    isBuiltin = false,
                    name = it.name.ifBlank { context.getString(if (target == SurfaceMaterialConfig.TARGET_CARD) R.string.custom_surface_card else R.string.custom_surface_container) },
                    opacity = it.opacity.coerceIn(0, 100),
                    borderAlpha = it.borderAlpha.coerceIn(0, 100),
                    updatedAt = System.currentTimeMillis(),
                )
            }
            persist(configs.toList() + imported)
        }.onSuccess {
            Toast.makeText(context, context.getString(R.string.import_success), Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.import_failed), Toast.LENGTH_SHORT).show()
        }
    }

    val visibleKeys = configs.filter { it.isNight == state.tab.isNight }.map { it.id }
    ConfigManageScaffold(
        title = stringResource(titleRes),
        isMultiSelectMode = state.isMultiSelectMode,
        selectedCount = state.selectedCount,
        onBackClick = onBackClick,
        onExitMultiSelect = state::exitMultiSelect,
        actions = { ImportFromClipboardAction(onImport = ::importClipboard) },
        multiSelectActions = {
            val selected = configs.filter { it.id in state.multiSelect.selectedKeys }
            ConfigMultiSelectTextAction(stringResource(R.string.select_all)) {
                state.toggleSelectAllVisible(visibleKeys)
            }
            ConfigMultiSelectTextAction(stringResource(R.string.to_top)) {
                moveProfilesToTop(selected)
                state.exitMultiSelect()
            }
            ConfigMultiSelectTextAction(stringResource(R.string.export)) {
                export(selected)
                state.exitMultiSelect()
            }
            ConfigMultiSelectTextAction(stringResource(R.string.delete)) {
                pendingDelete = selected.filterNot { it.isBuiltin }
            }
        },
        bottomBar = {
            ConfigAddBottomBar(
                text = stringResource(if (target == SurfaceMaterialConfig.TARGET_CARD) R.string.add_surface_card_config else R.string.add_surface_container_config),
                onClick = {
                    naming = SurfaceMaterialConfig.createDefault(
                        target,
                        state.tab.isNight,
                        context.getString(if (target == SurfaceMaterialConfig.TARGET_CARD) R.string.custom_surface_card else R.string.custom_surface_container),
                    )
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
        ) {
            DayNightPager(
                state = state,
                onTabChange = state::switchTab,
                summaryText = stringResource(summaryRes),
                scrollEnabled = !state.isMultiSelectMode,
                dayContent = {
                    SurfaceProfileList(
                        items = configs.filterNot { it.isNight },
                        state = state,
                        activeId = SurfaceMaterialConfig.activeId(context, target, false),
                        onApply = ::apply,
                        onEdit = { editing = it.copy() },
                        onDelete = { pendingDelete = listOf(it) },
                        onToTop = { item -> moveProfilesToTop(listOf(item)) },
                        onExport = { export(listOf(it)) },
                        onLongClick = { state.enterMultiSelect(it.id) },
                        onToggleSelect = { state.toggleSelection(it.id) },
                    )
                },
                nightContent = {
                    SurfaceProfileList(
                        items = configs.filter { it.isNight },
                        state = state,
                        activeId = SurfaceMaterialConfig.activeId(context, target, true),
                        onApply = ::apply,
                        onEdit = { editing = it.copy() },
                        onDelete = { pendingDelete = listOf(it) },
                        onToTop = { item -> moveProfilesToTop(listOf(item)) },
                        onExport = { export(listOf(it)) },
                        onLongClick = { state.enterMultiSelect(it.id) },
                        onToggleSelect = { state.toggleSelection(it.id) },
                    )
                },
            )
        }
    }

    naming?.let { profile ->
        ConfigNameDialog(
            title = stringResource(if (target == SurfaceMaterialConfig.TARGET_CARD) R.string.add_surface_card_config else R.string.add_surface_container_config),
            initialName = profile.name,
            hint = stringResource(if (target == SurfaceMaterialConfig.TARGET_CARD) R.string.custom_surface_card else R.string.custom_surface_container),
            onConfirm = { name ->
                val created = profile.copy(name = name, updatedAt = System.currentTimeMillis())
                naming = null
                editing = created
            },
            onDismissRequest = { naming = null },
        )
    }

    editing?.let { profile ->
        SurfaceProfileEditor(
            profile = profile,
            previewRes = previewRes,
            onChange = { editing = it },
            onPickColor = onPickColor,
            onSave = {
                val saved = profile.copy(updatedAt = System.currentTimeMillis())
                val existing = configs.indexOfFirst { it.id == saved.id }
                val next = configs.toMutableList().apply {
                    if (existing >= 0) this[existing] = saved else add(saved)
                }
                persist(next)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }

    if (pendingDelete.isNotEmpty()) {
        AppConfirmDialog(
            title = stringResource(R.string.delete),
            text = stringResource(R.string.sure_del),
            confirmText = stringResource(R.string.ok),
            destructive = true,
            onConfirm = {
                val ids = pendingDelete.map { it.id }.toSet()
                val active = activeId in ids
                val remaining = configs.filterNot { it.id in ids }
                persist(remaining)
                if (active) {
                    val fallback = remaining.firstOrNull { it.isNight == state.tab.isNight }
                    if (fallback != null) apply(fallback)
                }
                pendingDelete = emptyList()
                state.exitMultiSelect()
            },
            onDismissRequest = { pendingDelete = emptyList() },
        )
    }
}

@Composable
private fun SurfaceProfileList(
    items: List<SurfaceMaterialConfig.Profile>,
    state: ConfigManageState,
    activeId: String?,
    onApply: (SurfaceMaterialConfig.Profile) -> Unit,
    onEdit: (SurfaceMaterialConfig.Profile) -> Unit,
    onDelete: (SurfaceMaterialConfig.Profile) -> Unit,
    onToTop: (SurfaceMaterialConfig.Profile) -> Unit,
    onExport: (SurfaceMaterialConfig.Profile) -> Unit,
    onLongClick: (SurfaceMaterialConfig.Profile) -> Unit,
    onToggleSelect: (SurfaceMaterialConfig.Profile) -> Unit,
) {
    val listState = rememberLazyListState()
    ConfigList(
        items = items,
        listState = listState,
        itemKey = { it.id },
        emptyText = stringResource(R.string.empty),
    ) { item ->
        val summary = buildString {
            append(
                when (item.effect) {
                    SurfaceMaterialConfig.EFFECT_SOLID -> "实体"
                    SurfaceMaterialConfig.EFFECT_FROSTED -> "磨砂"
                    else -> "玻璃"
                },
            )
            append(" · 背景透明度 ${item.opacity}%")
            append(" · 边框透明度 ${item.borderAlpha}%")
        }
        ConfigManageCard(
            title = item.name,
            summary = summary,
            isCurrent = item.id == activeId,
            showBuiltinBadge = item.isBuiltin,
            isMultiSelectMode = state.isMultiSelectMode,
            isSelected = item.id in state.multiSelect.selectedKeys,
            onLongClick = { onLongClick(item) },
            onToggleSelect = { onToggleSelect(item) },
            actions = {
                ConfigActionButton(
                    text = stringResource(R.string.apply),
                    onClick = { onApply(item) },
                    highlighted = item.id == activeId,
                )
                if (!item.isBuiltin) {
                    ConfigActionButton(text = stringResource(R.string.edit), onClick = { onEdit(item) })
                }
                ConfigItemMoreButton(
                    items = buildList {
                        if (!item.isBuiltin) add(ConfigMenuItem(stringResource(R.string.to_top)) { onToTop(item) })
                        add(ConfigMenuItem(stringResource(R.string.apply)) { onApply(item) })
                        if (!item.isBuiltin) add(ConfigMenuItem(stringResource(R.string.edit)) { onEdit(item) })
                        add(ConfigMenuItem(stringResource(R.string.export_str)) { onExport(item) })
                        if (!item.isBuiltin && item.id != activeId) add(ConfigMenuItem(stringResource(R.string.delete)) { onDelete(item) })
                    },
                )
            },
        )
    }
}

@Composable
private fun SurfaceProfileEditor(
    profile: SurfaceMaterialConfig.Profile,
    previewRes: Int,
    onChange: (SurfaceMaterialConfig.Profile) -> Unit,
    onPickColor: (Int, Int, (Int) -> Unit) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val followTheme = stringResource(R.string.surface_follow_theme)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(profile.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(previewRes), style = MaterialTheme.typography.titleSmall)
                AndroidView(
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                    factory = { viewContext ->
                        MaterialSurfaceView(viewContext).apply {
                            setMaterialTarget(profile.target)
                            setPreviewConfig(profile)
                            isClickable = false
                        }
                    },
                    update = { view ->
                        view.setMaterialTarget(profile.target)
                        view.setPreviewConfig(profile)
                    },
                )
                OutlinedTextField(
                    value = profile.name,
                    onValueChange = { onChange(profile.copy(name = it)) },
                    label = { Text("方案名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("材质模式", style = MaterialTheme.typography.titleSmall)
                listOf(
                    SurfaceMaterialConfig.EFFECT_SOLID to stringResource(R.string.surface_material_solid),
                    SurfaceMaterialConfig.EFFECT_GLASS to stringResource(R.string.surface_material_glass),
                    SurfaceMaterialConfig.EFFECT_FROSTED to stringResource(R.string.surface_material_frosted),
                ).forEach { (value, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = profile.effect == value, onClick = { onChange(profile.copy(effect = value)) })
                        Text(label)
                    }
                }
                Text("背景透明度：${profile.opacity}%")
                Slider(
                    value = profile.opacity.toFloat(),
                    onValueChange = { onChange(profile.copy(opacity = it.toInt().coerceIn(0, 100))) },
                    valueRange = 0f..100f,
                )
                Text("边框透明度：${profile.borderAlpha}%")
                Slider(
                    value = profile.borderAlpha.toFloat(),
                    onValueChange = { onChange(profile.copy(borderAlpha = it.toInt().coerceIn(0, 100))) },
                    valueRange = 0f..100f,
                )
                TextButton(onClick = { onChange(profile.copy(backgroundColor = null)) }) { Text("背景色：$followTheme") }
                TextButton(onClick = {
                    onPickColor(1, profile.backgroundColor ?: AndroidColor.WHITE) {
                        onChange(profile.copy(backgroundColor = it))
                    }
                }) { Text("自定义背景色") }
                TextButton(onClick = { onChange(profile.copy(borderColor = null)) }) { Text("边框色：$followTheme") }
                TextButton(onClick = {
                    onPickColor(2, profile.borderColor ?: AndroidColor.WHITE) {
                        onChange(profile.copy(borderColor = it))
                    }
                }) { Text("自定义边框色") }
            }
        },
        confirmButton = { TextButton(onClick = onSave, enabled = profile.name.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
