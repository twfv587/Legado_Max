package io.legado.app.ui.video.player

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.widget.TextView
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ListView
import android.widget.ListAdapter
import io.legado.app.R
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.SearchBook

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
        onItemClickListener!!.finishDialog()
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

    /** 带封面的视频作品列表，供搜索、发现和书架入口共用。 */
    fun initVideoList(
        data: List<SearchBook>,
        onItemClickListener: OnListItemClickListener,
        initialSelection: Int = -1,
        title: String = "列表选集",
    ) {
        this.onItemClickListener = onItemClickListener
        val view = LayoutInflater.from(mContext).inflate(R.layout.switch_episode_video_dialog, null)
        view.findViewById<TextView>(R.id.listCount).text = "$title（${data.size}）"
        listView = view.findViewById(R.id.switch_dialog_list)
        setContentView(view)
        listView!!.adapter = SwitchVideoAdapter(
            mContext,
            data,
            titleProvider = { item -> (if (data.indexOf(item) == initialSelection) "▶ " else "") + item.name },
            coverProvider = { item -> item.coverUrl },
            selectedIndex = initialSelection,
        )
        if (initialSelection in data.indices) {
            listView!!.setSelectionFromTop(initialSelection, 0)
        }
        listView!!.onItemClickListener = this@ChoiceEpisodeDialog.OnItemClickListener()
        val dialogWindow = window
        val lp = dialogWindow!!.attributes
        val display = mContext.resources.displayMetrics
        lp.width = (display.widthPixels * 0.62).toInt()
        lp.height = display.heightPixels
        lp.gravity = Gravity.END
        dialogWindow.setAttributes(lp)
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
