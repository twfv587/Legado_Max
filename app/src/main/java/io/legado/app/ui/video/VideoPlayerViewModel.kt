package io.legado.app.ui.video

import android.app.Application
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.MutableLiveData
import com.script.rhino.runScriptWithContext
import io.legado.app.base.BaseViewModel
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.constant.BookType
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.RssSource
import io.legado.app.model.VideoPlay
import io.legado.app.ui.login.SourceLoginJsExtensions
import io.legado.app.utils.toastOnUi

class VideoPlayerViewModel(application: Application) : BaseViewModel(application) {
    val upStarMenuData = MutableLiveData<Boolean>()
    /** 退出播放器但不加入书架：保留 notShelf 书籍记录与视频缓存，交给临时缓存管理。 */
    fun keepAsTemporary(success: (() -> Unit)?) {
        // 先捕获当前书，异步执行时 VideoPlay.book 可能已切到下一会话
        val book = VideoPlay.book
        execute {
            book?.let {
                it.type = it.type or BookType.notShelf
                appDb.bookDao.insert(it)
            }
        }.onSuccess {
            success?.invoke()
        }.onError {
            // 调用方靠 success 继续 finish，失败也必须回调，否则用户退不出播放器
            AppLog.put("保留临时书籍记录失败", it)
            success?.invoke()
        }
    }

    fun addToBookshelf(book: SearchBook, success: (() -> Unit)? = null) {
        execute {
            VideoPlay.prepareSearchBookForBookshelf(book)
        }.onSuccess {
            success?.invoke()
        }.onError {
            AppLog.put("加入书架失败", it)
            context.toastOnUi("加入书架失败：${it.localizedMessage}")
        }
    }

    fun addFavorite(success: () -> Unit) {
        execute {
            VideoPlay.rssStar ?: VideoPlay.rssRecord?.toStar()?.let {
                appDb.rssStarDao.insert(it)
                VideoPlay.rssStar = it
            }
        }.onSuccess {
            upStarMenuData.postValue(true)
            success.invoke()
        }.onError {
            AppLog.put("加入收藏失败", it)
            context.toastOnUi("加入收藏失败：${it.localizedMessage}")
        }
    }

    fun updateFavorite(title: String?, group: String?) {
        execute {
            val existing = VideoPlay.rssStar
            (existing ?: VideoPlay.rssRecord?.toStar())?.let {
                it.title = title ?: it.title
                it.group = group ?: it.group
                // 由 record 新建的 star 还没入库，update 影响 0 行却会被当成已保存
                if (existing == null) {
                    appDb.rssStarDao.insert(it)
                } else {
                    appDb.rssStarDao.update(it)
                }
                VideoPlay.rssStar = it
            }
        }.onSuccess {
            upStarMenuData.postValue(true)
        }.onError {
            AppLog.put("更新收藏失败", it)
            context.toastOnUi("更新收藏失败：${it.localizedMessage}")
        }
    }

    fun delFavorite() {
        execute {
            VideoPlay.rssStar?.let {
                appDb.rssStarDao.delete(it.origin, it.link)
                VideoPlay.rssRecord = it.toRecord()
                VideoPlay.rssStar = null
            }
        }.onSuccess {
            upStarMenuData.postValue(true)
        }.onError {
            AppLog.put("删除收藏失败", it)
            context.toastOnUi("删除收藏失败：${it.localizedMessage}")
        }
    }

    fun upSource(success: (() -> Unit)? = null) {
        when (val source = VideoPlay.source) {
            is BookSource -> {
                // 查不到（源已被删）时保留旧源，不能把 VideoPlay.source 置空
                // 导致后续播放/登录/自定义按钮全部失效
                appDb.bookSourceDao.getBookSource(source.getKey())?.let {
                    VideoPlay.source = it
                }
            }
            is RssSource -> {
                appDb.rssSourceDao.getByKey(source.getKey())?.let {
                    VideoPlay.source = it
                }
            }
        }
        // 无论源类型与是否查到都回调，调用方靠它刷新菜单显隐
        success?.invoke()
    }

    fun onButtonClick(activity: AppCompatActivity, name: String, click: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val source = VideoPlay.source ?: return
        val book = VideoPlay.book ?: return
        execute {
            val java = SourceLoginJsExtensions(activity, source)
            runScriptWithContext {
                source.evalJS(click) {
                    put("result", null)
                    put("java", java)
                    put("book", book)
                }
            }
        }.onError {
            AppLog.put("${source.getTag()}: ${it.localizedMessage}", it)
            context.toastOnUi("$name click error\n${it.localizedMessage}")
        }
    }
}
