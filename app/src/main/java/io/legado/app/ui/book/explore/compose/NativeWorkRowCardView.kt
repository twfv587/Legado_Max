package io.legado.app.ui.book.explore.compose

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.ViewOutlineProvider
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.glide.CoverLoader
import io.legado.app.help.config.SurfaceMaterialConfig
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.WorkRowExtras
import io.legado.app.ui.widgets.work.defaultWorkCoverAspect
import kotlin.math.roundToInt

/** Native Android row card. All visual content is a View; no ComposeView is hosted here. */
class NativeWorkRowCardView(context: Context) : MaterialSurfaceView(context) {

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(10), dp(10), dp(10))
    }
    private val coverFrame = FrameLayout(context).apply {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
            }
        }
    }
    private val coverBlur = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(RenderEffect.createBlurEffect(28f, 28f, Shader.TileMode.CLAMP))
        }
    }
    private val cover = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
    }
    private val loading = ProgressBar(context).apply {
        visibility = View.GONE
    }
    private val unread = TextView(context).apply {
        textSize = 10f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(3), dp(6), dp(3))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF888888.toInt())
        }
        visibility = View.GONE
    }
    private val details = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val titleRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val mediaBadge = TextView(context).apply {
        textSize = 10f
        setTextColor(Color.WHITE)
        setPadding(dp(6), dp(3), dp(6), dp(3))
        background = GradientDrawable().apply {
            cornerRadius = dp(5).toFloat()
            setColor(0xB34DA3FF.toInt())
        }
    }
    private val title = textView(14f, Color.WHITE, 2)
    private val subtitle = textView(12f, Color.LTGRAY, 1)
    private val summary = textView(12f, Color.LTGRAY, 2)
    private val update = textView(11f, 0xFF58C48A.toInt(), 1)
    private val chapter = textView(11f, Color.LTGRAY, 1)
    private val progressRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val progressTrack = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = android.content.res.ColorStateList.valueOf(0xFF58C48A.toInt())
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x557F7F7F)
    }
    private val progressPercent = textView(10f, Color.LTGRAY, 1)
    private val chips = textView(10f, Color.LTGRAY, 2)
    private val intro = textView(11f, Color.LTGRAY, 3)
    private var boundBook: SearchBook? = null
    private var boundCoverUrl: String? = null
    private var boundKey: String? = null
    private var coverRequestStarted = false
    private var coverAspect = 0.72f

    init {
        setMaterialTarget(SurfaceMaterialConfig.TARGET_CARD)
        setCornerRadiusDp(16f)
        // 预留外阴影空间：View 画到 bounds 外会被裁掉，不预留就没有阴影。
        setShadowInsetDp(7f)
        row.addView(coverFrame, LinearLayout.LayoutParams(dp(116), dp(160)))
        coverFrame.addView(coverBlur, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        coverFrame.addView(cover, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        coverFrame.addView(loading, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        coverFrame.addView(unread, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        row.addView(details, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(12)
        })
        titleRow.addView(mediaBadge, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        titleRow.addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
        })
        details.addView(titleRow)
        details.addView(subtitle, marginTop(4))
        details.addView(summary, marginTop(3))
        details.addView(update, marginTop(3))
        details.addView(chapter, marginTop(3))
        progressRow.addView(progressTrack, LinearLayout.LayoutParams(0, dp(4), 1f))
        progressRow.addView(progressPercent, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(6)
        })
        details.addView(progressRow, marginTop(5))
        details.addView(chips, marginTop(4))
        details.addView(intro, marginTop(4))
        addView(row, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        isClickable = true
        isFocusable = true
    }

    fun bind(
        book: SearchBook,
        data: WorkCardData,
        extras: WorkRowExtras,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)?,
        // 嵌在外层玻璃容器里（如首页排行榜）时关掉自身底，只留外层一层纯玻璃，
        // 避免同底双层叠加形成内层白框；独立使用时保持原卡片底。
        showBackground: Boolean = true,
    ) {
        setPreviewTransparency(if (showBackground) null else 100)
        // 关底时连阴影预留一起关，避免嵌套行多出一圈空白。
        setShadowInsetDp(if (showBackground) 7f else 0f)
        coverAspect = (data.coverAspect ?: defaultWorkCoverAspect(data.mediaKind)).coerceIn(0.5f, 1.9f)
        val coverHeight = (dp(116) / coverAspect).roundToInt()
        (coverFrame.layoutParams as LinearLayout.LayoutParams).height = coverHeight
        coverFrame.requestLayout()

        val key = listOf(book.origin, book.bookUrl, data.coverUrl, book.name, book.author).joinToString("|")
        boundBook = book
        boundCoverUrl = data.coverUrl
        if (boundKey != key) {
            boundKey = key
            coverRequestStarted = false
            cover.setImageDrawable(null)
            coverBlur.setImageDrawable(null)
        }
        loadCoverIfNeeded()
        mediaBadge.text = when (data.mediaKind) {
            io.legado.app.ui.widgets.work.WorkMediaKind.Video -> "视频"
            io.legado.app.ui.widgets.work.WorkMediaKind.Audio -> "音频"
            io.legado.app.ui.widgets.work.WorkMediaKind.Manga -> "图集"
            io.legado.app.ui.widgets.work.WorkMediaKind.Novel -> "小说"
            io.legado.app.ui.widgets.work.WorkMediaKind.Article -> "文章"
            else -> "作品"
        }
        title.text = data.title
        subtitle.text = data.subtitle.orEmpty()
        subtitle.visibility = if (data.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        val summaryText = data.summary ?: book.latestChapterTitle?.takeIf(String::isNotBlank)?.let { "更新：$it" }
        summary.text = summaryText.orEmpty()
        summary.visibility = if (summaryText.isNullOrBlank()) View.GONE else View.VISIBLE
        update.text = extras.lastUpdate.orEmpty()
        update.visibility = if (extras.lastUpdate.isNullOrBlank()) View.GONE else View.VISIBLE
        chapter.text = extras.readingChapter.orEmpty()
        chapter.visibility = if (extras.readingChapter.isNullOrBlank()) View.GONE else View.VISIBLE

        loading.visibility = if (extras.isUpdating) View.VISIBLE else View.GONE
        unread.visibility = if (!extras.isUpdating && extras.showUnread && extras.unreadCount > 0) View.VISIBLE else View.GONE
        unread.text = extras.unreadCount.toString()
        (unread.background as? GradientDrawable)?.setColor(
            if (extras.hasNewChapter) 0xFF58C48A.toInt() else 0xFF888888.toInt()
        )

        val progress = extras.readProgress?.coerceIn(0f, 1f)
        progressRow.visibility = if (progress == null) View.GONE else View.VISIBLE
        if (progress != null) {
            progressPercent.text = "${(progress * 100).toInt()}%"
            progressTrack.progress = (progress * 100).roundToInt()
        }
        chips.text = extras.chips.joinToString("  ·  ")
        chips.visibility = if (extras.chips.isEmpty()) View.GONE else View.VISIBLE
        intro.text = extras.intro.orEmpty()
        intro.maxLines = extras.introLines.coerceIn(1, 6)
        intro.visibility = if (extras.intro.isNullOrBlank()) View.GONE else View.VISIBLE

        setOnClickListener { onClick() }
        setOnLongClickListener {
            onLongClick?.invoke()
            onLongClick != null
        }
        refreshMaterial()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadCoverIfNeeded()
    }

    override fun onDetachedFromWindow() {
        // CoverLoader cancels in-flight requests on detach; allow a fresh request on reattach.
        coverRequestStarted = false
        super.onDetachedFromWindow()
    }

    private fun loadCoverIfNeeded() {
        val book = boundBook ?: return
        if (coverRequestStarted) return
        coverRequestStarted = true
        val identity = listOf(book.bookUrl, book.origin, book.name, book.author)
            .joinToString("|")
        CoverLoader.load(
            imageView = coverBlur,
            path = boundCoverUrl,
            name = book.name,
            author = book.author,
            sourceOrigin = book.origin,
            galleryIdentity = identity,
            fixedRatio = false,
        )
        CoverLoader.load(
            imageView = cover,
            path = boundCoverUrl,
            name = book.name,
            author = book.author,
            sourceOrigin = book.origin,
            galleryIdentity = identity,
            fixedRatio = false,
        )
    }

    private fun textView(size: Float, color: Int, lines: Int) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        maxLines = lines
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun marginTop(value: Int) = LinearLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(value) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
