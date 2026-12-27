package io.legado.app.ui.book.explore.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.rule.ExploreKind

private data class ExploreCategoryEntry(
    val index: Int,
    val kind: ExploreKind,
)

private data class ExploreCategoryGroup(
    val id: String,
    val title: String?,
    val entries: List<ExploreCategoryEntry>,
)

/**
 * 通用动态发现分类分组栏。
 *
 * 仅把协议中带整行样式的无 URL text 项识别为分组标题，避免把普通文本输入筛选项
 * 误识别成分组。没有分组标题时保留旧版横向分类 Chip 布局。
 */
@Composable
internal fun ExploreCategoryGroups(
    sourceUrl: String,
    sourceKinds: List<ExploreKind>,
    selectableKinds: List<ExploreKind>,
    selectedIndex: Int,
    onCategorySelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectableKinds.isEmpty()) return

    val groups = buildExploreCategoryGroups(sourceKinds, selectableKinds)
    val hasGroups = groups.any { it.title != null }

    if (!hasGroups) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            selectableKinds.forEachIndexed { index, kind ->
                FilterChip(
                    selected = selectedIndex == index,
                    onClick = { onCategorySelected(index) },
                    label = { Text(kind.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        return
    }

    val groupIds = groups.filter { it.title != null }.map { it.id }
    var expandedGroupIds by rememberSaveable(sourceUrl, groupIds) {
        mutableStateOf(groupIds.take(1))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        groups.forEach { group ->
            if (group.title == null) {
                CategoryChips(
                    entries = group.entries,
                    selectedIndex = selectedIndex,
                    onCategorySelected = onCategorySelected,
                )
            } else {
                val expanded = group.id in expandedGroupIds
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedGroupIds = if (expanded) {
                                        expandedGroupIds - group.id
                                    } else {
                                        expandedGroupIds + group.id
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = group.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = group.entries.size.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (expanded) {
                            CategoryChips(
                                entries = group.entries,
                                selectedIndex = selectedIndex,
                                onCategorySelected = onCategorySelected,
                                modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 9.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UnifiedExploreCategoryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.56f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategoryChips(
    entries: List<ExploreCategoryEntry>,
    selectedIndex: Int,
    onCategorySelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        entries.forEach { entry ->
            UnifiedExploreCategoryChip(
                text = entry.kind.title,
                selected = selectedIndex == entry.index,
                onClick = { onCategorySelected(entry.index) },
            )
        }
    }
}

private fun buildExploreCategoryGroups(
    sourceKinds: List<ExploreKind>,
    selectableKinds: List<ExploreKind>,
): List<ExploreCategoryGroup> {
    val indexByUrl = selectableKinds.mapIndexedNotNull { index, kind ->
        kind.url?.takeIf(String::isNotBlank)?.let { it to index }
    }.toMap()
    val groups = mutableListOf<ExploreCategoryGroup>()
    val currentEntries = mutableListOf<ExploreCategoryEntry>()
    var currentTitle: String? = null
    var groupNumber = 0
    val includedIndices = hashSetOf<Int>()

    fun flushGroup() {
        if (currentEntries.isNotEmpty()) {
            val title = currentTitle
            groups += ExploreCategoryGroup(
                id = if (title == null) "ungrouped" else "group_${groupNumber}_${title}",
                title = title,
                entries = currentEntries.toList(),
            )
            currentEntries.clear()
        }
    }

    sourceKinds.forEach { kind ->
        val isGroupHeader = kind.type == ExploreKind.Type.text &&
            kind.url.isNullOrBlank() &&
            kind.style?.let {
                it.layout_flexBasisPercent >= 0.95f || it.layout_flexGrow >= 1f
            } == true

        if (isGroupHeader) {
            flushGroup()
            currentTitle = kind.title
            groupNumber++
        } else if (kind.type == ExploreKind.Type.url) {
            val index = kind.url?.let(indexByUrl::get) ?: return@forEach
            currentEntries += ExploreCategoryEntry(index, selectableKinds[index])
            includedIndices += index
        }
    }
    flushGroup()

    // 书源规则重载期间若两份分类列表短暂不同步，不丢失仍可访问的 URL 分类。
    val missingEntries = selectableKinds.mapIndexedNotNull { index, kind ->
        if (index in includedIndices) null else ExploreCategoryEntry(index, kind)
    }
    if (missingEntries.isNotEmpty()) {
        val ungroupedIndex = groups.indexOfFirst { it.title == null }
        if (ungroupedIndex >= 0) {
            val old = groups[ungroupedIndex]
            groups[ungroupedIndex] = old.copy(entries = old.entries + missingEntries)
        } else {
            groups.add(
                0,
                ExploreCategoryGroup("ungrouped_fallback", null, missingEntries),
            )
        }
    }
    return groups
}
