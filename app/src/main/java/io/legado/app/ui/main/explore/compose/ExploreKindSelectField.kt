package io.legado.app.ui.main.explore.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.ui.widget.components.FlexWrapItemSpec
import io.legado.app.ui.widget.components.FlexWrapLayout

/**
 * 书源 select 筛选项：在新版筛选面板中以单选标签展示。
 * 大量候选项提供本地关键词过滤；只过滤书源已声明的 chars，不额外请求或改变书源规则。
 */
@Composable
internal fun ExploreKindSelectField(
    modifier: Modifier = Modifier,
    kind: ExploreKind,
    sourceUrl: String,
    controller: ExploreKindsController,
    onSelected: ((String) -> Unit)? = null,
) {
    val name by rememberKindName(sourceUrl, kind, controller)
    val chars = remember(kind.chars) { kind.charsOrDefault() }
    val infoMap = remember(sourceUrl, controller) { controller.infoMap(sourceUrl) }
    val infoMapVersion = controller.infoMapVersion(sourceUrl)
    val selected = remember(infoMap, kind.title, chars, infoMapVersion) {
        val saved = infoMap[kind.title].takeUnless { it.isNullOrEmpty() }
        (saved ?: (kind.default ?: chars[0])).takeIf { it in chars } ?: chars[0]
    }
    var query by remember(kind.title, chars) { mutableStateOf("") }
    LaunchedEffect(kind.title, chars) {
        if (infoMap[kind.title].isNullOrEmpty()) {
            infoMap[kind.title] = kind.default ?: chars[0]
        }
    }
    val filtered = remember(chars, query) {
        if (query.isBlank()) chars else chars.filter { it.contains(query.trim(), ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface)
        if (chars.size > 8) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("搜索$name") },
                leadingIcon = { Text("⌕", style = MaterialTheme.typography.titleMedium) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        androidx.compose.material3.TextButton(onClick = { query = "" }) { Text("清除") }
                    }
                },
            )
        }
        if (filtered.isEmpty()) {
            Text("没有匹配的筛选词条", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FlexWrapLayout(
                modifier = Modifier.fillMaxWidth(),
                items = filtered.map { FlexWrapItemSpec(style = kind.style()) },
                horizontalSpacing = 8.dp,
                verticalSpacing = 8.dp,
            ) { index ->
                val value = filtered[index]
                FilterChip(
                    selected = value == selected,
                    onClick = {
                        if (value != selected) {
                            controller.setInfoMapValue(sourceUrl, kind.title, value)
                            kind.action?.takeIf { it.isNotBlank() }?.let {
                                controller.evalAction(sourceUrl, it, kind.title)
                            }
                            onSelected?.invoke(value)
                        }
                    },
                    label = { Text(value, style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
    }
}
