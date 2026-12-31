@file:Suppress("DEPRECATION")

package io.legado.app.ui.book.toc

import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewOutlineProvider
import androidx.activity.viewModels
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentPagerAdapter
import com.google.android.material.tabs.TabLayout
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.data.entities.Book
import io.legado.app.databinding.ActivityChapterListBinding
import io.legado.app.help.book.isLocalTxt
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.lib.theme.primaryTextColor
import io.legado.app.model.ReadBook
import io.legado.app.ui.about.AppLogDialog
import io.legado.app.ui.book.toc.rule.TxtTocRuleDialog
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.theme.GradientBackground
import io.legado.app.ui.widget.dialog.WaitDialog
import io.legado.app.utils.applyTint
import io.legado.app.utils.gone
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.viewbindingdelegate.viewBinding
import io.legado.app.utils.visible

/**
 * 目录（底部升起弹窗）
 *
 * 仍是完整目录页：目录/书签双页签、搜索、溢出菜单（倒序、替换、字数、
 * 折叠卷名、完整章节名、TXT 目录规则、书签导出与搜索范围等）全部保留，
 * 只是窗口改为透明压暗 + 内容锚定底部，点击上方空白或返回关闭。
 * imageBg/gradientBg 关闭，避免 BaseActivity 把整窗铺成不透明背景盖住原页面，
 * 主题背景改铺在弹窗容器上（见 setupSheet）。
 */
class TocActivity : VMBaseActivity<ActivityChapterListBinding, TocViewModel>(
    imageBg = false,
    gradientBg = false
),
    TxtTocRuleDialog.CallBack {

    override val binding by viewBinding(ActivityChapterListBinding::inflate)
    override val viewModel by viewModels<TocViewModel>()

    private lateinit var tabLayout: TabLayout
    private var menu: Menu? = null
    private var searchView: SearchView? = null
    private val waitDialog by lazy { WaitDialog(this) }
    private val exportDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            when (it.requestCode) {
                1 -> viewModel.saveBookmark(uri)
                2 -> viewModel.saveBookmarkMd(uri)
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        setupSheet()
        tabLayout = binding.titleBar.findViewById(R.id.tab_layout)
        binding.viewPager.adapter = TabFragmentPageAdapter()
        tabLayout.setupWithViewPager(binding.viewPager)
        tabLayout.tabGravity = TabLayout.GRAVITY_CENTER
        setupTabPills()
        viewModel.bookData.observe(this) {
            menu?.setGroupVisible(R.id.menu_group_text, it.isLocalTxt)
        }
        intent.getStringExtra("bookUrl")?.let {
            viewModel.initBook(it)
        }
    }

    /**
     * 目录/书签页签选中背景：不用系统指示器（宽度只跟文字走、没有内边距，
     * 选中背景会被压变形），改成每个页签自带的规整胶囊背景，
     * 选中时单层半透强调色填充 + 淡描边，未选中透明。只动按钮形状，
     * 不动弹窗整体背景。
     */
    private fun setupTabPills() {
        tabLayout.setSelectedTabIndicatorHeight(0)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun pill(): StateListDrawable {
            val selected = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.argb(56, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                setStroke(dp(1), Color.argb(115, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            }
            return StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_selected),
                    InsetDrawable(selected, dp(10), dp(7), dp(10), dp(7))
                )
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            }
        }
        for (i in 0 until tabLayout.tabCount) {
            tabLayout.getTabAt(i)?.view?.background = pill()
        }
        tabLayout.setTabTextColors(
            Color.argb(160, Color.red(primaryTextColor), Color.green(primaryTextColor), Color.blue(primaryTextColor)),
            primaryTextColor
        )
    }

    /**
     * 底部弹窗外观：窗口与 decor 透明（透出并压暗原页面），主题背景只铺弹窗容器，
     * 顶部 28dp 圆角裁剪；点击上方空白关闭。目录页原有功能一律不动。
     */
    private fun setupSheet() {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.decorView.background = ColorDrawable(Color.TRANSPARENT)
        binding.tocDismissArea.setOnClickListener { finish() }
        val sheet = binding.tocSheet
        val signature = ThemeConfig.getBackgroundSignature(this)
        sheet.background = signature?.let { ThemeConfig.getCachedBgImage(it) }
            ?: GradientBackground.drawable(this, backgroundColor, accentColor)
            ?: ColorDrawable(backgroundColor)
        val radius = 28f * resources.displayMetrics.density
        sheet.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                // 底部多伸出一个圆角半径，只让顶部两角变圆
                outline.setRoundRect(0, 0, view.width, view.height + radius.toInt(), radius)
            }
        }
        sheet.clipToOutline = true
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.book_toc, menu)
        this.menu = menu
        val search = menu.findItem(R.id.menu_search)
        searchView = (search.actionView as SearchView).apply {
            applyTint(primaryTextColor)
            maxWidth = resources.displayMetrics.widthPixels
            onActionViewCollapsed()
            setOnCloseListener {
                tabLayout.visible()
                false
            }
            setOnSearchClickListener { tabLayout.gone() }
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String): Boolean {
                    viewModel.searchKey = query
                    return false
                }

                override fun onQueryTextChange(newText: String): Boolean {
                    viewModel.searchKey = newText
                    if (tabLayout.selectedTabPosition == 1) {
                        viewModel.startBookmarkSearch(newText)
                    } else {
                        viewModel.startChapterListSearch(newText)
                    }
                    return false
                }
            })
            setOnQueryTextFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    searchView?.isIconified = true
                }
            }
        }
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        if (tabLayout.selectedTabPosition == 1) {
            menu.setGroupVisible(R.id.menu_group_bookmark, true)
            menu.setGroupVisible(R.id.menu_group_toc, false)
            menu.setGroupVisible(R.id.menu_group_text, false)
            menu.findItem(R.id.menu_bookmark_search_chapter_name)?.isChecked =
                viewModel.searchChapterName
            menu.findItem(R.id.menu_bookmark_search_book_text)?.isChecked =
                viewModel.searchBookText
            menu.findItem(R.id.menu_bookmark_search_content)?.isChecked =
                viewModel.searchContent
        } else {
            menu.setGroupVisible(R.id.menu_group_bookmark, false)
            menu.setGroupVisible(R.id.menu_group_toc, true)
            menu.setGroupVisible(R.id.menu_group_text, viewModel.bookData.value?.isLocalTxt == true)
        }
        menu.findItem(R.id.menu_use_replace)?.isChecked =
            AppConfig.tocUiUseReplace
        menu.findItem(R.id.menu_load_word_count)?.isChecked =
            AppConfig.tocCountWords
        menu.findItem(R.id.menu_collapse_volume_name)?.isChecked =
            AppConfig.tocCollapseVolumeName
        menu.findItem(R.id.menu_show_full_chapter_name)?.isChecked =
            AppConfig.tocShowFullChapterName
        menu.findItem(R.id.menu_split_long_chapter)?.isChecked =
            viewModel.bookData.value?.getSplitLongChapter() == true
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_toc_regex -> showDialogFragment(
                TxtTocRuleDialog(viewModel.bookData.value?.tocUrl)
            )

            R.id.menu_split_long_chapter -> {
                viewModel.bookData.value?.let { book ->
                    item.isChecked = !item.isChecked
                    book.setSplitLongChapter(item.isChecked)
                    upBookAndToc(book)
                }
            }

            R.id.menu_reverse_toc -> viewModel.reverseToc {
                viewModel.chapterListCallBack?.upChapterList(searchView?.query?.toString())
                setResult(RESULT_OK, Intent().apply {
                    putExtra("index", it.durChapterIndex)
                    putExtra("chapterPos", 0)
                })
            }

            R.id.menu_use_replace -> {
                AppConfig.tocUiUseReplace = !item.isChecked
                viewModel.chapterListCallBack?.clearDisplayTitle()
                viewModel.chapterListCallBack?.upChapterList(searchView?.query?.toString())
            }

            R.id.menu_load_word_count -> {
                AppConfig.tocCountWords = !item.isChecked
                viewModel.upChapterListAdapter()
            }

            R.id.menu_collapse_volume_name -> {
                AppConfig.tocCollapseVolumeName = !item.isChecked
                viewModel.chapterListCallBack?.upChapterList(searchView?.query?.toString())
            }

            R.id.menu_show_full_chapter_name -> {
                AppConfig.tocShowFullChapterName = !item.isChecked
                viewModel.upChapterListAdapter()
            }

            R.id.menu_export_bookmark -> exportDir.launch {
                requestCode = 1
            }

            R.id.menu_export_md -> exportDir.launch {
                requestCode = 2
            }

            R.id.menu_bookmark_search_chapter_name -> {
                item.isChecked = !item.isChecked
                viewModel.searchChapterName = item.isChecked
                viewModel.startBookmarkSearch(searchView?.query?.toString())
            }

            R.id.menu_bookmark_search_book_text -> {
                item.isChecked = !item.isChecked
                viewModel.searchBookText = item.isChecked
                viewModel.startBookmarkSearch(searchView?.query?.toString())
            }

            R.id.menu_bookmark_search_content -> {
                item.isChecked = !item.isChecked
                viewModel.searchContent = item.isChecked
                viewModel.startBookmarkSearch(searchView?.query?.toString())
            }

            R.id.menu_log -> showDialogFragment<AppLogDialog>()
        }
        return super.onCompatOptionsItemSelected(item)
    }

    override fun onTocRegexDialogResult(tocRegex: String) {
        viewModel.bookData.value?.let { book ->
            book.tocUrl = tocRegex
            upBookAndToc(book)
        }
    }

    private fun upBookAndToc(book: Book) {
        waitDialog.show()
        viewModel.upBookTocRule(book) {
            waitDialog.dismiss()
            if (ReadBook.book == book) {
                if (it == null) {
                    ReadBook.upMsg(null)
                } else {
                    ReadBook.upMsg("LoadTocError:${it.localizedMessage}")
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private inner class TabFragmentPageAdapter :
        FragmentPagerAdapter(supportFragmentManager, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT) {

        override fun getItem(position: Int): Fragment {
            return when (position) {
                1 -> BookmarkFragment()
                else -> ChapterListFragment()
            }
        }

        override fun getCount(): Int {
            return 2
        }

        override fun getPageTitle(position: Int): CharSequence {
            return when (position) {
                1 -> getString(R.string.bookmark)
                else -> getString(R.string.chapter_list)
            }
        }

    }

}
