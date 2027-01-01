package io.legado.app.ui.book.info

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.BookSourceType
import io.legado.app.constant.BookType
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.help.book.LineFollowHelper
import io.legado.app.exception.NoStackTraceException
import io.legado.app.model.VideoPlay
import io.legado.app.model.jsSource.JsProfilePage
import io.legado.app.model.jsSource.JsProfileFilter
import io.legado.app.model.jsSource.JsProfileSortOption
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.book.search.GlobalSearchActivity
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.utils.GSON
import io.legado.app.utils.startActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 来源内真实人物主页。人物资料与人物作品分别调用书源声明的能力接口。 */
class ProfileDetailActivity : BaseComposeActivity() {
    private var profile by mutableStateOf<Profile?>(null)
    private var works by mutableStateOf<List<SearchBook>>(emptyList(), referentialEqualityPolicy())
    private var loading by mutableStateOf(true)
    private var hasMore by mutableStateOf(false)
    private var page by mutableStateOf(1)
    private var nextWorksPageUrl: String? = null
    private var error by mutableStateOf<String?>(null)
    private var loadingMore by mutableStateOf(false)
    private var workSortOptions by mutableStateOf<List<JsProfileSortOption>>(emptyList())
    private var workFilterOptions by mutableStateOf<List<JsProfileFilter>>(emptyList())
    private var selectedWorkSort by mutableStateOf<String?>(null)
    private var selectedWorkFilters by mutableStateOf<Map<String, String>>(emptyMap())
    private var isFavorited by mutableStateOf(false)
    private var selectedWork by mutableStateOf<SearchBook?>(null)
    private var showWorkActions by mutableStateOf(false)
    private var sheetAutoStart by mutableStateOf(false)

    private var sourceUrl: String = ""

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        val raw = intent.getStringExtra(EXTRA_PROFILE)
        val initial = runCatching { GSON.fromJson(raw, Profile::class.java) }.getOrNull()
        if (initial == null) {
            loading = false
            error = "人物信息无效"
            return
        }
        profile = initial
        sourceUrl = initial.sourceUrl
        isFavorited = ProfileFavoritesStore.contains(this, initial)
        refreshProfile(initial)
    }

    private fun refreshProfile(initial: Profile) {
        loading = true
        error = null
        works = emptyList()
        page = 1
        nextWorksPageUrl = null
        hasMore = false
        workSortOptions = emptyList()
        workFilterOptions = emptyList()
        selectedWorkSort = null
        selectedWorkFilters = emptyMap()
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
                        ?: throw NoStackTraceException("找不到人物所属书源")
                    val capabilities = JsSourceBook.getProfileCapabilitiesAwait(source)
                        ?: throw NoStackTraceException("书源未声明人物能力")
                    // 主动跟随：人物收藏域名与当前线路不同先按当前线路打开，
                    // 失败在下方回退旧域名；成功 resolved 带新地址回写收藏。
                    val proactiveUrl = LineFollowHelper.candidateRewrite(
                        initial.profileUrl, source, true
                    )
                    val effective = if (proactiveUrl != null) {
                        initial.copy(
                            profileUrl = proactiveUrl,
                            sourceUrl = source.bookSourceUrl,
                        )
                    } else initial
                    val fallbackProfileUrl = if (proactiveUrl != null) initial.profileUrl else null

                    // 资料与作品是独立能力：任一接口失败都不能阻断另一项。
                    val detailResult = if (capabilities.capabilities.profileDetail && effective.profileType != "maker") {
                        runCatching { JsSourceBook.getProfileAwait(source, effective) }
                    } else {
                        // 发行商只是借用 Profile 列表/作品协议，不请求女优资料页。
                        Result.success(effective)
                    }
                    // 人物类型来自目录条目；详情接口未返回类型时必须保留初始类型，确保收藏身份稳定。
                    val resolved = detailResult.getOrDefault(effective).copy(
                        profileType = effective.profileType,
                        // 详情接口没返回头像/简介时保留列表条目已有的，避免越刷新越空。
                        avatarUrl = detailResult.getOrNull()?.avatarUrl?.takeIf(String::isNotBlank)
                            ?: effective.avatarUrl,
                        intro = detailResult.getOrNull()?.intro?.takeIf(String::isNotBlank)
                            ?: effective.intro,
                    )

                    val worksResult: Result<JsProfilePage<SearchBook>?> =
                        if (capabilities.capabilities.profileWorks) {
                            runCatching { JsSourceBook.getProfileWorksAwait(source, resolved, 1) }
                        } else {
                            Result.success(null)
                        }

                    // 收藏跟随线路：旧域名人物页失败时，按源当前线路保留 path 重试一次，
                    // 成功后 resolved 带新 profileUrl/sourceUrl，收藏回写跟随。
                    var finalResolved = resolved
                    var finalWorks = worksResult
                    var finalDetail = detailResult
                    val firstFailed = detailResult.isFailure || worksResult.isFailure ||
                        worksResult.getOrNull()?.items.isNullOrEmpty()
                    if (firstFailed) {
                        val newProfileUrl = fallbackProfileUrl?.takeIf { it != effective.profileUrl }
                            ?: LineFollowHelper.candidateRewrite(effective.profileUrl, source)
                        if (newProfileUrl != null) {
                            val retryProfile = effective.copy(
                                profileUrl = newProfileUrl,
                                sourceUrl = source.bookSourceUrl,
                            )
                            val retryDetail = if (capabilities.capabilities.profileDetail && effective.profileType != "maker") {
                                runCatching { JsSourceBook.getProfileAwait(source, retryProfile) }
                            } else Result.success(retryProfile)
                            val retryResolved = retryDetail.getOrDefault(retryProfile).copy(
                                profileType = effective.profileType,
                                profileUrl = retryDetail.getOrNull()?.profileUrl
                                    ?.takeIf(String::isNotBlank) ?: newProfileUrl,
                                sourceUrl = source.bookSourceUrl,
                                avatarUrl = retryDetail.getOrNull()?.avatarUrl
                                    ?.takeIf(String::isNotBlank) ?: effective.avatarUrl,
                                intro = retryDetail.getOrNull()?.intro
                                    ?.takeIf(String::isNotBlank) ?: effective.intro,
                            )
                            val retryWorks = if (capabilities.capabilities.profileWorks) {
                                runCatching { JsSourceBook.getProfileWorksAwait(source, retryResolved, 1) }
                            } else Result.success(null)
                            val retryOk = retryWorks.getOrNull()?.items?.isNotEmpty() == true ||
                                (retryDetail.isSuccess && worksResult.isSuccess)
                            if (retryOk) {
                                finalResolved = retryResolved
                                finalWorks = retryWorks
                                finalDetail = retryDetail
                            }
                        }
                    }

                    val errors = listOfNotNull(
                        finalDetail.exceptionOrNull()?.let {
                            "人物资料加载失败：${it.localizedMessage ?: it.javaClass.simpleName}"
                        },
                        finalWorks.exceptionOrNull()?.let {
                            "人物作品加载失败：${it.localizedMessage ?: it.javaClass.simpleName}"
                        },
                    )
                    Triple(finalResolved, finalWorks.getOrNull(), errors)
                }
            }.onSuccess { (resolved, firstPage, errors) ->
                profile = resolved
                sourceUrl = resolved.sourceUrl.ifBlank { sourceUrl }
                // 已收藏的人物把详情拉到的头像等资料回写书架，修收藏时头像为空的旧条目。
                isFavorited = ProfileFavoritesStore.updateIfPresent(this@ProfileDetailActivity, resolved)
                works = firstPage?.items.orEmpty()
                page = firstPage?.page ?: 1
                hasMore = firstPage?.hasNext == true
                nextWorksPageUrl = firstPage?.nextPageUrl
                error = errors.takeIf { it.isNotEmpty() }?.joinToString("；")
                loading = false
                loadProfileWorkOptions(resolved)
            }.onFailure {
                error = it.localizedMessage ?: it.javaClass.simpleName
                loading = false
            }
        }
    }

    private fun loadMore() {
        val current = profile ?: return
        if (loadingMore || !hasMore) return
        loadingMore = true
        error = null
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
                        ?: throw NoStackTraceException("找不到人物所属书源")
                    JsSourceBook.getProfileWorksAwait(source, current, page + 1, nextWorksPageUrl, selectedWorkSort, selectedWorkFilters)
                }
            }.onSuccess {
                val existing = works.mapTo(HashSet()) { work -> work.origin + "_" + work.bookUrl }
                works = works + it.items.filter { work -> existing.add(work.origin + "_" + work.bookUrl) }
                page = it.page
                hasMore = it.hasNext
                nextWorksPageUrl = it.nextPageUrl
                loadingMore = false
            }.onFailure {
                loadingMore = false
                error = it.localizedMessage ?: it.javaClass.simpleName
            }
        }
    }

    private fun loadPage(targetPage: Int) {
        val current = profile ?: return
        if (targetPage < 1 || targetPage == page || loading || loadingMore) return
        loading = true
        loadingMore = false
        works = emptyList()
        nextWorksPageUrl = null
        hasMore = false
        error = null
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
                        ?: throw NoStackTraceException("找不到人物所属书源")
                    JsSourceBook.getProfileWorksAwait(
                        source = source,
                        profile = current,
                        page = targetPage,
                        cursor = null,
                        sortKey = selectedWorkSort,
                        filters = selectedWorkFilters,
                    )
                }
            }.onSuccess {
                works = it.items
                page = it.page
                hasMore = it.hasNext
                nextWorksPageUrl = it.nextPageUrl
                loading = false
            }.onFailure {
                error = it.localizedMessage ?: it.javaClass.simpleName
                loading = false
            }
        }
    }

    private fun loadProfileWorkOptions(current: Profile) {
        lifecycleScope.launch {
            val options = withContext(Dispatchers.IO) {
                runCatching {
                    val source = LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
                        ?: throw NoStackTraceException("找不到人物所属书源")
                    val capabilities = JsSourceBook.getProfileCapabilitiesAwait(source)
                    if (capabilities?.capabilities?.profileWorks != true) {
                        return@runCatching emptyList<JsProfileSortOption>() to emptyList()
                    }
                    val sorts = if (capabilities.capabilities.profileWorkSorts) {
                        runCatching { JsSourceBook.getProfileWorkSortsAwait(source, current) }.getOrDefault(emptyList())
                    } else emptyList()
                    val filters = if (capabilities.capabilities.profileWorkFilters) {
                        runCatching { JsSourceBook.getProfileWorkFiltersAwait(source, current) }.getOrDefault(emptyList())
                    } else emptyList()
                    sorts to filters
                }.getOrDefault(emptyList<JsProfileSortOption>() to emptyList())
            }
            workSortOptions = options.first
            workFilterOptions = options.second
        }
    }

    private fun applyWorkQuery(sortKey: String?, filters: Map<String, String>) {
        selectedWorkSort = sortKey
        selectedWorkFilters = filters
        val current = profile ?: return
        loading = true
        loadingMore = false
        works = emptyList()
        page = 1
        nextWorksPageUrl = null
        hasMore = false
        error = null
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val source = LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
                        ?: throw NoStackTraceException("找不到人物所属书源")
                    JsSourceBook.getProfileWorksAwait(
                        source = source,
                        profile = current,
                        page = 1,
                        cursor = null,
                        sortKey = sortKey,
                        filters = filters,
                    )
                }
            }.onSuccess {
                works = it.items
                page = it.page
                hasMore = it.hasNext
                nextWorksPageUrl = it.nextPageUrl
                loading = false
            }.onFailure {
                error = it.localizedMessage ?: it.javaClass.simpleName
                loading = false
            }
        }
    }

    @Composable
    override fun ComposeContent() {
        val current = profile
        if (current == null) {
            if (loading) DetailPageLoadingState()
            else DetailPageErrorState(error ?: "无法加载人物资料") { finish() }
            return
        }
        ProfileDetailPage(
            name = current.name,
            works = works,
            loading = loading,
            error = error,
            onBack = { finish() },
            onRefresh = { refreshProfile(current) },
            onOpenWork = { book ->
                selectedWork = book
                sheetAutoStart = false
                showWorkActions = true
            },
            onSearch = { GlobalSearchActivity.start(this, current.name) },
            onWorkLongClick = { book ->
                // 长按直接进正文/播放，点击才弹窗口。
                selectedWork = book
                sheetAutoStart = true
                showWorkActions = true
            },
            profile = current,
            hasMore = hasMore,
            page = page,
            onPageChange = ::loadPage,
            onLoadMore = ::loadMore,
            loadingMore = loadingMore,
            backLabel = "返回人物列表",
            sortOptions = workSortOptions,
            filterOptions = workFilterOptions,
            selectedSortKey = selectedWorkSort,
            selectedFilters = selectedWorkFilters,
            onWorkQueryChanged = ::applyWorkQuery,
            isFavorited = isFavorited,
            onToggleFavorite = {
                isFavorited = ProfileFavoritesStore.toggle(this@ProfileDetailActivity, current)
            },
        )
        BookBottomSheet(
            show = showWorkActions,
            book = selectedWork,
            shelfState = selectedWork?.let { BookshelfMatcher.getState(it.name, it.author, it.bookUrl) }
                ?: BookShelfState.NOT_IN_SHELF,
            onDismiss = { showWorkActions = false; sheetAutoStart = false },
            autoStart = sheetAutoStart,
            onAddToShelf = { book ->
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { appDb.bookDao.insert(book.toBook()) }
                }
            },
            onShowInfo = { book ->
                showWorkActions = false
                openWorkDetail(book)
            },
            onStart = { book ->
                showWorkActions = false
                if ((book.type and io.legado.app.constant.BookType.video) != 0) {
                    openWork(book)
                } else {
                    io.legado.app.ui.widget.components.startBookFromSheet(this, book)
                }
            },
            enableVideoPreview = true,
        )
    }

    private fun openWorkDetail(book: SearchBook) {
        val playlistId = VideoPlay.registerVideoPlaylist(works, book.bookUrl, book.origin)
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            playlistId?.let { putExtra("videoPlaylistId", it) }
        }
    }

    private fun openWork(book: SearchBook) {
        // 人物作品列表也必须遵循首页规则：视频作品直接进入播放器，普通作品进入详情页。
        val resolvedOrigin = book.origin.takeIf { it.isNotBlank() } ?: sourceUrl
        val source = appDb.bookSourceDao.getBookSource(resolvedOrigin)
            ?: LineFollowHelper.resolveSource(sourceUrl, profile?.extraInfo?.get("sourceName"))
        val isVideoSource = source?.bookSourceType == BookSourceType.video
        if ((book.type and BookType.video) != 0 || isVideoSource) {
            val playlistBooks = works.map { item ->
                val itemOrigin = item.origin.takeIf { it.isNotBlank() } ?: sourceUrl
                item.copy(
                    origin = itemOrigin,
                    type = if (isVideoSource) item.type or BookType.video else item.type
                )
            }
            val playbackBook = book.copy(
                origin = resolvedOrigin,
                type = if (isVideoSource) book.type or BookType.video else book.type
            )
            VideoPlay.openSearchBook(this, playbackBook, playlistBooks)
        } else {
            val playlistId = VideoPlay.registerVideoPlaylist(works, book.bookUrl, book.origin)
            startActivity<NewBookDetailActivity> {
                putExtra("name", book.name)
                putExtra("author", book.author)
                putExtra("bookUrl", book.bookUrl)
                putExtra("origin", book.origin)
                putExtra("coverUrl", book.coverUrl)
                playlistId?.let { putExtra("videoPlaylistId", it) }
            }
        }
    }

    companion object {
        const val EXTRA_PROFILE = "profileJson"
    }
}
