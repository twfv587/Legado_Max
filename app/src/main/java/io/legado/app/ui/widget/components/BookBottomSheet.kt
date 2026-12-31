package io.legado.app.ui.widget.components

import io.legado.app.lib.theme.eInkGrayscale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.legado.app.domain.model.BookShelfState
import io.legado.app.constant.BookType
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.info.NewBookDetailActivity
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.ui.widget.image.CoverImageView
import io.legado.app.ui.theme.pageAccentColor
import io.legado.app.utils.splitNotBlank

/**
 * 书籍底部弹窗
 *
 * 长按书籍时从底部弹出，显示书籍信息和操作按钮。
 * 可用于首页、发现界面、搜索界面等。
 * 固定显示半屏高度，内容过多时可滚动，适配主题颜色。
 *
 * @param show 是否显示弹窗
 * @param book 书籍信息
 * @param shelfState 书籍在书架中的状态
 * @param onDismiss 关闭弹窗的回调
 * @param onAddToShelf 加入书架的回调
 * @param onShowInfo 查看书籍详情的回调
 * @param isRssArticle 是否为 RSS 订阅源文章（true 时显示"加入收藏"/"查看内容"）
 * @param onAddToFavorites 加入 RSS 收藏的回调
 * @param onViewContent 查看 RSS 内容的回调
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookBottomSheet(
    show: Boolean,
    book: SearchBook?,
    shelfState: BookShelfState,
    onDismiss: () -> Unit,
    onAddToShelf: (SearchBook) -> Unit,
    onShowInfo: (SearchBook) -> Unit,
    onStart: ((SearchBook) -> Unit)? = null,
    isRssArticle: Boolean = false,
    onAddToFavorites: ((SearchBook) -> Unit)? = null,
    onViewContent: ((SearchBook) -> Unit)? = null,
    enableVideoPreview: Boolean = false,
) {
    // 使用 skipPartiallyExpanded = true，确保弹窗直接展开到最大高度
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    // 竖版封面（高>宽）全图铺满不做模糊填充；横版保留模糊填充。
    var isPortraitCover by remember(book?.bookUrl) { mutableStateOf(false) }
    var showMoreMenu by remember(book?.bookUrl) { mutableStateOf(false) }
    // 上滑展开详情：拖动距离（px，向上为负），松手过阈值进详情，不够回弹。
    val expandOffset = remember(book?.bookUrl) { Animatable(0f) }
    val sheetScope = rememberCoroutineScope()
    val expandThresholdPx = with(LocalDensity.current) { 110.dp.toPx() }
    val coverViewHolder = remember(book?.bookUrl) { arrayOfNulls<CoverImageView>(1) }

    // 预先获取字符串资源，避免在onClick中调用stringResource
    val addedToBookshelfMsg = stringResource(R.string.added_to_bookshelf, book?.name ?: "")
    val addToBookshelfText = stringResource(R.string.add_to_bookshelf)
    val removeFromBookshelfText = stringResource(R.string.remove_from_shelf)
    val removedFromBookshelfMsg = stringResource(R.string.removed_from_shelf, book?.name ?: "")
    val addToFavoritesText = stringResource(R.string.add_to_favorites)
    val startReadText = stringResource(R.string.start_read)
    val viewContentText = stringResource(R.string.view_content)

    if (show && book != null) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            modifier = Modifier.fillMaxWidth(),
            // 容器透明、无白边：封面模糊/全图直接铺满整个弹窗（含顶部圆角区）。
            containerColor = Color.Transparent,
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            tonalElevation = 0.dp,
            // 默认拖拽条占独立白底区域，取消后在内容内自绘，压在模糊/封面上。
            dragHandle = null,
            // 不让 sheet 自带 insets：Top 侧会随 offset 联动导致满屏时抖动；
            // Bottom 侧会在透明容器下留一条导航栏高度的空隙，露出后面的卡片。
            // 改为内容自己处理：背景铺到屏幕底，按钮用 navigationBars 内边距避让。
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            val navBarBottom = WindowInsets.navigationBars
                .asPaddingValues()
                .calculateBottomPadding()
            // 顶部用不受消耗链影响的静态状态栏高度补偿（asPaddingValues 不扣除
            // consumeWindowInsets 传入的 offset），满屏时标题不会顶到状态栏下
            // 沉浸式：同一封面放大静态模糊作背景，前景封面完整不裁，
            // 高度随封面比例自适应，不留大空；标题压底部渐变。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = expandOffset.value }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .eInkGrayscale(),
            ) {
                if (!isPortraitCover) AndroidView(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f }
                        .blur(36.dp),
                    factory = { ctx ->
                        CoverImageView(ctx).apply {
                            fitOriginalAspectRatio = false
                            load(book, AppConfig.loadCoverOnlyWifi)
                        }
                    },
                    update = { view ->
                        view.fitOriginalAspectRatio = false
                        view.load(book, AppConfig.loadCoverOnlyWifi)
                    },
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.08f),
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Black.copy(alpha = 0.78f),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isPortraitCover) 0.dp else 16.dp)
                        .padding(
                            top = if (isPortraitCover) 0.dp else 20.dp,
                            // 横版：底部留白在模糊背景内，含导航栏避让，背景贴屏幕底无空隙；
                            // 竖版：全图贴底，避让加在压图的信息层里。
                            bottom = if (isPortraitCover) 0.dp else 16.dp + navBarBottom,
                        ),
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (isPortraitCover) 620.dp else 380.dp)
                            .pointerInput(book.bookUrl, isRssArticle) {
                                detectVerticalDragGestures(
                                    onVerticalDrag = { change, dragAmount ->
                                        // 只接管上滑展开；下滑交回 sheet 自身关闭手势。
                                        if (dragAmount < 0f || expandOffset.value < 0f) {
                                            change.consume()
                                            sheetScope.launch {
                                                expandOffset.snapTo(
                                                    (expandOffset.value + dragAmount)
                                                        .coerceIn(-expandThresholdPx * 1.6f, 0f),
                                                )
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        if (expandOffset.value <= -expandThresholdPx) {
                                            if (isRssArticle) onViewContent?.invoke(book)
                                            else onShowInfo(book)
                                            onDismiss()
                                        } else {
                                            sheetScope.launch { expandOffset.animateTo(0f) }
                                        }
                                    },
                                    onDragCancel = {
                                        sheetScope.launch { expandOffset.animateTo(0f) }
                                    },
                                )
                            }
                            .clip(
                                if (isPortraitCover) {
                                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                                } else {
                                    RoundedCornerShape(16.dp)
                                },
                            )
                            .onGloballyPositioned { coordinates ->
                                val drawable = coverViewHolder[0]?.drawable
                                val intrinsicWidth = drawable?.intrinsicWidth ?: 0
                                val intrinsicHeight = drawable?.intrinsicHeight ?: 0
                                isPortraitCover = if (intrinsicWidth > 0 && intrinsicHeight > 0) {
                                    intrinsicHeight > intrinsicWidth
                                } else {
                                    coordinates.size.height > coordinates.size.width
                                }
                            },
                        factory = { ctx ->
                            CoverImageView(ctx).apply {
                                coverViewHolder[0] = this
                                fitOriginalAspectRatio = true
                                load(book, AppConfig.loadCoverOnlyWifi)
                            }
                        },
                        update = { view ->
                            view.fitOriginalAspectRatio = true
                            view.load(book, AppConfig.loadCoverOnlyWifi)
                        },
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isPortraitCover) {
                                    Modifier
                                        .layout { measurable, constraints ->
                                            val placeable = measurable.measure(constraints)
                                            // 标题/按钮整块上移压到封面底部，不额外占高。
                                            layout(placeable.width, 0) {
                                                placeable.place(0, -placeable.height)
                                            }
                                        }
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = 0.45f),
                                                    Color.Black.copy(alpha = 0.82f),
                                                ),
                                            ),
                                        )
                                        .padding(horizontal = 16.dp)
                                        .padding(top = 56.dp, bottom = 16.dp + navBarBottom)
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = book.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    val meta = listOfNotNull(
                        book.author.takeIf { it.isNotBlank() },
                        book.originName.takeIf { it.isNotBlank() },
                        book.kind?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                    if (shelfState == BookShelfState.IN_SHELF) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "✓ ${stringResource(R.string.already_in_bookshelf)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    } else if (shelfState == BookShelfState.SAME_NAME_AUTHOR) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "! ${stringResource(R.string.same_name_book_in_shelf)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    val trimmedIntro = book.intro?.trim().orEmpty()
                    if (trimmedIntro.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = trimmedIntro,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 96.dp)
                                .verticalScroll(scrollState),
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    // 假玻璃胶囊双按钮：左右同款透明玻璃底白字，不用强调色。
                    // 横竖版/RSS 共用同一行。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(999.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.35f),
                                    spotColor = Color.Black.copy(alpha = 0.35f),
                                )
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable {
                                    when {
                                        isRssArticle -> onAddToFavorites?.invoke(book)
                                        shelfState == BookShelfState.IN_SHELF -> {
                                            // 已在书架：点击移除。共用弹窗内直接删，
                                            // 首页/搜索/发现/作品列表所有入口统一生效；
                                            // BookshelfMatcher 订阅 books 表自动刷新状态。
                                            // 独立作用域：弹窗随即关闭，remember 作用域会被取消。
                                            CoroutineScope(Dispatchers.IO).launch {
                                                appDb.bookDao.getBook(book.bookUrl)?.delete()
                                            }
                                            Toast.makeText(context, removedFromBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        }
                                        else -> {
                                            onAddToShelf(book)
                                            Toast.makeText(context, addedToBookshelfMsg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (!isRssArticle && shelfState == BookShelfState.IN_SHELF) {
                                        Icons.Default.Delete
                                    } else {
                                        Icons.Default.Add
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        isRssArticle -> addToFavoritesText
                                        shelfState == BookShelfState.IN_SHELF -> removeFromBookshelfText
                                        else -> addToBookshelfText
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(999.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.35f),
                                    spotColor = Color.Black.copy(alpha = 0.35f),
                                )
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable {
                                    when {
                                        isRssArticle -> onViewContent?.invoke(book)
                                        onStart != null -> onStart.invoke(book)
                                        else -> startBookFromSheet(context, book)
                                    }
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if ((book.type and (BookType.video or BookType.audio)) != 0) {
                                        Icons.Default.PlayArrow
                                    } else {
                                        Icons.Default.MenuBook
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        isRssArticle -> viewContentText
                                        (book.type and (BookType.video or BookType.audio)) != 0 -> "开始播放"
                                        else -> startReadText
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    }
                }
                // 自绘拖拽条：压在模糊/封面顶部，不占白底区域。
                Column(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(999.dp)),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "上滑查看详情",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
                // 下载 / 更多：封面右上角玻璃圆钮，不占底部按钮行。
                if (!isRssArticle) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 18.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black.copy(alpha = 0.35f))
                                .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .clickable {
                                    openDetailFromSheet(context, book, autoAction = "download")
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "下载", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .clickable { showMoreMenu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "更多", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                            ) {
                                listOf("复制作品名称", "复制作品地址", "在浏览器中打开", "源登录")
                                    .forEachIndexed { which, label ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                showMoreMenu = false
                                                handleSheetMoreAction(context, book, which)
                                                onDismiss()
                                            },
                                        )
                                    }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 信息行组件
 * 显示标签和值，适配主题颜色
 */
@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = Int.MAX_VALUE,
            softWrap = true,
        )
    }
}

/**
 * 分类行组件（带外框）
 * 显示分类标签和值，每个分类值单独有外框样式
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryRow(
    label: String,
    value: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 标签
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        // 分类值（每个单独有外框）
        // 使用 splitNotBlank 方法分隔分类值（与书架标签一致，使用逗号和换行符）
        val categories = value.splitNotBlank(",", "\n")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (category in categories) {
                Text(
                    text = category,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .border(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = Int.MAX_VALUE,
                    softWrap = true,
                )
            }
        }
    }
}


/** 弹窗「开始播放/阅读」默认入口：进详情页并在加载完成后自动开始。 */
fun startBookFromSheet(context: Context, book: SearchBook) {
    openDetailFromSheet(context, book, autoAction = "start")
}

fun openDetailFromSheet(context: Context, book: SearchBook, autoAction: String? = null) {
    context.startActivity(
        Intent(context, NewBookDetailActivity::class.java).apply {
            putExtra("name", book.name)
            putExtra("author", book.author)
            putExtra("bookUrl", book.bookUrl)
            putExtra("origin", book.origin)
            putExtra("expandFromSheet", true)
            autoAction?.let { putExtra("autoAction", it) }
        },
    )
}

private fun handleSheetMoreAction(context: Context, book: SearchBook, which: Int) {
    when (which) {
        0, 1 -> {
            val label = if (which == 0) "作品名称" else "作品地址"
            val value = if (which == 0) book.name else book.bookUrl
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            Toast.makeText(context, "已复制$label", Toast.LENGTH_SHORT).show()
        }
        2 -> runCatching {
            context.startActivity(
                Intent(context, WebViewActivity::class.java).apply {
                    putExtra("url", book.bookUrl)
                    putExtra("title", book.name)
                },
            )
        }.onFailure { Toast.makeText(context, "无法打开作品地址", Toast.LENGTH_SHORT).show() }
        3 -> {
            val source = appDb.bookSourceDao.getBookSource(book.origin)
            if (source == null || (source.loginUrl.isNullOrBlank() && source.loginUi.isNullOrBlank())) {
                Toast.makeText(context, "该源没有登录功能", Toast.LENGTH_SHORT).show()
            } else {
                context.startActivity(
                    Intent(context, SourceLoginActivity::class.java).apply {
                        putExtra("key", book.origin)
                        putExtra("type", "bookSource")
                        putExtra("bookUrl", book.bookUrl)
                    },
                )
            }
        }
    }
}
