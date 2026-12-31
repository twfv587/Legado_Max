package io.legado.app.ui.book.search

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.SearchKeyword
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.book.BookshelfMatcher
import io.legado.app.help.config.AppConfig
import io.legado.app.model.webBook.SearchModel
import io.legado.app.model.jsSource.JsProfileFilter
import io.legado.app.model.jsSource.JsProfileSortOption
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.Profile
import io.legado.app.model.jsSource.favoriteIdentityKey
import io.legado.app.model.jsSource.isJsSource
import io.legado.app.model.webBook.SourceSearchRecord
import io.legado.app.utils.ConflateLiveData
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(application: Application) : BaseViewModel(application) {
    val handler = Handler(Looper.getMainLooper())
    val upAdapterLiveData = MutableLiveData<String>()
    var searchBookLiveData = ConflateLiveData<List<SearchBook>>(1000)
    val searchScope: SearchScope = SearchScope(AppConfig.searchScope)
    var searchFinishLiveData = MutableLiveData<Boolean>()
    var isSearchLiveData = MutableLiveData<Boolean>()
    /** 书源状态记录 LiveData，驱动进度显示和诊断面板 */
    val sourceRecordsLiveData = MutableLiveData<List<SourceSearchRecord>>()
    /** 当前单书源搜索页由书源声明的原生排序/筛选选项。 */
    val searchSortOptionsLiveData = MutableLiveData<List<JsProfileSortOption>>(emptyList())
    val searchFilterOptionsLiveData = MutableLiveData<List<JsProfileFilter>>(emptyList())
    /** 人物搜索结果：只来自声明 profileSearch 的 JS 源，失败不影响作品结果。 */
    val searchProfilesLiveData = MutableLiveData<List<Profile>>(emptyList())
    var searchKey: String = ""
    var hasMore = true
    private var searchID = 0L
    private val searchModel = SearchModel(viewModelScope, object : SearchModel.CallBack {

        override fun getSearchScope(): SearchScope {
            return searchScope
        }

        override fun onSearchStart() {
            isSearchLiveData.postValue(true)
        }

        override fun onSearchSuccess(searchBooks: List<SearchBook>) {
            searchBookLiveData.postValue(searchBooks)
        }

        override fun onSearchProgress(completed: Int, total: Int, resultCount: Int) {
        }

        override fun onSearchFinish(isEmpty: Boolean, hasMore: Boolean) {
            this@SearchViewModel.hasMore = hasMore
            isSearchLiveData.postValue(false)
            searchFinishLiveData.postValue(isEmpty)
        }

        override fun onSearchCancel(exception: Throwable?) {
            isSearchLiveData.postValue(false)
            exception?.let {
                context.toastOnUi(it.localizedMessage)
            }
        }

        override fun onSourceStatesChanged(records: List<SourceSearchRecord>) {
            sourceRecordsLiveData.postValue(records)
        }

    })

    init {
        // 订阅 BookshelfMatcher 的刷新信号，转发为 upAdapterLiveData
        viewModelScope.launch {
            BookshelfMatcher.refreshSignal.collect {
                upAdapterLiveData.postValue("isInBookshelf")
            }
        }
    }

    fun isInBookShelf(book: SearchBook): Boolean {
        return BookshelfMatcher.isInShelf(book.bookUrl, book.name, book.author)
    }

    fun getBookShelfState(book: SearchBook): BookShelfState {
        return BookshelfMatcher.getState(book.name, book.author, book.bookUrl)
    }

    /** 读取当前单书源的搜索扩展选项；多源、传统 JSON 和旧 JS 源均返回空选项。 */
    suspend fun loadSearchOptions(key: String) {
        val result = withContext(Dispatchers.IO) {
            val parts = searchScope.getBookSourceParts()
            val source = parts.singleOrNull()?.getBookSource()
            if (source == null || !source.isJsSource()) {
                emptyList<JsProfileSortOption>() to emptyList<JsProfileFilter>()
            } else {
                val sorts = runCatching { JsSourceBook.getSearchSortsAwait(source, key) }
                    .getOrDefault(emptyList())
                val filters = runCatching { JsSourceBook.getSearchFiltersAwait(source, key) }
                    .getOrDefault(emptyList())
                sorts to filters
            }
        }
        searchSortOptionsLiveData.postValue(result.first)
        searchFilterOptionsLiveData.postValue(result.second)
    }

    /** 使用书源原生搜索条件重新搜索；SearchModel 会在后续分页中保留这些条件。 */
    fun searchWithOptions(key: String, sortKey: String?, filters: Map<String, String>) {
        execute {
            if (key.isNotEmpty()) {
                searchModel.cancelSearch()
                searchID = System.currentTimeMillis()
                searchBookLiveData.postValue(emptyList())
                searchKey = key
                hasMore = true
            }
            if (searchKey.isEmpty()) return@execute
            searchModel.setSearchOptions(sortKey, filters)
            searchModel.search(searchID, searchKey)
            searchProfiles(searchID, searchKey)
        }
    }

    fun search(key: String) {
        execute {
            if ((searchKey == key) || key.isNotEmpty()) {
                searchModel.cancelSearch()
                searchID = System.currentTimeMillis()
                searchBookLiveData.postValue(emptyList())
                searchKey = key
                hasMore = true
            }
            if (searchKey.isEmpty()) {
                return@execute
            }
            searchModel.search(searchID, searchKey)
            if (key.isNotEmpty()) searchProfiles(searchID, searchKey)
        }
    }

    /**
     * 并行向搜索范围内声明 profileSearch 的 JS 源查人物。
     * 未声明的源不调用；单源失败/超时只丢该源人物，作品结果照常。
     */
    private fun searchProfiles(id: Long, key: String) {
        searchProfilesLiveData.postValue(emptyList())
        viewModelScope.launch {
            val profiles = runCatching {
                withContext(Dispatchers.IO) {
                    val sources = searchScope.getBookSourceParts()
                        .mapNotNull { it.getBookSource() }
                        .filter { it.isJsSource() }
                    val gate = Semaphore(4)
                    coroutineScope {
                        sources.map { source ->
                            async {
                                gate.withPermit {
                                    runCatching {
                                        withTimeout(20_000L) {
                                            JsSourceBook.searchProfilesAwait(source, key, 1)
                                        }
                                    }.getOrDefault(emptyList())
                                }
                            }
                        }.awaitAll().flatten()
                    }
                }
            }.getOrDefault(emptyList())
            if (id == searchID) {
                searchProfilesLiveData.postValue(
                    profiles.distinctBy { it.favoriteIdentityKey() }
                )
            }
        }
    }

    fun stop() {
        searchModel.cancelSearch()
    }

    fun pause() {
        searchModel.pause()
    }

    fun resume() {
        searchModel.resume()
    }

    fun saveSearchKey(key: String) {
        execute {
            appDb.searchKeywordDao.get(key)?.let {
                it.usage += 1
                it.lastUseTime = System.currentTimeMillis()
                appDb.searchKeywordDao.update(it)
            } ?: appDb.searchKeywordDao.insert(SearchKeyword(key, 1))
        }
    }

    fun clearHistory() {
        execute {
            appDb.searchKeywordDao.deleteAll()
        }
    }

    fun deleteHistory(searchKeyword: SearchKeyword) {
        execute {
            appDb.searchKeywordDao.delete(searchKeyword)
        }
    }

    fun addToBookshelf(book: SearchBook) {
        execute {
            val bookEntity = book.toBook()
            appDb.bookDao.insert(bookEntity)
            // BookshelfMatcher 会通过 flowShelfKeys() 自动感知 DB 变化并刷新
        }.onError {
            AppLog.put("加入书架失败", it)
        }
    }

    override fun onCleared() {
        super.onCleared()
        searchModel.close()
    }

}