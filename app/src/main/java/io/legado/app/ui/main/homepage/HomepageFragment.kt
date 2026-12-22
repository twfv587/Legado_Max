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
import io.legado.app.ui.main.MainActivity
import io.legado.app.ui.main.MainFragmentInterface
import io.legado.app.ui.theme.LegadoTheme

/**
 * 首页 Fragment。
 *
 * 当前接入新版首页布局预览；底层书源和解析逻辑保持不变，
 * 真实数据接入在首页视觉验收后分阶段完成。
 */
class HomepageFragment() : Fragment(), MainFragmentInterface {

    private var bottomPaddingPx by mutableIntStateOf(0)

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
                    HomepageV2Screen(
                        bottomPaddingPx = bottomPaddingPx,
                        onTestVideoDetail = {
                            io.legado.app.ui.book.search.SearchActivity.start(requireContext(), "Soficbof")
                        },
                    )
                }
            }
        }
    }
}
