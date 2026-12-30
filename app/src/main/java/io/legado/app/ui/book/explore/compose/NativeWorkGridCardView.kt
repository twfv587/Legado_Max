package io.legado.app.ui.book.explore.compose

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.ViewOutlineProvider
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.TextView
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.glide.CoverLoader
import io.legado.app.ui.widget.MaterialSurfaceView
import io.legado.app.ui.widgets.work.WorkCardData
import io.legado.app.ui.widgets.work.WorkGridExtras
import io.legado.app.ui.widgets.work.defaultWorkCoverAspect
import kotlin.math.roundToInt

/**
 * 真正由 Android View 组成的网格作品卡片。
 * 封面加载复用 CoverLoader；不包含 ComposeView，玻璃采样由 MaterialSurfaceView 统一隔离管理。
 */
class NativeWorkGridCardView(context: Context) : MaterialSurfaceView(context) {

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }
    private val coverFrame = FrameLayout(context).apply {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
            }
        }
    }
    // 封面模糊铺满填充留边，前景完整不裁；静态 RenderEffect，不随滚动重算内容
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
    private val overlayTitle = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 11f
        maxLines = 2
        gravity = Gravity.BOTTOM or Gravity.START
        setPadding(dp(7), dp(18), dp(7), dp(6))
        setBackgroundColor(0x99000000.toInt())
        visibility = View.GONE
    }
    private val categoryBadge = badgeTextView()
    private val durationBadge = badgeTextView()
    private val unreadBadge = badgeTextView().apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF888888.toInt())
        }
    }
    private val loading = ProgressBar(context).apply { visibility = View.GONE }
    private val progressTrack = View(context).apply {
        setBackgroundColor(0x557F7F7F)
        visibility = View.GONE
    }
    private val progressFill = View(context).apply {
        setBackgroundColor(0xFF58C48A.toInt())
    }
    private var progressFraction: Float? = null
    private val title = TextView(context).apply {
        textSize = 14f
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
    private var coverAspect = 1f
    private var fixedCoverHeightPx: Int? = null
    private var boundBook: SearchBook? = null
    private var boundCoverUrl: String? = null
    private var boundKey: String? = null
    private var coverRequestStarted = false

    init {
        setMaterialTarget(io.legado.app.help.config.SurfaceMaterialConfig.TARGET_CARD)
        setCornerRadiusDp(16f)
        // 预留外阴影空间：View 画到 bounds 外会被裁掉，不预留就没有阴影。
        setShadowInsetDp(7f)
        clipChildren = true
        clipToPadding = true
        content.addView(coverFrame, LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ))
        coverFrame.addView(coverBlur, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT
        ))
        coverFrame.addView(cover, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT
        ))
        coverFrame.addView(overlayTitle, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        coverFrame.addView(categoryBadge, FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START
        ).apply { leftMargin = dp(6); bottomMargin = dp(6) })
        coverFrame.addView(durationBadge, FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END
        ).apply { rightMargin = dp(6); bottomMargin = dp(6) })
        coverFrame.addView(unreadBadge, FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END
        ).apply { rightMargin = dp(6); topMargin = dp(6) })
        coverFrame.addView(loading, FrameLayout.LayoutParams(
            dp(22), dp(22), Gravity.TOP or Gravity.END
        ).apply { rightMargin = dp(6); topMargin = dp(6) })
        coverFrame.addView(progressTrack, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM
        ))
        coverFrame.addView(progressFill, FrameLayout.LayoutParams(
            0, dp(3), Gravity.BOTTOM or Gravity.START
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
        extras: WorkGridExtras,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)?,
    ) {
        val aspect = (aspectOverride ?: data.coverAspect)
            ?.takeIf { it in 0.5f..1.9f }
            ?: defaultWorkCoverAspect(data.mediaKind)
        coverAspect = aspect
        fixedCoverHeightPx = coverSlotHeightDp?.let { dp(it) }
        updateCoverHeight()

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
        val label = titleOnCover?.takeIf(String::isNotBlank)
        overlayTitle.text = label.orEmpty()
        categoryBadge.text = data.coverBadge.orEmpty()
        categoryBadge.visibility = if (data.coverBadge.isNullOrBlank()) View.GONE else View.VISIBLE
        durationBadge.text = data.duration.orEmpty()
        durationBadge.visibility = if (data.duration.isNullOrBlank()) View.GONE else View.VISIBLE
        overlayTitle.visibility = if (label == null) View.GONE else View.VISIBLE
        title.text = data.title
        title.visibility = if (showTitleBelow) View.VISIBLE else View.GONE
        subtitle.text = data.subtitle.orEmpty()
        subtitle.visibility = if (showTitleBelow) View.VISIBLE else View.GONE
        loading.visibility = if (extras.isUpdating) View.VISIBLE else View.GONE
        unreadBadge.visibility = if (!extras.isUpdating && extras.showUnread && extras.unreadCount > 0) {
            View.VISIBLE
        } else View.GONE
        unreadBadge.text = extras.unreadCount.toString()
        (unreadBadge.background as? GradientDrawable)?.setColor(
            if (extras.hasNewChapter) 0xFF58C48A.toInt() else 0xFF888888.toInt()
        )
        progressFraction = extras.readProgress?.coerceIn(0f, 1f)
        progressTrack.visibility = if (progressFraction == null) View.GONE else View.VISIBLE
        progressFill.visibility = if (progressFraction == null) View.GONE else View.VISIBLE
        updateProgressWidth()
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
        // 同图 Glide 缓存命中，模糊层不额外下载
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

    /**
     * AndroidView in LazyVerticalGrid may receive a real cell width while its WRAP_CONTENT
     * height is still zero. Establish the cover slot during measurement, before the parent
     * receives the card height; onSizeChanged alone can be too late for the first measure.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val availableWidth = (measuredWidth - paddingLeft - paddingRight -
            content.paddingLeft - content.paddingRight).coerceAtLeast(1)
        val desiredHeight = fixedCoverHeightPx ?: (availableWidth / coverAspect).roundToInt()
        val params = coverFrame.layoutParams as? LinearLayout.LayoutParams
        if (params != null && params.height != desiredHeight) {
            params.height = desiredHeight
            coverFrame.layoutParams = params
            // Re-measure so the card reports its established cover height upstream.
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateCoverHeight()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        updateProgressWidth()
    }

    private fun updateProgressWidth() {
        val params = progressFill.layoutParams as? FrameLayout.LayoutParams ?: return
        val desired = (progressTrack.width * (progressFraction ?: 0f)).roundToInt()
        if (params.width != desired) {
            params.width = desired
            progressFill.layoutParams = params
        }
    }

    private fun updateCoverHeight() {
        val availableWidth = (width - paddingLeft - paddingRight -
            content.paddingLeft - content.paddingRight).coerceAtLeast(1)
        val desiredHeight = fixedCoverHeightPx ?: (availableWidth / coverAspect).roundToInt()
        val params = coverFrame.layoutParams as? LinearLayout.LayoutParams ?: return
        if (params.height != desiredHeight) {
            params.height = desiredHeight
            coverFrame.layoutParams = params
        }
    }

    private fun badgeTextView() = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 10f
        maxLines = 1
        setPadding(dp(6), dp(3), dp(6), dp(3))
        background = GradientDrawable().apply {
            cornerRadius = dp(5).toFloat()
            setColor(0xB3000000.toInt())
        }
        visibility = View.GONE
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun dp(value: Float): Int =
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
