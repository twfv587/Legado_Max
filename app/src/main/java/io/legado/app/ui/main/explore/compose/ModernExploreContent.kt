package io.legado.app.ui.main.explore.compose

import io.legado.app.lib.theme.eInkGrayscale

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.domain.model.BookShelfState
import io.legado.app.ui.book.explore.compose.EXPLORE_LAYOUT_GRID
import io.legado.app.ui.book.explore.compose.ExploreShowActions
import io.legado.app.ui.book.explore.compose.ExploreShowController
import io.legado.app.ui.book.explore.compose.WorkListContent
import io.legado.app.ui.book.explore.compose.UnifiedExploreCategoryChip
import io.legado.app.ui.book.explore.compose.UnifiedGlassDropdownMenu
import io.legado.app.ui.book.explore.compose.UnifiedGlassDropdownMenuItem
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.theme.GradientGlowCanvas
import androidx.compose.ui.draw.clip
import io.legado.app.ui.theme.pageTopBarBackground
import io.legado.app.ui.theme.pageTopBarColors
import io.legado.app.ui.widget.components.dialog.AppSearchableChoiceDialog
import io.legado.app.ui.widget.components.BlockProgressChip
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.ui.widget.components.FlexWrapItemSpec
import io.legado.app.ui.widget.components.FlexWrapLayout

/** 分类弹窗里的一个分类项。 */
private data class ModernTagItem(
    val text: String,
    val url: String?,
    val group: String?,
    val kind: ExploreKind,
)

/** 只有真实 URL 分类可以作为发现列表入口；select/button/text/toggle 留在设置表单。 */
private fun ModernTagItem.isLoadableTag(): Boolean = url != null && kind.type == ExploreKind.Type.url


/** 分类项解析结果。 */
private class ModernTagModel(val items: List<ModernTagItem>)


/**
 * 新版发现作品列表：顶栏提供分类弹窗、居中书源名称与设置入口；其下是排序/筛选/页码/展示模式工具栏和作品卡片。
 *
 * - 网站分类由书源规则提供，按分组展示在分类弹窗中；点击分类后复用原有发现列表加载链路。
 * - select/text/button 类仍收进「发现页管理」表单弹窗；select 值写入书源 infoMap 并触发分类重建。
 *
 * @param controller 内容区状态（与独立发现列表页同一套控制器）
 * @param kindsController 分类控制器（JS 求值 / infoMap / 内联 WebView，宿主 Fragment 持有）
 * @param onSwitchLegacy 切换回旧版发现
 */
@Composable
fun ModernExploreContent(
    controller: ExploreShowController,
    actions: ExploreShowActions,
    kindsController: ExploreKindsController,
    sources: List<BookSourcePart>,
    selectedSourceUrl: String?,
    onSelectSource: (BookSourcePart) -> Unit,
    onSwitchLegacy: () -> Unit,
    onBackToDiscovery: (() -> Unit)? = null,
    showBlockProgress: Boolean,
    modifier: Modifier = Modifier,
    /** 主界面底栏占用的高度（px），补进列表底部内边距，避免滑到底的内容被底栏遮挡 */
    bottomPaddingPx: Int = 0,
    /** 三点菜单「刷新」：清掉分类缓存后重建分类区并重拉当前分类（宿主负责顺序） */
    onRefreshSource: () -> Unit = {},
    /** 三点菜单「登录」：仅当前书源声明了登录地址时显示 */
    onLogin: () -> Unit = {},
    /** 三点菜单「编辑书源」：与旧版长按书源菜单的「编辑」同一动作 */
    onEditSource: () -> Unit = {},
    /** 三点菜单「搜索书籍」：与旧版长按书源菜单的「搜索」同一动作 */
    onSearchSource: (String) -> Unit = {},
    onViewCurrentAddress: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showSourcePicker by remember { mutableStateOf(false) }
    var showBookSheet by remember { mutableStateOf(false) }
    var sheetAutoStart by remember { mutableStateOf(false) }
    var sheetBook by remember { mutableStateOf<SearchBook?>(null) }
    var sheetShelfState by remember { mutableStateOf(BookShelfState.NOT_IN_SHELF) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    // 分类区状态：随选中源重建；书源规则刷新信号（长按刷新/登录/筛选回调）变化时重建
    val kindsState = remember(selectedSourceUrl) { ExploreKindsState() }
    val refreshTick = selectedSourceUrl?.let { kindsController.refreshTick(it) } ?: 0
    var handledRefreshTick by remember(selectedSourceUrl) { mutableStateOf(0) }
    // 当前选中的分类 URL（书源规则刷新后据此恢复）
    var selectedTagUrl by remember(selectedSourceUrl) { mutableStateOf<String?>(null) }

    val allLabel = stringResource(R.string.all)
    val otherLabel = stringResource(R.string.other)

    LaunchedEffect(selectedSourceUrl, refreshTick) {
        val sourceUrl = selectedSourceUrl ?: return@LaunchedEffect
        val force = refreshTick != handledRefreshTick
        handledRefreshTick = refreshTick
        kindsState.load(kindsController, sourceUrl, refreshTick)
        if (force) {
            // 筛选变化后分类已被书源重建：恢复原选中分类，失效则落到第一个 url 类
            // （只认 type==url：select/button/text/toggle 的 url 是模板/脚本，不能当分类加载）
            val items = buildModernTagItems(kindsState.kinds, allLabel, otherLabel).items
            val target = items.firstOrNull { it.isLoadableTag() && it.url == selectedTagUrl }
                ?: items.firstOrNull { it.isLoadableTag() }
            target?.let {
                selectedTagUrl = it.url
                controller.loadExploreUrl(it.url.orEmpty(), it.text)
            }
        }
    }

    // 首次进入时控制器已自动选中第一个 url 类分类：
    // 同步到分类弹窗选中态，避免当前分类没有高亮标记
    LaunchedEffect(controller.currentExploreUrl) {
        val url = controller.currentExploreUrl ?: return@LaunchedEffect
        if (selectedTagUrl == null) {
            selectedTagUrl = url
        }
    }

    // 分类弹窗只放可直接加载的 URL 分类；表单型项目仍留在发现页管理中。
    val tagModel = remember(kindsState.kinds, allLabel, otherLabel) {
        buildModernTagItems(kindsState.kinds, allLabel, otherLabel)
    }
    val allItems = tagModel.items
    // 旧版书源分类优先走 controller.selectCategory(index)，不可被新版 URL 加载链路覆盖。
    val legacyCategories = remember(controller.kinds) {
        controller.kinds.mapIndexedNotNull { index, kind ->
            if (kind.type == ExploreKind.Type.url && !kind.url.isNullOrBlank() &&
                kind.itemType != "profile"
            ) index to kind else null
        }
    }
    val legacyCategoryUrls = remember(legacyCategories) {
        legacyCategories.mapNotNull { it.second.url }.toSet()
    }
    // 与分类项解析使用同一套整行标题判定；存在真实分组标题时，整个数据集按动态分组模式展示，
    // 不再把旧 controller.kinds 里的兼容分类混入动态分类抽屉。
    val hasDynamicGroups = remember(kindsState.kinds) {
        var hasStartedGroup = false
        kindsState.kinds.any { kind ->
            val isGroup = isModernMajorGroupKind(kind, hasStartedGroup)
            if (isGroup) hasStartedGroup = true
            isGroup
        }
    }
    val visibleLegacyCategories = if (hasDynamicGroups) emptyList() else legacyCategories
    // Profile 目录按书源规则自身提供的 group 展示，不借用「中文字幕」等作品分类的分组。
    // 未声明分组的目录保留为空，统一由下方 groupBy 归入「其它」。
    val categoryGroups = remember(allItems, otherLabel, legacyCategoryUrls, hasDynamicGroups) {
        allItems.filter {
            it.isLoadableTag() && (hasDynamicGroups || it.url !in legacyCategoryUrls)
        }
            .groupBy { it.group ?: otherLabel }
            .toList()
    }
    val settingItems = remember(allItems) { buildModernSettingItems(allItems) }
    // 分类弹窗分组折叠状态：每组独立控制，默认只展开第一组；切换书源/分组结构时重建。
    var expandedCategoryGroups by rememberSaveable(selectedSourceUrl, categoryGroups.map { it.first }) {
        mutableStateOf(categoryGroups.take(1).map { it.first })
    }
    var legacyCategoriesExpanded by rememberSaveable(selectedSourceUrl) { mutableStateOf(true) }
    Column(modifier.fillMaxSize()) {
        ModernExploreHeader(
            controller = controller,
            actions = actions,
            onSwitchLegacy = onSwitchLegacy,
            onOpenCategories = { showCategoryDialog = true },
            sources = sources,
            selectedSourceUrl = selectedSourceUrl,
            hasSettings = settingItems.isNotEmpty(),
            onPickSource = { showSourcePicker = true },
            onOpenSettings = { showSettingsSheet = true },
            onRefreshSource = onRefreshSource,
            onLogin = onLogin,
            onEditSource = onEditSource,
            onViewCurrentAddress = onViewCurrentAddress,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            WorkListContent(
                controller = controller,
                onOpenBook = { book ->
                    sheetBook = book
                    sheetShelfState = controller.getBookShelfState(book)
                    sheetAutoStart = false
                    showBookSheet = true
                },
                onOpenProfile = actions.onOpenProfile,
                onBookLongClick = { book ->
                    // 长按直接进正文/播放，点击才弹窗口。
                    sheetBook = book
                    sheetShelfState = controller.getBookShelfState(book)
                    sheetAutoStart = true
                    showBookSheet = true
                },
                onShowBlockRuleClick = actions.onShowBlockRuleClick,
                bottomPaddingPx = bottomPaddingPx,
                showBlockProgress = false,
                filterKinds = kindsState.kinds.firstOrNull {
                    it.type == ExploreKind.Type.url && it.url == controller.currentExploreUrl
                }?.filters ?: kindsState.kinds,
                filterSourceUrl = selectedSourceUrl.orEmpty(),
                filterScope = kindsState.kinds.firstOrNull {
                    it.type == ExploreKind.Type.url && it.url == controller.currentExploreUrl
                }?.takeIf { it.filters != null }
                    ?.let { it.filterScope?.takeIf(String::isNotBlank) ?: it.url },
                kindsController = kindsController,
                onPagePick = { page ->
                    controller.skipPageTo(page)
                },
            )
            if (showBlockProgress && controller.blockedCount > 0) {
                BlockProgressChip(
                    blockedCount = controller.blockedCount,
                    onClick = actions.onShowBlockRuleClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            start = AppDimens.exploreShowBlockChipOuterHorizontal,
                            top = AppDimens.exploreShowBlockChipOuterTop,
                            end = AppDimens.exploreShowBlockChipOuterHorizontal,
                        ),
                )
            }
        }
    }

    if (showSourcePicker) {
        AppSearchableChoiceDialog(
            title = stringResource(R.string.discovery),
            options = sources.map { it.bookSourceName },
            selectedIndex = sources.indexOfFirst { it.bookSourceUrl == selectedSourceUrl },
            onSelect = { index ->
                showSourcePicker = false
                sources.getOrNull(index)?.let(onSelectSource)
            },
            onDismissRequest = { showSourcePicker = false },
        )
    }

    if (showCategoryDialog) {
        var categoryQuery by remember { mutableStateOf("") }
        val drawerShape = RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp)
        Dialog(
            onDismissRequest = { showCategoryDialog = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { showCategoryDialog = false },
            ) {
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .widthIn(max = 308.dp)
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .shadow(14.dp, drawerShape)
                        .clip(drawerShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), drawerShape)
                        .border(1.dp, Color.White.copy(alpha = 0.45f), drawerShape)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { },
                ) {
                    GradientGlowCanvas(Modifier.fillMaxSize())
                    Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "网站分类",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { showCategoryDialog = false },
                            modifier = Modifier.size(34.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(999.dp)),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                    OutlinedTextField(
                        value = categoryQuery,
                        onValueChange = { categoryQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        singleLine = true,
                        shape = RoundedCornerShape(999.dp),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.55f),
                        ),
                        placeholder = { Text("搜索当前书源内容") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = {
                                val query = categoryQuery.trim()
                                if (query.isNotEmpty()) {
                                    showCategoryDialog = false
                                    onSearchSource(query)
                                }
                            },
                        ),
                        trailingIcon = {
                            IconButton(onClick = {
                                val query = categoryQuery.trim()
                                if (query.isNotEmpty()) {
                                    showCategoryDialog = false
                                    onSearchSource(query)
                                }
                            }) {
                                Icon(Icons.Default.Search, contentDescription = "站内搜索", tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                    Column(
                        Modifier.weight(1f).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(18.dp),
                    ) {
                        if (kindsState.loading) {
                            Text("正在读取网站分类…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        categoryGroups.forEach { (groupName, items) ->
                            if (items.isNotEmpty()) {
                                val expanded = groupName in expandedCategoryGroups
                                // 分组不再自带半透底+白描边：抽屉已是一层玻璃，内层只留标题与芯片，
                                // 避免抽屉底、分组底、芯片底三层叠出内层白框。
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .clickable {
                                                expandedCategoryGroups = if (expanded) {
                                                    expandedCategoryGroups - groupName
                                                } else {
                                                    expandedCategoryGroups + groupName
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            groupName,
                                            modifier = Modifier.weight(1f),
                                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            items.size.toString(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                        )
                                        Icon(
                                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = if (expanded) "收起分组" else "展开分组",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (expanded) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                        ) {
                                            items.forEach { item ->
                                                UnifiedExploreCategoryChip(
                                                    text = item.text,
                                                    selected = item.url == selectedTagUrl,
                                                    onClick = {
                                                        showCategoryDialog = false
                                                        item.url?.let { url ->
                                                            selectedTagUrl = url
                                                            controller.loadExploreUrl(url, item.text)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (visibleLegacyCategories.isNotEmpty()) {
                            // 同上：分组去内层底，只留抽屉一层玻璃 + 芯片自身底。
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { legacyCategoriesExpanded = !legacyCategoriesExpanded }
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "旧版书源分类",
                                        modifier = Modifier.weight(1f),
                                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        visibleLegacyCategories.size.toString(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                    )
                                    Icon(
                                        imageVector = if (legacyCategoriesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (legacyCategoriesExpanded) "收起分组" else "展开分组",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (legacyCategoriesExpanded) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                    ) {
                                        visibleLegacyCategories.forEach { (index, kind) ->
                                            UnifiedExploreCategoryChip(
                                                text = kind.title,
                                                selected = controller.currentCategoryIndex == index,
                                                onClick = {
                                                    showCategoryDialog = false
                                                    controller.selectCategory(index)
                                                    selectedTagUrl = kind.url
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!kindsState.loading && categoryGroups.isEmpty() && visibleLegacyCategories.isEmpty()) {
                            Text("当前书源没有可用的发现分类", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                    }
                }
            }
        }
    }

    if (showSettingsSheet && selectedSourceUrl != null) {
        ModernExploreSettingsSheet(
            sourceUrl = selectedSourceUrl,
            items = settingItems,
            kindsController = kindsController,
            onOpenExplore = { url, title ->
                showSettingsSheet = false
                selectedTagUrl = url
                controller.loadExploreUrl(url, title)
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showBookSheet) {
        BookBottomSheet(
            show = true,
            book = sheetBook,
            shelfState = sheetShelfState,
            onDismiss = { showBookSheet = false; sheetAutoStart = false },
            autoStart = sheetAutoStart,
            onAddToShelf = { actions.addToShelf(it) },
            onShowInfo = { actions.onShowBookInfo(it) },
            onStart = { book ->
                if ((book.type and io.legado.app.constant.BookType.video) != 0) {
                    actions.onOpenBook(book)
                } else {
                    io.legado.app.ui.widget.components.startBookFromSheet(context, book)
                }
            },
            enableVideoPreview = sheetBook?.let { (it.type and io.legado.app.constant.BookType.video) != 0 } == true,
        )
    }
}

/** 新版发现作品列表顶栏：左侧分类入口、中间可切换的书源名称、右侧操作与设置。 */
@Composable
private fun ModernExploreHeader(
    controller: ExploreShowController,
    actions: ExploreShowActions,
    onSwitchLegacy: () -> Unit,
    sources: List<BookSourcePart>,
    selectedSourceUrl: String?,
    hasSettings: Boolean,
    onPickSource: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshSource: () -> Unit,
    onLogin: () -> Unit,
    onEditSource: () -> Unit,
    onViewCurrentAddress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentSource = sources.firstOrNull { it.bookSourceUrl == selectedSourceUrl }
    val currentName = currentSource?.bookSourceName
        ?: sources.firstOrNull()?.bookSourceName
        ?: stringResource(R.string.discovery)
    val hasLoginUrl = currentSource?.hasLoginUrl == true
    var showMoreMenu by remember { mutableStateOf(false) }
    val topBarColors = pageTopBarColors()

    BoxWithConstraints(
        modifier = modifier
            .pageTopBarBackground(topBarColors)
            .statusBarsPadding()
            .height(AppDimens.topBarHeight)
            .padding(horizontal = AppDimens.exploreShowTabsHorizontalPadding),
    ) {
        val titleMaxWidth = (maxWidth - 48.dp - 56.dp - 8.dp).coerceAtLeast(0.dp)

        IconButton(
            onClick = onOpenCategories,
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            Icon(Icons.Default.Menu, contentDescription = "打开分类菜单", tint = topBarColors.contentColor)
        }

        Row(
            modifier = Modifier.align(Alignment.Center).widthIn(max = titleMaxWidth)
                .clickable(onClick = onPickSource),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = currentName,
                color = topBarColors.contentColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_drop_down),
                contentDescription = stringResource(R.string.discovery),
                tint = topBarColors.contentColor,
                modifier = Modifier.size(24.dp),
            )
        }

        Box(Modifier.align(Alignment.CenterEnd)) {
            IconButton(onClick = { showMoreMenu = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_tune),
                    contentDescription = stringResource(R.string.setting),
                    tint = topBarColors.contentColor,
                )
            }
            UnifiedGlassDropdownMenu(
                modifier = Modifier.eInkGrayscale(),
                expanded = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
            ) {
                if (hasSettings) {
                    UnifiedGlassDropdownMenuItem(text = stringResource(R.string.setting), onClick = {
                        showMoreMenu = false
                        onOpenSettings()
                    })
                }
                UnifiedGlassDropdownMenuItem(text = stringResource(R.string.refresh), onClick = {
                    showMoreMenu = false; onRefreshSource()
                })
                UnifiedGlassDropdownMenuItem(text = "跳转当前URL", onClick = {
                    showMoreMenu = false; onViewCurrentAddress()
                })
                if (hasLoginUrl) UnifiedGlassDropdownMenuItem(text = stringResource(R.string.login), onClick = {
                    showMoreMenu = false; onLogin()
                })
                UnifiedGlassDropdownMenuItem(text = stringResource(R.string.add_all_to_shelf), onClick = {
                    showMoreMenu = false; actions.onAddAllToShelfClick()
                })
                UnifiedGlassDropdownMenuItem(text = stringResource(R.string.explore_block_rule), onClick = {
                    showMoreMenu = false; actions.onShowBlockRuleClick()
                })
                UnifiedGlassDropdownMenuItem(text = stringResource(R.string.edit), onClick = {
                    showMoreMenu = false; onEditSource()
                })
                UnifiedGlassDropdownMenuItem(text = stringResource(R.string.switch_to_old_explore), onClick = {
                    showMoreMenu = false; onSwitchLegacy()
                })
            }
        }
    }
}

/**
 * 「发现页管理」表单弹窗（对齐参考分支 RowUiDialog）：
 * select/text/button 类分类项以流式表单呈现，select 选中即关闭并重建分类。
 *
 * 每项宽度对齐参考分支 RowUiForm.createRowLayoutParams：
 * 声明 flexBasisPercent 的按整行宽百分比、声明 flexGrow 的按内容宽再分剩余空间、
 * 两者都没声明的独占整行（View 版 MATCH_PARENT）——与分类区共用 FlexWrapLayout。
 */
@Composable
private fun ModernExploreSettingsSheet(
    sourceUrl: String,
    items: List<ModernTagItem>,
    kindsController: ExploreKindsController,
    onOpenExplore: (url: String, title: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val kindsActions = remember(sourceUrl) {
        ExploreSourceActions(
            onToggleExpand = {},
            onMenuAction = { _, _ -> },
            onOpenExplore = { _, title, url -> onOpenExplore(url, title) },
            onShowError = {},
            onShowPhoto = { _, _ -> },
        )
    }
    // 表单任一项（select/toggle/text）改值后分类可能已被书源重建：
    // 统一在弹窗关闭路径上触发刷新信号，不能靠各组件自行回调（会漏）
    var formChanged by remember { mutableStateOf(false) }
    fun dismissWithRefresh() {
        if (formChanged) {
            kindsController.requestRefresh(sourceUrl)
        }
        onDismiss()
    }

    AlertDialog(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        tonalElevation = 0.dp,
        modifier = Modifier.eInkGrayscale(),
        onDismissRequest = { dismissWithRefresh() },
        title = { Text(text = stringResource(R.string.setting)) },
        text = {
            FlexWrapLayout(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                items = items.map { item ->
                    val style = item.kind.style()
                    FlexWrapItemSpec(
                        style = style,
                        fillLine = style.layout_flexBasisPercent < 0f && style.layout_flexGrow <= 0f,
                    )
                },
                // 表单读的是字，不是分类区的胶囊流：项间距按参考分支 RowUiForm 的 margin
                // （4dp/6dp → 8dp/12dp）收紧，而不是分类区那套 14dp
                horizontalSpacing = AppDimens.exploreFormItemSpacingHorizontal,
                verticalSpacing = AppDimens.exploreFormItemSpacingVertical,
            ) { index ->
                val item = items[index]
                ExploreKindItem(
                    kind = item.kind,
                    sourceUrl = sourceUrl,
                    controller = kindsController,
                    actions = kindsActions,
                    onSelected = if (item.kind.type == ExploreKind.Type.select) {
                        {
                            // select 选中即关闭（对齐参考分支 dismissOnSelect），
                            // 关闭前必须标记变更，否则刷新信号在关闭路径上丢失
                            formChanged = true
                            dismissWithRefresh()
                        }
                    } else {
                        null
                    },
                    onFormChanged = { formChanged = true },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { dismissWithRefresh() }) {
                Text(text = stringResource(R.string.confirm))
            }
        },
        dismissButton = {},
    )
}

/**
 * 分类项分组（对齐参考分支 buildDiscoverTagItems）：
 * - 整行类（flexBasisPercent>=0.95 或 flexGrow>=1）且无 action 的项作为分组标题，
 *   其后的项归入该分组；分组标题自带 url 时补一个「全部」项；
 * - url 类（非 button/select）进标签条；select/button/text 进设置表单；
 * - 第一个分组标题之前（整源都没有分组标题时则是全部）的项归「其它」分组。
 */
private fun buildModernTagItems(
    kinds: List<ExploreKind>,
    allLabel: String,
    otherLabel: String,
): ModernTagModel {
    var currentGroup: String? = null
    val result = mutableListOf<ModernTagItem>()
    kinds.forEach { kind ->
        val action = kind.action?.takeIf { it.isNotBlank() }
        val url = kind.url?.takeIf { it.isNotBlank() }
        val isSelect = kind.type == ExploreKind.Type.select
        val isButton = kind.type == ExploreKind.Type.button && !action.isNullOrBlank()

        if (isModernMajorGroupKind(kind, currentGroup != null)) {
            val group = kind.title.trim().ifBlank { null }
            currentGroup = group
            if (!url.isNullOrBlank()) {
                result += ModernTagItem(
                    text = allLabel,
                    url = url,
                    group = group,
                    kind = kind,
                )
            }
            return@forEach
        }

        if (!url.isNullOrBlank() && !isButton && !isSelect) {
            result += ModernTagItem(
                text = kind.title,
                url = url,
                group = currentGroup,
                kind = kind,
            )
            return@forEach
        }

        if (isSelect ||
            isButton ||
            kind.type == ExploreKind.Type.text ||
            kind.type == ExploreKind.Type.toggle ||
            !action.isNullOrBlank()
        ) {
            result += ModernTagItem(
                text = kind.title,
                url = url,
                group = currentGroup,
                kind = kind,
            )
        }
    }
    // 落在第一个分组标题之前的项（番茄小说这类"前导分类"源必现）原本 group 为 null：
    // 有分组时它们既进不了任何分组的标签条，又会被「发现页管理」表单捞走（那表单是给
    // 筛选/开关用的，摆不下可加载的分类）。统一并进「其它」分组后，其中可加载的分类
    // 能像正常分组一样切出来；若它们全是表单项（哔哩哔哩源），该分组不会出现在分组条上
    return ModernTagModel(
        items = result
            .map { if (it.group == null) it.copy(group = otherLabel) else it }
            .distinctBy { "${it.group}|${it.kind.type}|${it.kind.title}|${it.kind.url}|${it.kind.action}" },
    )
}

/**
 * 整行项判定（对齐参考分支 isDiscoverMajorGroupKind / isDiscoverFullLineKind）。
 *
 * 只声明 `layout_flexGrow` 的项**不算整行**：flexbox 里它是"内容宽做基准、再分走本行剩余宽度"，
 * 同行有别的项时并不独占整行——番茄小说「热门标签」下的 纯爱/悬疑/… 就是这么排一行多个的。
 * 这类项里只有**不带 url** 的才是书源当标题用的装饰项。若把带 url 的也算整行，第一个分组标题
 * 之后每个成员都会被提升成分组标题，真正的标题（热门标签/主题/角色/情节）反而名下无项、从分组条上消失。
 */
private fun isModernMajorGroupKind(kind: ExploreKind, hasStartedGroup: Boolean): Boolean {
    if (!kind.action.isNullOrBlank()) return false
    if (kind.type == ExploreKind.Type.button || kind.type == ExploreKind.Type.select) return false
    if (!kind.url.isNullOrBlank() && !hasStartedGroup) return false
    val style = kind.style()
    if (style.layout_flexBasisPercent >= 0.95f) return true
    if (style.layout_flexGrow >= 1f &&
        style.layout_flexBasisPercent < 0f &&
        kind.url.isNullOrBlank()
    ) {
        return true
    }
    return false
}

/** 设置表单内容：select / text / toggle / button（含 action）类 */
private fun buildModernSettingItems(items: List<ModernTagItem>): List<ModernTagItem> = items.filter {
    it.kind.type == ExploreKind.Type.select ||
        it.kind.type == ExploreKind.Type.text ||
        it.kind.type == ExploreKind.Type.toggle ||
        (it.kind.type == ExploreKind.Type.button && !it.kind.action.isNullOrBlank())
}
