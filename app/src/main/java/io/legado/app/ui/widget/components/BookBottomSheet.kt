package io.legado.app.ui.widget.components

import io.legado.app.lib.theme.eInkGrayscale

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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
import io.legado.app.help.config.AppConfig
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
    val coverViewHolder = remember(book?.bookUrl) { arrayOfNulls<CoverImageView>(1) }

    // 预先获取字符串资源，避免在onClick中调用stringResource
    val addedToBookshelfMsg = stringResource(R.string.added_to_bookshelf, book?.name ?: "")
    val addToBookshelfText = stringResource(R.string.add_to_bookshelf)
    val removeFromBookshelfText = stringResource(R.string.remove_from_shelf)
    val removedFromBookshelfMsg = stringResource(R.string.removed_from_shelf, book?.name ?: "")
    val addToFavoritesText = stringResource(R.string.add_to_favorites)
    val viewDetailsText = stringResource(R.string.view_details)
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
                                    if (isRssArticle) onViewContent?.invoke(book) else onShowInfo(book)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isRssArticle) viewContentText else viewDetailsText,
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
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(999.dp)),
                )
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
