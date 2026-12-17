package io.legado.app.ui.video.player

import android.content.Context
import android.graphics.Typeface
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.ImageView
import com.bumptech.glide.Glide
import io.legado.app.R

class SwitchVideoAdapter<T>(
    context: Context,
    private val dataList: List<T>,
    private val coverProvider: ((T) -> String?)? = null,
    private val selectedIndex: Int = -1,
    private val titleProvider: (T) -> String = { it.toString() },
) : ArrayAdapter<T>(context, 0, dataList) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.switch_video_dialog_item, parent, false)
        val textView = view.findViewById<TextView>(R.id.text1)
        val imageView = view.findViewById<ImageView>(R.id.cover)
        val item = dataList[position]
        textView.text = titleProvider(item)
        textView.isSelected = position == selectedIndex
        textView.setTypeface(null, if (position == selectedIndex) Typeface.BOLD else Typeface.NORMAL)
        textView.setTextColor(if (position == selectedIndex) Color.rgb(76, 175, 80) else Color.WHITE)
        coverProvider?.invoke(item)?.takeIf { it.isNotBlank() }?.let { cover ->
            imageView.visibility = View.VISIBLE
            Glide.with(context).load(cover).centerCrop().into(imageView)
        } ?: run {
            imageView.visibility = View.GONE
            Glide.with(context).clear(imageView)
        }
        return view
    }
}
