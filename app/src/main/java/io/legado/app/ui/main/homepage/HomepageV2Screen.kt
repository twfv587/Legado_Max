package io.legado.app.ui.main.homepage

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.RssStar
import io.legado.app.data.entities.SearchBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.domain.model.HomepageModuleType
import io.legado.app.ui.about.AppLogDialog
import io.legado.app.ui.book.explore.compose.NewWorkGridCard
import io.legado.app.ui.book.explore.compose.NewWorkRowCard
import io.legado.app.ui.book.search.GlobalSearchActivity
import io.legado.app.ui.main.homepage.manage.HomepageModuleManageSheet
import io.legado.app.ui.main.homepage.modules.ButtonGroupModule
import io.legado.app.ui.main.homepage.modules.HomepageModuleSkeleton
import io.legado.app.ui.rss.read.ReadRssActivity
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.ui.widgets.work.toWorkCardData
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.showHelp
import io.legado.app.utils.startActivity
import io.legado.app.utils.startActivityForBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 全新首页：采用 Hentai-Park 发现页的模块化信息架构，
 * 使用新版作品列表卡片，数据与管理能力由 HomepageViewModel 提供。
 * 不再包含演示数据。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomepageV2Screen(
    viewModel: HomepageViewModel,
    bottomPaddingPx: Int = 0,
    onBookClick: (name: String?, author: String?, bookUrl: String, origin: String?, coverPath: String?, type: Int) -> Unit,
    onModuleHeaderClick: (title: String?, sourceUrl: String, exploreUrl: String?) -> Unit,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentBooks by viewModel.recentHistory.collectAsStateWithLifecycle()
    val layoutMode by viewModel.layoutMode.collectAsStateWithLifecycle()
    val preloadMode by viewModel.preloadMode.collectAsStateWithLifecycle()
    var showManageSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showBookSheet by remember { mutableStateOf(false) }
    var selectedBook by remember { mutableStateOf<SearchBook?>(null) }
    var selectedShelfState by remember { mutableStateOf(BookShelfState.NOT_IN_SHELF) }
    var selectedSetUrl by remember { mutableStateOf<String?>(null) }
    var selectedSourceGroup by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<HomepageContentCategory?>(null) }
    var showCategoryPage by remember { mutableStateOf(false) }
    var showAllSitesPage by remember { mutableStateOf(false) }
    var selectedSiteUrl by remember { mutableStateOf<String?>(null) }
    var returnToSitesPage by remember { mutableStateOf(false) }
    var showSourceCategoryPicker by remember { mutableStateOf(false) }
    var editingCategorySourceUrl by remember { mutableStateOf<String?>(null) }
    var editingSourceCategories by remember { mutableStateOf<Set<HomepageContentCategory>>(emptySet()) }
    var editingCategoryOrder by remember { mutableStateOf<HomepageContentCategory?>(null) }
    var preferredMenuCategory by remember { mutableStateOf<HomepageContentCategory?>(null) }
    var editingCategorySourceOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    val discoveryRevision by HomepageDiscoveryConfig.revision.collectAsStateWithLifecycle()
    val mediaFilter = remember(discoveryRevision) { HomepageDiscoveryConfig.mediaFilter }
    val rankingTabSelections = remember { mutableStateMapOf<String, Int>() }
    val bottomPadding = with(androidx.compose.ui.platform.LocalDensity.current) { bottomPaddingPx.toDp() }
    val viewportHeightPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenHeightDp.dp.toPx()
    }

    val manageActions = remember(viewModel) {
        HomepageManageActions(
            onToggleSet = viewModel::toggleSet,
            onGetSourceModules = viewModel::getSourceModules,
            onSyncSourceModules = viewModel::syncSourceModules,
            onToggleModule = viewModel::toggleModule,
            onJoinModule = viewModel::joinModule,
            onAddCustomModule = viewModel::addCustomModule,
            onAddButtonGroupFromKinds = viewModel::addButtonGroupFromKinds,
            onGetExploreKinds = viewModel::getExploreKinds,
            onGetRssKinds = viewModel::getRssKinds,
            onAddRssCustomModule = viewModel::addRssCustomModule,
            onAddRssButtonGroupFromKinds = viewModel::addRssButtonGroupFromKinds,
            onAddRankingGroupFromKinds = viewModel::addRankingGroupFromKinds,
            onAddRssRankingGroupFromKinds = viewModel::addRssRankingGroupFromKinds,
            onUpdateModule = viewModel::updateModule,
            onDeleteModule = viewModel::deleteModule,
            onReorderModules = viewModel::reorderModules,
            onReorderSets = viewModel::reorderCustomSets,
            onSetCustomSetTitle = viewModel::setCustomSetTitle,
            onCreateCustomSet = viewModel::createCustomSet,
            onRenameCustomSet = viewModel::renameCustomSet,
            onDeleteCustomSet = viewModel::deleteCustomSet,
            onAssignModuleToCustomSet = viewModel::assignModuleToCustomSet,
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                is HomepageEffect.NavigateToBookInfo -> onBookClick(
                    effect.name, effect.author, effect.bookUrl, effect.origin, effect.coverPath, effect.type
                )
                is HomepageEffect.NavigateToExploreShow -> onModuleHeaderClick(
                    effect.title, effect.sourceUrl, effect.exploreUrl
                )
                is HomepageEffect.ShowSnackbar ->
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val selectedSets = remember(uiState.manageState.sets) {
        uiState.manageState.sets.filter { it.isSelected && it.moduleCount > 0 }
    }
    val visibleModules = remember(
        uiState.modules,
        uiState.manageState.browseSources,
        layoutMode,
        selectedSetUrl,
        selectedSourceGroup,
        selectedCategory,
        selectedSiteUrl,
        discoveryRevision,
    ) {
        val sorted = uiState.modules.sortedBy {
            if (HomepageViewModel.isInfinite(it.type.key, null)) 1 else 0
        }
        val setFiltered = if (layoutMode != 1 || selectedSetUrl == null) sorted
        else sorted.filter { module ->
            val selected = selectedSets.firstOrNull { it.sourceUrl == selectedSetUrl }
            if (selected?.isCustomSet == true) {
                module.customSetId == HomepageViewModel.customSetIdFromUrl(selected.sourceUrl)
            } else {
                module.customSetId == selected?.sourceUrl
            }
        }
        setFiltered.filter { module ->
            if (selectedSiteUrl != null) {
                module.sourceUrl == selectedSiteUrl
            } else {
                !HomepageDiscoveryConfig.isSourceHidden(module.sourceUrl)
            }
        }
    }

    // 首页以内容分类为主轴；书源分组只用于来源管理，不再作为首页推荐架分组。
    // 内容分类由用户给书源分配；媒体类型必须依据作品实际 type 过滤，
    // 不能用分类名称预设的 mediaKey 隐藏整个分类。
    val availableCategories = remember(visibleModules, discoveryRevision) {
        HomepageContentCategory.entries.filter { category ->
            visibleModules.any { module ->
                category in HomepageDiscoveryConfig.categoriesForSource(module.sourceUrl)
            }
        }
    }

    val recentHistory = remember(recentBooks, selectedCategory, mediaFilter, discoveryRevision) {
        recentBooks.filter { book ->
            val searchBook = book.toSearchBook()
            !HomepageDiscoveryConfig.isSourceHidden(book.origin) &&
                mediaFilter.matches(searchBook) &&
                (selectedCategory == null ||
                    selectedCategory in HomepageDiscoveryConfig.categoriesForSource(book.origin))
        }.take(20)
    }

    val categoryShelves = remember(
        visibleModules,
        selectedCategory,
        discoveryRevision,
    ) {
        val categories = selectedCategory?.let(::listOf) ?: HomepageContentCategory.entries
        categories.mapNotNull { category ->
            val modules = visibleModules.filter { module ->
                category in HomepageDiscoveryConfig.categoriesForSource(module.sourceUrl)
            }
            if (modules.isEmpty()) null else category to modules
        }
    }

    BackHandler(enabled = showAllSitesPage || selectedSiteUrl != null || showCategoryPage) {
        when {
            selectedSiteUrl != null -> {
                selectedSiteUrl = null
                showAllSitesPage = returnToSitesPage
                returnToSitesPage = false
            }
            showAllSitesPage -> showAllSitesPage = false
            showCategoryPage -> {
                showCategoryPage = false
                selectedCategory = null
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showAllSitesPage || selectedSiteUrl != null || showCategoryPage) {
                        IconButton(
                            onClick = {
                                when {
                                    selectedSiteUrl != null -> {
                                        selectedSiteUrl = null
                                        showAllSitesPage = returnToSitesPage
                                        returnToSitesPage = false
                                    }
                                    showAllSitesPage -> showAllSitesPage = false
                                    showCategoryPage -> {
                                        showCategoryPage = false
                                        selectedCategory = null
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回发现")
                        }
                    }
                    val selectedSiteName = uiState.manageState.browseSources
                        .firstOrNull { it.sourceUrl == selectedSiteUrl }?.sourceName
                    Text(
                        when {
                            showAllSitesPage -> "全部站点"
                            selectedSiteUrl != null -> selectedSiteName ?: "站点"
                            showCategoryPage -> selectedCategory?.title ?: "分类"
                            else -> "发现"
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { viewModel.onRefresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新")
                    }
                    if (!showAllSitesPage && selectedSiteUrl == null) {
                        IconButton(onClick = { showManageSheet = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "管理书源")
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("全部站点") },
                                    onClick = {
                                        showMoreMenu = false
                                        showAllSitesPage = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (layoutMode == 0) "按书源分组" else "混合展示") },
                                    onClick = {
                                        viewModel.setLayoutMode(if (layoutMode == 0) 1 else 0)
                                        selectedSetUrl = null
                                        selectedSourceGroup = null
                                        selectedCategory = null
                                        showMoreMenu = false
                                    },
                                )
                                if (layoutMode == 1) {
                                    DropdownMenuItem(
                                        text = { Text(if (preloadMode == 0) "开启预加载" else "关闭预加载") },
                                        onClick = {
                                            viewModel.setPreloadMode(if (preloadMode == 0) 1 else 0)
                                            showMoreMenu = false
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(context.getString(R.string.log)) },
                                    onClick = {
                                        showMoreMenu = false
                                        (context as? AppCompatActivity)?.showDialogFragment<AppLogDialog>()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(context.getString(R.string.homepage_help)) },
                                    onClick = {
                                        showMoreMenu = false
                                        (context as? AppCompatActivity)?.showHelp("homepageHelp")
                                    },
                                )
                            }
                        }
                    }
                }
                if (!showAllSitesPage && selectedSiteUrl == null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            GlobalSearchActivity.start(
                                context,
                                categoryKey = selectedCategory?.key,
                                mediaFilterKey = mediaFilter.key,
                            )
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "搜索作品、标签，或粘贴链接 / 车号",
                                modifier = Modifier.padding(start = 10.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    Text(
                        "首页推荐 · 来自已启用的书源模块",
                        modifier = Modifier.padding(top = 7.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HomepageMediaFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = mediaFilter == filter,
                                onClick = { HomepageDiscoveryConfig.mediaFilter = filter },
                                label = { Text(filter.title) },
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("全部分类") },
                        )
                        availableCategories.forEach { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = {
                                    selectedCategory = if (selectedCategory == category) null else category
                                    selectedSetUrl = null
                                },
                                label = { Text(category.title) },
                            )
                        }
                    }
                    if (layoutMode == 1 && selectedSets.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            selectedSets.forEach { set ->
                                val selected = selectedSetUrl == set.sourceUrl
                                Surface(
                                    onClick = { selectedSetUrl = if (selected) null else set.sourceUrl },
                                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(20.dp),
                                ) {
                                    Text(
                                        set.sourceName,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.onRefresh() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + 24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                if (showAllSitesPage) {
                    val sources = uiState.manageState.browseSources.sortedBy { it.sourceName.lowercase() }
                    val siteGroups = HomepageContentCategory.entries.mapNotNull { category ->
                        val members = sources.filter {
                            category in HomepageDiscoveryConfig.categoriesForSource(it.sourceUrl)
                        }
                        if (members.isEmpty()) null else category to members
                    }
                    val uncategorized = sources.filter {
                        HomepageDiscoveryConfig.categoriesForSource(it.sourceUrl).isEmpty()
                    }
                    item {
                        Text(
                            "已启用站点 · 按内容分类浏览",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    siteGroups.forEach { (category, members) ->
                        item(key = "site-group:${category.key}") {
                            Text(
                                category.title,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(members, key = { "site:${category.key}:${it.sourceUrl}" }) { source ->
                            val hidden = HomepageDiscoveryConfig.isSourceHidden(source.sourceUrl)
                            val moduleCount = uiState.modules.count { it.sourceUrl == source.sourceUrl }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    Modifier.weight(1f).clickable(enabled = !hidden) {
                                        selectedCategory = null
                                        selectedSetUrl = null
                                        returnToSitesPage = true
                                        selectedSiteUrl = source.sourceUrl
                                        showAllSitesPage = false
                                    }.padding(vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(source.sourceName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Text(
                                        source.sourceUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (hidden) "已隐藏 · $moduleCount 个首页模块" else "$moduleCount 个首页模块",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = { HomepageDiscoveryConfig.setSourceHidden(source.sourceUrl, !hidden) },
                                ) {
                                    Text(if (hidden) "显示" else "隐藏")
                                }
                            }
                        }
                    }
                    if (uncategorized.isNotEmpty()) {
                        item(key = "uncategorized-sites-title") {
                            Text(
                                "未分类",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(uncategorized, key = { "site:uncategorized:${it.sourceUrl}" }) { source ->
                            val hidden = HomepageDiscoveryConfig.isSourceHidden(source.sourceUrl)
                            val moduleCount = uiState.modules.count { it.sourceUrl == source.sourceUrl }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    Modifier.weight(1f).clickable(enabled = !hidden) {
                                        selectedCategory = null
                                        selectedSetUrl = null
                                        returnToSitesPage = true
                                        selectedSiteUrl = source.sourceUrl
                                        showAllSitesPage = false
                                    }.padding(vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(source.sourceName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Text(
                                        source.sourceUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (hidden) "已隐藏 · $moduleCount 个首页模块" else "$moduleCount 个首页模块",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = { HomepageDiscoveryConfig.setSourceHidden(source.sourceUrl, !hidden) },
                                ) {
                                    Text(if (hidden) "显示" else "隐藏")
                                }
                            }
                        }
                    }
                    if (sources.isEmpty()) {
                        item {
                            Text(
                                "还没有可浏览的启用站点",
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (selectedSiteUrl != null) {
                    if (visibleModules.isEmpty()) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(32.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("该站点尚未添加首页推荐模块", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "可以在书源管理中添加该站点支持的发现模块。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { showManageSheet = true }) { Text("管理站点模块") }
                            }
                        }
                    } else {
                        item {
                            Text(
                                "站点推荐",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(visibleModules, key = { "site-module:${it.globalId}" }) { module ->
                            HomepageV2ModuleSection(
                                module = module,
                                viewModel = viewModel,
                                rankingTabSelections = rankingTabSelections,
                                onBookClick = { item -> viewModel.onBookClick(item) },
                                onBookLongClick = { book ->
                                    selectedBook = book
                                    selectedShelfState = viewModel.getCurrentBookShelfState(book)
                                    showBookSheet = true
                                },
                                mediaFilter = mediaFilter,
                                visibilityKey = "site:${selectedSiteUrl}:${module.globalId}",
                                viewportHeightPx = viewportHeightPx,
                                onModuleHeaderClick = { title, sourceUrlValue, exploreUrl ->
                                    viewModel.onModuleHeaderClick(sourceUrlValue, exploreUrl, title)
                                },
                            )
                        }
                    }
                } else {
                    if (recentHistory.isNotEmpty() && !showCategoryPage) {
                    item(key = "homepage-recent-history") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "最近浏览 · 继续阅读/播放",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "最近 20 条",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                            ) {
                                items(
                                    recentHistory,
                                    key = { "recent:${it.origin}:${it.bookUrl}" },
                                ) { book ->
                                    val searchBook = remember(book) { book.toSearchBook() }
                                    val cardData = remember(book) {
                                        book.toSearchBook().toWorkCardData().let { data ->
                                            data.copy(
                                                subtitle = book.durChapterTitle
                                                    ?.takeIf(String::isNotBlank)
                                                    ?.let { "继续：$it" }
                                                    ?: data.subtitle,
                                            )
                                        }
                                    }
                                    NewWorkRowCard(
                                        book = searchBook,
                                        data = cardData,
                                        modifier = Modifier.width(252.dp),
                                        onClick = { context.startActivityForBook(book) },
                                        onLongClick = {
                                            selectedBook = searchBook
                                            selectedShelfState = viewModel.getCurrentBookShelfState(searchBook)
                                            showBookSheet = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (categoryShelves.isEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                when {
                                    uiState.isRefreshing -> "正在加载首页内容…"
                                    visibleModules.isEmpty() -> "还没有首页内容"
                                    selectedCategory != null -> "当前分类还没有配置站点"
                                    else -> "还没有配置内容分类"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                when {
                                    visibleModules.isEmpty() -> "在书源管理中启用书源并添加首页模块后，这里会显示推荐作品。"
                                    selectedCategory != null -> "为书源分配当前分类，或切换到其他分类查看推荐内容。"
                                    else -> "将已启用书源分配到内容分类后，首页会按分类展示各站点的推荐作品。"
                                },
                                modifier = Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = {
                                    if (visibleModules.isEmpty()) showManageSheet = true
                                    else showSourceCategoryPicker = true
                                },
                            ) {
                                Text(if (visibleModules.isEmpty()) "管理书源与首页模块" else "配置书源分类")
                            }
                        }
                    }
                } else {
                    if (showCategoryPage) {
                        item(key = "category-page-summary") {
                            Text(
                                "来自 ${categoryShelves.firstOrNull()?.second?.map { it.sourceUrl }?.distinct()?.size ?: 0} 个站点的推荐",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "分类推荐",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { showSourceCategoryPicker = true }) { Text("分类配置") }
                                    TextButton(onClick = { showManageSheet = true }) { Text("管理") }
                                }
                            }
                        }
                        item(key = "homepage-content-categories") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                            ) {
                                item(key = "all-content-categories") {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            selectedCategory = null
                                            showCategoryPage = false
                                        },
                                        label = { Text("全部分类") },
                                    )
                                }
                                items(availableCategories, key = { it.key }) { category ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            selectedCategory = category
                                            showCategoryPage = true
                                        },
                                        label = { Text(category.title) },
                                    )
                                }
                            }
                        }
                    }
                    items(categoryShelves, key = { it.first.key }) { (category, modules) ->
                        val modulesBySource = modules.groupBy { it.sourceUrl }
                        val configuredOrder = HomepageDiscoveryConfig.sourceOrder(category)
                        val sourceUrls = configuredOrder.filter { it in modulesBySource.keys } +
                            modulesBySource.keys.filterNot { it in configuredOrder }
                        val preferredSource = HomepageDiscoveryConfig.preferredSource(category)
                            ?.takeIf { it in modulesBySource.keys }
                            ?: sourceUrls.firstOrNull()
                        val orderedSources = listOfNotNull(preferredSource) +
                            sourceUrls.filterNot { it == preferredSource }
                        val expanded = HomepageDiscoveryConfig.isCategoryExpanded(category)
                        val shownSources = if (expanded) orderedSources else orderedSources.take(1)

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    category.title,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (orderedSources.size > 1) {
                                    Box {
                                        TextButton(onClick = { preferredMenuCategory = category }) {
                                            Text("优先：${modulesBySource[preferredSource]?.firstOrNull()?.setName ?: "站点"}")
                                        }
                                        DropdownMenu(
                                            expanded = preferredMenuCategory == category,
                                            onDismissRequest = { preferredMenuCategory = null },
                                        ) {
                                            orderedSources.forEach { sourceUrl ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            modulesBySource[sourceUrl]?.firstOrNull()?.setName
                                                                ?: sourceUrl,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                    onClick = {
                                                        HomepageDiscoveryConfig.setPreferredSource(category, sourceUrl)
                                                        preferredMenuCategory = null
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            editingCategoryOrder = category
                                            editingCategorySourceOrder = sourceUrls
                                        },
                                    ) {
                                        Text("排序")
                                    }
                                    TextButton(
                                        onClick = {
                                            HomepageDiscoveryConfig.setCategoryExpanded(category, !expanded)
                                            HomepageDiscoveryConfig.setSourceOrder(category, sourceUrls)
                                        },
                                    ) {
                                        Text(if (expanded) "收起" else "更多站点 ${orderedSources.size - 1}")
                                    }
                                }
                            }
                            shownSources.forEach { sourceUrl ->
                                val sourceModules = modulesBySource[sourceUrl].orEmpty()
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (orderedSources.size > 1) {
                                        Text(
                                            sourceModules.firstOrNull()?.setName ?: sourceUrl,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    sourceModules.forEach { module ->
                                        HomepageV2ModuleSection(
                                            module = module,
                                            viewModel = viewModel,
                                            rankingTabSelections = rankingTabSelections,
                                            onBookClick = { item -> viewModel.onBookClick(item) },
                                            onBookLongClick = { book ->
                                                selectedBook = book
                                                selectedShelfState = viewModel.getCurrentBookShelfState(book)
                                                showBookSheet = true
                                            },
                                            mediaFilter = mediaFilter,
                                            visibilityKey = "${category.key}:${module.globalId}",
                                            viewportHeightPx = viewportHeightPx,
                                            onModuleHeaderClick = { title, sourceUrlValue, exploreUrl ->
                                                viewModel.onModuleHeaderClick(sourceUrlValue, exploreUrl, title)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    editingCategoryOrder?.let { category ->
        AlertDialog(
            onDismissRequest = { editingCategoryOrder = null },
            title = { Text("站点顺序：${category.title}") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(editingCategorySourceOrder, key = { it }) { sourceUrl ->
                        val index = editingCategorySourceOrder.indexOf(sourceUrl)
                        val sourceName = uiState.manageState.browseSources
                            .firstOrNull { it.sourceUrl == sourceUrl }?.sourceName ?: sourceUrl
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                sourceName,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    val reordered = editingCategorySourceOrder.toMutableList()
                                    val previous = reordered[index - 1]
                                    reordered[index - 1] = reordered[index]
                                    reordered[index] = previous
                                    editingCategorySourceOrder = reordered
                                },
                            ) { Text("上移") }
                            TextButton(
                                enabled = index < editingCategorySourceOrder.lastIndex,
                                onClick = {
                                    val reordered = editingCategorySourceOrder.toMutableList()
                                    val next = reordered[index + 1]
                                    reordered[index + 1] = reordered[index]
                                    reordered[index] = next
                                    editingCategorySourceOrder = reordered
                                },
                            ) { Text("下移") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    HomepageDiscoveryConfig.setSourceOrder(category, editingCategorySourceOrder)
                    editingCategoryOrder = null
                }) { Text("保存顺序") }
            },
            dismissButton = {
                TextButton(onClick = { editingCategoryOrder = null }) { Text("取消") }
            },
        )
    }

    if (showSourceCategoryPicker) {
        AlertDialog(
            onDismissRequest = { showSourceCategoryPicker = false },
            title = { Text("为书源设置内容分类") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(uiState.manageState.browseSources, key = { it.sourceUrl }) { source ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                editingCategorySourceUrl = source.sourceUrl
                                editingSourceCategories = HomepageDiscoveryConfig.categoriesForSource(source.sourceUrl)
                                showSourceCategoryPicker = false
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(source.sourceName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("设置 ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSourceCategoryPicker = false }) { Text("关闭") } },
        )
    }

    editingCategorySourceUrl?.let { sourceUrl ->
        val sourceName = uiState.manageState.browseSources.firstOrNull { it.sourceUrl == sourceUrl }?.sourceName ?: sourceUrl
        AlertDialog(
            onDismissRequest = { editingCategorySourceUrl = null },
            title = { Text("设置分类：$sourceName") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(HomepageContentCategory.entries, key = { it.key }) { category ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                editingSourceCategories = if (category in editingSourceCategories) {
                                    editingSourceCategories - category
                                } else {
                                    editingSourceCategories + category
                                }
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = category in editingSourceCategories,
                                onCheckedChange = { checked ->
                                    editingSourceCategories = if (checked) editingSourceCategories + category
                                    else editingSourceCategories - category
                                },
                            )
                            Text(category.title)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    HomepageDiscoveryConfig.setCategoriesForSource(sourceUrl, editingSourceCategories)
                    editingCategorySourceUrl = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingCategorySourceUrl = null }) { Text("取消") }
            },
        )
    }

    HomepageModuleManageSheet(
        show = showManageSheet,
        onDismiss = { showManageSheet = false },
        state = uiState.manageState,
        actions = manageActions,
    )

    val isRssArticle = remember(selectedBook) {
        selectedBook?.let { appDb.rssSourceDao.has(it.origin) } ?: false
    }
    BookBottomSheet(
        show = showBookSheet,
        book = selectedBook,
        shelfState = selectedShelfState,
        onDismiss = { showBookSheet = false },
        onAddToShelf = { viewModel.onAddToShelf(it) },
        onShowInfo = { viewModel.onBookClick(it) },
        isRssArticle = isRssArticle,
        onAddToFavorites = if (isRssArticle) {
            { book ->
                kotlinx.coroutines.MainScope().launch {
                    withContext(Dispatchers.IO) {
                        appDb.rssStarDao.insert(
                            RssStar(
                                origin = book.origin,
                                title = book.name,
                                link = book.bookUrl,
                                description = book.intro,
                                image = book.coverUrl,
                                pubDate = book.latestChapterTitle,
                            ),
                        )
                    }
                    Toast.makeText(context, R.string.added_to_favorites, Toast.LENGTH_SHORT).show()
                }
            }
        } else null,
        onViewContent = if (isRssArticle) {
            { book -> ReadRssActivity.start(context, false, book.origin, book.name, book.bookUrl) }
        } else null,
    )
}

@Composable
private fun HomepageV2ModuleSection(
    module: HomepageModuleUi,
    viewModel: HomepageViewModel,
    rankingTabSelections: MutableMap<String, Int>,
    mediaFilter: HomepageMediaFilter,
    visibilityKey: String,
    viewportHeightPx: Float,
    onBookClick: (SearchBook) -> Unit,
    onBookLongClick: (SearchBook) -> Unit,
    onModuleHeaderClick: (String?, String, String?) -> Unit,
) {
    DisposableEffect(visibilityKey) {
        onDispose { viewModel.setModuleVisible(module.globalId, visibilityKey, false) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                val isVisible = bounds.bottom > 0f && bounds.top < viewportHeightPx
                viewModel.setModuleVisible(module.globalId, visibilityKey, isVisible)
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = module.type != HomepageModuleType.ButtonGroup) {
                onModuleHeaderClick(module.title, module.sourceUrl, module.exploreUrl)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                module.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (module.type != HomepageModuleType.ButtonGroup) {
                Text("更多  ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            }
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

        when (val state = module.state) {
            ModuleLoadState.Loading -> HomepageModuleSkeleton(type = module.type)
            is ModuleLoadState.Error -> {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { viewModel.retryModule(module.globalId) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("加载失败：${state.message}", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("重试", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Bold)
                    }
                }
            }
            is ModuleLoadState.Buttons -> {
                ButtonGroupModule(
                    kinds = state.kinds,
                    sourceUrl = module.sourceUrl,
                    onKindClick = { sourceUrl, url, title -> viewModel.onKindUrlClick(sourceUrl, url, title) },
                )
            }
            is ModuleLoadState.Loaded -> {
                val filteredBooks = remember(state.books, mediaFilter) {
                    state.books.filter { mediaFilter.matches(it.book) }
                }
                if (filteredBooks.isEmpty()) {
                    Text(
                        if (state.books.isEmpty()) "暂无作品" else "当前媒体类型暂无作品",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    // 媒体筛选是在真实作品类型上执行的；当前页没有匹配项时，
                    // 仍允许继续请求书源下一页，避免把“本页无匹配”误显示成“没有内容”。
                    if (state.hasMore || state.isLoadingMore) {
                        TextButton(
                            enabled = !state.isLoadingMore,
                            onClick = { viewModel.loadMoreModule(module.globalId) },
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("继续加载")
                            }
                        }
                    }
                } else {
                    val cardAspect = remember(filteredBooks) { homepageShelfAspect(filteredBooks) }
                    val cardWidth = if (cardAspect > 1f) 200.dp else 112.dp
                    val shelfListState = rememberLazyListState()
                    LaunchedEffect(module.globalId, filteredBooks.size, state.hasMore, state.isLoadingMore) {
                        snapshotFlow {
                            shelfListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        }.collect { lastVisibleIndex ->
                            if (
                                state.hasMore &&
                                !state.isLoadingMore &&
                                lastVisibleIndex >= (filteredBooks.size - 3).coerceAtLeast(0)
                            ) {
                                viewModel.loadMoreModule(module.globalId)
                            }
                        }
                    }
                    LazyRow(
                        state = shelfListState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        items(filteredBooks, key = { it.book.bookUrl + "|" + it.book.origin }) { item ->
                            val data = remember(item.book) { item.book.toWorkCardData() }
                            NewWorkGridCard(
                                book = item.book,
                                data = data,
                                modifier = Modifier.width(cardWidth),
                                coverAspectOverride = cardAspect,
                                onClick = { onBookClick(item.book) },
                                onLongClick = { onBookLongClick(item.book) },
                            )
                        }
                    }
                    if (state.hasMore || state.isLoadingMore) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            TextButton(
                                enabled = !state.isLoadingMore,
                                onClick = { viewModel.loadMoreModule(module.globalId) },
                            ) {
                                if (state.isLoadingMore) CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                                else Text("加载更多")
                            }
                        }
                    }
                }
            }
            is ModuleLoadState.RankingTabs -> {
                val selected = (rankingTabSelections[module.globalId] ?: state.selectedIndex).coerceIn(0, (state.tabs.size - 1).coerceAtLeast(0))
                val tab = state.tabs.getOrNull(selected)
                if (state.tabs.size > 1) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.tabs.forEachIndexed { index, value ->
                            FilterChip(
                                selected = selected == index,
                                onClick = {
                                    rankingTabSelections[module.globalId] = index
                                    viewModel.selectRankingTab(module.globalId, index)
                                },
                                label = { Text(value.title) },
                            )
                        }
                    }
                }
                val books = tab?.books.orEmpty()
                if (books.isNotEmpty()) {
                    val cardAspect = remember(books) { homepageShelfAspect(books) }
                    val cardWidth = if (cardAspect > 1f) 200.dp else 112.dp
                    val rankingListState = rememberLazyListState()
                    LaunchedEffect(module.globalId, selected, books.size, tab?.hasMore, tab?.isLoadingMore) {
                        snapshotFlow {
                            rankingListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        }.collect { lastVisibleIndex ->
                            if (
                                tab?.hasMore == true &&
                                tab?.isLoadingMore != true &&
                                lastVisibleIndex >= (books.size - 3).coerceAtLeast(0)
                            ) {
                                viewModel.loadMoreRankingTab(module.globalId, selected)
                            }
                        }
                    }
                    LazyRow(
                        state = rankingListState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        items(books, key = { it.book.bookUrl + "|" + it.book.origin }) { item ->
                            val data = remember(item.book) { item.book.toWorkCardData() }
                            NewWorkGridCard(
                                book = item.book,
                                data = data,
                                modifier = Modifier.width(cardWidth),
                                coverAspectOverride = cardAspect,
                                onClick = { onBookClick(item.book) },
                                onLongClick = { onBookLongClick(item.book) },
                            )
                        }
                    }
                } else if (tab?.errorMessage != null) {
                    Text("加载失败：${tab.errorMessage}", color = MaterialTheme.colorScheme.error)
                } else {
                    Text("正在加载排行榜…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (tab?.hasMore == true || tab?.isLoadingMore == true) {
                    TextButton(
                        enabled = tab?.isLoadingMore != true,
                        onClick = { viewModel.loadMoreRankingTab(module.globalId, selected) },
                    ) { Text(if (tab.isLoadingMore) "正在加载…" else "加载更多") }
                }
            }
        }
    }
}


private fun HomepageMediaFilter.matches(book: SearchBook): Boolean = when (this) {
    HomepageMediaFilter.All -> true
    HomepageMediaFilter.Image -> (book.type and io.legado.app.constant.BookType.image) != 0
    HomepageMediaFilter.Video -> (book.type and io.legado.app.constant.BookType.video) != 0
    HomepageMediaFilter.Voice -> (book.type and io.legado.app.constant.BookType.audio) != 0
    HomepageMediaFilter.Other -> (book.type and io.legado.app.constant.BookType.image) == 0 &&
        (book.type and io.legado.app.constant.BookType.video) == 0 &&
        (book.type and io.legado.app.constant.BookType.audio) == 0
}

/** 与参考发现页一致：同一横向推荐栏使用统一封面比例。 */
private fun homepageShelfAspect(books: List<HomepageBookItemUi>): Float {
    val aspects = books.mapNotNull { it.book.toWorkCardData().coverAspect }
        .filter { it in 0.5f..1.9f }
        .sorted()
    if (aspects.isNotEmpty()) return aspects[aspects.size / 2]
    val first = books.firstOrNull()?.book ?: return 0.7f
    return if (
        (first.type and io.legado.app.constant.BookType.video) != 0 ||
        (first.type and io.legado.app.constant.BookType.audio) != 0
    ) 16f / 9f else 0.7f
}
