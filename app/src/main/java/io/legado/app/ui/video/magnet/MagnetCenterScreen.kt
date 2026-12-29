package io.legado.app.ui.video.magnet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.video.magnet.components.MagnetAddLinkCard
import io.legado.app.ui.video.magnet.components.MagnetCenterConfirmDialog
import io.legado.app.ui.video.magnet.components.MagnetDownloadCard
import io.legado.app.ui.video.magnet.components.MagnetEmptyCard
import io.legado.app.ui.video.magnet.components.MagnetHistoryCard
import io.legado.app.ui.video.magnet.components.MagnetResourceCard
import io.legado.app.ui.widget.components.AppPageTopBar
import io.legado.app.ui.widget.components.AppScaffold
import io.legado.app.ui.widget.components.navigationBarBottomInset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MagnetCenterScreen(
    viewModel: MagnetCenterViewModel,
    onBackClick: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuExpanded by remember { mutableStateOf(false) }

    AppScaffold(
        topBar = {
            AppPageTopBar(
                title = stringResource(R.string.magnet_center),
                onBackClick = onBackClick,
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(
                                    R.string.magnet_more_actions
                                ),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            R.string.magnet_open_download_directory
                                        )
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.openDownloadDirectory()
                                },
                            )
                            // 同时任务数用户可选 1-10，默认 3；播放任务优先调度。
                            (1..10).forEach { count ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (count == state.maxConcurrentDownloads) {
                                                "同时下载 $count 个任务 ✓"
                                            } else {
                                                "同时下载 $count 个任务"
                                            }
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.setMaxConcurrentDownloads(count)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.magnet_pause_all)) },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.pauseAll()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.magnet_resume_all)) },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.resumeAll()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.magnet_clear_all_cache))
                                },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.showDialog(MagnetCenterDialog.ClearCache)
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            TabRow(selectedTabIndex = state.selectedTab.ordinal) {
                Tab(
                    selected = state.selectedTab == MagnetCenterTab.RESOURCES,
                    onClick = { viewModel.onTabSelected(MagnetCenterTab.RESOURCES) },
                    text = { Text(stringResource(R.string.magnet_tab_resources)) },
                )
                Tab(
                    selected = state.selectedTab == MagnetCenterTab.DOWNLOADS,
                    onClick = { viewModel.onTabSelected(MagnetCenterTab.DOWNLOADS) },
                    text = { Text(stringResource(R.string.magnet_tab_downloads)) },
                )
                Tab(
                    selected = state.selectedTab == MagnetCenterTab.HISTORY,
                    onClick = { viewModel.onTabSelected(MagnetCenterTab.HISTORY) },
                    text = { Text(stringResource(R.string.magnet_tab_history)) },
                )
            }

            if (state.loading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = AppDimens.screenPadding,
                        end = AppDimens.screenPadding,
                        top = AppDimens.cardSpacing,
                        bottom = AppDimens.screenPadding + navigationBarBottomInset,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.cardSpacing),
                ) {
                    when (state.selectedTab) {
                        MagnetCenterTab.RESOURCES -> {
                            item(key = "add-link") {
                                MagnetAddLinkCard(
                                    value = state.linkInput,
                                    busy = "add" in state.busyKeys,
                                    supportedDevice = state.supportedDevice,
                                    onValueChange = viewModel::onLinkInputChanged,
                                    onAdd = viewModel::addMagnetFromInput,
                                )
                            }
                            if (state.resources.isEmpty()) {
                                item(key = "resources-empty") {
                                    MagnetEmptyCard(R.string.magnet_resource_empty)
                                }
                            }
                            items(state.resources, key = { it.id }) { resource ->
                                MagnetResourceCard(
                                    item = resource,
                                    busyKeys = state.busyKeys,
                                    supportedDevice = state.supportedDevice,
                                    onToggleExpanded = {
                                        viewModel.toggleResourceExpanded(resource.id)
                                    },
                                    onPlayFile = { file ->
                                        viewModel.playFile(file.resourceId, file.fileId)
                                    },
                                    onDownloadFile = { file ->
                                        viewModel.downloadFile(file.resourceId, file.fileId)
                                    },
                                    onDeleteResource = {
                                        viewModel.showDialog(
                                            MagnetCenterDialog.DeleteResource(resource)
                                        )
                                    },
                                    onRetryResource = {
                                        viewModel.retryResource(resource)
                                    },
                                    onSetPublicTrackers = { enabled ->
                                        viewModel.setPublicTrackers(resource, enabled)
                                    },
                                )
                            }
                        }

                        MagnetCenterTab.DOWNLOADS -> {
                            if (state.downloads.isEmpty()) {
                                item(key = "downloads-empty") {
                                    MagnetEmptyCard(R.string.magnet_download_empty)
                                }
                            }
                            items(state.downloads, key = { it.id }) { download ->
                                MagnetDownloadCard(
                                    item = download,
                                    busy = download.id in state.busyKeys ||
                                        download.fileId in state.busyKeys,
                                    supportedDevice = state.supportedDevice,
                                    onPlay = {
                                        viewModel.playFile(
                                            download.resourceId,
                                            download.fileId,
                                        )
                                    },
                                    onPauseResume = {
                                        viewModel.setDownloadPaused(
                                            download,
                                            paused = !download.desiredPaused,
                                        )
                                    },
                                    onDeleteTask = {
                                        viewModel.showDialog(
                                            MagnetCenterDialog.DeleteDownload(download)
                                        )
                                    },
                                    onDeleteFile = {
                                        viewModel.showDialog(
                                            MagnetCenterDialog.DeleteLocalFile(download)
                                        )
                                    },
                                )
                            }
                        }

                        MagnetCenterTab.HISTORY -> {
                            if (state.histories.isNotEmpty()) {
                                item(key = "clear-history") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        TextButton(
                                            onClick = {
                                                viewModel.showDialog(
                                                    MagnetCenterDialog.ClearHistories
                                                )
                                            },
                                            modifier = Modifier.heightIn(
                                                min = AppDimens.magnetActionMinHeight
                                            ),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    R.string.magnet_clear_history
                                                ),
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.histories.isEmpty()) {
                                item(key = "history-empty") {
                                    MagnetEmptyCard(R.string.magnet_history_empty)
                                }
                            }
                            items(state.histories, key = { it.id }) { history ->
                                MagnetHistoryCard(
                                    item = history,
                                    busy = history.fileId in state.busyKeys,
                                    supportedDevice = state.supportedDevice,
                                    onContinue = {
                                        viewModel.playHistory(
                                            history,
                                            startFromBeginning = false,
                                        )
                                    },
                                    onPlayFromStart = {
                                        viewModel.playHistory(
                                            history,
                                            startFromBeginning = true,
                                        )
                                    },
                                    onDelete = {
                                        viewModel.showDialog(
                                            MagnetCenterDialog.DeleteHistory(history)
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    state.dialog?.let { dialog ->
        MagnetCenterConfirmDialog(
            dialog = dialog,
            onDismiss = viewModel::dismissDialog,
            onConfirm = viewModel::confirmDialog,
        )
    }
}
