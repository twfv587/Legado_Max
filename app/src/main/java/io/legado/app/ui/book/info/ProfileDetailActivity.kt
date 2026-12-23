package io.legado.app.ui.book.info

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.legado.app.base.BaseComposeActivity
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import io.legado.app.exception.NoStackTraceException
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.ui.book.search.SearchActivity
import io.legado.app.utils.GSON
import io.legado.app.utils.startActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 来源内真实人物主页。人物资料与人物作品分别调用书源声明的能力接口。 */
class ProfileDetailActivity : BaseComposeActivity() {
    private var profile by mutableStateOf<Profile?>(null)
    private var works by mutableStateOf<List<SearchBook>>(emptyList())
    private var loading by mutableStateOf(true)
    private var hasMore by mutableStateOf(false)
    private var page by mutableStateOf(1)
    private var nextWorksPageUrl: String? = null
    private var error by mutableStateOf<String?>(null)
    private var loadingMore by mutableStateOf(false)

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
        refreshProfile(initial)
    }

    private fun refreshProfile(initial: Profile) {
        loading = true
        error = null
        works = emptyList()
        page = 1
        nextWorksPageUrl = null
        hasMore = false
        lifecycleScope.launch {
            runCatching {
                val source = withContext(Dispatchers.IO) {
                    appDb.bookSourceDao.getBookSource(sourceUrl)
                } ?: throw NoStackTraceException("找不到人物所属书源")
                val capabilities = JsSourceBook.getProfileCapabilitiesAwait(source)
                    ?: throw NoStackTraceException("书源未声明人物能力")
                var resolved = initial
                if (capabilities.capabilities.profileDetail) {
                    resolved = JsSourceBook.getProfileAwait(source, initial)
                }
                val firstPage = if (capabilities.capabilities.profileWorks) {
                    JsSourceBook.getProfileWorksAwait(source, resolved, 1)
                } else null
                resolved to firstPage
            }.onSuccess { (resolved, firstPage) ->
                profile = resolved
                works = firstPage?.items.orEmpty()
                page = firstPage?.page ?: 1
                hasMore = firstPage?.hasNext == true
                nextWorksPageUrl = firstPage?.nextPageUrl
                loading = false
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
                val source = withContext(Dispatchers.IO) {
                    appDb.bookSourceDao.getBookSource(sourceUrl)
                } ?: throw NoStackTraceException("找不到人物所属书源")
                JsSourceBook.getProfileWorksAwait(source, current, page + 1, nextWorksPageUrl)
            }.onSuccess {
                works = works + it.items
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
            onOpenWork = ::openWork,
            onSearch = { SearchActivity.start(this, current.name) },
            profile = current,
            hasMore = hasMore,
            onLoadMore = ::loadMore,
            loadingMore = loadingMore,
            backLabel = "返回人物列表",
        )
    }

    private fun openWork(book: SearchBook) {
        startActivity<NewBookDetailActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
        }
    }

    companion object {
        const val EXTRA_PROFILE = "profileJson"
    }
}
