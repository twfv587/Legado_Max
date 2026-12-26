package io.legado.app.ui.book.explore.compose

import android.content.Context
import android.graphics.Color\nimport android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.glide.CoverLoader
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.defaultWorkCoverAspect
import kotlin.math.roundToInt

/**
 * 真正由 Android View 组成的网格作品卡片。
 * 封面加载复用 CoverLoader；不包含 ComposeView，也不持有页面/DecorView 模糊采样源。
 */
class NativeWorkGridCardView(context: Context) : MaterialSurfaceView(context) {

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }
    private val coverFrame = FrameLayout(context)
    private val cover = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
        setBackgroundColor(resolveColor(android.R.attr.colorBackground, Color.DKGRAY))
    }
    private val overlayTitle = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 11f
        maxLines = 2
        gravity = Gravity.BOTTOM or Gravity.START
        setPadding(dp(7), dp(18), dp(7), dp(6))
        setBackgroundColor(0x99000000.toInt())
        visibility = View.GONE
    }
    private val categoryBadge = badgeTextView()\n    private val durationBadge = badgeTextView()\n    private val title = TextView(context).apply {
        textSize = 13f
        maxLines = 2
        minLines = 2
        setTextColor(resolveColor(android.R.attr.textColorPrimary, Color.WHITE))
        setPadding(0, dp(2), 0, 0)
    }
    private val subtitle = TextView(context).apply {
        textSize = 11f
        maxLines = 2
        minLines = 2
        setTextColor(resolveColor(android.R.attr.textColorSecondary, Color.LTGRAY))
    }
    private var coverAspect = 1f\n    private var fixedCoverHeightPx: Int? = null\n    private var boundKey: String? = null
    private var boundBook: SearchBook? = null

    init {
        setMaterialTarget(io.legado.app.help.config.SurfaceMaterialConfig.TARGET_CARD)
        setCornerRadiusDp(14f)
        clipChildren = true
        clipToPadding = true
        content.addView(coverFrame, LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ))
        coverFrame.addView(cover, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT
        ))
        coverFrame.addView(overlayTitle, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        content.addView(title, LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ))
        content.addView(subtitle, LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ))
        addView(content, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ))
        isClickable = true
        isFocusable = true
    }

    fun bind(
        book: SearchBook,
        data: WorkCardData,
        aspectOverride: Float?,
        coverSlotHeightDp: Float?,
        showTitleBelow: Boolean,
        titleOnCover: String?,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)?,
    ) {
        val aspect = (aspectOverride ?: data.coverAspect)
            ?.takeIf { it in 0.5f..1.9f }
            ?: defaultWorkCoverAspect(data.mediaKind)
        val coverHeight = coverSlotHeightDp?.let(::dp) ?: (resources.displayMetrics.widthPixels / resources.displayMetrics.density / aspect).roundToInt().let(::dp)
        coverFrame.layoutParams = (coverFrame.layoutParams as LinearLayout.LayoutParams).apply {
            height = coverHeight
        }
        coverFrame.requestLayout()

        val key = listOf(book.origin, book.bookUrl, book.coverUrl, book.name, book.author).joinToString("|")
        if (boundKey != key) {
            boundKey = key
            boundBook = book
            CoverLoader.load(cover, book, fixedRatio = false)
        }
        val label = titleOnCover?.takeIf(String::isNotBlank)
        overlayTitle.text = label.orEmpty()\n        categoryBadge.text = data.coverBadge.orEmpty()\n        categoryBadge.visibility = if (data.coverBadge.isNullOrBlank()) View.GONE else View.VISIBLE\n        durationBadge.text = data.duration.orEmpty()\n        durationBadge.visibility = if (data.duration.isNullOrBlank()) View.GONE else View.VISIBLE
        overlayTitle.visibility = if (label == null) View.GONE else View.VISIBLE
        title.text = data.title
        title.visibility = if (showTitleBelow) View.VISIBLE else View.GONE
        subtitle.text = data.subtitle.orEmpty()
        subtitle.visibility = if (showTitleBelow) View.VISIBLE else View.GONE
        setOnClickListener { onClick() }
        setOnLongClickListener {
            onLongClick?.invoke()
            onLongClick != null
        }
        refreshMaterial()
    }

    private fun badgeTextView() = TextView(context).apply {\n        setTextColor(Color.WHITE)\n        textSize = 10f\n        maxLines = 1\n        setPadding(dp(6), dp(3), dp(6), dp(3))\n        background = GradientDrawable().apply {\n            cornerRadius = dp(5).toFloat()\n            setColor(0xB3000000.toInt())\n        }\n        visibility = View.GONE\n    }\n\n    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun resolveColor(attribute: Int, fallback: Int): Int {
        val value = TypedValue()
        if (!context.theme.resolveAttribute(attribute, value, true)) return fallback
        return when {
            value.resourceId != 0 -> runCatching {
                androidx.core.content.ContextCompat.getColor(context, value.resourceId)
            }.getOrDefault(fallback)
            value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT -> value.data
            else -> fallback
        }
    }
}
