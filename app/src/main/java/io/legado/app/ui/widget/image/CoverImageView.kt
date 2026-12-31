package io.legado.app.ui.widget.image

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.AppCompatImageView
import androidx.collection.LruCache
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import io.legado.app.constant.AppPattern
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.config.AppConfig
import io.legado.app.help.glide.CoverRequestRetry
import io.legado.app.help.glide.HtmlCoverRenderer
import io.legado.app.help.glide.ImageLoader
import io.legado.app.help.glide.OkHttpModelLoader
import io.legado.app.lib.theme.EInkRender
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.model.BookCover
import io.legado.app.utils.textHeight
import io.legado.app.utils.toStringArray
import android.view.ViewOutlineProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import splitties.init.appCtx

/**
 * 封面图片视图
 *
 * 支持多种封面来源：
 * - 网络图片（通过URL加载）
 * - 默认封面（全局设置）
 * - HTML模板生成封面（自定义HTML代码）
 * - Canvas绘制书名作者（无封面时的兜底方案）
 */
@Suppress("unused")
class CoverImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {
    init {
        CoverRequestRetry.cancel(this)
        updateCoverBackground()
    }
    companion object {
        private val _nameBitmapCache by lazy { LruCache<String, Bitmap>(33) }
        private val _needNameBitmap by lazy { LruCache<String, Boolean>(99) }

        /**
         * 书名绘制缓存（公开供 CoverLoader 使用）
         */
        val nameBitmapCache: LruCache<String, Bitmap> get() = _nameBitmapCache

        /**
         * 是否需要绘制书名标记缓存（公开供 CoverLoader 使用）
         */
        val needNameBitmap: LruCache<String, Boolean> get() = _needNameBitmap

        /**
         * 清除HTML封面缓存
         *
         * 在模板内容变更、切换选中模板、启用/禁用HTML封面时调用，
         * 确保书架上的封面能及时刷新
         */
        fun clearHtmlCoverCache() {
            HtmlCoverRenderer.clearCache()
        }

        /**
         * 清除所有封面缓存
         */
        fun clearAllCache() {
            HtmlCoverRenderer.clearCache()
            _nameBitmapCache.evictAll()
            _needNameBitmap.evictAll()
        }

        // Job 存储 tag key
        private const val TAG_KEY_JOB = "cover_job"
    }
    private var viewWidth: Float = 0f
    private var viewHeight: Float = 0f
    private var currentJob: Job? = null
    private val triggerChannel = Channel<Unit>(Channel.CONFLATED)
    var bitmapPath: String? = null
        private set
    private var name: String? = null
    private var author: String? = null
    private var nameHeight = 0f
    private var authorHeight = 0f
    private var isHtmlCover = false
    /** 书籍信息页使用原图比例完整显示；其他封面继续保持默认的 3:4 裁剪样式。 */
    var fitOriginalAspectRatio: Boolean = false
        set(value) {
            field = value
            requestLayout()
        }

    /** 封面框内已有模糊填充层时置 true，避免 fitCenter 两侧露出主题浅色底（白边）。 */
    var transparentCoverBackground: Boolean = false
        set(value) {
            field = value
            updateCoverBackground()
        }
    private val drawBookName = BookCover.drawBookName
    private val drawBookAuthor by lazy { BookCover.drawBookAuthor }

    override fun setLayoutParams(params: ViewGroup.LayoutParams?) {
        if (params != null) {
            val width = params.width
            if (width >= 0) {
                params.height = if (fitOriginalAspectRatio) ViewGroup.LayoutParams.WRAP_CONTENT else width * 4 / 3
            } else if (params.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        super.setLayoutParams(params)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredWidth = MeasureSpec.getSize(widthMeasureSpec)
        val imageDrawable = drawable
        val desiredHeight = if (fitOriginalAspectRatio) {
            val imageWidth = imageDrawable?.intrinsicWidth?.takeIf { it > 0 } ?: 3
            val imageHeight = imageDrawable?.intrinsicHeight?.takeIf { it > 0 } ?: 4
            (measuredWidth.toFloat() * imageHeight / imageWidth).toInt()
        } else {
            measuredWidth * 4 / 3
        }
        // 必须尊重父容器给的高度约束：EXACTLY 时铺满（如全屏模糊背景），
        // AT_MOST 时不超过上限（如窗口内封面限高）。此前一律按比例报高，
        // 背景只占中间一条露出黑边，前景封面则溢出布局压住下方标题。
        val measuredHeight = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            MeasureSpec.AT_MOST -> minOf(desiredHeight, MeasureSpec.getSize(heightMeasureSpec))
            else -> desiredHeight
        }
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateCoverBackground()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, w, h, 12f)
            }
        }
        clipToOutline = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!drawBookName || isHtmlCover) return
        val currentName = this.name ?: return
        if (AppConfig.useDefaultCover || needNameBitmap[bitmapPath.toString()] == true) {
            val currentAuthor = this.author
            val pathName = if (drawBookAuthor) {
                currentName + currentAuthor
            } else {
                currentName
            }
            val cacheBitmap = nameBitmapCache[pathName + width]
            if (cacheBitmap != null) {
                canvas.drawBitmap(cacheBitmap, 0f, 0f, null)
                return
            }
            drawNameAuthor(pathName, currentName, currentAuthor, false)
        }
    }

    private fun drawNameAuthor(pathName: String, name: String, author: String?, asyncAwait: Boolean = true) {
        generateCoverAsync(pathName, name, author, asyncAwait)
    }
    private fun generateCoverAsync(pathName: String, name: String, author: String?, asyncAwait: Boolean) {
        currentJob?.cancel()
        currentJob = CoroutineScope(Dispatchers.Default).launch {
            try {
                if (asyncAwait) {
                    withTimeoutOrNull(1200) {
                        triggerChannel.receive()
                    }
                    ensureActive()
                }
                if (width == 0) {
                    var attempts = 0
                    do {
                        delay(1L)
                        attempts++
                    } while (width == 0 && attempts < 2000)
                }
                ensureActive()
                val bitmap = generateCoverBitmap(name, author)
                ensureActive()
                needNameBitmap.put(bitmapPath.toString(), true)
                nameBitmapCache.put(pathName + width, bitmap)
                invalidate()
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun generateCoverBitmap(name: String?, author: String?): Bitmap {
        viewWidth = width.toFloat()
        viewHeight = height.toFloat()
        val bitmap = createBitmap(width, height)
        val bitmapCanvas = Canvas(bitmap)
        var startX = width * 0.2f
        var startY = viewHeight * 0.2f
        val backgroundColor = appCtx.backgroundColor
        val accentColor = appCtx.accentColor
        val namePaint = TextPaint().apply {
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        name?.toStringArray()?.let { name ->
            var line = 0
            namePaint.textSize = viewWidth / 7
            namePaint.strokeWidth = namePaint.textSize / 6
            name.forEachIndexed { index, char ->
                namePaint.color = backgroundColor
                namePaint.style = Paint.Style.STROKE
                bitmapCanvas.drawText(char, startX, startY, namePaint)
                namePaint.color = accentColor
                namePaint.style = Paint.Style.FILL
                bitmapCanvas.drawText(char, startX, startY, namePaint)
                startY += namePaint.textHeight
                if (startY > viewHeight * 0.9) {
                    if ((name.size - index - 1) == 1) {
                        startY -= namePaint.textHeight / 5
                        namePaint.textSize = viewWidth / 9
                        return@forEachIndexed
                    }
                    startX += namePaint.textSize
                    line++
                    namePaint.textSize = viewWidth / 10
                    startY = viewHeight * 0.2f + namePaint.textHeight * line
                } else if (startY > viewHeight * 0.8 && (name.size - index - 1) > 2) {
                    startX += namePaint.textSize
                    line++
                    namePaint.textSize = viewWidth / 10
                    startY = viewHeight * 0.2f + namePaint.textHeight * line
                }
            }
        }
        if (!drawBookAuthor) {
            return bitmap
        }
        val authorPaint = TextPaint(namePaint).apply {
            typeface = Typeface.DEFAULT
        }
        author?.toStringArray()?.let { author ->
            authorPaint.textSize = viewWidth / 10
            authorPaint.strokeWidth = authorPaint.textSize / 5
            startX = width * 0.8f
            startY = viewHeight * 0.95f - author.size * authorPaint.textHeight
            startY = maxOf(startY, viewHeight * 0.3f)
            author.forEach {
                authorPaint.color = backgroundColor
                authorPaint.style = Paint.Style.STROKE
                bitmapCanvas.drawText(it, startX, startY, authorPaint)
                authorPaint.color = accentColor
                authorPaint.style = Paint.Style.FILL
                bitmapCanvas.drawText(it, startX, startY, authorPaint)
                startY += authorPaint.textHeight
                if (startY > viewHeight * 0.95) {
                    return@let
                }
            }
        }
        return bitmap
    }

    fun setHeight(height: Int) {
        val width = height * 3 / 4
        minimumWidth = width
    }

    /**
     * 根据封面阴影设置更新背景色
     *
     * 当 bookCoverShadow 开启时，填充主题背景色，使透明 PNG 封面有统一底色；
     * 关闭时设为透明，避免透明区域出现灰色/深色底色。
     */
    fun updateCoverBackground() {
        if (transparentCoverBackground) {
            setBackgroundColor(Color.TRANSPARENT)
        } else if (AppConfig.bookCoverShadow) {
            setBackgroundColor(appCtx.backgroundColor)
        } else {
            setBackgroundColor(Color.TRANSPARENT)
        }
        applyEInkColorFilter()
    }

    /**
     * 墨水屏渲染：封面位图灰阶。
     *
     * 主链路是窗口内容根的整层合成（[EInkRender.applyRootLayer]），这里是**零成本的兜底**：
     * `ImageView.colorFilter` 只是绘制时的 Paint 过滤，不额外开离屏图层，且能覆盖根层够不到的
     * 弹层（如自绘的 PopupWindow）。跟着 [updateCoverBackground] 一起刷新
     * （init / 尺寸变化 / 每次 [load]），保证条目复用与开关切换（会重建界面）后都不残留旧滤镜。
     */
    private fun applyEInkColorFilter() {
        colorFilter = EInkRender.androidFilterOrNull()
    }

    private val glideListener by lazy {
        object : RequestListener<Drawable> {

            override fun onLoadFailed(
                e: GlideException?,
                model: Any?,
                target: Target<Drawable>,
                isFirstResource: Boolean,
            ): Boolean {
                triggerChannel.trySend(Unit)
                needNameBitmap.put(bitmapPath.toString(), true)
                return false
            }

            override fun onResourceReady(
                resource: Drawable,
                model: Any,
                target: Target<Drawable>?,
                dataSource: DataSource,
                isFirstResource: Boolean,
            ): Boolean {
                currentJob?.cancel()
                currentJob = null
                needNameBitmap.remove(bitmapPath.toString())
                invalidate()
                return false
            }
        }
    }

    fun load(
        searchBook: SearchBook,
        loadOnlyWifi: Boolean = false,
        fragment: Fragment? = null,
        lifecycle: Lifecycle? = null,
        overrideWidth: Int = 0,
        overrideHeight: Int = 0,
    ) {
        val galleryIdentity = listOf(
            searchBook.bookUrl,
            searchBook.origin,
            searchBook.name,
            searchBook.author,
        ).joinToString("|")
        load(searchBook.coverUrl, searchBook.name, searchBook.author, loadOnlyWifi, searchBook.origin, fragment, lifecycle, galleryIdentity = galleryIdentity, overrideWidth = overrideWidth, overrideHeight = overrideHeight)
    }

    fun load(
        book: Book,
        loadOnlyWifi: Boolean = false,
        fragment: Fragment? = null,
        lifecycle: Lifecycle? = null,
        overrideWidth: Int = 0,
        overrideHeight: Int = 0,
        onLoadFinish: (() -> Unit)? = null,
        onResourceAspect: ((Float) -> Unit)? = null,
    ) {
        load(
            book.getDisplayCover(), book.name, book.author,
            loadOnlyWifi, book.origin, fragment, lifecycle,
            galleryIdentity = book.bookUrl,
            overrideWidth = overrideWidth,
            overrideHeight = overrideHeight,
            onLoadFinish = onLoadFinish,
            onResourceAspect = onResourceAspect,
        )
    }

    /**
     * 方案A：支持 [BookShelfDisplay] 轻量数据类的封面加载重载。
     *
     * 与 [load]（Book 版本）功能一致，但直接从 [BookShelfDisplay] 获取字段，
     * 无需转换为完整 [Book] 对象。
     */
    fun load(
        display: io.legado.app.data.dao.BookShelfDisplay,
        loadOnlyWifi: Boolean = false,
        fragment: Fragment? = null,
        lifecycle: Lifecycle? = null,
        overrideWidth: Int = 0,
        overrideHeight: Int = 0,
        onLoadFinish: (() -> Unit)? = null,
    ) {
        load(
            display.getDisplayCover(), display.name, display.author,
            loadOnlyWifi, display.origin, fragment, lifecycle,
            galleryIdentity = display.bookUrl,
            overrideWidth = overrideWidth,
            overrideHeight = overrideHeight,
            onLoadFinish = onLoadFinish,
        )
    }

    /**
     * 书架分组（文件夹）封面加载重载。
     *
     * 以分组 id 作为封面图集的取图身份，使文件夹封面与书籍封面一致，
     * 按封面模式（随机/顺序/混合）从图集中取图；未启用图集时回退到分组自定义封面。
     */
    fun load(group: BookGroup) {
        load(
            path = group.cover,
            galleryIdentity = "bookGroup:${group.groupId}",
        )
    }

    fun load(
        path: String? = null,
        name: String? = null,
        author: String? = null,
        loadOnlyWifi: Boolean = false,
        sourceOrigin: String? = null,
        fragment: Fragment? = null,
        lifecycle: Lifecycle? = null,
        galleryIdentity: String? = null,
        overrideWidth: Int = 0,
        overrideHeight: Int = 0,
        onLoadFinish: (() -> Unit)? = null,
        onResourceAspect: ((Float) -> Unit)? = null,
    ) {
        CoverRequestRetry.observeDetach(this) { detachedView ->
            CoverRequestRetry.cancel(detachedView)
        }
        CoverRequestRetry.cancel(this)
        updateCoverBackground()
        val currentAuthor = author?.replace(AppPattern.bdRegex, "")?.trim()?.also {
            this.author = it
        }
        val currentName = name?.replace(AppPattern.bdRegex, "")?.trim()?.also {
            this.name = it
        }
        val galleryDefaultCover = BookCover.getGalleryDefaultCover(
            galleryIdentity ?: listOfNotNull(sourceOrigin, path, name, author).joinToString("|"),
            path,
        )
        val actualPath = galleryDefaultCover ?: path
        this.bitmapPath = actualPath

        // 检查是否启用HTML封面生成（由封面配置页的开关控制）
        if (galleryDefaultCover == null && currentName != null && HtmlCoverRenderer.isApplicable(currentName)) {
            isHtmlCover = true
            loadHtmlCover(currentName, currentAuthor, onLoadFinish)
            return
        }

        isHtmlCover = false

        if (AppConfig.useDefaultCover && galleryDefaultCover == null) {
            val defaultBuilder = ImageLoader.load(context, BookCover.defaultDrawable)
            if (fitOriginalAspectRatio) defaultBuilder.fitCenter() else defaultBuilder.centerCrop()
            defaultBuilder.into(this)
        } else {
            if (galleryDefaultCover == null && drawBookName && currentName != null) {
                val pathName = if (drawBookAuthor) {
                    currentName + currentAuthor
                } else {
                    currentName
                }
                drawNameAuthor(pathName, currentName, currentAuthor, true)
            }
            var options = RequestOptions().set(OkHttpModelLoader.loadOnlyWifiOption, loadOnlyWifi)
            if (sourceOrigin != null) {
                options = options.set(OkHttpModelLoader.sourceOriginOption, sourceOrigin)
            }
            var builder = if (fragment != null && lifecycle != null) {
                ImageLoader.load(fragment, lifecycle, actualPath)
            } else {
                ImageLoader.load(context, actualPath)
            }
            // 重载（如列表封面切详情封面）时占位/错误都保留当前已显示的图，
            // 绝不先回默认占位闪一下；新图到了交叉淡入替换。
            val currentDrawable = drawable
            builder = builder.apply(options)
                .placeholder(
                    currentDrawable
                        ?: if (fitOriginalAspectRatio) ColorDrawable(Color.TRANSPARENT)
                        else BookCover.defaultDrawable
                )
                .error(currentDrawable ?: BookCover.defaultDrawable)
            // 原比例完整显示时绝不能交叉淡入：TransitionDrawable 的固有尺寸取
            // 占位图（默认封面 600x900 竖版）与真图宽高的最大值，ImageView 按
            // 这个假比例算 FIT_CENTER 显示框，过渡图再把真图拉满假框，横图被
            // 横向压扁成竖条，淡入结束后也不恢复。保留旧图占位直接切换，
            // 展开换详情封面不露默认图、也不变形；首次加载占位透明，靠模糊
            // 填充层打底，不先露竖版默认封面。
            builder = if (fitOriginalAspectRatio) {
                builder.transition(DrawableTransitionOptions.withNoTransition())
            } else {
                builder.transition(DrawableTransitionOptions.withCrossFade(180))
            }
            builder = builder.listener(glideListener)
            if (onLoadFinish != null || onResourceAspect != null) {
                builder = builder.addListener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable?>,
                        isFirstResource: Boolean,
                    ): Boolean {
                        onLoadFinish?.invoke()
                        return false
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable?>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean,
                    ): Boolean {
                        // 比例必须取资源本身：交叉淡入期间 view.drawable 是
                        // TransitionDrawable，固有尺寸取占位图与真图的最大值，
                        // 宽高来自两张不同的图，算出的比例是假的、封面框变形。
                        if (resource.intrinsicWidth > 0 && resource.intrinsicHeight > 0) {
                            onResourceAspect?.invoke(
                                resource.intrinsicWidth.toFloat() / resource.intrinsicHeight
                            )
                        }
                        onLoadFinish?.invoke()
                        return false
                    }
                })
            }
            if (overrideWidth > 0 && overrideHeight > 0 && !AppConfig.loadCoverHighQuality) {
                builder.override(overrideWidth, overrideHeight)
            }
            if (fitOriginalAspectRatio) builder.fitCenter() else builder.centerCrop()
            CoverRequestRetry.load(builder, this)
        }
    }

    /**
     * 加载 HTML 模板封面。
     *
     * 渲染与缓存都委托给 [HtmlCoverRenderer]（固定 600x900 渲染，与控件实际像素尺寸无关），
     * 这里只负责把结果贴到控件上；渲染失败回退默认封面。
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun loadHtmlCover(bookName: String, author: String?, onLoadFinish: (() -> Unit)?) {
        currentJob?.cancel()
        currentJob = CoroutineScope(Dispatchers.Main).launch {
            try {
                val bitmap = HtmlCoverRenderer.load(bookName, author)
                setImageDrawable(bitmap?.toDrawable(resources) ?: BookCover.defaultDrawable)
                onLoadFinish?.invoke()
            } catch (_: CancellationException) {
                // Job 被取消，不执行回调
            } catch (e: Exception) {
                e.printStackTrace()
                setImageDrawable(BookCover.defaultDrawable)
                onLoadFinish?.invoke()
            }
        }
    }

    override fun onDetachedFromWindow() {
        CoverRequestRetry.cancel(this)
        currentJob?.cancel()
        currentJob = null
        super.onDetachedFromWindow()
    }

    /**
     * 方案E：取消正在进行的封面图片加载请求。
     *
     * 在 RecyclerView onViewRecycled 时调用，避免回收的 ViewHolder
     * 继续持有 Glide 请求导致不必要的网络/磁盘 IO 和内存占用。
     */
    fun cancelLoad() {
        CoverRequestRetry.cancel(this)
        currentJob?.cancel()
        currentJob = null
    }
}
