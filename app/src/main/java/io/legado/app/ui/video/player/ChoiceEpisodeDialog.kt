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

    /** 带封面的视频作品列表：横竖屏统一采用贴近底边的横向卡片。 */
    fun initVideoList(
        data: List<SearchBook>,
        onItemClickListener: OnListItemClickListener,
        initialSelection: Int = -1,
        title: String = "列表选集",
        horizontal: Boolean = false,
    ) {
        this.onItemClickListener = onItemClickListener
        val inflater = LayoutInflater.from(mContext)
        val display = mContext.resources.displayMetrics
        val density = display.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val isBlackGold = AppConfig.isNightTheme &&
            !AppConfig.isEInkMode &&
            ThemeConfig.getDurConfig(mContext).themeName == "黑金"
        val accentColor = if (isBlackGold) {
            ThemeStore.accentColor(mContext)
        } else {
            Color.rgb(76, 230, 110)
        }
        val panelColor = if (isBlackGold) 0xF017181A.toInt() else 0xE6121212.toInt()
        val cardColor = if (isBlackGold) 0xFF1B1C1F.toInt() else 0xFF151A22.toInt()
        val secondaryStrokeColor = if (isBlackGold) 0xFF343438.toInt() else 0x665A6472
        val contentColor = if (isBlackGold) 0xFFF2F0EB.toInt() else Color.WHITE
        val videoAdapter = SwitchVideoAdapter(
            mContext,
            data,
            titleProvider = { item ->
                (if (data.indexOf(item) == initialSelection) "▶ " else "") + item.name
            },
            coverProvider = { item -> item.coverUrl },
            selectedIndex = initialSelection,
        )
        if (horizontal) {
            val root = LinearLayout(mContext).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setBackgroundColor(panelColor)
            }
            val header = TextView(mContext).apply {
                text = "$title（${data.size}）"
                setTextColor(if (isBlackGold) 0xFFF2F0EB.toInt() else 0xCCFFFFFF.toInt())
                textSize = 14f
                setPadding(dp(4), dp(2), dp(4), dp(8))
            }
            root.addView(header, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            val scroll = HorizontalScrollView(mContext).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            val cards = LinearLayout(mContext).apply { orientation = LinearLayout.HORIZONTAL }
            data.forEachIndexed { position, item ->
                val selected = position == initialSelection
                val card = LinearLayout(mContext).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(cardColor)
                        cornerRadius = dp(12).toFloat()
                        setStroke(dp(if (selected) 3 else 1), if (selected) accentColor else secondaryStrokeColor)
                    }
                    setPadding(dp(3), dp(3), dp(3), dp(3))
                    isClickable = true
                    isFocusable = true
                }
                val cover = ImageView(mContext).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = item.name
                }
                item.coverUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    Glide.with(mContext).load(url).centerCrop().into(cover)
                }
                card.addView(cover, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                ))
                val label = TextView(mContext).apply {
                    text = item.name
                    setTextColor(contentColor)
                    textSize = 13f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER_VERTICAL
                    setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setPadding(dp(8), 0, dp(6), 0)
                    if (selected) setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_play_24dp, 0)
                }
                card.addView(label, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
                ))
                cards.addView(card, LinearLayout.LayoutParams(dp(184), dp(132)).apply {
                    marginEnd = dp(10)
                })
                card.setOnClickListener {
                    dismiss()
                    this@ChoiceEpisodeDialog.onItemClickListener?.onItemClick(position)
                }
            }
            scroll.addView(cards, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            root.addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            setContentView(root)
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setDimAmount(0.35f)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, dp(176))
            // 底部控制栏由 Activity 在弹窗显示期间收起，卡片列表直接贴近屏幕底边。
            window?.setGravity(Gravity.BOTTOM)
            window?.attributes = window?.attributes?.apply { y = 0 }
        } else {
            val view: View = inflater.inflate(R.layout.switch_episode_video_dialog, null)
            view.findViewById<TextView>(R.id.listCount).text = "$title（${data.size}）"
            listView = view.findViewById(R.id.switch_dialog_list)
            // 底部弹窗高度小于全屏，列表使用剩余空间，避免标题挤出窗口。
            listView!!.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setContentView(view)
            listView!!.adapter = videoAdapter
            if (initialSelection in data.indices) {
                listView!!.setSelectionFromTop(initialSelection, 0)
            }
            listView!!.onItemClickListener = this@ChoiceEpisodeDialog.OnItemClickListener()
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setDimAmount(0.35f)
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (display.heightPixels * 0.58f).toInt())
            window?.setGravity(Gravity.BOTTOM)
        }
    }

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
