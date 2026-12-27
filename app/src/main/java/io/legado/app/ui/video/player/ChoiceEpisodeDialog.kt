package io.legado.app.ui.video.player

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.widget.TextView
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ListView
import android.widget.ListAdapter
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import com.bumptech.glide.Glide
import io.legado.app.R
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.ui.widgets.work.toWorkCardData

class ChoiceEpisodeDialog(private val mContext: Context) :
    Dialog(
        mContext,
        R.style.dialog_style,
    ) {
    private var listView: ListView? = null

    private var adapter: ListAdapter? = null

    private var onItemClickListener: OnListItemClickListener? = null

    private var data: List<BookChapter>? = null

    interface OnListItemClickListener {
        fun onItemClick(position: Int)
        fun finishDialog()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onStop() {
        onItemClickListener?.finishDialog()
        super.onStop()
    }

    @SuppressLint("SetTextI18n")
    fun initList(
        data: List<BookChapter>,
        onItemClickListener: OnListItemClickListener,
        initialSelection: Int = -1,
    ) {
        this.onItemClickListener = onItemClickListener
        this.data = data
        val inflater = LayoutInflater.from(mContext)
        val view: View = inflater.inflate(R.layout.switch_episode_video_dialog, null)
        view.findViewById<TextView>(R.id.listCount).text = "选集（${data.size}）"
        listView = view.findViewById(R.id.switch_dialog_list)
        setContentView(view)
        adapter = SwitchVideoAdapter(mContext, data) { item -> item.title }
        listView!!.setAdapter(adapter)
        if (initialSelection >= 0 && initialSelection < data.size) {
            listView!!.setSelectionFromTop(initialSelection, 0)
        }
        listView!!.onItemClickListener = this@ChoiceEpisodeDialog.OnItemClickListener()
        val dialogWindow = window
        val lp = dialogWindow!!.attributes
        val d = mContext.resources.displayMetrics // 获取屏幕宽、高用
        lp.width = (d.widthPixels * 0.4).toInt() // 宽度设置为屏幕的0.4
        lp.height = d.heightPixels
        lp.gravity = Gravity.END // 设置靠右对齐
        dialogWindow.setAttributes(lp)
    }

    /** 以与目录选集相同的右侧列表样式展示跨作品播放列表。 */
    fun initStringList(
        data: List<String>,
        onItemClickListener: OnListItemClickListener,
        initialSelection: Int = -1,
        title: String = "列表选集",
    ) {
        this.onItemClickListener = onItemClickListener
        val view = LayoutInflater.from(mContext).inflate(R.layout.switch_episode_video_dialog, null)
        view.findViewById<TextView>(R.id.listCount).text = "$title（${data.size}）"
        listView = view.findViewById(R.id.switch_dialog_list)
        setContentView(view)
        listView!!.adapter = SwitchVideoAdapter(mContext, data) { it }
        if (initialSelection in data.indices) {
            listView!!.setSelectionFromTop(initialSelection, 0)
        }
        listView!!.onItemClickListener = this@ChoiceEpisodeDialog.OnItemClickListener()
        val dialogWindow = window
        val lp = dialogWindow!!.attributes
        val display = mContext.resources.displayMetrics
        lp.width = (display.widthPixels * 0.4).toInt()
        lp.height = display.heightPixels
        lp.gravity = Gravity.END
        dialogWindow.setAttributes(lp)
    }

    /** 列表选集复用新版共享网格作品卡片，封面加载、材质和文字样式统一由通用卡片管理。 */
    fun initVideoList(
        data: List<SearchBook>,
        onItemClickListener: OnListItemClickListener,
        initialSelection: Int = -1,
        title: String = "列表选集",
        horizontal: Boolean = false,
    ) {
        this.onItemClickListener = onItemClickListener
        val display = mContext.resources.displayMetrics
        val density = display.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val root = LinearLayout(mContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.TRANSPARENT)
        }
        val header = TextView(mContext).apply {
            text = "$title（${data.size}）"
            setTextColor(ThemeStore.textColorPrimary(mContext))
            textSize = 14f
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        root.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        if (horizontal) {
            val scroll = HorizontalScrollView(mContext).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            val cards = LinearLayout(mContext).apply { orientation = LinearLayout.HORIZONTAL }
            data.forEachIndexed { position, item ->
                val selected = position == initialSelection
                val card = io.legado.app.ui.book.explore.compose.NativeWorkGridCardView(mContext)
                card.bind(
                    book = item,
                    data = item.toWorkCardData(),
                    aspectOverride = 16f / 9f,
                    coverSlotHeightDp = null,
                    showTitleBelow = true,
                    titleOnCover = if (selected) "正在播放" else null,
                    extras = io.legado.app.ui.widgets.work.WorkGridExtras(),
                    onClick = {
                        dismiss()
                        this@ChoiceEpisodeDialog.onItemClickListener?.onItemClick(position)
                    },
                    onLongClick = null,
                )
                cards.addView(card, LinearLayout.LayoutParams(dp(184), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(10)
                })
            }
            scroll.addView(cards, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            root.addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        } else {
            val recycler = androidx.recyclerview.widget.RecyclerView(mContext).apply {
                layoutManager = androidx.recyclerview.widget.LinearLayoutManager(mContext)
                overScrollMode = View.OVER_SCROLL_NEVER
                adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<PlaylistCardHolder>() {
                    override fun getItemCount() = data.size
                    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlaylistCardHolder {
                        val card = io.legado.app.ui.book.explore.compose.NativeWorkRowCardView(mContext)
                        return PlaylistCardHolder(card)
                    }
                    override fun onBindViewHolder(holder: PlaylistCardHolder, position: Int) {
                        val item = data[position]
                        holder.card.bind(
                            book = item,
                            data = item.toWorkCardData(),
                            extras = io.legado.app.ui.widgets.work.WorkRowExtras(),
                            onClick = {
                                dismiss()
                                this@ChoiceEpisodeDialog.onItemClickListener?.onItemClick(position)
                            },
                            onLongClick = null,
                        )
                        holder.itemView.isSelected = position == initialSelection
                    }
                }
            }
            root.addView(recycler, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            if (initialSelection in data.indices) {
                recycler.scrollToPosition(initialSelection)
            }
        }

        setContentView(root)
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        window?.setDimAmount(0.35f)
        window?.setLayout(
            if (horizontal) ViewGroup.LayoutParams.MATCH_PARENT else (display.widthPixels * 0.92f).toInt(),
            if (horizontal) dp(220) else (display.heightPixels * 0.72f).toInt(),
        )
        window?.setGravity(if (horizontal) Gravity.BOTTOM else Gravity.CENTER)
    }

    private class PlaylistCardHolder(
        val card: io.legado.app.ui.book.explore.compose.NativeWorkRowCardView,
    ) : androidx.recyclerview.widget.RecyclerView.ViewHolder(card)

    private inner class OnItemClickListener : AdapterView.OnItemClickListener {
        override fun onItemClick(
            adapterView: AdapterView<*>?,
            view: View?,
            position: Int,
            id: Long,
        ) {
            dismiss()
            onItemClickListener!!.onItemClick(position)
        }
    }
}
