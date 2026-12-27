package io.legado.app.ui.book.explore

import android.os.Bundle
import androidx.activity.viewModels
import io.legado.app.ui.main.explore.compose.ExploreKindsController
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.legado.app.R
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.PreferKey
import io.legado.app.constant.BookType
import io.legado.app.constant.BookSourceType
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.appDb
import io.legado.app.ui.book.explore.compose.ExploreShowActions
import io.legado.app.ui.book.explore.compose.ExploreShowController
import io.legado.app.ui.book.explore.compose.ExploreShowInitArgs
import io.legado.app.ui.book.explore.compose.WorkListScreen
import io.legado.app.ui.book.group.GroupSelectDialog
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.book.info.ProfileDetailActivity
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.model.jsSource.Profile
import io.legado.app.utils.GSON
import io.legado.app.model.VideoPlay
import io.legado.app.ui.blockrule.BlockRuleConfigDialog
import io.legado.app.ui.widget.number.NumberPickerDialog
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi

/**
 * 新版作品列表页宿主。只负责书源数据状态桥接与 Android 平台操作，界面由 WorkListScreen 全新实现。
 *
 * Activity 只保留三类职责：
 * 1. 平台操作（弹窗、跳转、toast、持久化），通过 [ExploreShowActions] 提供给 UI；
 * 2. ViewModel LiveData → [ExploreShowController] 的状态桥接；
 * 3. [GroupSelectDialog] 回调。
 */
class WorkListActivity : BaseComposeActivity(), GroupSelectDialog.CallBack {

    companion object {
        private const val REQUEST_CODE_ADD_ALL_TO_SHELF = 1001
    }

    private val viewModel by viewModels<ExploreShowViewModel>()

    /** 当前书源 URL，用于按书源隔离布局配置 */
    private val sourceUrl: String by lazy { intent.getStringExtra("sourceUrl") ?: "" }

    private val controller: ExploreShowController by lazy {
        ExploreShowController(
            viewModel = viewModel,
            actions = actions,
            initialArgs = buildInitArgs(),
            scope = viewModel.viewModelScope
        )
    }

    private val actions: ExploreShowActions by lazy { buildActions() }

    /** 复用发现主页面的书源分类 JS 执行与 java.refreshExplore() 回调机制。 */
    private val kindsController by lazy {
        ExploreKindsController(activity = this, scope = lifecycleScope)
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        viewModel.booksData.observe(this) { controller.upData(it) }
        viewModel.addBooksData.observe(this) { controller.upDataTop(it) }
        viewModel.blockRulesRefreshData.observe(this) { controller.refreshAfterBlock(it) }
        viewModel.blockedCountData.observe(this) { controller.onBlockedCountChanged(it) }
        viewModel.exploreKindsData.observe(this) { controller.onKindsLoaded(it) }
        viewModel.profileItemsData.observe(this) { controller.onProfilesLoaded(it) }
        viewModel.profilePageStateData.observe(this) { controller.onProfilePageStateChanged(it) }
        viewModel.exploreSortOptionsData.observe(this) { controller.onExploreSortOptionsLoaded(it) }
        viewModel.exploreFilterOptionsData.observe(this) { controller.onExploreFilterOptionsLoaded(it) }
        viewModel.errorLiveData.observe(this) { controller.onFooterError(it) }
        viewModel.errorTopLiveData.observe(this) { controller.onTopFooterError(it) }
        viewModel.upAdapterLiveData.observe(this) { controller.onShelfStateChanged() }
        viewModel.pageLiveData.observe(this) { controller.onPageChanged(it) }
        viewModel.addAllToShelfResult.observe(this) { count ->
            if (count == 0) {
                toastOnUi(R.string.all_books_in_shelf)
            } else {
                toastOnUi(getString(R.string.add_books_success, count))
            }
        }
        viewModel.initData(intent)
    }

    private fun workListColumnKey(categoryUrl: String?): String =
        "workListColumns_${sourceUrl}_${categoryUrl?.takeIf { it.isNotBlank() } ?: "default"}"

    private fun buildInitArgs(): ExploreShowInitArgs {
        val detailWorkListStyle = intent.getBooleanExtra("detailWorkListStyle", false)
        return ExploreShowInitArgs(
            exploreName = intent.getStringExtra("exploreName") ?: getString(R.string.discovery),
            exploreUrl = intent.getStringExtra("exploreUrl") ?: "",
            // 详情页分类标签列表默认采用人物/发行商作品列表的双列网格；
            // 普通作品列表仍按书源记忆布局与列数。
            layoutMode = if (detailWorkListStyle) 1 else getPrefInt("workListLayout_$sourceUrl", 1),
            columnGrid = getPrefInt(workListColumnKey(intent.getStringExtra("exploreUrl")), 2),
            columnWaterfall = getPrefInt(workListColumnKey(intent.getStringExtra("exploreUrl")), 2),
            showCategoryTab = true,
            preloadMode = 0,
            showBlockProgress = getPrefBoolean(PreferKey.blockRuleShowProgress, false)
        )
    }

    private fun buildActions() = ExploreShowActions(
        onBackClick = { finish() },
        onPagePick = { current, onPicked ->
            NumberPickerDialog(this)
                .setTitle(getString(R.string.change_page))
                .setMaxValue(999)
                .setMinValue(1)
                .setValue(current)
                .show(onPicked)
        },
        onColumnPick = { current, onPicked ->
            NumberPickerDialog(this)
                .setTitle(getString(R.string.select_column_count))
                .setMaxValue(10)
                .setMinValue(1)
                .setValue(current)
                .show(onPicked)
        },
        onAddAllToShelfClick = {
            showDialogFragment(GroupSelectDialog(0, REQUEST_CODE_ADD_ALL_TO_SHELF))
        },
        onShowBlockRuleClick = { showBlockRuleConfig() },
        onShowBookInfo = { book -> showBookInfo(book) },
        onOpenBook = { book -> openBook(book) },
        onOpenProfile = { profile -> openProfile(profile) },
        onSearchClick = {
            appDb.bookSourceDao.getBookSource(sourceUrl)?.let { io.legado.app.ui.book.search.ModernSourceSearchActivity.start(this, it) }
        },
        addToShelf = { viewModel.addToShelf(it) },
        persistLayoutMode = { putPrefInt("workListLayout_$sourceUrl", it) },
        loadColumnGrid = { categoryUrl, fallback ->
            getPrefInt(workListColumnKey(categoryUrl), fallback)
        },
        persistColumnGrid = { categoryUrl, count ->
            putPrefInt(workListColumnKey(categoryUrl), count)
        },
        persistColumnWaterfall = { categoryUrl, count ->
            putPrefInt(workListColumnKey(categoryUrl), count)
        },
        persistShowCategoryTab = {
            Unit
        },
        persistPreloadMode = { putPrefInt("${PreferKey.exploreShowPreload}_$sourceUrl", it) },
        persistShowBlockProgress = { putPrefBoolean(PreferKey.blockRuleShowProgress, it) }
    )


    private fun openProfile(profile: Profile) {
        startActivity<ProfileDetailActivity> {
            putExtra(ProfileDetailActivity.EXTRA_PROFILE, GSON.toJson(profile))
        }
    }

    private fun openBook(book: SearchBook) {
        // 与首页统一：通过 VideoPlay.openSearchBook 先确保详情和视频目录落库，
        // 再启动播放器；不能在这里直接拼 VideoPlayerActivity Intent。
        val isVideoSource = appDb.bookSourceDao.getBookSource(book.origin)?.bookSourceType ==
            BookSourceType.video
        if ((book.type and BookType.video) != 0 || isVideoSource) {
            // 个别视频书源返回的条目类型仍为默认 text，按书源类型补齐视频标记，
            // 同时规范化整个当前列表，确保播放器列表中的后续作品也能正常切换。
            val playlistBooks = if (isVideoSource) {
                controller.books.map { item ->
                    if ((item.type and BookType.video) == 0) {
                        item.copy(type = item.type or BookType.video)
                    } else {
                        item
                    }
                }
            } else {
                controller.books
            }
            val playbackBook = if (isVideoSource && (book.type and BookType.video) == 0) {
                book.copy(type = book.type or BookType.video)
            } else {
                book
            }
            VideoPlay.openSearchBook(this, playbackBook, playlistBooks)
        } else {
            // 非视频作品仍沿用原详情页流程，避免破坏通用书源列表。
            showBookInfo(book)
        }
    }

    private fun showBookInfo(book: SearchBook) {
        val playlistId = VideoPlay.registerVideoPlaylist(controller.books, book.bookUrl, book.origin)
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            playlistId?.let { putExtra("videoPlaylistId", it) }
        }
    }

    /** 打开屏蔽规则配置弹窗 */
    private fun showBlockRuleConfig() {
        val dialog = BlockRuleConfigDialog()
        dialog.sourceUrl = sourceUrl
        dialog.allBooks = viewModel.allBooksList
        dialog.onRulesChanged = {
            viewModel.applyBlockRules(sourceUrl)
        }
        dialog.onShowProgressChanged = {
            controller.updateShowBlockProgress(it)
        }
        dialog.show(supportFragmentManager, "exploreBlockRuleConfig")
    }

    override fun upGroup(requestCode: Int, groupId: Long) {
        if (requestCode == REQUEST_CODE_ADD_ALL_TO_SHELF) {
            toastOnUi(getString(R.string.adding_books, viewModel.booksCount))
            viewModel.addAllToShelf(groupId)
        }
    }

    override fun onResume() {
        super.onResume()
        kindsController.resumeWebViews()
    }

    override fun onPause() {
        kindsController.pauseWebViews()
        if (isFinishing.not()) {
            putPrefInt("workListLayout_$sourceUrl", controller.layoutMode)
            // 列数在 controller.selectColumnCount() 中按当前分类即时保存。
            // onPause 不再重复写入，避免用非当前布局的旧字段覆盖有效列数。
        }
        super.onPause()
    }

    override fun onDestroy() {
        kindsController.releaseAllWebViews()
        super.onDestroy()
        controller.clearCaches()
    }

    @Composable
    override fun ComposeContent() {
        WorkListScreen(
            controller = controller,
            actions = actions,
            sourceName = intent.getStringExtra("exploreName") ?: "作品列表",
            sourceUrl = sourceUrl,
            kindsController = kindsController,
            onOpenCurrentAddress = {
                val currentUrl = controller.currentExploreUrl?.takeIf { it.isNotBlank() }
                if (currentUrl != null) {
                    startActivity<WebViewActivity> {
                        putExtra("url", currentUrl)
                        putExtra("title", controller.pageTitle.ifBlank { "作品列表" })
                    }
                } else {
                    toastOnUi("当前列表 URL 为空")
                }
            },
        )
    }
}
