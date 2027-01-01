package io.legado.app.ui.video

import android.annotation.SuppressLint
import android.content.Intent
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.textclassifier.TextClassifier
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.AppLog
import io.legado.app.constant.BookType
import io.legado.app.constant.EventBus
import io.legado.app.constant.SourceType
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.RssSource
import io.legado.app.databinding.ActivityVideoPlayerBinding
import io.legado.app.help.GlideImageGetter
import io.legado.app.help.TextViewTagHandler
import io.legado.app.help.WebCacheManager
import io.legado.app.help.book.addType
import io.legado.app.help.book.CacheManifestHelper
import io.legado.app.help.book.removeType
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.video.player.VideoPlayer
import io.legado.app.service.VideoPlayService
import io.legado.app.ui.video.player.VideoQualityOption
import io.legado.app.help.webView.PooledWebView
import io.legado.app.help.webView.Scope
import io.legado.app.help.webView.WebJsExtensions
import io.legado.app.help.webView.WebJsExtensions.Companion.buildUseWebInjection
import io.legado.app.help.webView.WebJsExtensions.Companion.nameCache
import io.legado.app.help.webView.WebJsExtensions.Companion.nameJava
import io.legado.app.help.webView.WebJsExtensions.Companion.nameSource
import io.legado.app.help.webView.WebJsExtensions.Companion.wrapUseWebHtml
import io.legado.app.help.webView.WebViewPool
import io.legado.app.help.webView.WebViewPool.installInlineContentRefitOnTouch
import io.legado.app.help.webView.WebViewPool.prepareForInlineContent
import io.legado.app.help.webView.WebViewPool.scheduleInlineContentFit
import io.legado.app.lib.dialogs.alert
import io.legado.app.model.CacheBook
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.model.VideoPlay
import io.legado.app.model.webBook.WebBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.ui.about.AppLogDialog
import io.legado.app.model.SourceCallBack
import io.legado.app.ui.association.OnLineImportActivity
import io.legado.app.ui.book.source.edit.BookSourceEditActivity
import io.legado.app.ui.book.info.BookInfoActivity
import io.legado.app.ui.book.toc.TocActivityResult
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.ui.rss.favorites.RssFavoritesDialog
import io.legado.app.ui.rss.source.edit.RssSourceEditActivity
import io.legado.app.ui.video.config.SettingsDialog
import io.legado.app.ui.widget.components.BookBottomSheet
import io.legado.app.ui.widget.topBarContentColor
import io.legado.app.ui.widget.dialog.PhotoDialog
import io.legado.app.ui.widget.text.ScrollTextView
import io.legado.app.utils.StartActivityContract
import io.legado.app.utils.dpToPx
import io.legado.app.utils.gone
import io.legado.app.utils.invisible
import io.legado.app.utils.longSnackbar
import io.legado.app.utils.observeEvent
import io.legado.app.utils.observeEventSticky
import io.legado.app.utils.openUrl
import io.legado.app.utils.sendToClip
import io.legado.app.utils.setHtml
import io.legado.app.utils.setMarkdown
import io.legado.app.utils.setTintMutate
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi
import io.legado.app.utils.toggleSystemBar
import io.legado.app.utils.viewbindingdelegate.viewBinding
import io.legado.app.utils.visible
import io.legado.app.help.InnerBrowserLinkResolver
import java.lang.ref.WeakReference
import io.legado.app.ui.theme.LegadoTheme
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.glide.GlideImagesPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoPlayerActivity :
    VMBaseActivity<ActivityVideoPlayerBinding, VideoPlayerViewModel>(),
    SettingsDialog.CallBack,
    RssFavoritesDialog.Callback {

    companion object {
        @Volatile
        private var currentInstance: WeakReference<VideoPlayerActivity>? = null
    }
    override val binding by viewBinding(ActivityVideoPlayerBinding::inflate)
    override val viewModel by viewModels<VideoPlayerViewModel>()
    private val playerView: VideoPlayer by lazy { binding.playerView }
    private var starMenuItem: MenuItem? = null
    private var initIntroView = false
    private val introTextView by lazy {
        initIntroView = true
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.view_book_intro, binding.tvIntroContainer, false) as ScrollTextView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            view.revealOnFocusHint = false
        }
        view
    }
    private var pooledWebView: PooledWebView? = null
    private val imgAvailableWidth by lazy {
        val textView = introTextView
        textView.width - textView.paddingLeft - textView.paddingRight - 8.dpToPx()
    }
    private var initGetter = false
    private val glideImageGetter by lazy {
        initGetter = true
        GlideImageGetter(
            this,
            introTextView,
            lifecycle,
            imgAvailableWidth,
            VideoPlay.source?.getKey(),
        )
    }

    private val textViewTagHandler by lazy {
        TextViewTagHandler(object : TextViewTagHandler.OnButtonClickListener {
            override fun onButtonClick(name: String, click: String) {
                viewModel.onButtonClick(this@VideoPlayerActivity, "info button $name", click)
            }
        })
    }
    private var isNew = true
    private var isStartingNew = false
    private var videoPlaylistId: String? = null
    private var videoPlaylist: List<SearchBook> = emptyList()
    private var currentPlaylistIndex = -1
    private var isPreparingPlaylistItem = false
    private var isPreparingInPlayer = false
    private var prepareInPlayerJob: kotlinx.coroutines.Job? = null
    /** 已为当前列表长度请求过加载更多，避免滑到末尾时重复触发来源页加载。 */
    private var playlistLoadMoreRequestedForSize = -1
    /** keepAsTemporary 异步收尾中，拦截重复 finish() 造成重复保存/重复回调。 */
    private var isKeepingTemporary = false
    private var isRefreshingVideoToc by mutableStateOf(false)
    private var showPlaylistBookSheet by mutableStateOf(false)
    private var selectedPlaylistBook by mutableStateOf<SearchBook?>(null)
    private var playlistBookShelfState by mutableStateOf(BookShelfState.NOT_IN_SHELF)
    private var isFullScreen = false
    /** 屏幕方向变化与 GSY 全屏克隆切换期间，禁止配置回调重复进入/退出全屏。 */
    private var fullscreenTransitionInProgress = false
    private var fullscreenTransitionRunnable: Runnable? = null
    private var orientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    private var menuCustomBtn: MenuItem? = null

    // 标记当前实例正被新实例替换，跳过 finish 弹窗和 onDestroy 中的 saveRead
    private var isFinishingDueToReplacement = false
    /** 当前播放器媒体已交给 VideoPlayService，Activity 销毁时不得释放共享媒体。 */
    private var isPlayerTransferredToService = false

    private val bookSourceEditResult =
        registerForActivityResult(StartActivityContract(BookSourceEditActivity::class.java)) {
            if (it.resultCode == RESULT_OK) {
                viewModel.upSource {
                    menuCustomBtn?.isVisible = (VideoPlay.source as? BookSource)?.customButton == true
                }
            }
        }
    private val rssSourceEditResult =
        registerForActivityResult(StartActivityContract(RssSourceEditActivity::class.java)) {
            if (it.resultCode == RESULT_OK) {
                viewModel.upSource()
            }
        }
    private val tocActivityResult = registerForActivityResult(TocActivityResult()) {
        it?.let {
            if (it.size >= 5 && it[2] as? Boolean == true) {
                val durChapterPos = (it[1] as? Int ?: 0).coerceAtLeast(0)
                VideoPlay.durVolumeIndex = (it[3] as? Int ?: 0).coerceAtLeast(0)
                VideoPlay.upEpisodes()
                // 目录可能已刷新，回传索引先钳制到当前分集范围再保存/播放，
                // 避免把越界索引写进阅读进度。
                val episodeCount = VideoPlay.episodes.orEmpty().size
                VideoPlay.chapterInVolumeIndex = (it[4] as? Int ?: 0)
                    .coerceIn(0, (episodeCount - 1).coerceAtLeast(0))
                VideoPlay.saveRead(durChapterPos)
                if (VideoPlay.episodes.isNullOrEmpty()) {
                    binding.chapters.visibility = View.GONE
                } else {
                    binding.chapters.visibility = View.VISIBLE
                    val adapter = binding.chapters.adapter as? ChapterAdapter
                    adapter?.updateData(VideoPlay.episodes)
                }
                upView()
                VideoPlay.startPlay(playerView, forcePlay = true)
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        // 改用 standard 启动模式后，新实例创建时自动 finish 旧实例，
        // 避免返回栈中出现多个 VideoPlayerActivity
        currentInstance?.get()?.let { old ->
            old.isFinishingDueToReplacement = true
            old.finish()
        }
        currentInstance = WeakReference(this)
        playerView.enlargeImageRes = R.drawable.ic_fullscreen
        videoPlaylistId = intent.getStringExtra("videoPlaylistId")
        videoPlaylist = VideoPlay.getVideoPlaylist(videoPlaylistId)
        val initialBookUrl = intent.getStringExtra("bookUrl")
        val initialOrigin = intent.getStringExtra("sourceKey")
        // 同一 bookUrl 可能来自不同书源，必须连 origin 一起匹配，否则列表高亮/续播串作品。
        val matchedPlaylistIndex = videoPlaylist.indexOfFirst {
            it.bookUrl == initialBookUrl &&
                (initialOrigin.isNullOrBlank() || it.origin == initialOrigin)
        }
        currentPlaylistIndex = if (matchedPlaylistIndex >= 0) {
            matchedPlaylistIndex
        } else {
            VideoPlay.getVideoPlaylistIndex(videoPlaylistId)
        }
        isNew = intent.getBooleanExtra("isNew", true)
        if (isNew) {
            startNewSession()
        } else {
            VideoPlay.clonePlayState(playerView)
            playerView.setSurfaceToPlay()
            playerView.startAfterPrepared()
            binding.titleBar.title = VideoPlay.videoTitle
        }
        setupPlayerView()
        // 普通直链周期保存续播位置到 CacheManager：进程被杀时最多丢最近一段进度。
        lifecycleScope.launch {
            while (isActive) {
                delay(10_000L)
                if (VideoPlay.singleUrl && VideoPlay.book == null &&
                    VideoPlay.rssStar == null && VideoPlay.rssRecord == null
                ) {
                    VideoPlay.saveRead()
                }
            }
        }
        // 切集统一从普通播放器根实例发起；VideoPlay 会在主线程解析当前 GSY 活动实例。
        VideoPlay.onVideoCompleted = { currentPlayer -> handleVideoCompleted(currentPlayer) }
        playerView.onPlaylistSwipe =
            if (VideoPlay.book != null || videoPlaylist.isNotEmpty()) {
                { offset, currentPlayer -> switchPlaylistOrEpisode(offset, activePlayer = currentPlayer) }
            } else {
                null
            }
        initView()
        // 静音播放视频toast提示
        if (VideoPlay.mutePlay) {
            toastOnUi(R.string.mute_play_enabled)
        }
        upView()
        onBackPressedDispatcher.addCallback(this) {
            if (isFullScreen) {
                toggleFullScreen()
                return@addCallback
            }
            finish()
        }
    }

    /** Activity 始终持有唯一播放器实例。 */
    fun getActiveVideoPlayer(): VideoPlayer = playerView

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // CLEAR_TOP 复用已有 Activity 时 onActivityCreated 不会再跑，播放器仍由本实例持有。
        isPlayerTransferredToService = false
        playerView.needDestroy = true
    }

    /**
     * 初始化新的播放会话：停止旧播放、重置状态、加载新书源数据、开始播放。
     */
    private fun startNewSession(
        inPlaceSwitch: Boolean = false,
        forcePlay: Boolean = false,
        activePlayer: VideoPlayer = playerView,
    ) {
        // 标记新会话启动，跳过 onResume 恢复旧视频
        isStartingNew = true
        // 停止上一次的播放并释放媒体，防止 onResume 时旧视频被恢复
        VideoPlay.stopLoading()
        VideoPlay.stopPlayback()
        // 重置可能残留的上一次播放状态，防止旧链接/标题泄漏到新会话
        VideoPlay.singleUrl = false
        VideoPlay.videoUrl = null
        VideoPlay.videoTitle = null
        intent.getStringExtra("videoUrl")?.let {
            VideoPlay.videoUrl = it
            VideoPlay.singleUrl = true
        }
        // 新会话由本 Activity 持有播放器，不沿用上次转交标记。
        isPlayerTransferredToService = false
        playerView.needDestroy = true
        intent.getStringExtra("videoTitle")?.let {
            binding.titleBar.title = it
            VideoPlay.videoTitle = it
        }
        val sourceKey = intent.getStringExtra("sourceKey")
        val sourceType = intent.getIntExtra("sourceType", 0)
        val bookUrl = intent.getStringExtra("bookUrl")
        val record = intent.getStringExtra("record")
        VideoPlay.inBookshelf = intent.getBooleanExtra("inBookshelf", true)
        val sourceReady = VideoPlay.initSource(sourceKey, sourceType, bookUrl, record)
        if (!sourceReady) {
            finish()
            return
        }
        // 播放器缓存预热与 prepare/正文解析并行，不阻塞起播。
        VideoPlay.book?.let { warmBook ->
            lifecycleScope.launch(IO) { ExoPlayerHelper.warmUpVideoCache(warmBook) }
        }
        // 点击立即跳页：目录无可播放章节时页内异步 prepare（详情+目录落库），
        // 期间显示 loading，完成刷新选集再 startPlay 触发正文规则；
        // 目录已有走原快路径。书架播放列表注册也在页内 IO 完成。
        if (intent.getBooleanExtra("registerShelfPlaylist", false)) {
            intent.removeExtra("registerShelfPlaylist")
            val shelfBook = VideoPlay.book
            if (shelfBook != null) {
                lifecycleScope.launch(IO) {
                    val id = runCatching { VideoPlay.registerShelfPlaylist(shelfBook) }.getOrNull()
                    withContext(Main) {
                        if (id != null && !isFinishing && !isDestroyed) {
                            videoPlaylistId = id
                            intent.putExtra("videoPlaylistId", id)
                            videoPlaylist = VideoPlay.getVideoPlaylist(id)
                            currentPlaylistIndex = VideoPlay.getVideoPlaylistIndex(id)
                            renderInfoPanel()
                        }
                    }
                }
            }
        }
        val needPrepare = intent.getBooleanExtra("prepareInPlayer", false) &&
            VideoPlay.book != null && !VideoPlay.singleUrl &&
            VideoPlay.toc.orEmpty().none { !it.isVolume && it.url.isNotBlank() }
        if (needPrepare) {
            prepareInPlayer(activePlayer, forcePlay)
        } else {
        // 普通直链续播位置由 VideoPlay.startPlay 从 CacheManager 读取，不再走 intent 传递。
        VideoPlay.startPlay(
            activePlayer,
            forcePlay = forcePlay,
        )
        }
        // 启动时不 saveRead()：播放位置尚未就绪，此时保存会以 0/旧位置写回
        // durChapterPos 清掉续播。进度由 onDestroy、播完停止、切集显式 saveRead(0)
        // 等时机保存；VideoPlay.saveRead 对非显式 0 另有 guard 兜底。
        // Activity 已经处于 resumed 状态时不会再触发一次 onResume，不能留下待清除标记。
        if (inPlaceSwitch) {
            isStartingNew = false
            VideoPlay.markReadStart()
        }
    }

    /**
     * 页内准备：详情+目录落库后刷新选集再起播。
     * 失败页内 toast，面板「刷新目录」可重试（refreshVideoToc 成功后补起播）；
     * 退出时 lifecycleScope 取消请求。prepare 期间拦截播放列表切换防串作品。
     */
    private fun prepareInPlayer(activePlayer: VideoPlayer, forcePlay: Boolean) {
        if (isPreparingInPlayer) return
        val book = VideoPlay.book ?: return
        isPreparingInPlayer = true
        isPreparingPlaylistItem = true
        isRefreshingVideoToc = true
        playerView.showOverlayTip("正在获取目录…")
        val targetUrl = book.bookUrl
        val targetOrigin = book.origin
        prepareInPlayerJob = lifecycleScope.launch(IO) {
            try {
                val item = videoPlaylist.firstOrNull {
                    it.bookUrl == targetUrl && it.origin == targetOrigin
                }
                val (prepared, inShelf) = if (item != null) {
                    VideoPlay.prepareSearchBookForPlayback(item)
                } else {
                    VideoPlay.prepareBookForPlayback(book) to true
                }
                withContext(Main) {
                    if (isFinishing || isDestroyed) return@withContext
                    // 准备期间作品已被切走则不抢画面。
                    if (VideoPlay.book?.bookUrl != targetUrl &&
                        VideoPlay.book?.bookUrl != prepared.bookUrl
                    ) return@withContext
                    VideoPlay.inBookshelf = inShelf
                    intent.putExtra("inBookshelf", inShelf)
                    intent.putExtra("bookUrl", prepared.bookUrl)
                    intent.putExtra("sourceKey", prepared.origin)
                    intent.removeExtra("prepareInPlayer")
                    if (!VideoPlay.initSource(prepared.origin, SourceType.book, prepared.bookUrl, null)) {
                        return@withContext
                    }
                    val newBook = VideoPlay.book ?: return@withContext
                    binding.titleBar.title = newBook.name
                    binding.data.visible()
                    binding.infoPanelHost.visible()
                    binding.tvIntroTitle.visible()
                    binding.scrollViewR.visible()
                    showBook(newBook)
                    binding.tvName.gone()
                    binding.tvAuthor.gone()
                    binding.playActions.gone()
                    binding.chaptersContainer.gone()
                    renderInfoPanel()
                    upView()
                    invalidateOptionsMenu()
                    playerView.showOverlayTip(null)
                    VideoPlay.startPlay(activePlayer, forcePlay = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                withContext(Main) {
                    if (!isFinishing && !isDestroyed) {
                        playerView.showOverlayTip(null)
                        val message = e.localizedMessage.orEmpty()
                        toastOnUi(
                            if (message.contains("没有可播放目录章节")) {
                                "该作品没有可播放目录章节，可点「刷新目录」重试或返回"
                            } else {
                                "获取目录失败：${message.ifBlank { "未知错误" }}，可点「刷新目录」重试"
                            }
                        )
                        renderInfoPanel()
                    }
                }
            } finally {
                withContext(Main) {
                    isPreparingInPlayer = false
                    isPreparingPlaylistItem = false
                    isRefreshingVideoToc = false
                    renderInfoPanel()
                }
            }
        }
    }

    private fun initView() {
        viewModel.upStarMenuData.observe(this) { upStarMenu() }
        // 根布局不设实色底：透出 BaseActivity 的主题背景/渐变/背景图，换主题即生效
        binding.btnQuality.setOnClickListener { showVideoQualityDialog() }
        binding.btnSpeed.setOnClickListener { playerView.showSpeedDialog() }
        binding.btnTimer.setOnClickListener { showSleepTimerDialog() }
        binding.btnPortrait.setOnClickListener { enterPortraitFullscreen() }
        binding.btnFloat.setOnClickListener { startFloatingWindow() }
        // 快捷跳转只依赖"当前播放会话 + 开关"，和有没有书籍详情无关：
        // 订阅源视频、java.openVideoPlayer 直链、书籍信息取不到（详情区为空）时同样要显示，
        // 所以必须在 book 判空之前装配，避免这些入口直接 return 掉
        updateQuickJumpButtonsState()
        val book = VideoPlay.book
        if (book == null) {
            // 没有书籍详情时仍保留播放器快捷跳转区域，其余详情内容隐藏。
            binding.data.visible()
            binding.ivCover.gone()
            binding.tvName.gone()
            binding.tvAuthor.gone()
            binding.playActions.gone()
            binding.chaptersContainer.gone()
            binding.infoPanelHost.gone()
            binding.tvIntroTitle.gone()
            binding.scrollViewR.gone()
            return
        }
        showBook(book)
        if (VideoPlay.episodes.isNullOrEmpty()) {
            binding.chapters.gone()
        } else {
            binding.chapters.visible()
            showToc(VideoPlay.episodes!!)
        }
        if (VideoPlay.volumes.isEmpty()) {
            binding.volumes.gone()
        } else {
            binding.volumes.visible()
            showVolumes(VideoPlay.volumes)
        }

        // 详情区采用移植版的紧凑排版；弹窗和播放操作仍走 Max 原有实现。
        binding.tvName.gone()
        binding.tvAuthor.gone()
        binding.playActions.gone()
        binding.chaptersContainer.gone()
        renderInfoPanel()
    }

    private fun renderInfoPanel() {
        val book = VideoPlay.book ?: run {
            binding.infoPanelHost.gone()
            return
        }
        binding.infoPanelHost.visible()
        binding.infoPanelHost.setContent {
            LegadoTheme {
                Box {
                    VideoInfoPanel(
                        title = book.name,
                        author = book.getRealAuthor(),
                        volumes = VideoPlay.volumes.toList(),
                        episodes = VideoPlay.episodes.orEmpty().toList(),
                        currentVolume = VideoPlay.durVolumeIndex,
                        currentEpisode = VideoPlay.chapterInVolumeIndex,
                        qualityLabel = currentVideoQualityLabel(),
                        speedLabel = playerView.currentSpeedLabel(),
                        timerLabel = currentSleepTimerLabel(),
                        onQuality = { showVideoQualityDialog() },
                        onSpeed = { playerView.showSpeedDialog { renderInfoPanel() } },
                        onPortrait = { enterPortraitFullscreen() },
                        onLandscapeFullscreen = { enterLandscapeFullscreen() },
                        onTimer = { showSleepTimerDialog() },
                        onVolume = { index -> selectEpisodeFromInfoPanel(index, 0) },
                        onEpisode = { index ->
                            selectEpisodeFromInfoPanel(VideoPlay.durVolumeIndex, index)
                        },
                        onAllEpisodes = {
                            VideoPlay.book?.bookUrl?.let { tocActivityResult.launch(it) }
                        },
                        onRefreshToc = { refreshVideoToc() },
                        isRefreshingToc = isRefreshingVideoToc,
                        playlist = videoPlaylist,
                        currentPlaylistIndex = currentPlaylistIndex,
                        onPlaylistClick = { index -> selectPlaylistItem(index) },
                        onPlaylistLongClick = { item ->
                            selectedPlaylistBook = item
                            playlistBookShelfState = BookshelfMatcher.getState(
                                item.name, item.author, item.bookUrl
                            )
                            showPlaylistBookSheet = true
                        }
                    )
                    BookBottomSheet(
                        show = showPlaylistBookSheet,
                        book = selectedPlaylistBook,
                        shelfState = playlistBookShelfState,
                        onDismiss = { showPlaylistBookSheet = false },
                        onAddToShelf = { item ->
                            viewModel.addToBookshelf(item) {
                                if (videoPlaylist.getOrNull(currentPlaylistIndex)?.bookUrl == item.bookUrl) {
                                    VideoPlay.inBookshelf = true
                                    VideoPlay.book?.removeType(BookType.notShelf)
                                    VideoPlay.book?.save()
                                }
                                playlistBookShelfState = BookShelfState.IN_SHELF
                            }
                        },
                        onShowInfo = { item ->
                            startActivity<BookInfoActivity> {
                                putExtra("name", item.name)
                                putExtra("author", item.author)
                                putExtra("bookUrl", item.bookUrl)
                                putExtra("origin", item.origin)
                                videoPlaylistId?.let { putExtra("videoPlaylistId", it) }
                            }
                        }
                    )
                }
            }
        }
    }

    /** 重新获取当前视频书源目录，并尽量恢复当前播放章节。 */
    private fun refreshVideoToc() {
        val book = VideoPlay.book ?: return
        val source = VideoPlay.source as? BookSource ?: run {
            toastOnUi("当前内容不支持刷新书源目录")
            return
        }
        if (isRefreshingVideoToc) return
        isRefreshingVideoToc = true
        renderInfoPanel()
        lifecycleScope.launch(IO) {
            try {
                val oldChapter = VideoPlay.chapter ?: VideoPlay.episodes?.getOrNull(VideoPlay.chapterInVolumeIndex)
                val oldStableIds = appDb.bookChapterDao.getChapterList(book.bookUrl).associate { it.url to it.stableId }
                val detailBook = try { WebBook.getBookInfoAwait(source, book) }
                    catch (e: CancellationException) { throw e } catch (_: Throwable) { book }
                val loaded = mutableListOf<BookChapter>()
                WebBook.getChapterListFlow(source, detailBook, runPerJs = true, isFromBookInfo = true)
                    .collect { partial ->
                        // 分页目录可能连续发射；保留章节数最多的一份，
                        // 避免末尾不完整发射覆盖已解析目录并被写回数据库。
                        if (partial.chapters.size >= loaded.size) {
                            loaded.clear()
                            loaded.addAll(partial.chapters)
                        }
                    }
                if (loaded.isEmpty()) throw IllegalStateException("获取到的目录为空")
                loaded.forEach { chapter -> oldStableIds[chapter.url]?.let { chapter.stableId = it } }
                appDb.bookChapterDao.delByBook(book.bookUrl)
                appDb.bookChapterDao.insert(*loaded.toTypedArray())
                withContext(Main) {
                    VideoPlay.toc = loaded
                    VideoPlay.volumes.clear()
                    loaded.filter { it.isVolume }.forEach { VideoPlay.volumes.add(it) }
                    val oldUrl = oldChapter?.url.orEmpty()
                    val oldTitle = oldChapter?.title.orEmpty()
                    val oldStableId = oldChapter?.stableId ?: 0L
                    val target = loaded.indexOfFirst { oldStableId > 0L && it.stableId == oldStableId }
                        .takeIf { it >= 0 }
                        ?: loaded.indexOfFirst {
                            (oldUrl.isNotBlank() && it.url == oldUrl) || (oldTitle.isNotBlank() && it.title == oldTitle)
                        }.let { if (it >= 0) it else 0 }
                    if (VideoPlay.volumes.isEmpty()) {
                        VideoPlay.durVolumeIndex = 0
                        VideoPlay.chapterInVolumeIndex = target.coerceIn(0, loaded.lastIndex)
                    } else {
                        val volume = VideoPlay.volumes.lastOrNull { it.index < target } ?: VideoPlay.volumes.first()
                        VideoPlay.durVolumeIndex = VideoPlay.volumes.indexOf(volume).coerceAtLeast(0)
                        val end = VideoPlay.volumes.getOrNull(VideoPlay.durVolumeIndex + 1)?.index ?: loaded.size
                        VideoPlay.chapterInVolumeIndex = (target - volume.index - 1).coerceIn(0, (end - volume.index - 2).coerceAtLeast(0))
                    }
                    VideoPlay.upEpisodes()
                    VideoPlay.chapter = VideoPlay.episodes?.getOrNull(VideoPlay.chapterInVolumeIndex)
                    renderInfoPanel()
                    upView()
                    toastOnUi("目录已刷新，共 ${loaded.size} 项")
                    // 页内 prepare 失败后靠刷新目录重试：尚未起播则补起播触发正文。
                    if (!VideoPlay.isPlaybackLoading &&
                        playerView.getCurrentPlayer().currentState == 0 &&
                        VideoPlay.episodes?.any { it.url.isNotBlank() } == true
                    ) {
                        VideoPlay.startPlay(playerView, forcePlay = true)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { withContext(Main) { toastOnUi("刷新目录失败：${e.localizedMessage ?: "未知错误"}") } }
            finally { withContext(Main) { isRefreshingVideoToc = false; renderInfoPanel() } }
        }
    }

    /** 横屏以底部横向封面卡片展示列表，播放进度栏保持可见。 */
    fun showVideoPlaylistDialog() {
        refreshVideoPlaylist()
        if (videoPlaylist.isEmpty()) {
            toastOnUi("当前没有可切换的列表作品")
            return
        }
        val dialog = io.legado.app.ui.video.player.ChoiceEpisodeDialog(this)
        dialog.initVideoList(
            videoPlaylist,
            object : io.legado.app.ui.video.player.ChoiceEpisodeDialog.OnListItemClickListener {
                override fun onItemClick(position: Int) {
                    selectPlaylistItem(position)
                }

                override fun finishDialog() = Unit
            },
            currentPlaylistIndex,
            "列表选集",
            horizontal = true,
        )
        // 列表打开期间收起整条底部控制栏，卡片弹窗贴近屏幕底边；
        // 弹窗关闭（包括点选作品）后恢复原来的显隐状态。
        val bottomBar = playerView.findViewById<View>(R.id.layout_bottom)
        val bottomProgress = playerView.findViewById<View>(R.id.bottom_progressbar)
        val oldBarVisibility = bottomBar?.visibility
        val oldProgressVisibility = bottomProgress?.visibility
        bottomBar?.visibility = View.GONE
        bottomProgress?.visibility = View.GONE
        dialog.setOnDismissListener {
            oldBarVisibility?.let { visibility -> bottomBar?.visibility = visibility }
            oldProgressVisibility?.let { visibility -> bottomProgress?.visibility = visibility }
        }
        dialog.show()
    }

    fun refreshVideoQualityInfo() {
        renderInfoPanel()
    }

    private fun selectEpisodeFromInfoPanel(volumeIndex: Int, episodeIndex: Int) {
        if (VideoPlay.volumes.isNotEmpty()) {
            VideoPlay.durVolumeIndex = volumeIndex.coerceIn(VideoPlay.volumes.indices)
            VideoPlay.upEpisodes()
        }
        // 目录刷新后 UI 索引可能过期，先钳制再保存，避免越界索引落库。
        val episodeCount = VideoPlay.episodes.orEmpty().size
        VideoPlay.chapterInVolumeIndex = episodeIndex
            .coerceIn(0, (episodeCount - 1).coerceAtLeast(0))
        VideoPlay.saveRead(0)
        VideoPlay.startPlay(playerView, forcePlay = true)
        renderInfoPanel()
        upView()
    }

    /**
     * 来源页加载更多后会把新作品合并进 VideoPlay 的列表（新 List 实例），
     * Activity 持有的快照不会自动更新，切集/打开列表前先同步一次。
     */
    private fun refreshVideoPlaylist() {
        val latest = VideoPlay.getVideoPlaylist(videoPlaylistId)
        if (latest.isNotEmpty() && latest !== videoPlaylist) {
            videoPlaylist = latest
            if (currentPlaylistIndex !in videoPlaylist.indices) {
                val currentBook = VideoPlay.book
                val matched = videoPlaylist.indexOfFirst {
                    currentBook != null && it.bookUrl == currentBook.bookUrl &&
                        it.origin == currentBook.origin
                }
                if (matched >= 0) currentPlaylistIndex = matched
            }
        }
    }

    private fun selectPlaylistItem(
        index: Int,
        forcePlay: Boolean = true,
        activePlayer: VideoPlayer = playerView,
    ) {
        if (isPreparingPlaylistItem) return
        refreshVideoPlaylist()
        val item = videoPlaylist.getOrNull(index) ?: return
        if (index == currentPlaylistIndex) {
            renderInfoPanel()
            return
        }

        val source = appDb.bookSourceDao.getBookSource(item.origin)
        if (source == null) {
            toastOnUi("找不到视频书源，无法加载目录")
            return
        }
        val existingBook = appDb.bookDao.getBook(item.bookUrl)
            ?.takeIf { it.origin == item.origin }
        val inBookshelf = existingBook != null &&
            (existingBook.type and BookType.notShelf) == 0
        val targetBook = existingBook ?: item.toBook()
        targetBook.origin = item.origin
        targetBook.type = targetBook.type or BookType.video
        val cachedChapters = appDb.bookChapterDao.getChapterList(item.bookUrl)
        if (cachedChapters.any { !it.isVolume && it.url.isNotBlank() }) {
            if (existingBook == null) {
                targetBook.addType(BookType.notShelf)
                targetBook.save()
            }
            switchToPlaylistBook(targetBook, index, inBookshelf, forcePlay, activePlayer)
            return
        }

        // 目录未缓存时先在后台准备书籍和目录；准备完成前旧视频继续播放。
        isPreparingPlaylistItem = true
        toastOnUi("正在获取视频目录…")
        lifecycleScope.launch(IO) {
            try {
                val originalTocUrl = targetBook.tocUrl
                val detailBook = try {
                    WebBook.getBookInfoAwait(source, targetBook)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // 搜索结果已带有 tocUrl 时，即使详情页规则不可用，也继续尝试读取目录。
                    targetBook
                }
                if (detailBook.tocUrl.isBlank()) {
                    detailBook.tocUrl = originalTocUrl.ifBlank { detailBook.bookUrl }
                }
                detailBook.origin = item.origin
                detailBook.type = detailBook.type or BookType.video
                var chapters: List<BookChapter> = emptyList()
                WebBook.getChapterListFlow(
                    source,
                    detailBook,
                    runPerJs = true,
                    isFromBookInfo = true
                ).collect { partial ->
                    if (partial.chapters.size >= chapters.size) {
                        chapters = partial.chapters
                    }
                }
                if (chapters.none { !it.isVolume && it.url.isNotBlank() }) {
                    throw IllegalStateException("该作品没有可播放目录章节")
                }
                if (inBookshelf) {
                    detailBook.removeType(BookType.notShelf)
                } else {
                    detailBook.addType(BookType.notShelf)
                }
                detailBook.save()
                appDb.bookChapterDao.delByBook(detailBook.bookUrl)
                appDb.bookChapterDao.insert(*chapters.toTypedArray())
                val savedChapters = appDb.bookChapterDao.getChapterList(detailBook.bookUrl)
                if (savedChapters.none { !it.isVolume && it.url.isNotBlank() }) {
                    throw IllegalStateException("目录获取成功，但保存后没有可播放章节")
                }
                withContext(Main) {
                    if (!isFinishing) {
                        switchToPlaylistBook(detailBook, index, inBookshelf, forcePlay, activePlayer)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                withContext(Main) {
                    if (!isFinishing) {
                        toastOnUi("获取视频目录失败：${e.localizedMessage ?: "未知错误"}")
                    }
                }
            } finally {
                withContext(Main) {
                    isPreparingPlaylistItem = false
                }
            }
        }
    }

    private fun switchToPlaylistBook(
        book: Book,
        index: Int,
        inBookshelf: Boolean,
        forcePlay: Boolean = false,
        activePlayer: VideoPlayer = playerView,
    ) {
        // 切换作品前先保存当前作品进度；startNewSession/initSource 会覆盖全局进度状态，
        // 不保存则手动切走的作品续播位置丢失（播完自动切换时与退出保存口径一致）。
        if (VideoPlay.book?.bookUrl != book.bookUrl || VideoPlay.book?.origin != book.origin) {
            VideoPlay.saveRead()
        }
        currentPlaylistIndex = index
        VideoPlay.updateVideoPlaylistIndex(videoPlaylistId, index)
        intent.putExtra("sourceKey", book.origin)
        intent.putExtra("sourceType", SourceType.book)
        intent.putExtra("bookUrl", book.bookUrl)
        intent.putExtra("inBookshelf", inBookshelf)
        intent.removeExtra("record")
        intent.removeExtra("videoUrl")
        intent.removeExtra("videoTitle")

        // 清除上一部视频的简介/WebView 内容，避免新视频简介为空时残留旧内容。
        destroyWeb()
        binding.tvIntroContainer.removeAllViews()
        introTextView.text = ""
        // 复用已创建的简介 TextView 时，通知 showBookIntro 重新挂载到容器。
        initIntroView = false
        startNewSession(inPlaceSwitch = true, forcePlay = forcePlay, activePlayer = activePlayer)
        // initSource 失败时 startNewSession 已 finish()，不要再对正在销毁的页面装配详情。
        if (isFinishing) return
        val newBook = VideoPlay.book ?: return
        binding.titleBar.title = newBook.name
        binding.data.visible()
        binding.infoPanelHost.visible()
        binding.tvIntroTitle.visible()
        binding.scrollViewR.visible()
        showBook(newBook)
        binding.tvName.gone()
        binding.tvAuthor.gone()
        binding.playActions.gone()
        binding.chaptersContainer.gone()
        renderInfoPanel()
        upView()
        invalidateOptionsMenu()
    }

    /**
     * 上下滑动时先在当前视频目录内切集；跨越目录边界后再切换来源列表中的视频。
     * offset=1 表示下一集/下一个视频，offset=-1 表示上一集/上一个视频。
     */
    private fun switchPlaylistOrEpisode(
        offset: Int,
        forcePlay: Boolean = true,
        activePlayer: VideoPlayer = playerView,
    ) {
        if (offset == 0 || isPreparingPlaylistItem) return
        if (moveToAdjacentEpisode(offset, forcePlay, activePlayer)) return
        refreshVideoPlaylist()
        if (currentPlaylistIndex !in videoPlaylist.indices) {
            toastOnUi(if (offset > 0) "已到目录末尾" else "已到目录开头")
            return
        }
        val target = currentPlaylistIndex + offset
        if (target !in videoPlaylist.indices) {
            // 向后越界时先请来源页加载下一页；新作品合并后再次滑动即可继续，
            // 同一列表长度只请求一次，避免重复触发加载。
            if (offset > 0 && playlistLoadMoreRequestedForSize != videoPlaylist.size &&
                VideoPlay.requestVideoPlaylistLoadMore(videoPlaylistId)
            ) {
                playlistLoadMoreRequestedForSize = videoPlaylist.size
                toastOnUi("正在加载更多视频…")
                return
            }
            toastOnUi(if (offset > 0) "已经是列表最后一个视频" else "已经是列表第一个视频")
            return
        }
        selectPlaylistItem(target, forcePlay, activePlayer)
    }

    private fun moveToAdjacentEpisode(
        offset: Int,
        forcePlay: Boolean,
        activePlayer: VideoPlayer,
    ): Boolean {
        val episodes = VideoPlay.episodes.orEmpty()
        // 没有分集的目录中，卷本身就是可播放条目（例如同一视频的多条线路）。
        if (episodes.isEmpty() && VideoPlay.volumes.isNotEmpty()) {
            val nextVolume = VideoPlay.durVolumeIndex + offset
            if (nextVolume in VideoPlay.volumes.indices) {
                VideoPlay.durVolumeIndex = nextVolume
                VideoPlay.upEpisodes()
                VideoPlay.saveRead(0)
                VideoPlay.startPlay(activePlayer, forcePlay = forcePlay)
                renderInfoPanel()
                upView()
                return true
            }
            return false
        }
        val nextEpisode = VideoPlay.chapterInVolumeIndex + offset
        if (nextEpisode in episodes.indices) {
            VideoPlay.chapterInVolumeIndex = nextEpisode
            VideoPlay.saveRead(0)
            VideoPlay.startPlay(activePlayer, forcePlay = forcePlay)
            renderInfoPanel()
            upView()
            return true
        }
        if (VideoPlay.volumes.isEmpty()) return false

        val originalVolume = VideoPlay.durVolumeIndex
        var volumeIndex = originalVolume + offset
        while (volumeIndex in VideoPlay.volumes.indices) {
            VideoPlay.durVolumeIndex = volumeIndex
            VideoPlay.upEpisodes()
            val nextVolumeEpisodes = VideoPlay.episodes.orEmpty()
            if (nextVolumeEpisodes.isNotEmpty()) {
                VideoPlay.chapterInVolumeIndex =
                    if (offset > 0) 0 else nextVolumeEpisodes.lastIndex
                VideoPlay.saveRead(0)
                VideoPlay.startPlay(activePlayer, forcePlay = forcePlay)
                renderInfoPanel()
                upView()
                return true
            }
            volumeIndex += offset
        }
        VideoPlay.durVolumeIndex = originalVolume
        VideoPlay.upEpisodes()
        return false
    }

    /** 播放结束时按当前模式循环本集，或按目录优先、播放列表兜底的顺序继续播放。 */
    private fun handleVideoCompleted(activePlayer: VideoPlayer) {
        if (isFinishing || isPreparingPlaylistItem) return
        when (VideoPlay.playMode) {
            1 -> {
                VideoPlay.saveRead(0)
                VideoPlay.startPlay(activePlayer, startPosition = 0L, forcePlay = true)
            }
            2 -> {
                // 播完停止：保留当前视频的完成状态，不自动切换目录或播放列表中的下一项。
                VideoPlay.saveRead()
            }
            else -> switchPlaylistOrEpisode(1, forcePlay = true, activePlayer = activePlayer)
        }
    }

    private fun currentSleepTimerLabel(): String =
        VideoPlay.sleepTimerMinutes.takeIf { it > 0 }?.let { "${it}分钟" } ?: "未设置"

    private fun currentVideoQualityLabel(): String {
        val options = VideoPlay.getVideoQualityOptions()
        return options.firstOrNull { it.selected }?.label
            ?: options.firstOrNull()?.label
            ?: "自动"
    }

    private fun showVideoQualityDialog() {
        // 解析在途时内部轨道仍是上一集的，切换会递增 generation 使新集解析失效。
        if (VideoPlay.isPlaybackLoading) {
            toastOnUi("正在加载视频，请稍后再切换清晰度")
            return
        }
        val options = VideoPlay.getVideoQualityOptions()
        if (options.isEmpty()) {
            toastOnUi("暂未获取到视频清晰度信息")
            return
        }
        val labels = options.map { option ->
            (if (option.selected) "✓ " else "") + option.label
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择分辨率")
            .setItems(labels) { _, which ->
                val selected = options[which]
                if (VideoPlay.selectVideoQuality(playerView, selected)) {
                    toastOnUi("已切换至${selected.label}")
                }
                renderInfoPanel()
            }
            .show()
    }

    private fun showSleepTimerDialog() {
        val choices = arrayOf("15 分钟", "30 分钟", "45 分钟", "60 分钟", "90 分钟", "120 分钟", "取消定时")
        val minutes = intArrayOf(15, 30, 45, 60, 90, 120)
        AlertDialog.Builder(this)
            .setTitle("定时关闭")
            .setItems(choices) { _, which ->
                if (which == choices.lastIndex) {
                    VideoPlay.cancelSleepTimer()
                    renderInfoPanel()
                    toastOnUi("已取消定时关闭")
                } else {
                    VideoPlay.setSleepTimer(minutes[which])
                    renderInfoPanel()
                }
            }
            .show()
    }

    private fun updateQuickJumpButtonsState() {
        // 非全屏模式：只按开关控制，不要求书籍详情存在（订阅源/直链播放也要显示）
        if (VideoPlay.quickJumpButtonsEnabled && !isFullScreen) {
            binding.quickJumpButtons.visible()
            binding.quickJumpButtons.setContent {
                // 直接读取 VideoPlay 的属性值，每次 setContent 时会获取最新值
                LegadoTheme {
                    QuickJumpButtons(
                        enabled = VideoPlay.quickJumpButtonsEnabled,
                        minutesA = VideoPlay.quickJumpMinutesA,
                        minutesB = VideoPlay.quickJumpMinutesB,
                        onBackA = { performQuickJump(-VideoPlay.quickJumpMinutesA) },
                        onBackB = { performQuickJump(-VideoPlay.quickJumpMinutesB) },
                        onForwardB = { performQuickJump(VideoPlay.quickJumpMinutesB) },
                        onForwardA = { performQuickJump(VideoPlay.quickJumpMinutesA) },
                    )
                }
            }
        } else {
            binding.quickJumpButtons.gone()
        }

        // 全屏模式：更新全屏播放器内的快捷跳转按钮
        playerView.getFullWindowPlayer()?.updateQuickJumpButtons()
    }

    private fun performQuickJump(minutes: Int) {
        val duration = playerView.getDuration()
        // 直播/时长未知时 duration 为 0 或负数，coerceIn 的区间非法会抛异常，直接不跳转
        if (duration <= 0) return
        val currentPosition = playerView.getCurrentPositionWhenPlaying()
        val jumpMs = minutes * 60 * 1000L
        val newPosition = (currentPosition + jumpMs).coerceIn(0L, duration.toLong())
        playerView.seekTo(newPosition)
    }

    private fun showBook(book: Book) {
        binding.run {
            showCover(book)
            tvName.text = book.name
            book.getRealAuthor().takeIf { it.isNotEmpty() }?.let {
                tvAuthor.text = it
            } ?: tvAuthor.gone()
            showBookIntro(book)
        }
    }

    inner class CustomWebViewClient(
        private val source: io.legado.app.data.entities.BaseSource?,
    ) : WebViewClient() {
        private val jsStr = buildUseWebInjection(source)
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            request?.let {
                val uri = it.url
                return when (uri.scheme) {
                    "http", "https" -> false
                    "legado", "yuedu" -> {
                        startActivity<OnLineImportActivity> {
                            data = uri
                        }
                        true
                    }

                    else -> {
                        binding.root.longSnackbar(R.string.jump_to_another_app, R.string.confirm) {
                            openUrl(uri)
                        }
                        true
                    }
                }
            }
            return true
        }
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            view?.evaluateJavascript(jsStr, null)
        }
        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            view?.let {
                scheduleInlineContentFit(it, afterLayout = {
                    binding.tvIntroContainer.requestLayout()
                })
            }
        }
    }

    private fun showBookIntro(book: Book) {
        val intro = book.getDisplayIntro()
        if (intro?.startsWith("<useweb>") == true) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 8) {
                introTextView.text = intro
                return
            }
            val rawHtml = intro.substring(8, lastIndex)
            val source = VideoPlay.source
            // wrapUseWebHtml 会同步拼装 jsLib，URL 未命中缓存时内部 runBlocking 会阻塞主线程
            // 先切 IO 拼装，完成后回主线程做 WebView 装配 + loadDataWithBaseURL
            lifecycleScope.launch {
                val html = withContext(IO) { wrapUseWebHtml(rawHtml, source) }
                bindUseWebIntro(html, source)
            }
            return
        }
        if (!initIntroView || pooledWebView != null) {
            destroyWeb()
            binding.tvIntroContainer.removeAllViews()
            binding.tvIntroContainer.addView(introTextView)
        }
        if (intro.isNullOrBlank()) {
            return
        }
        val tvIntro = introTextView
        if (intro.startsWith("<usehtml>")) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 9) {
                tvIntro.text = intro
                return
            }
            val html = intro.substring(9, lastIndex)
            tvIntro.setHtml(
                html,
                glideImageGetter,
                textViewTagHandler,
                imgOnLongClickListener = {
                    showDialogFragment(PhotoDialog(it, VideoPlay.source?.getKey()))
                },
                imgOnClickListener = {
                    viewModel.onButtonClick(this@VideoPlayerActivity, "info image", it)
                },
            )
        } else if (intro.startsWith("<md>")) {
            val lastIndex = intro.lastIndexOf("<")
            if (lastIndex < 4) {
                tvIntro.text = intro
                return
            }
            val mark = intro.substring(4, lastIndex)
            lifecycleScope.launch {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    tvIntro.setTextClassifier(TextClassifier.NO_OP)
                }
                val context = this@VideoPlayerActivity
                val markwon: Markwon
                val markdown = withContext(IO) {
                    markwon = Markwon.builder(context)
                        .usePlugin(object : io.noties.markwon.AbstractMarkwonPlugin() {
                            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                                builder.linkResolver(InnerBrowserLinkResolver)
                            }
                        })
                        .usePlugin(
                            GlideImagesPlugin.create(
                                Glide.with(context)
                                    .applyDefaultRequestOptions(
                                        RequestOptions()
                                            .override(imgAvailableWidth)
                                            .encodeQuality(88),
                                    ),
                            ),
                        )
                        .usePlugin(HtmlPlugin.create())
                        .usePlugin(TablePlugin.create(context))
                        .build()
                    markwon.toMarkdown(mark)
                }
                tvIntro.setMarkdown(
                    markwon,
                    markdown,
                    imgOnLongClickListener = { source ->
                        showDialogFragment(PhotoDialog(source, VideoPlay.source?.getKey()))
                    },
                )
            }
        } else {
            tvIntro.text = intro
        }
    }

    /**
     * 主线程执行 useweb 简介的 WebView 装配与内容加载。
     *
     * 前置假设：html 已在 IO 线程拼装完成（参考 [showBookIntro] 的 <useweb> 分支），
     * 本方法内不再触碰 SharedJsScope 相关同步接口。
     */
    private fun bindUseWebIntro(html: String, source: io.legado.app.data.entities.BaseSource?) {
        val pooledWebView = this.pooledWebView ?: let {
            val pooledWebView = WebViewPool.acquire(this, Scope.INLINE)
            val webView = pooledWebView.realWebView
            webView.onResume()
            prepareForInlineContent(webView)
            installInlineContentRefitOnTouch(webView) {
                binding.tvIntroContainer.requestLayout()
            }
            webView.webViewClient = CustomWebViewClient(source)
            webView.addJavascriptInterface(WebCacheManager, nameCache)
            source?.let {
                webView.addJavascriptInterface(it, nameSource)
                val webJsExtensions = WebJsExtensions(it, this, webView)
                webView.addJavascriptInterface(webJsExtensions, nameJava)
            }
            pooledWebView
        }
        val webView = pooledWebView.realWebView
        prepareForInlineContent(webView)
        installInlineContentRefitOnTouch(webView) {
            binding.tvIntroContainer.requestLayout()
        }
        if (initIntroView || this.pooledWebView == null) {
            initIntroView = false
            this.pooledWebView = pooledWebView
            binding.tvIntroContainer.removeAllViews()
            binding.tvIntroContainer.addView(webView)
        }
        val bookUrl = VideoPlay.book?.bookUrl
            ?.takeIf { it.startsWith("http", true) }
            ?.substringBefore(",")
        webView.loadDataWithBaseURL(bookUrl, html, "text/html", "utf-8", bookUrl)
    }

    private fun showCover(book: Book) {
        binding.ivCover.load(book, false)
    }

    private fun showToc(toc: List<BookChapter>) {
        binding.ivChapter.setOnClickListener {
            VideoPlay.book?.bookUrl?.let {
                tocActivityResult.launch(it)
            }
        }
        val recyclerView = binding.chapters
        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerView.layoutManager = layoutManager
        val adapter = ChapterAdapter(toc, VideoPlay.chapterInVolumeIndex, false) { chapter, index ->
            if (index != VideoPlay.chapterInVolumeIndex) {
                VideoPlay.chapterInVolumeIndex = index
                VideoPlay.saveRead(0)
                upEpisodesView()
                VideoPlay.startPlay(playerView, forcePlay = true)
            }
        }
        recyclerView.adapter = adapter
        scrollToDurChapter(recyclerView, VideoPlay.chapterInVolumeIndex)
    }

    private fun showVolumes(volumes: List<BookChapter>) {
        val recyclerView = binding.volumes
        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerView.layoutManager = layoutManager
        val adapter = ChapterAdapter(volumes, VideoPlay.durVolumeIndex, true) { chapter, index ->
            if (index != VideoPlay.durVolumeIndex) {
                VideoPlay.durVolumeIndex = index
                VideoPlay.chapterInVolumeIndex = 0
                VideoPlay.upEpisodes()
                if (VideoPlay.episodes.isNullOrEmpty()) {
                    binding.chapters.visibility = View.GONE
                } else {
                    binding.chapters.visibility = View.VISIBLE
                    val adapter = binding.chapters.adapter as? ChapterAdapter
                    adapter?.updateData(VideoPlay.episodes)
                }
                VideoPlay.saveRead(0)
                upVolumesView()
                VideoPlay.startPlay(playerView, forcePlay = true)
            }
        }
        recyclerView.adapter = adapter
        scrollToDurChapter(recyclerView, VideoPlay.durVolumeIndex)
    }

    private fun scrollToDurChapter(recyclerView: RecyclerView, index: Int) {
        recyclerView.postDelayed({
            // 目录刷新/切卷后索引可能超出当前 adapter 范围，越界滚动直接跳过。
            val itemCount = recyclerView.adapter?.itemCount ?: 0
            if (index !in 0 until itemCount) return@postDelayed
            val layoutManager = recyclerView.layoutManager as? LinearLayoutManager
            layoutManager?.run {
                val smoothScroller = object : LinearSmoothScroller(this@VideoPlayerActivity) {
                    override fun getHorizontalSnapPreference(): Int {
                        return SNAP_TO_START // 滚动到最左边
                    }
                }
                smoothScroller.targetPosition = index
                this.startSmoothScroll(smoothScroller)
            }
            val adapter = recyclerView.adapter as? ChapterAdapter
            adapter?.updateSelectedPosition(index)
        }, 200)
    }

    private fun upView() {
        upEpisodesView()
        upVolumesView()
    }

    private fun upEpisodesView() {
        if (!VideoPlay.episodes.isNullOrEmpty()) {
            scrollToDurChapter(binding.chapters, VideoPlay.chapterInVolumeIndex)
        }
    }

    private fun upVolumesView() {
        if (!VideoPlay.volumes.isEmpty()) {
            scrollToDurChapter(binding.volumes, VideoPlay.durVolumeIndex)
        }
    }

    private fun beginFullscreenTransition(unlockDelayMs: Long = 550L) {
        fullscreenTransitionInProgress = true
        fullscreenTransitionRunnable?.let(playerView::removeCallbacks)
        val unlock = Runnable {
            fullscreenTransitionInProgress = false
            fullscreenTransitionRunnable = null
        }
        fullscreenTransitionRunnable = unlock
        playerView.postDelayed(unlock, unlockDelayMs)
    }

    fun rotateFullscreenScreen() {
        if (fullscreenTransitionInProgress) return
        if (!isFullScreen) {
            enterPortraitFullscreen()
            return
        }
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun enterPortraitFullscreen() {
        if (fullscreenTransitionInProgress) return
        if (isFullScreen) {
            rotateFullscreenScreen()
            return
        }
        beginFullscreenTransition()
        isFullScreen = true
        orientation = requestedOrientation
        toggleSystemBar(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        supportActionBar?.hide()
        binding.chaptersContainer.gone()
        binding.data.gone()
        binding.infoPanelHost.gone()
        binding.quickJumpButtons.gone()
        playerView.startWindowFullscreen(this, false, false)
        applyPlayerContainerMode(true)
    }

    // 右侧快捷按钮专用入口，避免误用普通全屏切换造成退出全屏。
    /** 从播放器快捷按钮直接进入横屏全屏；已处于竖屏全屏时则切换为横屏。 */
    fun enterLandscapeFullscreen() {
        if (fullscreenTransitionInProgress) return
        if (!isFullScreen) {
            toggleFullScreen(forceLandscape = true)
            return
        }
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (!isLandscape) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun toggleFullScreen(forceLandscape: Boolean = true) {
        if (fullscreenTransitionInProgress) return
        beginFullscreenTransition(
            if (isFullScreen && VideoPlay.isPortraitVideo) 850L else 550L
        )
        isFullScreen = !isFullScreen
        toggleSystemBar(!isFullScreen)
        if (isFullScreen) {
            orientation = requestedOrientation
            requestedOrientation = if (forceLandscape || !VideoPlay.isPortraitVideo) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
            supportActionBar?.hide()
            binding.chaptersContainer.gone()
            binding.data.gone()
            binding.infoPanelHost.gone()
            binding.quickJumpButtons.gone()
            playerView.startWindowFullscreen(this, false, false)
        } else {
            requestedOrientation = orientation
            supportActionBar?.show()
            // data 区在订阅源/直链时同样承载快捷按钮，退出全屏必须恢复；
            // 只有书籍详情面板依赖 book 是否存在。
            binding.data.visible()
            if (VideoPlay.book != null) {
                binding.infoPanelHost.visible()
            }
            // 快捷跳转和书籍详情无关，订阅源/直链播放退出全屏后同样要恢复
            updateQuickJumpButtonsState()
            playerView.exitFullscreenDisplayMode()
            applyPlayerContainerMode(false)
            upView()
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("SwitchIntDef")
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isFullScreen) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN)
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            playerView.updateFullscreenOrientationLayout()
            applyPlayerContainerMode(true)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN)
            applyPlayerContainerMode(false)
        }

        // 过渡期间只更新系统栏/全屏布局，不允许方向回调反向触发新的全屏切换。
        if (fullscreenTransitionInProgress) return
        if (!isFullScreen) {
            when (newConfig.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> {
                    if (!VideoPlay.isPortraitVideo) toggleFullScreen(forceLandscape = false)
                }
                Configuration.ORIENTATION_PORTRAIT -> {
                    if (VideoPlay.isPortraitVideo) toggleFullScreen(forceLandscape = false)
                }
            }
        }
    }

    /** 播放器错误重试统一从 Activity 持有的普通播放器根实例发起。 */
    fun retryPlayback(position: Long) {
        if (isFinishing || isDestroyed) return
        VideoPlay.stopLoading()
        VideoPlay.startPlay(playerView, position, forcePlay = true)
    }

    private fun applyPlayerContainerMode(fullscreen: Boolean) {
        binding.titleBar.visibility = if (fullscreen) View.GONE else View.VISIBLE
        binding.contentScroll.visibility = if (fullscreen) View.GONE else View.VISIBLE
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val videoWidth = playerView.currentVideoWidth
        val videoHeight = playerView.currentVideoHeight
        val calculatedHeight = if (videoWidth > 0 && videoHeight > 0) {
            (screenWidth.toLong() * videoHeight / videoWidth).toInt()
        } else {
            screenWidth * 9 / 16
        }
        val params = playerView.layoutParams
        params.width = ViewGroup.LayoutParams.MATCH_PARENT
        params.height = if (fullscreen) ViewGroup.LayoutParams.MATCH_PARENT else minOf(calculatedHeight, screenHeight / 2)
        playerView.layoutParams = params
    }

    fun requestExitFullscreen() {
        if (isFullScreen && !fullscreenTransitionInProgress) toggleFullScreen()
    }

    private fun setupPlayerView() {
        applyPlayerContainerMode(false)
        playerView.setFullscreenDisplayMode(false)
        // 让 GSY 原生手势直接覆盖 surface_container 的完整区域（包括 FIT 留出的黑边）。
        playerView.setIsTouchWiget(true)
        playerView.setIsTouchWigetFull(true)
        playerView.isNeedOrientationUtils = false // 关闭自带的屏幕方向控制
        playerView.findViewById<View>(R.id.fullscreen)?.apply {
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (!isFullScreen) {
                    // 默认状态：按视频比例决定竖屏还是横屏全屏
                    toggleFullScreen(forceLandscape = false)
                } else {
                    // 已全屏：竖屏切横屏，横屏切竖屏，不退出全屏
                    rotateFullscreenScreen()
                }
            }
        }
        playerView.setBackFromFullScreenListener { toggleFullScreen() }
        playerView.setVideoAllCallBack(object : GSYSampleCallBack() {
            @SuppressLint("SourceLockedOrientationActivity")
            override fun onPrepared(url: String?, vararg objects: Any?) {
                super.onPrepared(url, *objects)
                // 记录播放器准备回调；真正首帧由 Media3 AnalyticsListener 单独记录。
                VideoPlay.onPlayerPrepared()
                playerView.post {
                    if (isFinishing || isDestroyed) return@post
                    val player = playerView
                    if (VideoPlay.lockCurScreen && !player.getLockCurScreen()) {
                        player.lockTouchLogic()
                    }
                    // 根据实际视频比例再次调整
                    val videoWidth = playerView.currentVideoWidth
                    val videoHeight = playerView.currentVideoHeight
                    if (videoWidth > 0 && videoHeight > 0) {
                        val layoutParams = playerView.layoutParams
                        val parentWidth = playerView.width
                        val aspectRatio = videoHeight.toFloat() / videoWidth.toFloat()
                        val isPortraitVideo = if (aspectRatio > 1.2) true else false
                        VideoPlay.isPortraitVideo = isPortraitVideo
                        if (isFullScreen) {
                            applyPlayerContainerMode(true)
                            player.updateFullscreenOrientationLayout()
                            player.applyFullscreenVideoBounds()
                            return@post
                        }
                        if (VideoPlay.startFull && !isFullScreen) {
                            toggleFullScreen()
                            return@post
                        }
                        // 尚未完成布局时 parentWidth 为 0，算出的高度 0 会把播放器压没。
                        if (parentWidth <= 0) return@post
                        val height = (parentWidth * aspectRatio).toInt()
                        val displayMetrics = resources.displayMetrics
                        val screenHeight = displayMetrics.heightPixels
                        layoutParams.height = minOf(height, screenHeight / 2)
                        playerView.layoutParams = layoutParams
                    }
                }
            }
        })
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.video_play, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menuCustomBtn = menu.findItem(R.id.menu_custom_btn)?.also {
            it.isVisible = (VideoPlay.source as? BookSource)?.customButton == true
        }
        starMenuItem = menu.findItem(R.id.menu_rss_star)
        upStarMenu()
        // 订阅源/直链视频没有章节可缓存，直接隐藏；书籍视频才给缓存入口
        menu.findItem(R.id.menu_video_cache)?.apply {
            isVisible = VideoPlay.book != null
            icon?.setTintMutate(binding.titleBar.topBarContentColor())
        }
        return super.onPrepareOptionsMenu(menu)
    }

    private fun upStarMenu() {
        if (VideoPlay.rssStar != null) {
            starMenuItem?.isVisible = true
            starMenuItem?.setIcon(R.drawable.ic_star)
            starMenuItem?.setTitle(R.string.in_favorites)
            starMenuItem?.icon?.setTintMutate(binding.titleBar.topBarContentColor())
        } else if (VideoPlay.rssRecord != null) {
            starMenuItem?.isVisible = true
            starMenuItem?.setIcon(R.drawable.ic_star_border)
            starMenuItem?.setTitle(R.string.out_favorites)
            starMenuItem?.icon?.setTintMutate(binding.titleBar.topBarContentColor())
        } else {
            starMenuItem?.isVisible = false
        }
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        menu.findItem(R.id.menu_login)?.isVisible = !VideoPlay.source?.loginUrl.isNullOrBlank()
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_custom_btn -> {
                (VideoPlay.source as? BookSource)?.let { source ->
                    VideoPlay.book?.let { book ->
                        SourceCallBack.callBackBtn(
                            this,
                            SourceCallBack.CLICK_CUSTOM_BUTTON,
                            source,
                            book,
                            VideoPlay.chapter,
                            BookType.video,
                        )
                    }
                }
            }
            R.id.menu_rss_star -> viewModel.addFavorite {
                VideoPlay.rssStar?.let { showDialogFragment(RssFavoritesDialog(it)) }
            }
            R.id.menu_float_window -> startFloatingWindow()
            R.id.menu_video_cache -> showVideoCacheRangeDialog()
            R.id.menu_config_settings -> showDialogFragment(SettingsDialog(this))
            R.id.menu_login -> VideoPlay.source?.let { s ->
                when (s) {
                    is BookSource -> {
                        startActivity<SourceLoginActivity> {
                            putExtra("bookType", BookType.video)
                        }
                    }
                    is RssSource -> {
                        startActivity<SourceLoginActivity> {
                            putExtra("type", "rssSource")
                            putExtra("key", s.getKey())
                        }
                    }
                }
            }

            R.id.menu_copy_video_url -> {
                val url = VideoPlay.videoUrl
                if (url.isNullOrBlank()) {
                    this.toastOnUi("暂无播放地址")
                    return true
                }
                val book = VideoPlay.book
                if (book != null) {
                    SourceCallBack.callBackBtn(
                        this,
                        SourceCallBack.CLICK_COPY_PLAY_URL,
                        VideoPlay.source as? BookSource,
                        book,
                        VideoPlay.chapter,
                        BookType.video,
                        url,
                    ) {
                        sendToClip(url)
                    }
                } else {
                    // 普通直链没有书源回调，直接复制播放地址。
                    sendToClip(url)
                }
            }
            R.id.menu_open_other_video_player -> {
                val url = VideoPlay.videoUrl
                if (url.isNullOrBlank()) {
                    this.toastOnUi("暂无播放地址")
                    return true
                }
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(url.toUri(), "video/*")
                }
                // 设备上没有可处理 video/* 的应用时 startActivity 会抛 ActivityNotFoundException。
                runCatching { startActivity(intent) }
                    .onFailure { toastOnUi("未找到可用的外部播放器") }
            }
            R.id.menu_edit_source -> VideoPlay.source?.let { s ->
                when (s) {
                    is BookSource -> bookSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                    is RssSource -> rssSourceEditResult.launch {
                        putExtra("sourceUrl", s.getKey())
                    }
                }
            }

            R.id.menu_log -> showDialogFragment<AppLogDialog>()
        }
        return super.onCompatOptionsItemSelected(item)
    }

    /**
     * 章节缓存弹窗：弹窗只负责选范围，确认后立刻消失，
     * 所以实际动作放在 Activity 的作用域里做（弹窗自己的协程会被一起取消）。
     */
    private fun showVideoCacheRangeDialog() {
        val book = VideoPlay.book ?: return
        showDialogFragment(
            VideoCacheRangeDialog { start, end ->
                // CacheBook 按 bookUrl 取书，书还没入库（例如没放入书架）时缓存不成立，先查一次目录避免静默失败
                lifecycleScope.launch(IO) {
                    val chapters = appDb.bookChapterDao.getChapterList(book.bookUrl, start - 1, end - 1)
                    if (chapters.isEmpty()) {
                        toastOnUi(R.string.chapter_list_empty)
                    } else {
                        CacheBook.start(this@VideoPlayerActivity, book, start - 1, end - 1)
                        toastOnUi(R.string.download_start)
                    }
                }
            },
        )
    }

    internal fun startFloatingWindow() {
        // 正文解析在途时转交悬浮窗，解析完成会把新媒体 setUp 到已销毁 Activity 的播放器上，
        // 悬浮窗拿不到画面；等加载完成后再转交。
        if (VideoPlay.isPlaybackLoading) {
            toastOnUi("正在加载视频，请稍后再打开悬浮窗")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            toastOnUi("请先允许悬浮窗权限")
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            return
        }
        try {
            VideoPlay.savePlayState(playerView)
        } catch (error: Throwable) {
            AppLog.put("悬浮窗保存播放状态失败", error, true)
            toastOnUi("启动悬浮窗失败")
            return
        }
        // 启动悬浮窗服务接管播放器；启动失败时留在当前页，不 finish。
        val intent = Intent(this, VideoPlayService::class.java).apply {
            putExtra("isNew", false)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (error: Throwable) {
            AppLog.put("启动悬浮窗服务失败", error, true)
            toastOnUi("启动悬浮窗失败")
            return
        }
        // 标记播放器已交给服务，Activity 销毁时不能再次释放同一媒体实例。
        isPlayerTransferredToService = true
        playerView.needDestroy = false
        finish()
    }

    override fun observeLiveBus() {
        observeEventSticky<String>(EventBus.VIDEO_SUB_TITLE) {
            binding.titleBar.title = it
        }

        observeEvent<ArrayList<Int>>(EventBus.UP_VIDEO_INFO) {
            it.forEach { value ->
                when (value) {
                    1 -> upEpisodesView()
                }
            }
        }

        observeEvent<Boolean>(EventBus.VIDEO_CONFIG_CHANGED) {
            updateQuickJumpButtonsState()
            // 更新播放器静音状态
            playerView.setMute(VideoPlay.mutePlay)
        }
    }

    override fun finish() {
        if (isPlayerTransferredToService) {
            super.finish()
            return
        }
        if (isFinishingDueToReplacement) {
            // 被新实例替换时直接 finish，不弹窗、不回调
            super.finish()
            return
        }
        // keepAsTemporary 异步收尾期间重复按返回，不能重复保存/重复 END_READ 回调。
        if (isKeepingTemporary) return
        val book = VideoPlay.book ?: return super.finish()
        if (VideoPlay.inBookshelf) {
            callBackBookEnd()
            return super.finish()
        }
        if (!AppConfig.showAddToShelfAlert) {
            callBackBookEnd()
            isKeepingTemporary = true
            viewModel.keepAsTemporary {
                super.finish()
            }
        } else {
            alert(title = getString(R.string.add_to_bookshelf)) {
                setMessage(getString(R.string.check_add_bookshelf, book.name))
                okButton {
                    VideoPlay.book?.removeType(BookType.notShelf)
                    VideoPlay.book?.save()
                    VideoPlay.inBookshelf = true
                    setResult(RESULT_OK)
                    // 加入书架同样是阅读结束，与其他退出路径一致地回调 END_READ。
                    callBackBookEnd()
                    super.finish()
                }
                noButton {
                    callBackBookEnd()
                    isKeepingTemporary = true
                    viewModel.keepAsTemporary {
                        super.finish()
                    }
                }
            }
        }
    }

    private fun callBackBookEnd() {
        SourceCallBack.callBackBook(SourceCallBack.END_READ, VideoPlay.source as? BookSource, VideoPlay.book, VideoPlay.chapter)
    }

    override fun updateFavorite(title: String?, group: String?) {
        viewModel.updateFavorite(title, group)
    }

    override fun deleteFavorite() {
        viewModel.delFavorite()
    }

    override fun onStart() {
        super.onStart()
        if (initGetter) {
            glideImageGetter.start()
        }
    }

    override fun onStop() {
        super.onStop()
        if (initGetter) {
            glideImageGetter.stop()
        }
    }

    /**
     * 暂停时记录视频阅读时长
     */
    override fun onPause() {
        super.onPause()
        val keepPortraitAudio = isFullScreen &&
            resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        if (VideoPlay.backgroundAudioEnabled && !isFinishing && !isChangingConfigurations) {
            // 后台播放不转交播放器：播放器仍由 Activity 持有继续播放，
            // 服务只提供前台通知保活，避免接管时崩溃。
            // 保存状态失败不应中断 onPause：否则既不暂停也不启动保活服务，
            // 视频会在无通知的情况下继续播放。记录日志后继续尝试启动服务。
            runCatching { VideoPlay.savePlayState(playerView) }
                .onFailure { AppLog.put("后台播放保存播放状态失败", it, true) }
            val serviceIntent = Intent(this, VideoPlayService::class.java).apply {
                putExtra("isNew", false)
                putExtra("backgroundOnly", true)
            }
            try {
                ContextCompat.startForegroundService(this, serviceIntent)
                isPlayerTransferredToService = true
                playerView.needDestroy = false
                VideoPlay.onPause(keepPlaying = true)
            } catch (error: Throwable) {
                AppLog.put("启动后台音频服务失败", error, true)
                VideoPlay.onPause(keepPlaying = keepPortraitAudio)
            }
        } else {
            VideoPlay.onPause(keepPlaying = keepPortraitAudio)
        }
    }

    /**
     * 恢复时标记视频阅读开始
     */
    override fun onResume() {
        super.onResume()
        if (isStartingNew) {
            // 新会话启动时跳过恢复旧视频，新内容加载完成后由 startPlayLogic 自动播放
            isStartingNew = false
            VideoPlay.markReadStart()
            return
        }
        isPlayerTransferredToService = false
        playerView.needDestroy = true
        if (VideoPlayService.restoreToActivity(playerView)) {
            isPlayerTransferredToService = false
            VideoPlay.markReadStart()
            return
        }
        VideoPlay.onResume()
    }

    override fun onDestroy() {
        playerView.getCurrentPlayer().onPlaylistSwipe = null
        playerView.onPlaylistSwipe = null
        destroyWeb()
        if (currentInstance?.get() == this) {
            VideoPlay.onVideoCompleted = null
            currentInstance = null
        }
        super.onDestroy()
        if (initGetter) {
            glideImageGetter.clear()
        }
        prepareInPlayerJob?.cancel()
        if (!isFinishingDueToReplacement) {
            // 页内 prepare 未完成且目录为空时不 saveRead，避免清掉续播标题/位置。
            if (!(isPreparingInPlayer && VideoPlay.toc.isNullOrEmpty())) {
                VideoPlay.saveRead()
            }
            if (!isPlayerTransferredToService) {
                // 已转交悬浮窗/后台服务时不能 stopLoading：它会递增 generation 并取消
                // loadScope，杀掉服务侧正在进行的解析/清单刷新。定时关闭同理保留给服务会话。
                VideoPlay.stopLoading()
                VideoPlay.cancelSleepTimer()
            }
        }
        val cacheBookSnapshot = VideoPlay.book?.copy()
        // 媒体管理器是 VideoPlay 单例共享的：被新实例替换时旧实例销毁可能晚于新会话
        // setUp，此时 release 会杀掉新视频；旧媒体已由新会话 stopPlayback 释放。
        if (!isPlayerTransferredToService && !isFinishingDueToReplacement) {
            playerView.getCurrentPlayer().release()
        }
        // 播放器释放后再刷新清单，确保本次播放写入的媒体缓存已可被缓存管理识别。
        if (!isFinishingDueToReplacement && !isPlayerTransferredToService) {
            cacheBookSnapshot?.let { CacheManifestHelper.refreshAsync(it) }
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun destroyWeb() {
        pooledWebView?.let { WebViewPool.release(it) }
        pooledWebView = null
    }
}
