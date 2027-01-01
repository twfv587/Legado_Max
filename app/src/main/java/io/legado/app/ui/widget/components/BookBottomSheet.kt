package io.legado.app.ui.widget.components

import io.legado.app.lib.theme.eInkGrayscale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Observer
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.R
import io.legado.app.constant.BookType
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.addType
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isVideo
import io.legado.app.help.book.isWebFile
import io.legado.app.help.config.AppConfig
import io.legado.app.model.CacheBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.book.audio.AudioPlayActivity
import io.legado.app.ui.book.info.BookInfoViewModel
import io.legado.app.ui.book.explore.WorkListActivity
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.book.info.ProfileDetailActivity
import io.legado.app.ui.book.info.ProfileDetailPage
import io.legado.app.ui.book.search.GlobalSearchActivity
import io.legado.app.ui.book.manga.ReadMangaActivity
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.toc.TocActivityResult
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.ui.video.VideoPlayerActivity
import io.legado.app.ui.widget.image.CoverImageView
import io.legado.app.utils.GSON
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * 作品窗口：点击作品弹出；长按作品以 autoStart 打开，加载后直达正文。
 *
 * 上滑整个窗口时，窗口本身向上展开变成详情页面（不跳转旧详情页）：
 * 封面/标题/底部双按钮（收藏、开始播放/阅读）和封面右上角下载/更多
 * 保持原设计位置，简介/分类/章节等详情内容从底部升上来填满窗口下半部。
 * 下滑或返回先收回成窗口，再关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookBottomSheet(
    show: Boolean,
    book: SearchBook?,
    shelfState: BookShelfState,
    onDismiss: () -> Unit,
    onAddToShelf: (SearchBook) -> Unit,
    onShowInfo: (SearchBook) -> Unit,
    onStart: ((SearchBook) -> Unit)? = null,
    isRssArticle: Boolean = false,
    onAddToFavorites: ((SearchBook) -> Unit)? = null,
    onViewContent: ((SearchBook) -> Unit)? = null,
    enableVideoPreview: Boolean = false,
    // 长按作品卡片直达正文：打开窗口即按「开始播放/阅读」走，
    // 视频用调用方播放逻辑，小说/漫画/音频窗口内加载目录后直达，不经旧详情页。
    autoStart: Boolean = false,
    // 列表卡片已显示封面的宽高比（调用方有则传），用于点击立即升起时预判头部高度。
    coverAspectHint: Float? = null,
) {
    if (!show || book == null) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 展开进度 0=窗口 1=详情页面；入场进度单独驱动升起动画。
    val progress = remember(book.bookUrl) { Animatable(0f) }
    val entry = remember(book.bookUrl) { Animatable(0f) }
    val dismissOffset = remember(book.bookUrl) { Animatable(0f) }
    val expanded = progress.value > 0.98f
    // 头部+详情共用滚动状态：展开后滚动位置必须在收回时复位，
    // 否则收回窗口态时封面/标题还停在滚动偏移之外，只剩模糊背景和按钮。
    val sheetScrollState = rememberScrollState()

    var showMoreMenu by remember(book.bookUrl) { mutableStateOf(false) }
    var headerHeightPx by remember(book.bookUrl) { mutableIntStateOf(0) }
    val coverViewHolder = remember(book.bookUrl) { arrayOfNulls<CoverImageView>(1) }
    // 前景封面与模糊背景各自记录已应用的封面，避免展开动画每帧重复下发加载指令。
    val backgroundCoverAppliedKey = remember(book.bookUrl) { arrayOfNulls<String>(1) }
    val foregroundCoverAppliedKey = remember(book.bookUrl) { arrayOfNulls<String>(1) }
    val coverFillAppliedKey = remember(book.bookUrl) { arrayOfNulls<String>(1) }
    // 点击跟手 + 防回弹：不再串行等封面定型才升起（快也要 120-190ms、
    // 慢 540ms 完全不动，用户感觉点了没反应）。改为封面框先按预判比例
    // （调用方传的卡片比例，缺失时按媒体类型默认）占位，头部首帧测出
    // 高度即冻结定位并立即升起；封面真实比例到了，封面框高度在窗口内
    // 平滑过渡到真实比例，定位高度同步平滑跟随，单向移动不回弹。
    var coverReady by remember(book.bookUrl) { mutableStateOf(false) }
    var entryWaitTimedOut by remember(book.bookUrl) { mutableStateOf(false) }
    val predictedCoverAspect = (coverAspectHint?.takeIf { it in 0.3f..3f }
        ?: when {
            (book.type and BookType.video) != 0 ||
                (book.type and BookType.audio) != 0 -> 16f / 9f
            (book.type and BookType.image) != 0 ||
                (book.type and BookType.text) != 0 -> 0.72f
            else -> 0.9f
        })
    var actualCoverAspect by remember(book.bookUrl) { mutableStateOf<Float?>(null) }
    val coverAspect by animateFloatAsState(
        targetValue = actualCoverAspect ?: predictedCoverAspect,
        animationSpec = tween(220),
        label = "sheetCoverAspect",
    )
    // 定位高度：首帧冻结后立即升起；之后头部高度变化（真实比例过渡）
    // 用 220ms 平滑跟随，不瞬间跳位、也不冲过头。
    val collapsedAnim = remember(book.bookUrl) { Animatable(0f) }
    var entryStarted by remember(book.bookUrl) { mutableStateOf(false) }
    LaunchedEffect(book.bookUrl) {
        delay(200)
        entryWaitTimedOut = true
    }
    LaunchedEffect(headerHeightPx) {
        if (headerHeightPx <= 0) return@LaunchedEffect
        if (!entryStarted) {
            entryStarted = true
            collapsedAnim.snapTo(headerHeightPx.toFloat())
            scope.launch { entry.animateTo(1f, tween(260)) }
        } else if (progress.value < 0.01f) {
            collapsedAnim.animateTo(headerHeightPx.toFloat(), tween(220))
        }
    }

    // 详情数据：开始上滑时才加载，加载结果填进窗口下半部升起的内容区。
    val detailVm: BookInfoViewModel = viewModel(key = "book-sheet-${book.bookUrl}")
    var detailBook by remember(book.bookUrl) { mutableStateOf<Book?>(null) }
    var detailChapters by remember(book.bookUrl) { mutableStateOf<List<BookChapter>>(emptyList()) }
    var detailError by remember(book.bookUrl) { mutableStateOf<String?>(null) }
    var detailStarted by remember(book.bookUrl) { mutableStateOf(false) }
    // 重试计数：detailStarted 已为 true 时靠递增计数重跑 LaunchedEffect，
    // 不能再用 false;true 同帧切换（可能被合并、effect 不重跑）。
    var detailRetryCount by remember(book.bookUrl) { mutableIntStateOf(0) }
    // 详情封面单独成状态：Book 对象会被原地更新，只靠 detailBook 引用变化可能漏掉新封面。
    var detailCoverUrl by remember(book.bookUrl) { mutableStateOf<String?>(null) }
    var detailCoverLoadKey by remember(book.bookUrl) { mutableStateOf<String?>(null) }
    var inShelf by remember(book.bookUrl) { mutableStateOf(shelfState == BookShelfState.IN_SHELF) }
    var showDownloadDialog by remember(book.bookUrl) { mutableStateOf(false) }
    var pendingDownload by remember(book.bookUrl) { mutableStateOf(false) }
    var pendingStart by remember(book.bookUrl) { mutableStateOf(false) }
    // 作者/演员：同旧详情页，有人物主页地址进人物主页，否则在窗口内打开作者作品页。
    var showAuthorProfile by remember(book.bookUrl) { mutableStateOf(false) }
    var profileName by remember(book.bookUrl) { mutableStateOf("") }
    var pendingPersonName by remember(book.bookUrl) { mutableStateOf<String?>(null) }
    var authorWorks by remember(book.bookUrl) { mutableStateOf<List<SearchBook>>(emptyList()) }
    var authorWorksLoading by remember(book.bookUrl) { mutableStateOf(false) }
    var authorWorksError by remember(book.bookUrl) { mutableStateOf<String?>(null) }
    var authorSearchStartedFor by remember(book.bookUrl) { mutableStateOf<String?>(null) }

    DisposableEffect(detailVm) {
        val bookObserver = Observer<Book> { loaded ->
            detailBook = loaded
            detailCoverUrl = loaded.getDisplayCover()
            inShelf = detailVm.inBookshelf
            // 不在这里清 detailError：详情对象先到、目录后失败时，
            // 后到的 bookData 不能把已写入的加载错误抹掉（pendingStart 会挂住）。
            // 错误的清除由 initData 开始与目录到达负责。
        }
        val chapterObserver = Observer<List<BookChapter>> {
            detailChapters = it
            if (it.isNotEmpty()) detailError = null
        }
        // detailBook 非空（临时对象已到）但目录失败时也要收错误，否则开始播放一直等。
        val errorObserver = Observer<String?> { detailError = it }
        val authorObserver = Observer<BookInfoViewModel.AuthorOtherWorksState> { state ->
            when (state) {
                is BookInfoViewModel.AuthorOtherWorksState.Success -> {
                    authorWorks = state.books
                    authorWorksLoading = false
                    authorWorksError = null
                }
                is BookInfoViewModel.AuthorOtherWorksState.Loading -> {
                    authorWorksLoading = true
                    authorWorksError = null
                }
                is BookInfoViewModel.AuthorOtherWorksState.Error -> {
                    authorWorksLoading = false
                    authorWorksError = state.message
                    authorWorks = emptyList()
                }
                BookInfoViewModel.AuthorOtherWorksState.Empty,
                BookInfoViewModel.AuthorOtherWorksState.Idle -> {
                    authorWorksLoading = false
                    authorWorksError = null
                    authorWorks = emptyList()
                }
            }
        }
        detailVm.bookData.observeForever(bookObserver)
        detailVm.chapterListData.observeForever(chapterObserver)
        detailVm.detailLoadError.observeForever(errorObserver)
        detailVm.authorOtherWorksData.observeForever(authorObserver)
        onDispose {
            detailVm.bookData.removeObserver(bookObserver)
            detailVm.chapterListData.removeObserver(chapterObserver)
            detailVm.detailLoadError.removeObserver(errorObserver)
            detailVm.authorOtherWorksData.removeObserver(authorObserver)
        }
    }
    LaunchedEffect(detailStarted, detailRetryCount) {
        if (detailStarted && !isRssArticle) {
            detailError = null
            detailVm.initData(
                Intent().apply {
                    putExtra("name", book.name)
                    putExtra("author", book.author)
                    putExtra("bookUrl", book.bookUrl)
                    putExtra("origin", book.origin)
                    putExtra("coverUrl", book.coverUrl)
                    // SearchBook 其余字段一并传给 VM：临时 Book 要带 type/variable/
                    // tocUrl 等，否则视频类型、详情变量、目录地址在窗口内全丢。
                    putExtra("type", book.type)
                    putExtra("tocUrl", book.tocUrl)
                    putExtra("variable", book.variable)
                    putExtra("kind", book.kind)
                    putExtra("intro", book.intro)
                    putExtra("latestChapterTitle", book.latestChapterTitle)
                    putExtra("originName", book.originName)
                    putExtra("wordCount", book.wordCount)
                },
            )
        }
    }
    // 详情页封面加载指令只在窗口完整展开后触发：展开前继续显示列表封面；
    // 若详情数据在完整展开后才返回（或封面规则后补出封面），返回时立即补触发。
    val detailCoverCandidateKey = detailBook?.let { loaded ->
        detailCoverUrl?.takeIf { it.isNotBlank() }?.let { cover ->
            listOf(loaded.bookUrl, loaded.origin, cover).joinToString("|")
        }
    }
    val fullyExpanded = progress.value >= 0.999f
    LaunchedEffect(fullyExpanded, detailCoverCandidateKey) {
        if (fullyExpanded && !isRssArticle) {
            detailStarted = true
            if (detailCoverCandidateKey != null) {
                detailCoverLoadKey = detailCoverCandidateKey
            }
        }
    }
    // 详情封面与列表封面同一地址时不切换、不重载，避免展开完成瞬间
    // 三层封面重新加载先露出默认占位图闪一下（真机录屏整屏亮一帧）。
    val detailCoverSameAsList = detailCoverUrl?.trim()
        ?.equals(book.coverUrl?.trim(), ignoreCase = false) == true
    val useDetailCover = !detailCoverSameAsList &&
        detailCoverLoadKey != null &&
        detailCoverLoadKey == detailCoverCandidateKey
    val activeCoverKey = if (useDetailCover) {
        "detail:$detailCoverLoadKey"
    } else {
        "list:${book.bookUrl}|${book.origin}|${book.coverUrl.orEmpty()}"
    }

    fun CoverImageView.loadActiveCover(
        appliedKeyHolder: Array<String?>,
        onLoadFinish: (() -> Unit)? = null,
        onResourceAspect: ((Float) -> Unit)? = null,
    ) {
        if (appliedKeyHolder[0] == activeCoverKey) return
        appliedKeyHolder[0] = activeCoverKey
        val loaded = detailBook
        if (useDetailCover && loaded != null) {
            load(
                loaded, AppConfig.loadCoverOnlyWifi,
                onLoadFinish = onLoadFinish,
                onResourceAspect = onResourceAspect,
            )
        } else {
            // 与 load(SearchBook) 等价的直调，借 onLoadFinish 知道封面比例已定型。
            load(
                path = book.coverUrl,
                name = book.name,
                author = book.author,
                loadOnlyWifi = AppConfig.loadCoverOnlyWifi,
                sourceOrigin = book.origin,
                galleryIdentity = listOf(
                    book.bookUrl,
                    book.origin,
                    book.name,
                    book.author,
                ).joinToString("|"),
                onLoadFinish = onLoadFinish,
                onResourceAspect = onResourceAspect,
            )
        }
    }

    LaunchedEffect(pendingDownload, detailChapters) {
        if (pendingDownload && detailChapters.isNotEmpty()) {
            pendingDownload = false
            showDownloadDialog = true
        }
    }

    fun expandTo(target: Float) {
        if (target > 0f) detailStarted = true
        if (target <= 0f) {
            // 收回窗口态同步把滚动复位到顶部，封面/标题随收回动画回来，
            // 不再停在展开时的滚动偏移处只剩模糊背景。
            scope.launch { sheetScrollState.animateScrollTo(0, tween(320)) }
        }
        scope.launch { progress.animateTo(target, tween(320)) }
    }

    // 视频统一走调用方 onStart（openSearchBook 注册播放列表、补视频类型、
    // 校验书源）；把窗口内已加载的详情字段合并回 SearchBook 再交给调用方，
    // 避免它拿着列表快照重复解析、或因 type 缺视频位被 openSearchBook 直接返回。
    fun mergedStartBook(): SearchBook {
        val loaded = detailBook ?: return book
        return book.copy(
            origin = book.origin.ifBlank { loaded.origin },
            type = book.type or BookType.video or
                (loaded.type and (BookType.text or BookType.image or
                    BookType.audio or BookType.video)),
            tocUrl = loaded.tocUrl.ifBlank { book.tocUrl },
            variable = loaded.variable?.takeIf { it.isNotBlank() } ?: book.variable,
            kind = loaded.kind ?: book.kind,
            intro = loaded.intro ?: book.intro,
            latestChapterTitle = loaded.latestChapterTitle ?: book.latestChapterTitle,
            originName = loaded.originName.ifBlank { book.originName },
            wordCount = loaded.wordCount ?: book.wordCount,
            coverUrl = loaded.coverUrl ?: book.coverUrl,
        )
    }
    val isVideoStart = onStart != null &&
        ((book.type and BookType.video) != 0 || detailBook?.isVideo == true)

    // 开始阅读/播放：等窗口内详情与目录齐了再走统一路径——视频走 onStart，
    // 非视频窗口内直达正文，不再打开旧详情页中转。加载失败展开窗口展示错误，可重试。
    LaunchedEffect(pendingStart, detailBook, detailChapters, detailError) {
        if (!pendingStart) return@LaunchedEffect
        val loaded = detailBook
        when {
            loaded != null && loaded.isWebFile -> {
                pendingStart = false
                readBookFromSheet(context, detailVm, loaded, detailChapters)
                expandTo(1f)
            }
            loaded != null && detailChapters.isNotEmpty() -> {
                pendingStart = false
                if (isVideoStart) {
                    onStart?.invoke(mergedStartBook())
                } else {
                    readBookFromSheet(context, detailVm, loaded, detailChapters)
                }
                onDismiss()
            }
            detailError != null -> {
                pendingStart = false
                expandTo(1f)
            }
        }
    }
    // 长按直达：与点「开始播放/阅读」同一条路径。视频交给调用方
    // （保留播放列表等入口逻辑），其余在窗口内加载后直达正文；
    // RSS 文章不自动开始，仍停在窗口让用户选查看内容。
    LaunchedEffect(book.bookUrl, autoStart) {
        if (!autoStart || isRssArticle || pendingStart) return@LaunchedEffect
        if ((book.type and BookType.video) != 0 && onStart != null && !detailStarted) {
            // 详情还没开始加载：直接交调用方，不与窗口内请求重复。
            onStart.invoke(book)
            onDismiss()
        } else {
            // 详情已在加载（或非视频）：等详情+目录齐了由 pendingStart 统一走
            // onStart/窗口内直达，不立刻 onStart 造成重复请求竞态写库。
            if (detailError != null) detailRetryCount++
            detailError = null
            pendingStart = true
            detailStarted = true
        }
    }
    LaunchedEffect(pendingStart) {
        if (pendingStart) {
            delay(30_000)
            if (pendingStart) {
                pendingStart = false
                // 写成 detailError：展开后有重试入口，再点开始播放也会走重试计数，
                // 而不是对着已 started 的加载再干等一个超时周期。
                detailError = "目录加载超时，请重试"
                expandTo(1f)
            }
        }
    }

    // 同旧详情页 openProfileOrFallback：规则给了人物主页 URL 进真实人物主页，
    // 否则窗口内打开作者作品页（搜索同源作者其他作品），不直接跳全局搜索。
    fun openPerson(rawName: String) {
        val name = rawName.substringBefore(',').substringBefore('，').trim()
        if (name.isBlank()) return
        val loaded = detailBook
        if (loaded == null) {
            // 详情还没加载完，先加载，拿到 variableMap 后再决定去向。
            pendingPersonName = name
            detailStarted = true
            expandTo(1f)
            return
        }
        val profileUrl = loaded.variableMap["profileUrl:$name"]
            ?: loaded.variableMap["profileUrl"]?.takeIf {
                name.equals(loaded.author.trim(), ignoreCase = true)
            }
        if (!profileUrl.isNullOrBlank() && loaded.origin.isNotBlank()) {
            val profile = Profile(
                sourceUrl = loaded.origin,
                sourceProfileId = Uri.parse(profileUrl).lastPathSegment
                    ?.takeIf(String::isNotBlank),
                name = name,
                profileUrl = profileUrl,
            )
            context.startActivity(
                Intent(context, ProfileDetailActivity::class.java).apply {
                    putExtra(ProfileDetailActivity.EXTRA_PROFILE, GSON.toJson(profile))
                },
            )
        } else {
            profileName = name
            showAuthorProfile = true
            if (authorSearchStartedFor != name) {
                authorSearchStartedFor = name
                detailVm.searchAuthorOtherWorks(name)
            }
        }
    }

    LaunchedEffect(detailBook, pendingPersonName) {
        val pending = pendingPersonName
        if (pending != null && detailBook != null) {
            pendingPersonName = null
            openPerson(pending)
        }
    }

    val chaptersState = rememberUpdatedState(detailChapters)
    val tocLauncher = rememberLauncherForActivityResult(TocActivityResult()) { result ->
        result?.let {
            val loaded = detailVm.getBook(false) ?: return@let
            applyChapterSelection(
                loaded, chaptersState.value,
                it[0] as Int, it[1] as Int, it[3] as Int, it[4] as Int,
            )
            detailVm.saveBook(loaded) {
                detailVm.saveChapterList {
                    applyChapterSelection(
                        loaded, chaptersState.value,
                        it[0] as Int, it[1] as Int, it[3] as Int, it[4] as Int,
                    )
                    loaded.save()
                    openReaderFromSheet(context, detailVm, loaded)
                    onDismiss()
                }
            }
        }
    }

    BackHandler {
        when {
            showAuthorProfile -> showAuthorProfile = false
            progress.value > 0.02f -> expandTo(0f)
            else -> onDismiss()
        }
    }

    val addedToBookshelfMsg = stringResource(R.string.added_to_bookshelf, book.name)
    val addToBookshelfText = stringResource(R.string.add_to_bookshelf)
    val removeFromBookshelfText = stringResource(R.string.remove_from_shelf)
    val removedFromBookshelfMsg = stringResource(R.string.removed_from_shelf, book.name)
    val addToFavoritesText = stringResource(R.string.add_to_favorites)
    val startReadText = stringResource(R.string.start_read)
    val viewContentText = stringResource(R.string.view_content)
    val isPlayable = (book.type and (BookType.video or BookType.audio)) != 0

    Dialog(
        onDismissRequest = {
            if (progress.value > 0.02f) expandTo(0f) else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Dialog 窗口必须真正铺满屏幕，否则展开时顶部/底部都会露出后面的列表。
        val dialogView = LocalView.current
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.apply {
                // 关掉系统 Dialog 窗口动画，只留自绘升起动画，避免两套动画叠加闪一帧。
                attributes = attributes.apply { windowAnimations = 0 }
                setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                )
                setGravity(Gravity.BOTTOM)
                setDimAmount(0f)
                setBackgroundDrawableResource(android.R.color.transparent)
                // 系统栏透明、内容画到状态栏/导航栏后面，否则全屏展开时
                // 顶部留一条黑边，模糊背景也铺不满。
                addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                clearFlags(
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                        WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
                )
                statusBarColor = android.graphics.Color.TRANSPARENT
                navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    attributes.layoutInDisplayCutoutMode !=
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                ) {
                    attributes = attributes.apply {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility =
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                decorView.setPadding(0, 0, 0, 0)
            }
        }
        // 拖动目标同步累计，避免每帧 launch 的 snapTo 读到旧 progress 乱序回跳。
        var dragTarget by remember(book.bookUrl) { mutableFloatStateOf(0f) }
        var dismissTarget by remember(book.bookUrl) { mutableFloatStateOf(0f) }
        var dragStartProgress by remember(book.bookUrl) { mutableFloatStateOf(0f) }
        // 回调持有者：手势挂静止父层，回调在内容区按最新尺寸/进度刷新。
        val dragShouldHandle = remember(book.bookUrl) {
            mutableStateOf<(Float) -> Boolean>({ false })
        }
        val dragOnStart = remember(book.bookUrl) { mutableStateOf<() -> Unit>({}) }
        val dragOnDrag = remember(book.bookUrl) { mutableStateOf<(Float) -> Unit>({}) }
        val dragOnEnd = remember(book.bookUrl) { mutableStateOf<() -> Unit>({}) }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .verticalDragInitial(dragShouldHandle, dragOnStart, dragOnDrag, dragOnEnd),
        ) {
            val fullHeightPx = with(density) { maxHeight.toPx() }
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            // 窗口始终全高，只用 translationY 平移展开，不逐帧改布局高度。
            val targetCollapsedPx = (if (headerHeightPx > 0) {
                headerHeightPx.toFloat()
            } else {
                fullHeightPx * 0.72f
            }).coerceAtMost(fullHeightPx)
            // 定位高度首帧冻结立即升起，之后只平滑跟随头部真实高度，
            // 不再等封面定型串行等待，也不会冲过头回弹。
            val collapsedPx = (if (entryStarted) {
                collapsedAnim.value
            } else {
                targetCollapsedPx
            }).coerceAtMost(fullHeightPx)
            // 三层封面（模糊背景/填充/前景）统一淡入，不再先后突然出现亮一下。
            val coverAlpha by animateFloatAsState(
                targetValue = if (coverReady || entryWaitTimedOut) 1f else 0f,
                animationSpec = tween(180),
                label = "sheetCoverAlpha",
            )
            val statusTopPx = with(density) { statusTop.toPx() }
            val sheetTopPx = (1f - progress.value) * (fullHeightPx - collapsedPx) +
                (1f - entry.value) * collapsedPx + dismissOffset.value
            val handleZonePx = statusTopPx + with(density) { 64.dp.toPx() }
            // 拖动手势挂在静止的全屏父层，不挂被平移的窗口本身：
            // 挂窗口上时手指的局部坐标随窗口移动而变化，展开动画又会
            // 反向喂出 dragAmount，progress 来回跳，画面就是双层重影。
            // 父层坐标是屏幕坐标，无反馈；且手势全程不因 expanded 切换被移除。
            SideEffect {
                dragShouldHandle.value = { y: Float ->
                    if (expanded) y <= handleZonePx else y >= sheetTopPx
                }
                dragOnStart.value = {
                    dragStartProgress = progress.value
                    dragTarget = progress.value
                    dismissTarget = dismissOffset.value
                }
            }
            val onDragLatest: (Float) -> Unit = { dragAmount: Float ->
                if (dragAmount < 0f) detailStarted = true
                if (dragTarget <= 0f && dragAmount > 0f && dragStartProgress < 0.5f) {
                    dismissTarget = (dismissTarget + dragAmount).coerceAtLeast(0f)
                    val target = dismissTarget
                    scope.launch { dismissOffset.snapTo(target) }
                } else {
                    dismissTarget = 0f
                    dragTarget = (dragTarget - dragAmount / (fullHeightPx * 0.5f))
                        .coerceIn(0f, 1f)
                    val target = dragTarget
                    scope.launch {
                        dismissOffset.snapTo(0f)
                        progress.snapTo(target)
                    }
                }
            }
            val onEndLatest: () -> Unit = {
                when {
                    dismissTarget > fullHeightPx * 0.18f -> onDismiss()
                    dragStartProgress > 0.5f && dragTarget < 0.65f -> expandTo(0f)
                    dragTarget > 0.35f -> expandTo(1f)
                    else -> {
                        scope.launch { dismissOffset.animateTo(0f, tween(200)) }
                        expandTo(0f)
                    }
                }
            }
            SideEffect {
                dragOnDrag.value = onDragLatest
                dragOnEnd.value = onEndLatest
            }

            // 遮罩：展开成页面后消失。
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f * entry.value * (1f - progress.value)))
                    .clickable(enabled = progress.value < 0.5f) { onDismiss() },
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - progress.value) * (fullHeightPx - collapsedPx) +
                            (1f - entry.value) * collapsedPx + dismissOffset.value
                        // 裁剪放进同一图层，展开时只更新图层属性不重绘内容。
                        clip = true
                        shape = RoundedCornerShape(
                            topStart = (28f * (1f - progress.value)).dp,
                            topEnd = (28f * (1f - progress.value)).dp,
                        )
                    }
                    .eInkGrayscale(),
            ) {
                Box(Modifier.matchParentSize().background(Color(0xFF141414)))
                // 背景：同一封面放大静态模糊铺满整个窗口/页面，横竖版统一。
                AndroidView(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f; alpha = coverAlpha }
                        .blur(36.dp),
                    factory = { ctx ->
                        CoverImageView(ctx).apply {
                            fitOriginalAspectRatio = false
                            backgroundCoverAppliedKey[0] = null
                            loadActiveCover(backgroundCoverAppliedKey)
                        }
                    },
                    update = { view ->
                        view.fitOriginalAspectRatio = false
                        view.loadActiveCover(backgroundCoverAppliedKey)
                    },
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.18f),
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.82f),
                                ),
                            ),
                        ),
                )

                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = statusTopPx * progress.value }
                        .verticalScroll(sheetScrollState, enabled = expanded),
                ) {
                    // 头部：封面 + 标题 + 双按钮，展开前后同一套、位置不变。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged {
                                if (progress.value < 0.01f) headerHeightPx = it.height
                            }
                            .padding(horizontal = 16.dp)
                            .padding(top = 20.dp, bottom = 16.dp + navBottom),
                    ) {
                        // 封面不限制大小：按原图比例占满宽度完整显示。
                        // 封面框：同图放大模糊铺满打底，前景完整不裁，
                        // 两侧/上下不再露出浅色底（白边）。
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(coverAspect)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.35f)),
                        ) {
                            AndroidView(
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f; alpha = 0.55f * coverAlpha }
                                    .blur(28.dp),
                                factory = { ctx ->
                                    CoverImageView(ctx).apply {
                                        fitOriginalAspectRatio = false
                                        transparentCoverBackground = true
                                        coverFillAppliedKey[0] = null
                                        loadActiveCover(coverFillAppliedKey)
                                    }
                                },
                                update = { view ->
                                    view.fitOriginalAspectRatio = false
                                    view.transparentCoverBackground = true
                                    view.loadActiveCover(coverFillAppliedKey)
                                },
                            )
                            AndroidView(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = coverAlpha },
                                factory = { ctx ->
                                    CoverImageView(ctx).apply {
                                        coverViewHolder[0] = this
                                        fitOriginalAspectRatio = true
                                        // 前景绝不拉伸：完整显示原比例，
                                        // 框比例与原图不一致时两侧/上下露模糊填充。
                                        scaleType = ImageView.ScaleType.FIT_CENTER
                                        transparentCoverBackground = true
                                        foregroundCoverAppliedKey[0] = null
                                        loadActiveCover(
                                            foregroundCoverAppliedKey,
                                            onLoadFinish = { coverReady = true },
                                            onResourceAspect = { aspect ->
                                                // 取资源本身的真实比例，不读
                                                // 交叉淡入过渡图的假尺寸。
                                                actualCoverAspect =
                                                    aspect.coerceIn(0.3f, 3f)
                                            },
                                        )
                                    }
                                },
                                update = { view ->
                                    view.fitOriginalAspectRatio = true
                                    view.scaleType = ImageView.ScaleType.FIT_CENTER
                                    view.transparentCoverBackground = true
                                    // 详情封面切换时同样按新图真实比例平滑过渡；
                                    // 加载中保留旧图（CoverImageView 占位用当前图），
                                    // 不回默认占位闪一下。
                                    view.loadActiveCover(
                                        foregroundCoverAppliedKey,
                                        onResourceAspect = { aspect ->
                                            actualCoverAspect =
                                                aspect.coerceIn(0.3f, 3f)
                                        },
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        val displayTitle = detailBook?.name ?: book.name
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.85f),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 8f,
                                ),
                            ),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.copyOnLongPress(context, "作品名称", displayTitle),
                        )
                        val displayAuthor = (detailBook?.author ?: book.author).trim()
                        if (displayAuthor.isNotBlank() && !isRssArticle) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "作者：$displayAuthor",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.35f),
                                        RoundedCornerShape(999.dp),
                                    )
                                    .copyOnLongPress(
                                        context,
                                        "作者",
                                        displayAuthor,
                                        onClick = { openPerson(displayAuthor) },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        if (inShelf && !isRssArticle) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "✓ ${stringResource(R.string.already_in_bookshelf)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                            )
                        } else if (shelfState == BookShelfState.SAME_NAME_AUTHOR && !isRssArticle) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "! ${stringResource(R.string.same_name_book_in_shelf)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SheetGlassButton(
                                modifier = Modifier.weight(1f),
                                icon = if (!isRssArticle && inShelf) Icons.Default.Delete else Icons.Default.Add,
                                text = when {
                                    isRssArticle -> addToFavoritesText
                                    inShelf -> removeFromBookshelfText
                                    else -> addToBookshelfText
                                },
                            ) {
                                when {
                                    isRssArticle -> {
                                        onAddToFavorites?.invoke(book)
                                        onDismiss()
                                    }
                                    expanded && detailBook != null -> {
                                        // 页面态收藏/移除直接作用于已加载作品，不关页面。
                                        if (inShelf) {
                                            detailVm.delBook(success = { inShelf = false })
                                            Toast.makeText(context, removedFromBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        } else {
                                            detailVm.addToBookshelf(success = { inShelf = true })
                                            Toast.makeText(context, addedToBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    inShelf -> {
                                        CoroutineScope(Dispatchers.IO).launch {
                                            appDb.bookDao.getBook(book.bookUrl)?.delete()
                                        }
                                        Toast.makeText(context, removedFromBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    }
                                    else -> {
                                        onAddToShelf(book)
                                        Toast.makeText(context, addedToBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    }
                                }
                            }
                            SheetGlassButton(
                                modifier = Modifier.weight(1f),
                                icon = if (isPlayable) Icons.Default.PlayArrow else Icons.Default.MenuBook,
                                text = when {
                                    pendingStart -> "加载中…"
                                    isRssArticle -> viewContentText
                                    isPlayable -> "开始播放"
                                    else -> startReadText
                                },
                            ) {
                                when {
                                    pendingStart -> Unit
                                    isRssArticle -> {
                                        onViewContent?.invoke(book)
                                        onDismiss()
                                    }
                                    isVideoStart && detailError == null && !detailStarted -> {
                                        // 未展开、详情未加载：直接交调用方 openSearchBook。
                                        onStart?.invoke(book)
                                        onDismiss()
                                    }
                                    isVideoStart && detailError == null &&
                                        detailBook != null && detailChapters.isNotEmpty() -> {
                                        // 已展开且详情+目录齐了：仍走 onStart 注册播放列表/
                                        // 补类型/校验源，不再窗口内直达播放器绕过调用方。
                                        onStart?.invoke(mergedStartBook())
                                        onDismiss()
                                    }
                                    else -> {
                                        // 详情加载中（视频/非视频都一样）：等齐了由
                                        // pendingStart 统一处理，不立刻 onStart 重复请求；
                                        // 已失败则递增重试计数重新加载；非视频加载后
                                        // 窗口内直达正文，不经旧详情页。
                                        if (detailError != null) detailRetryCount++
                                        detailError = null
                                        pendingStart = true
                                        detailStarted = true
                                    }
                                }
                            }
                        }
                    }

                    // 详情内容区：随上滑从底部升上来，展开后可滚动。
                    // 始终预先组合（窗口态在屏幕下方不可见），避免展开途中
                    // 整块插入造成布局跳变/闪动；数据到达只填内容不插布局。
                    run {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    translationY = (1f - progress.value) * fullHeightPx * 0.25f
                                    alpha = progress.value
                                },
                        ) {
                            ExpandedDetailSections(
                                book = book,
                                detailBook = detailBook,
                                chapters = detailChapters,
                                error = detailError,
                                scrollEnabled = expanded,
                                bottomPadding = 16.dp + navBottom + statusTop,
                                onRetry = {
                                    detailError = null
                                    detailStarted = true
                                    detailRetryCount++
                                },
                                onOpenToc = {
                                    val loaded = detailBook ?: return@ExpandedDetailSections
                                    if (!detailVm.inBookshelf) {
                                        loaded.addType(BookType.notShelf)
                                        detailVm.saveBook(loaded) {
                                            detailVm.saveChapterList {
                                                tocLauncher.launch(loaded.bookUrl)
                                            }
                                        }
                                    } else {
                                        tocLauncher.launch(loaded.bookUrl)
                                    }
                                },
                                onOpenChapter = { chapter ->
                                    detailBook?.let { loaded ->
                                        openChapterFromSheet(
                                            context, detailVm, loaded, detailChapters, chapter,
                                        )
                                        onDismiss()
                                    }
                                },
                                onOpenTag = { tag ->
                                    // 同旧详情页 onOpenGenre：有分类地址进对应分类列表，
                                    // 没有则全局搜索该标签。
                                    val loaded = detailBook
                                    val genreUrl = loaded?.variableMap?.get("genreUrl:$tag")
                                    val origin = loaded?.origin?.takeIf { it.isNotBlank() }
                                        ?: book.origin
                                    if (!genreUrl.isNullOrBlank() && origin.isNotBlank()) {
                                        context.startActivity(
                                            Intent(context, WorkListActivity::class.java).apply {
                                                putExtra("sourceUrl", origin)
                                                putExtra("exploreUrl", genreUrl)
                                                putExtra("exploreName", tag)
                                                putExtra("detailWorkListStyle", true)
                                            },
                                        )
                                    } else {
                                        GlobalSearchActivity.start(context, tag)
                                    }
                                },
                                onOpenPerson = { name -> openPerson(name) },
                            )
                        }
                    }
                }

                // 拖拽条 + 提示：窗口态提示上滑，页面态拖拽/点按收回。
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer { translationY = statusTopPx * progress.value }
                        .padding(top = 10.dp)
                        .then(
                            if (expanded) {
                                Modifier
                                    .width(140.dp)
                                    .height(36.dp)
                                    .clickable { expandTo(0f) }
                            } else {
                                Modifier.clickable { if (!isRssArticle) expandTo(1f) }
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(999.dp)),
                    )
                    if (!expanded && !isRssArticle) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "上滑查看详情",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }
                }

                // 下载 / 更多：封面右上角玻璃圆钮，窗口态和页面态位置一致。
                if (!isRssArticle) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .graphicsLayer { translationY = statusTopPx * progress.value }
                            .padding(top = 18.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SheetRoundButton(Icons.Default.Download, "下载") {
                            // 在窗口内展开并弹下载框，不跳转旧详情页。
                            detailStarted = true
                            if (detailChapters.isNotEmpty()) {
                                showDownloadDialog = true
                            } else {
                                pendingDownload = true
                            }
                            expandTo(1f)
                        }
                        Box {
                            SheetRoundButton(Icons.Default.MoreVert, "更多") { showMoreMenu = true }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                            ) {
                                listOf("复制作品名称", "复制作品地址", "在浏览器中打开", "源登录")
                                    .forEachIndexed { which, label ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                showMoreMenu = false
                                                handleSheetMoreAction(context, book, which)
                                            },
                                        )
                                    }
                            }
                        }
                    }
                }

                // 作者作品页：同旧详情页的作者详情，覆盖整个窗口，返回先回到作品窗口。
                if (showAuthorProfile) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        ProfileDetailPage(
                            name = profileName,
                            works = authorWorks,
                            loading = authorWorksLoading,
                            error = authorWorksError,
                            onBack = { showAuthorProfile = false },
                            onRefresh = {
                                authorSearchStartedFor = profileName
                                detailVm.searchAuthorOtherWorks(profileName)
                            },
                            onOpenWork = { work ->
                                openDetailFromSheet(context, work)
                                onDismiss()
                            },
                            onSearch = { GlobalSearchActivity.start(context, profileName) },
                            onPageChange = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (showDownloadDialog) {
        DownloadRangeDialog(
            chapterCount = detailChapters.count { !it.isVolume },
            onDismiss = { showDownloadDialog = false },
            onConfirm = { start, end ->
                showDownloadDialog = false
                val loaded = detailBook
                val playable = detailChapters.filterNot { it.isVolume }
                if (loaded == null || loaded.isLocal || playable.isEmpty()) {
                    Toast.makeText(
                        context,
                        if (loaded?.isLocal == true) "本地作品不支持此下载方式" else "没有可下载的章节",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else if (start !in 1..playable.size || end !in 1..playable.size || start > end) {
                    Toast.makeText(context, "章节范围无效", Toast.LENGTH_SHORT).show()
                } else {
                    if (!detailVm.inBookshelf) loaded.addType(BookType.notShelf)
                    detailVm.saveBook(loaded) {
                        detailVm.saveChapterList {
                            CacheBook.start(
                                context, loaded,
                                playable[start - 1].index, playable[end - 1].index,
                            )
                            Toast.makeText(context, "已加入下载队列", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
        )
    }
}

private fun copySheetText(context: Context, label: String, value: String) {
    if (value.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
}

/** 文字长按复制；带 onClick 时点按执行原动作（标签/作者/章节），长按只复制不触发点按。 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.copyOnLongPress(
    context: Context,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
): Modifier = combinedClickable(
    onClick = { onClick?.invoke() },
    onLongClick = { copySheetText(context, label, value) },
)

@Composable
private fun SheetChipText(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .then(modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** 整个窗口的竖向拖动（初始阶段拦截，按钮点击不受影响，拖动时不触发点击）。
 * 必须挂在静止父层：挂在被平移的窗口上会因局部坐标反馈让 progress 来回跳（重影）。
 * 回调经 State 持有，pointerInput 不重启、手势中途不被移除。 */
private fun Modifier.verticalDragInitial(
    shouldHandle: androidx.compose.runtime.State<(Float) -> Boolean>,
    onStart: androidx.compose.runtime.State<() -> Unit>,
    onDrag: androidx.compose.runtime.State<(Float) -> Unit>,
    onEnd: androidx.compose.runtime.State<() -> Unit>,
): Modifier = pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent(PointerEventPass.Initial)
            val change = down.changes.firstOrNull() ?: continue
            if (!change.pressed) continue
            val handled = shouldHandle.value(change.position.y)
            var lastY = change.position.y
            var dragging = false
            var total = 0f
            if (handled) onStart.value()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val current = event.changes.firstOrNull() ?: break
                if (!current.pressed) {
                    if (dragging) onEnd.value()
                    break
                }
                if (!handled) continue
                val dy = current.position.y - lastY
                lastY = current.position.y
                total += dy
                if (!dragging && abs(total) > slop) dragging = true
                if (dragging) {
                    current.consume()
                    onDrag.value(dy)
                }
            }
        }
    }
}

@Composable
private fun SheetGlassButton(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = Color.Black.copy(alpha = 0.35f),
                spotColor = Color.Black.copy(alpha = 0.35f),
            )
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun SheetRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** 展开后升上来的详情内容：简介 / 分类与标签 / 章节，玻璃容器压在封面模糊上。 */
@Composable
private fun ExpandedDetailSections(
    book: SearchBook,
    detailBook: Book?,
    chapters: List<BookChapter>,
    error: String?,
    scrollEnabled: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenChapter: (BookChapter) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenPerson: (String) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (detailBook == null && error.isNullOrBlank()) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("正在加载详情…", color = Color.White.copy(alpha = 0.85f))
            }
        }
        if (!error.isNullOrBlank() && chapters.isEmpty()) {
            DetailGlassSection(title = "加载失败") {
                Text(
                    error,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.copyOnLongPress(context, "错误信息", error),
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onRetry) { Text("重试", color = Color.White) }
            }
        }

        val intro = detailBook?.getDisplayIntroPlainText()?.trim().orEmpty()
            .ifBlank { book.intro?.trim().orEmpty() }
        if (intro.isNotBlank()) {
            DetailGlassSection(title = "作品简介") {
                Text(
                    intro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.copyOnLongPress(context, "简介", intro),
                )
            }
        }

        val kind = detailBook?.kind ?: book.kind
        val actors = Regex("(?:演员|女优|Actor)[:：]\\s*([^|;；]+)", RegexOption.IGNORE_CASE)
            .find(kind.orEmpty())?.groupValues?.getOrNull(1).orEmpty()
            .split(',', '，', ';', '；')
            .map(String::trim).filter(String::isNotBlank).distinct()
        if (actors.isNotEmpty()) {
            DetailGlassSection(title = "演员") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actors.chunked(3).forEach { rowActors ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowActors.forEach { actor ->
                                SheetChipText(
                                    actor,
                                    Modifier.copyOnLongPress(
                                        context,
                                        "演员",
                                        actor,
                                        onClick = { onOpenPerson(actor) },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        val tags = kind.orEmpty().split(',', '，', ';', '；', '|')
            .map(String::trim)
            .filter {
                it.isNotBlank() &&
                    !it.matches(Regex("(?:演员|女优|Actor)[:：].*", RegexOption.IGNORE_CASE))
            }
            .distinct()
        if (tags.isNotEmpty()) {
            DetailGlassSection(title = "分类与标签") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.chunked(3).forEach { rowTags ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowTags.forEach { tag ->
                                SheetChipText(
                                    tag,
                                    Modifier.copyOnLongPress(
                                        context,
                                        "标签",
                                        tag,
                                        onClick = { onOpenTag(tag) },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        val isVideo = detailBook?.isVideo == true ||
            (book.type and BookType.video) != 0
        DetailGlassSection(
            title = if (isVideo) "选集与曲目" else "章节目录",
            actionText = if (chapters.isNotEmpty()) "全部 ›" else null,
            onAction = onOpenToc,
        ) {
            if (chapters.isEmpty()) {
                Text(
                    if (detailBook == null) "章节加载中…" else "暂无章节",
                    color = Color.White.copy(alpha = 0.75f),
                )
            } else {
                // 只露 10 条，容器内部滑动翻看全部章节。
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((minOf(chapters.size, 10) * 44).dp),
                ) {
                itemsIndexed(chapters) { index, chapter ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .copyOnLongPress(
                                context,
                                "章节名",
                                chapter.title,
                                onClick = { onOpenChapter(chapter) },
                            )
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (chapter.isVolume) "卷" else "%02d".format(index + 1),
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.width(36.dp),
                        )
                        Text(
                            text = chapter.title,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isVideo && !chapter.isVolume) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                }
                if (chapters.size > 10) {
                    Text(
                        "共 ${chapters.size} 章，在容器内滑动查看，点「全部」打开目录",
                        color = Color.White.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        val sourceRows = listOfNotNull(
            ("来源" to (detailBook?.originName ?: book.originName)).takeIf { it.second.isNotBlank() },
            ("作者" to (detailBook?.author ?: book.author)).takeIf { it.second.isNotBlank() },
            ("最新章节" to (detailBook?.latestChapterTitle ?: book.latestChapterTitle).orEmpty())
                .takeIf { it.second.isNotBlank() },
            ("章节数" to (detailBook?.totalChapterNum?.takeIf { it > 0 } ?: chapters.size).toString())
                .takeIf { it.second != "0" },
            ("字数" to (detailBook?.wordCount ?: book.wordCount).orEmpty())
                .takeIf { it.second.isNotBlank() },
            ("作品地址" to (detailBook?.bookUrl ?: book.bookUrl)).takeIf { it.second.isNotBlank() },
            ("目录地址" to (detailBook?.tocUrl ?: book.tocUrl))
                .takeIf { it.second.isNotBlank() && it.second != (detailBook?.bookUrl ?: book.bookUrl) },
            ("来源地址" to (detailBook?.origin ?: book.origin)).takeIf { it.second.isNotBlank() },
        )
        if (sourceRows.isNotEmpty()) {
            DetailGlassSection(title = "来源信息") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sourceRows.forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                label,
                                color = Color.White.copy(alpha = 0.6f),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.width(76.dp),
                            )
                            Text(
                                value,
                                color = Color.White.copy(alpha = 0.92f),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .copyOnLongPress(
                                        context,
                                        label,
                                        value,
                                        onClick = if (label == "作者") {
                                            { onOpenPerson(value) }
                                        } else {
                                            null
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailGlassSection(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (actionText != null && onAction != null) {
                Text(
                    actionText,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun DownloadRangeDialog(
    chapterCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    var start by remember { mutableStateOf("1") }
    var end by remember(chapterCount) { mutableStateOf(chapterCount.coerceAtLeast(1).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("下载章节") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("共 $chapterCount 个章节，输入要缓存的起止序号。")
                OutlinedTextField(
                    value = start,
                    onValueChange = { start = it.filter(Char::isDigit) },
                    label = { Text("起始章节序号") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = end,
                    onValueChange = { end = it.filter(Char::isDigit) },
                    label = { Text("结束章节序号") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(start.toIntOrNull() ?: 0, end.toIntOrNull() ?: 0) }) {
                Text("开始下载")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun readBookFromSheet(
    context: Context,
    vm: BookInfoViewModel,
    book: Book,
    chapters: List<BookChapter> = emptyList(),
) {
    if (book.isWebFile) {
        Toast.makeText(context, "该网络文件需要先完成下载或导入", Toast.LENGTH_SHORT).show()
        return
    }
    if (!vm.inBookshelf) book.addType(BookType.notShelf)
    vm.saveBook(book) {
        // saveBook 会用库中同一作品的旧进度覆盖 durChapter*，定位必须在保存后做：
        // 按当前 durChapterIndex 统一写卷内序号口径（与选章/目录页一致），
        // 否则播放器/阅读器拿到的 durVolumeIndex/chapterInVolumeIndex 是旧值。
        if (chapters.isNotEmpty()) {
            val current = chapters.firstOrNull { it.index == book.durChapterIndex }
            val target = when {
                current != null && !current.isVolume -> current
                current != null -> chapters
                    .drop(chapters.indexOf(current) + 1)
                    .firstOrNull { !it.isVolume }
                    ?: chapters.lastOrNull { !it.isVolume }
                else -> chapters.lastOrNull { !it.isVolume && it.index < book.durChapterIndex }
                    ?: chapters.firstOrNull { !it.isVolume }
            }
            if (target != null) {
                if (target.index != book.durChapterIndex) {
                    book.durChapterIndex = target.index
                    book.durChapterPos = 0
                }
                book.durChapterTitle = target.title
                val (volumeIndex, inVolumeIndex) = volumeIndicesOf(chapters, target)
                book.durVolumeIndex = volumeIndex
                book.chapterInVolumeIndex = inVolumeIndex
                book.save()
            }
        }
        vm.saveChapterList { openReaderFromSheet(context, vm, book) }
    }
}

private fun openChapterFromSheet(
    context: Context,
    vm: BookInfoViewModel,
    book: Book,
    chapters: List<BookChapter>,
    chapter: BookChapter,
) {
    if (book.isWebFile) {
        Toast.makeText(context, "该网络文件需要先完成下载或导入", Toast.LENGTH_SHORT).show()
        return
    }
    val target = if (chapter.isVolume) {
        val position = chapters.indexOfFirst { it.index == chapter.index }
        chapters.drop(position + 1).firstOrNull { !it.isVolume }
    } else {
        chapter
    }
    if (target == null) {
        Toast.makeText(context, "该卷下没有可打开的章节", Toast.LENGTH_SHORT).show()
        return
    }
    if (!vm.inBookshelf) book.addType(BookType.notShelf)
    val (volumeIndex, inVolumeIndex) = volumeIndicesOf(chapters, target)
    vm.saveBook(book) {
        vm.saveChapterList {
            // saveBook 会用库中旧进度覆盖 durChapter*，选章在保存后写入。
            applyChapterSelection(book, chapters, target.index, 0, volumeIndex, inVolumeIndex)
            book.save()
            openReaderFromSheet(context, vm, book)
        }
    }
}

private fun applyChapterSelection(
    book: Book,
    chapters: List<BookChapter>,
    chapterIndex: Int,
    chapterPos: Int,
    volumeIndex: Int,
    inVolumeIndex: Int,
) {
    book.durChapterIndex = chapterIndex
    book.durChapterPos = chapterPos
    chapters.firstOrNull { it.index == chapterIndex }?.let { book.durChapterTitle = it.title }
    book.durVolumeIndex = volumeIndex
    book.chapterInVolumeIndex = inVolumeIndex
}

/** 与目录页 ChapterListFragment.openChapter 相同的卷内序号口径。 */
private fun volumeIndicesOf(chapters: List<BookChapter>, chapter: BookChapter): Pair<Int, Int> {
    val volumes = chapters.filter { it.isVolume }
    val chapterPosition = chapters.indexOfFirst { it.index == chapter.index }
    if (volumes.isEmpty() || chapterPosition < 0) return 0 to chapter.index
    for ((index, volume) in volumes.withIndex()) {
        val volumePosition = chapters.indexOfFirst { it.isVolume && it.index == volume.index }
        if (volumePosition < 0 || volumePosition > chapterPosition) continue
        val nextVolumePosition = volumes.getOrNull(index + 1)
            ?.let { next -> chapters.indexOfFirst { it.isVolume && it.index == next.index } }
            ?.takeIf { it > volumePosition }
            ?: chapters.size
        if (chapterPosition < nextVolumePosition) {
            val inVolume = chapters
                .subList(volumePosition + 1, chapterPosition + 1)
                .count { !it.isVolume } - 1
            return index to inVolume.coerceAtLeast(0)
        }
    }
    return 0 to 0
}

private fun openReaderFromSheet(context: Context, vm: BookInfoViewModel, book: Book) {
    if (!book.isVideo) {
        launchReaderFromSheet(context, vm, book)
        return
    }
    // 可播放目录校验要查库：移 IO 执行，结果回主线程再提示/跳转，不堵主线程。
    CoroutineScope(Dispatchers.IO).launch {
        val hasPlayableChapter = appDb.bookChapterDao.getChapterList(book.bookUrl)
            .any { !it.isVolume && it.url.isNotBlank() }
        withContext(Dispatchers.Main) {
            if (!hasPlayableChapter) {
                Toast.makeText(
                    context, "该作品没有可播放目录章节，无法进入播放页", Toast.LENGTH_SHORT,
                ).show()
            } else {
                launchReaderFromSheet(context, vm, book)
            }
        }
    }
}

private fun launchReaderFromSheet(context: Context, vm: BookInfoViewModel, book: Book) {
    val target = when {
        book.isAudio -> Intent(context, AudioPlayActivity::class.java)
        book.isVideo -> Intent(context, VideoPlayerActivity::class.java)
        !book.isLocal && book.isImage && AppConfig.showMangaUi ->
            Intent(context, ReadMangaActivity::class.java)
        else -> Intent(context, ReadBookActivity::class.java)
    }.putExtra("bookUrl", book.bookUrl)
        .putExtra("inBookshelf", vm.inBookshelf)
    context.startActivity(target)
}

/** 窗口「开始播放/阅读」默认入口（未展开时）：进详情加载后自动开始。 */
fun startBookFromSheet(context: Context, book: SearchBook) {
    openDetailFromSheet(context, book, autoAction = "start")
}

fun openDetailFromSheet(context: Context, book: SearchBook, autoAction: String? = null) {
    context.startActivity(
        Intent(context, NewBookDetailActivity::class.java).apply {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            putExtra("coverUrl", book.coverUrl)
            putExtra("type", book.type)
            putExtra("tocUrl", book.tocUrl)
            putExtra("variable", book.variable)
            putExtra("kind", book.kind)
            putExtra("intro", book.intro)
            putExtra("latestChapterTitle", book.latestChapterTitle)
            putExtra("originName", book.originName)
            putExtra("wordCount", book.wordCount)
            putExtra("expandFromSheet", true)
            autoAction?.let { putExtra("autoAction", it) }
        },
    )
}

private fun handleSheetMoreAction(context: Context, book: SearchBook, which: Int) {
    when (which) {
        0, 1 -> {
            val label = if (which == 0) "作品名称" else "作品地址"
            val value = if (which == 0) book.name else book.bookUrl
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
        }
        2 -> runCatching {
            context.startActivity(
                Intent(context, WebViewActivity::class.java).apply {
                    putExtra("url", book.bookUrl)
                    putExtra("title", book.name)
                },
            )
        }.onFailure { Toast.makeText(context, "无法打开作品地址", Toast.LENGTH_SHORT).show() }
        3 -> {
            val source = appDb.bookSourceDao.getBookSource(book.origin)
            if (source == null || (source.loginUrl.isNullOrBlank() && source.loginUi.isNullOrBlank())) {
                Toast.makeText(context, "该源没有登录功能", Toast.LENGTH_SHORT).show()
            } else {
                context.startActivity(
                    Intent(context, SourceLoginActivity::class.java).apply {
                        putExtra("key", book.origin)
                        putExtra("type", "bookSource")
                        putExtra("bookUrl", book.bookUrl)
                    },
                )
            }
        }
    }
}
