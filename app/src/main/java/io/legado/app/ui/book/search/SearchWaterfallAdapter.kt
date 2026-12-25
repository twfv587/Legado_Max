package io.legado.app.ui.book.search

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.recyclerview.widget.DiffUtil
import io.legado.app.base.adapter.DiffRecyclerAdapter
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.data.entities.SearchBook
import io.legado.app.databinding.ItemSearchWaterfallBinding
import io.legado.app.domain.model.BookShelfState
import io.legado.app.ui.book.explore.compose.ExploreShowWaterfallItem
import io.legado.app.ui.theme.LegadoTheme

/**
 * 搜索结果瀑布流适配器。
 *
 * 直接复用发现列表的瀑布流卡片和真实封面比例加载逻辑；
 * 搜索数据仍由 SearchActivity 的原始搜索流程统一维护。
 */
class SearchWaterfallAdapter(
    context: Context,
    private val callBack: SearchAdapter.CallBack,
) : DiffRecyclerAdapter<SearchBook, ItemSearchWaterfallBinding>(context) {

    override val keepScrollPosition = true

    /**
     * 开始新的关键词搜索前回到顶部。
     * 同一次搜索的增量结果仍由 keepScrollPosition 保留当前位置。
     */
    fun resetScrollPosition() {
        recyclerView?.stopScroll()
        recyclerView?.scrollToPosition(0)
    }

    override val diffItemCallback: DiffUtil.ItemCallback<SearchBook>
        get() = object : DiffUtil.ItemCallback<SearchBook>() {
            override fun areItemsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean =
                oldItem.name == newItem.name &&
                    oldItem.author == newItem.author

            override fun areContentsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean =
                false
        }

    override fun getViewBinding(parent: ViewGroup): ItemSearchWaterfallBinding {
        return ItemSearchWaterfallBinding.inflate(inflater, parent, false).apply {
            composeView.setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
            )
        }
    }

    override fun registerListener(
        holder: ItemViewHolder,
        binding: ItemSearchWaterfallBinding,
    ) {
        // 点击和长按由 Compose 的 ExploreShowWaterfallItem 统一处理。
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemSearchWaterfallBinding,
        item: SearchBook,
        payloads: MutableList<Any>,
    ) {
        binding.composeView.setContent {
            LegadoTheme {
                SearchWaterfallCard(
                    book = item,
                    shelfState = callBack.getBookShelfState(item),
                    onBookClick = {
                        callBack.showBookInfo(
                            item.name,
                            item.author,
                            item.bookUrl,
                            item.origin,
                        )
                    },
                    onBookLongClick = { callBack.onBookLongClick(item) },
                )
            }
        }
    }
}

@Composable
private fun SearchWaterfallCard(
    book: SearchBook,
    shelfState: BookShelfState,
    onBookClick: () -> Unit,
    onBookLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val displayBook = remember(book.bookUrl, book.origin, book.coverUrl, book.name, book.author, book.intro) {
        book.copy(intro = book.trimIntro(context))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp),
    ) {
        ExploreShowWaterfallItem(
            book = displayBook,
            shelfState = shelfState,
            columnCount = 2,
            onBookClick = onBookClick,
            onBookLongClick = onBookLongClick,
            modifier = Modifier.fillMaxWidth(),
        )
        if (book.origins.isNotEmpty()) {
            Text(
                text = book.origins.size.toString(),
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
