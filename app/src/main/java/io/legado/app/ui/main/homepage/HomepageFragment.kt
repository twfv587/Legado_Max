package io.legado.app.ui.main.homepage

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import io.legado.app.ui.book.explore.WorkListActivity
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.main.MainActivity
import io.legado.app.ui.main.MainFragmentInterface
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.utils.startActivity

/**
 * 首页 Fragment。
 *
 * 首页使用真实 HomepageViewModel 和书源模块数据：
 * - 作品内容由已添加到首页的书源模块通过 ExploreBooksUseCase 加载；
 * - 作品点击进入新版作品详情页；
 * - 模块标题点击进入对应书源的新版作品列表页；
 * - 模块管理、刷新、分页和书源同步由 HomepageScreen / HomepageViewModel 负责。
 */
class HomepageFragment() : Fragment(), MainFragmentInterface {

    private var bottomPaddingPx by mutableIntStateOf(0)
    private val homepageViewModel by viewModels<HomepageViewModel>()

    constructor(position: Int) : this() {
        arguments = Bundle().apply { putInt("position", position) }
    }

    override val position: Int? get() = arguments?.getInt("position")

    override fun updateMainBottomPadding(bottomPadding: Int) {
        bottomPaddingPx = bottomPadding
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        bottomPaddingPx = (activity as? MainActivity)?.mainContentBottomPadding() ?: 0
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                LegadoTheme {
                    HomepageScreen(
                        viewModel = homepageViewModel,
                        bottomPaddingPx = bottomPaddingPx,
                        onBookClick = { name, author, bookUrl, origin, coverPath, type ->
                            requireContext().startActivity<NewBookDetailActivity> {
                                putExtra("name", name)
                                putExtra("author", author)
                                putExtra("bookUrl", bookUrl)
                                putExtra("origin", origin)
                                putExtra("coverPath", coverPath)
                                putExtra("type", type)
                            }
                        },
                        onModuleHeaderClick = { title, sourceUrl, exploreUrl ->
                            requireContext().startActivity<WorkListActivity> {
                                putExtra("sourceUrl", sourceUrl)
                                putExtra("exploreUrl", exploreUrl.orEmpty())
                                putExtra("exploreName", title ?: "作品列表")
                            }
                        },
                    )
                }
            }
        }
    }
}
