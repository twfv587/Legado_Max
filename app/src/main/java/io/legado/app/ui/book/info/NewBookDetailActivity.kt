package io.legado.app.ui.book.info

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.ui.widget.components.dialog.AppGlassSurface
import androidx.viewbinding.ViewBinding
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.BookSourceType
import io.legado.app.constant.BookType
import io.legado.app.constant.Theme
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isVideo
import io.legado.app.help.book.addType
import io.legado.app.help.book.isWebFile
import io.legado.app.help.config.AppConfig
import io.legado.app.model.VideoPlay
import io.legado.app.model.CacheBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.book.audio.AudioPlayActivity
import io.legado.app.ui.book.explore.WorkListActivity
import io.legado.app.ui.book.manga.ReadMangaActivity
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.read.ReadBookActivity.Companion.RESULT_DELETED
import io.legado.app.ui.book.toc.TocActivityResult
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.video.VideoPlayerActivity
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.utils.GSON
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi

class ComposeOnlyBinding(
    private val container: FrameLayout,
) : ViewBinding {
    override fun getRoot(): View = container
}

/**
 * 独立的新版作品详情页。
 *
 * 不加载 activity_book_info.xml，不依赖旧版详情页 ViewBinding；
 * 只复用书籍数据 ViewModel、阅读/播放页面和目录结果协议。
 */
class NewBookDetailActivity : VMBaseActivity<ComposeOnlyBinding, BookInfoViewModel>(
    toolBarTheme = Theme.Dark,
    imageBg = true,
    showOpenMenuIcon = false,
) {
    override val binding: ComposeOnlyBinding by lazy {
        ComposeOnlyBinding(FrameLayout(this))
    }

    override val viewModel: BookInfoViewModel by viewModels()

    private var detailBook by mutableStateOf<Book?>(null, referentialEqualityPolicy())
    private var detailBookRevision by mutableIntStateOf(0)
    private var detailAuthor by mutableStateOf("")
    private var isInBookshelf by mutableStateOf(false)
    private var detailChapters by mutableStateOf<List<BookChapter>>(emptyList(), referentialEqualityPolicy())
    private var authorWorks by mutableStateOf<List<SearchBook>>(emptyList(), referentialEqualityPolicy())
    private var authorWorksLoading by mutableStateOf(false)
    private var authorWorksError by mutableStateOf<String?>(null)
    private var loading by mutableStateOf(true)
    private var loadError by mutableStateOf<String?>(null)
    private var showMoreActionsDialog by mutableStateOf(false)
    private var autoActionDone = false

    private val readResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.upBook(intent)
        when (result.resultCode) {
            Activity.RESULT_OK -> {
                viewModel.inBookshelf = true
                isInBookshelf = true
            }
            RESULT_DELETED -> {
                setResult(Activity.RESULT_OK)
                finish()
            }
        }
    }

    private val tocResult = registerForActivityResult(TocActivityResult()) { result ->
        result?.let {
            val book = viewModel.getBook(false) ?: return@registerForActivityResult
            val chapterIndex = it[0] as Int
            val chapterPos = it[1] as Int
            val durVolumeIndex = it[3] as Int
            val chapterInVolumeIndex = it[4] as Int
            viewModel.saveBook(book) {
                // saveBook 会用库中旧进度覆盖 durChapter*，选章必须在保存后写入。
                applyChapterSelection(
                    book,
                    chapterIndex,
                    chapterPos,
                    durVolumeIndex,
                    chapterInVolumeIndex,
                )
                book.save()
                openReader(book)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                LegadoTheme {
                    var entered by remember { mutableStateOf(!intent.getBooleanExtra("expandFromSheet", false)) }
                    LaunchedEffect(Unit) { entered = true }
                    AnimatedVisibility(
                        visible = entered,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    ) {
                    when {
                        detailBook != null -> DetailPagesScreen(
                            book = detailBook!!,
                            coverRevision = detailBookRevision,
                            author = detailAuthor,
                            chapters = detailChapters,
                            authorWorks = authorWorks,
                            authorWorksLoading = authorWorksLoading,
                            authorWorksError = authorWorksError,
                            onRead = { detailBook?.let(::readBook) },
                            onOpenToc = { detailBook?.let(::openToc) },
                            onOpenChapter = { chapter ->
                                detailBook?.let { openChapter(it, chapter) }
                            },
                            onShelf = { detailBook?.let(::toggleShelf) },
                            inBookshelf = isInBookshelf,
                            onDownload = { detailBook?.let(::showDownloadDialog) },
                            onMore = { showMoreActionsDialog = true },
                            onRefresh = { detailBook?.let(viewModel::refreshBook) },
                            onLoadAuthorWorks = { authorName -> viewModel.searchAuthorOtherWorks(authorName) },
                            onOpenWork = ::openRelatedWork,
                            onSearchAuthor = { query ->
                                io.legado.app.ui.book.search.GlobalSearchActivity.start(this@NewBookDetailActivity, query)
                            },
                            onOpenGenre = { genreName ->
                                detailBook?.let { book ->
                                    val genreUrl = book.variableMap["genreUrl:$genreName"]
                                    if (!genreUrl.isNullOrBlank() && book.origin.isNotBlank()) {
                                        startActivity<WorkListActivity> {
                                            putExtra("sourceUrl", book.origin)
                                            putExtra("exploreUrl", genreUrl)
                                            putExtra("exploreName", genreName)
                                            putExtra("detailWorkListStyle", true)
                                        }
                                    } else {
                                        io.legado.app.ui.book.search.GlobalSearchActivity.start(
                                            this@NewBookDetailActivity,
                                            genreName,
                                        )
                                    }
                                }
                            },
                            onOpenProfile = { profileName ->
                                detailBook?.let { openProfile(it, profileName) } ?: false
                            },
                        )
                        loadError != null -> DetailPageErrorState(
                            message = loadError.orEmpty(),
                            onRetry = {
                                loading = true
                                loadError = null
                                viewModel.initData(intent)
                            },
                        )
                        loading -> DetailPageLoadingState()
                        else -> DetailPageErrorState(
                            message = "没有获取到作品数据，请检查书源或作品地址。",
                            onRetry = {
                                loading = true
                                viewModel.initData(intent)
                            },
                        )
                    }
                    if (showMoreActionsDialog && detailBook != null) {
                        val book = detailBook!!
                        BasicAlertDialog(onDismissRequest = { showMoreActionsDialog = false }) {
                            AppGlassSurface(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(vertical = 12.dp)) {
                                    Text(
                                        "更多操作",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                    )
                                    listOf("复制作品名称", "复制作品地址", "在浏览器中打开", "源登录")
                                        .forEachIndexed { which, label ->
                                            Text(
                                                label,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        showMoreActionsDialog = false
                                                        handleMoreAction(book, which)
                                                    }
                                                    .padding(horizontal = 24.dp, vertical = 14.dp),
                                            )
                                        }
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
        (binding.root as FrameLayout).addView(composeView)
        viewModel.bookData.observe(this) { book ->
            detailAuthor = book.author
            detailBook = book
            detailBookRevision++
            isInBookshelf = viewModel.inBookshelf
            loading = false
            loadError = null
            viewModel.prepareAuthorOtherWorks(book)
            // 弹窗「开始播放/阅读」「下载」：详情加载完成后自动执行一次。
            if (!autoActionDone) {
                when (intent.getStringExtra("autoAction")) {
                    "start" -> {
                        if (detailChapters.isNotEmpty()) {
                            autoActionDone = true
                            readBook(book)
                        }
                    }
                    "download" -> {
                        // 章节列表可能晚于书籍到达，等章节非空再弹下载框。
                        if (detailChapters.isNotEmpty()) {
                            autoActionDone = true
                            showDownloadDialog(book)
                        }
                    }
                }
            }
        }
        viewModel.chapterListData.observe(this) { chapters ->
            detailChapters = chapters
            if (!autoActionDone && chapters.isNotEmpty()) {
                detailBook?.let { book ->
                    when (intent.getStringExtra("autoAction")) {
                        "download" -> { autoActionDone = true; showDownloadDialog(book) }
                        "start" -> { autoActionDone = true; readBook(book) }
                    }
                }
            }
        }
        viewModel.detailLoadError.observe(this) { message ->
            if (detailBook == null && !message.isNullOrBlank()) {
                loading = false
                loadError = message
            }
        }
        viewModel.authorOtherWorksData.observe(this) { state ->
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
        viewModel.initData(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        detailBook = null
        detailAuthor = ""
        isInBookshelf = false
        detailChapters = emptyList()
        authorWorks = emptyList()
        loading = true
        loadError = null
        autoActionDone = false
        viewModel.initData(intent)
    }

    private fun readBook(book: Book) {
        if (book.isWebFile) {
            toastOnUi("该网络文件需要先完成下载或导入")
            return
        }
        if (!viewModel.inBookshelf) {
            book.addType(BookType.notShelf)
        }
        viewModel.saveBook(book) {
            viewModel.saveChapterList {
                openReader(book)
            }
        }
    }

    private fun openChapter(book: Book, chapter: BookChapter) {
        if (book.isWebFile) {
            toastOnUi("该网络文件需要先完成下载或导入")
            return
        }
        val targetChapter = if (chapter.isVolume) {
            val position = detailChapters.indexOfFirst { it.index == chapter.index }
            detailChapters.drop(position + 1).firstOrNull { !it.isVolume }
        } else {
            chapter
        }
        if (targetChapter == null) {
            toastOnUi("该卷下没有可打开的章节")
            return
        }
        if (!viewModel.inBookshelf) {
            book.addType(BookType.notShelf)
        }
        val (durVolumeIndex, chapterInVolumeIndex) = volumeIndicesOf(targetChapter)
        viewModel.saveBook(book) {
            viewModel.saveChapterList {
                // saveBook 会用库中旧进度覆盖 durChapter*，选章必须在保存后写入，
                // 否则点哪章都会回到旧进度而不是所选章节正文。
                applyChapterSelection(
                    book,
                    targetChapter.index,
                    0,
                    durVolumeIndex,
                    chapterInVolumeIndex,
                )
                book.save()
                openReader(book)
            }
        }
    }

    private fun applyChapterSelection(
        book: Book,
        chapterIndex: Int,
        chapterPos: Int,
        durVolumeIndex: Int,
        chapterInVolumeIndex: Int,
    ) {
        book.durChapterIndex = chapterIndex
        book.durChapterPos = chapterPos
        detailChapters.firstOrNull { it.index == chapterIndex }?.let {
            book.durChapterTitle = it.title
        }
        book.durVolumeIndex = durVolumeIndex
        book.chapterInVolumeIndex = chapterInVolumeIndex
    }

    /** 与目录页 ChapterListFragment.openChapter 相同的卷内序号口径。 */
    private fun volumeIndicesOf(chapter: BookChapter): Pair<Int, Int> {
        val chapters = detailChapters
        val volumes = chapters.filter { it.isVolume }
        val chapterPosition = chapters.indexOfFirst { it.index == chapter.index }
        if (volumes.isEmpty() || chapterPosition < 0) {
            return 0 to chapter.index
        }
        for ((index, volume) in volumes.withIndex()) {
            val volumePosition =
                chapters.indexOfFirst { it.isVolume && it.index == volume.index }
            if (volumePosition < 0 || volumePosition > chapterPosition) {
                continue
            }
            val nextVolumePosition = volumes.getOrNull(index + 1)
                ?.let { nextVolume ->
                    chapters.indexOfFirst { it.isVolume && it.index == nextVolume.index }
                }
                ?.takeIf { it > volumePosition }
                ?: chapters.size
            if (chapterPosition < nextVolumePosition) {
                val chapterInVolumeIndex = chapters
                    .subList(volumePosition + 1, chapterPosition + 1)
                    .count { !it.isVolume } - 1
                return index to chapterInVolumeIndex.coerceAtLeast(0)
            }
        }
        return 0 to 0
    }

    private fun openReader(book: Book) {
        if (book.isVideo && appDb.bookChapterDao.getChapterList(book.bookUrl)
                .none { !it.isVolume && it.url.isNotBlank() }) {
            toastOnUi("该作品没有可播放目录章节，无法进入播放页")
            return
        }
        val target = when {
            book.isAudio -> Intent(this, AudioPlayActivity::class.java)
            book.isVideo -> Intent(this, VideoPlayerActivity::class.java)
            !book.isLocal && book.isImage && AppConfig.showMangaUi ->
                Intent(this, ReadMangaActivity::class.java)
            else -> Intent(this, ReadBookActivity::class.java)
        }.putExtra("bookUrl", book.bookUrl)
            .putExtra("inBookshelf", viewModel.inBookshelf)
        if (book.isVideo) {
            intent.getStringExtra("videoPlaylistId")?.let {
                target.putExtra("videoPlaylistId", it)
            }
        }
        readResult.launch(target)
    }

    private fun openToc(book: Book) {
        val open = { tocResult.launch(book.bookUrl) }
        if (!viewModel.inBookshelf) {
            book.addType(BookType.notShelf)
            viewModel.saveBook(book) {
                viewModel.saveChapterList(open)
            }
        } else {
            open()
        }
    }

    private fun toggleShelf(book: Book) {
        if (viewModel.inBookshelf) {
            viewModel.delBook(success = {
                setResult(Activity.RESULT_OK)
                finish()
            })
        } else {
            viewModel.addToBookshelf(success = {
                isInBookshelf = true
                toastOnUi("已加入书架")
            })
        }
    }

    private fun showDownloadDialog(book: Book) {
        val playableChapters = detailChapters.filterNot { it.isVolume }
        if (book.isLocal || playableChapters.isEmpty()) {
            toastOnUi(if (book.isLocal) "本地作品不支持此下载方式" else "没有可下载的章节")
            return
        }
        val startInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("1")
            hint = "起始章节序号"
            isSingleLine = true
        }
        val endInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(playableChapters.size.toString())
            hint = "结束章节序号"
            isSingleLine = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
            addView(startInput, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            addView(endInput, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        AlertDialog.Builder(this)
            .setTitle("下载章节")
            .setMessage("共 ${playableChapters.size} 个章节，输入要缓存的起止序号。")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始下载") { _, _ ->
                val start = startInput.text.toString().toIntOrNull()
                val end = endInput.text.toString().toIntOrNull()
                if (start == null || end == null || start !in 1..playableChapters.size ||
                    end !in 1..playableChapters.size || start > end
                ) {
                    toastOnUi("章节范围无效")
                    return@setPositiveButton
                }
                if (!viewModel.inBookshelf) book.addType(BookType.notShelf)
                viewModel.saveBook(book) {
                    viewModel.saveChapterList {
                        CacheBook.start(
                            this,
                            book,
                            playableChapters[start - 1].index,
                            playableChapters[end - 1].index,
                        )
                        toastOnUi("已加入下载队列")
                    }
                }
            }
            .show()
    }

    private fun handleMoreAction(book: Book, which: Int) {
                when (which) {
                    0 -> copyText("作品名称", book.name)
                    1 -> copyText("作品地址", book.bookUrl)
                    2 -> runCatching {
                        startActivity<WebViewActivity> {
                            putExtra("url", book.bookUrl)
                            putExtra("title", book.name)
                        }
                    }.onFailure { toastOnUi("无法打开作品地址") }
                    3 -> {
                        val source = appDb.bookSourceDao.getBookSource(book.origin)
                        if (source == null || (source.loginUrl.isNullOrBlank() && source.loginUi.isNullOrBlank())) {
                            toastOnUi("该源没有登录功能")
                        } else {
                            startActivity<SourceLoginActivity> {
                                putExtra("key", book.origin)
                                putExtra("type", "bookSource")
                                putExtra("bookUrl", book.bookUrl)
                            }
                        }
                    }
                }
    }

    private fun copyText(label: String, value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(this, "已复制$label", Toast.LENGTH_SHORT).show()
    }

    /**
     * 仅当作品详情规则明确提供了人物主页 URL 时，才进入真实人物主页。
     * 没有主页 URL 的旧书源继续由详情页执行原有姓名搜索回退。
     */
    private fun openProfile(book: Book, profileName: String): Boolean {
        val name = profileName.trim()
        if (name.isBlank() || book.origin.isBlank()) return false
        val profileUrl = book.variableMap["profileUrl:$name"]
            ?: book.variableMap["profileUrl"]?.takeIf {
                name.equals(book.author.trim(), ignoreCase = true)
            }
            ?: return false
        if (profileUrl.isBlank()) return false

        val profile = Profile(
            sourceUrl = book.origin,
            sourceProfileId = Uri.parse(profileUrl).lastPathSegment?.takeIf(String::isNotBlank),
            name = name,
            profileUrl = profileUrl,
        )
        startActivity<ProfileDetailActivity> {
            putExtra(ProfileDetailActivity.EXTRA_PROFILE, GSON.toJson(profile))
        }
        return true
    }

    private fun openRelatedWork(work: SearchBook) {
        val currentBook = detailBook ?: return
        val resolvedOrigin = work.origin.takeIf { it.isNotBlank() } ?: currentBook.origin
        val source = appDb.bookSourceDao.getBookSource(resolvedOrigin)
            ?: appDb.bookSourceDao.getBookSource(currentBook.origin)
        val isVideoSource = source?.bookSourceType == BookSourceType.video
        if ((work.type and BookType.video) != 0 || isVideoSource) {
            val playlistBooks = authorWorks.map { item ->
                val itemOrigin = item.origin.takeIf { it.isNotBlank() } ?: currentBook.origin
                item.copy(
                    origin = itemOrigin,
                    type = if (isVideoSource) item.type or BookType.video else item.type
                )
            }
            val playbackBook = work.copy(
                origin = resolvedOrigin,
                type = if (isVideoSource) work.type or BookType.video else work.type
            )
            VideoPlay.openSearchBook(this, playbackBook, playlistBooks)
        } else {
            val playlistId = VideoPlay.registerVideoPlaylist(authorWorks, work.bookUrl, work.origin)
            startActivity<NewBookDetailActivity> {
                putExtra("name", work.name)
                putExtra("author", work.author)
                putExtra("bookUrl", work.bookUrl)
                putExtra("origin", work.origin)
                putExtra("coverUrl", work.coverUrl)
                putExtra("videoPlaylistId", playlistId)
                putExtra("fromAuthorOtherWorks", true)
            }
        }
    }
}
