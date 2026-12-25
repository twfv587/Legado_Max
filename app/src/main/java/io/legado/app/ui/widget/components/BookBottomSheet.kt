package io.legado.app.ui.widget.components

import io.legado.app.lib.theme.eInkGrayscale

import android.view.View
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.constant.BookType
import io.legado.app.constant.SourceType
import io.legado.app.data.appDb
import io.legado.app.data.entities.SearchBook
import io.legado.app.domain.model.BookShelfState
import io.legado.app.help.config.AppConfig
import io.legado.app.help.source.getBookType
import io.legado.app.model.VideoPlay
import io.legado.app.ui.video.player.VideoPlayer
import io.legado.app.ui.widget.image.CoverImageView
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

    // 预先获取字符串资源，避免在onClick中调用stringResource
    val addedToBookshelfMsg = stringResource(R.string.added_to_bookshelf, book?.name ?: "")
    val alreadyInBookshelfText = stringResource(R.string.already_in_bookshelf)
    val addToBookshelfText = stringResource(R.string.add_to_bookshelf)
    val addToFavoritesText = stringResource(R.string.add_to_favorites)
    val viewDetailsText = stringResource(R.string.view_details)
    val viewContentText = stringResource(R.string.view_content)

    if (show && book != null) {
        // 部分 JS/旧书源的 SearchBook.type 可能仍是默认 text；
        // 以书源自身声明的类型作为兜底，避免视频作品被误判成普通封面。
        var sourceIsVideo by remember(book.origin) { mutableStateOf(false) }
        LaunchedEffect(book.origin, enableVideoPreview, isRssArticle) {
            sourceIsVideo = enableVideoPreview && !isRssArticle && withContext(Dispatchers.IO) {
                appDb.bookSourceDao.getBookSource(book.origin)
                    ?.getBookType()
                    ?.let { (it and BookType.video) != 0 }
                    ?: false
            }
        }
        val isVideoPreview = enableVideoPreview && !isRssArticle &&
            ((book.type and BookType.video) != 0 || sourceIsVideo)
        val previewPlayer = remember(book.origin, book.bookUrl, isVideoPreview) {
            if (isVideoPreview) VideoPlayer(context) else null
        }

        // 弹窗直接使用正式播放器控件和 VideoPlay 全局会话，不创建第二套播放器。
        LaunchedEffect(previewPlayer, book.origin, book.bookUrl) {
            val player = previewPlayer ?: return@LaunchedEffect
            try {
                VideoPlay.stopLoading()
                VideoPlay.stopPlayback()
                val preparedBook = withContext(Dispatchers.IO) {
                    VideoPlay.prepareSearchBookForPlayback(book).first
                }
                if (VideoPlay.initSource(preparedBook.origin, SourceType.book, preparedBook.bookUrl, null)) {
                    player.setIsTouchWiget(true)
                    player.setIsTouchWigetFull(true)
                    player.isNeedOrientationUtils = false
                    // 弹窗没有 VideoPlayerActivity 的全屏切换宿主，隐藏无宿主的全屏入口。
                    player.findViewById<View>(R.id.fullscreen)?.visibility = View.GONE
                    player.findViewById<View>(R.id.float_window)?.visibility = View.GONE
                    VideoPlay.startPlay(player, forcePlay = true)
                } else {
                    Toast.makeText(context, "视频播放器初始化失败", Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Toast.makeText(
                    context,
                    "视频准备失败：${error.localizedMessage ?: "未知错误"}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        // 弹窗关闭即结束当前播放会话；保存进度后释放现有播放器和管理器。
        DisposableEffect(previewPlayer) {
            onDispose {
                previewPlayer?.let { player ->
                    VideoPlay.saveRead()
                    VideoPlay.stopLoading()
                    player.release()
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            // 只保留 Bottom 侧 insets：M3 默认的 safeDrawing(Top+Bottom) 中 Top 部分会因
            // ModalBottomSheet 内部 consumeWindowInsets(top = sheetState.offset) 随 offset 变化，
            // 导致内容顶 padding → sheet 高度 → Expanded 锚点(fullHeight-sheetHeight) 联动。
            // 简介较长等接近满屏时形成正反馈，滚动内容时整个弹窗持续上下抖动；
            // 去掉 Top 侧即可切断该反馈回路。
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        ) {
            // 顶部用不受消耗链影响的静态状态栏高度补偿（asPaddingValues 不扣除
            // consumeWindowInsets 传入的 offset），满屏时标题不会顶到状态栏下
            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            // 内容区独立滚动，操作按钮固定在弹窗底部。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .eInkGrayscale()
                    .padding(top = statusBarTop)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(scrollState),
                ) {
                    // 视频作品直接显示现有 VideoPlayer；非视频作品继续显示原封面。
                    if (previewPlayer != null) {
                        AndroidView(
                            factory = { previewPlayer },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp)),
                            factory = { ctx ->
                                CoverImageView(ctx).apply {
                                    fitOriginalAspectRatio = true
                                    load(book, AppConfig.loadCoverOnlyWifi)
                                }
                            },
                            update = { view ->
                                view.fitOriginalAspectRatio = true
                                view.load(book, AppConfig.loadCoverOnlyWifi)
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 作品名在左，作者、书源、分类在右。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = book.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (shelfState == BookShelfState.IN_SHELF) {
                                Text(
                                    text = "✓ ${stringResource(R.string.already_in_bookshelf)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            } else if (shelfState == BookShelfState.SAME_NAME_AUTHOR) {
                                Text(
                                    text = "! ${stringResource(R.string.same_name_book_in_shelf)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (book.author.isNotBlank()) {
                                InfoRow(label = stringResource(R.string.author), value = book.author)
                            }
                            if (book.originName.isNotBlank()) {
                                InfoRow(
                                    label = if (isRssArticle) stringResource(R.string.rss_source) else stringResource(R.string.book_source),
                                    value = book.originName,
                                )
                            }
                            val kindText = book.kind
                            if (!kindText.isNullOrBlank()) {
                                InfoRow(label = stringResource(R.string.category), value = kindText)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // 简介独占一行，跟随内容区域滚动。
                    val trimmedIntro = book.intro?.trim().orEmpty()
                    if (trimmedIntro.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.intro),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = trimmedIntro,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // 操作按钮固定在底部，不随简介内容一起滚动。
                if (isRssArticle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            onClick = {
                                onAddToFavorites?.invoke(book)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = addToFavoritesText,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = addToFavoritesText, color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(
                            onClick = {
                                onViewContent?.invoke(book)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = viewContentText,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = viewContentText, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            onClick = {
                                onAddToShelf(book)
                                Toast.makeText(context, addedToBookshelfMsg, Toast.LENGTH_SHORT).show()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = addToBookshelfText,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (shelfState == BookShelfState.IN_SHELF) alreadyInBookshelfText else addToBookshelfText,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        TextButton(
                            onClick = {
                                onShowInfo(book)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = viewDetailsText,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = viewDetailsText, color = MaterialTheme.colorScheme.primary)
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
