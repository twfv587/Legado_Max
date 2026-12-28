package io.legado.app.ui.video.magnet.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.legado.app.R
import io.legado.app.domain.model.MagnetDownloadStatus
import io.legado.app.domain.model.MagnetHistoryAvailability
import io.legado.app.domain.model.MagnetMetadataState
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.video.magnet.MagnetCenterDialog
import io.legado.app.ui.video.magnet.MagnetDownloadItem
import io.legado.app.ui.video.magnet.MagnetHistoryItem
import io.legado.app.ui.video.magnet.MagnetResourceFileItem
import io.legado.app.ui.video.magnet.MagnetResourceItem
import io.legado.app.utils.ConvertUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MagnetResourceCard(
    item: MagnetResourceItem,
    busyKeys: Set<String>,
    supportedDevice: Boolean,
    onToggleExpanded: () -> Unit,
    onPlayFile: (MagnetResourceFileItem) -> Unit,
    onDownloadFile: (MagnetResourceFileItem) -> Unit,
    onDeleteResource: () -> Unit,
    onRetryResource: () -> Unit,
    onSetPublicTrackers: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.manageCardPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.manageRowSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = resourceStatusText(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggleExpanded) {
                    Icon(
                        imageVector = if (item.expanded) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = stringResource(
                            if (item.expanded) R.string.magnet_collapse_files
                            else R.string.magnet_expand_files
                        ),
                    )
                }
                IconButton(onClick = onDeleteResource) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.magnet_delete_resource),
                    )
                }
            }

            if (item.metadataState == MagnetMetadataState.WAITING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(
                        R.string.magnet_diagnostics,
                        item.peers,
                        item.seeds,
                        item.knownPeers,
                        item.dhtNodes,
                        item.trackerCount,
                        speedText(item.downloadRateBytesPerSecond),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.backgroundSuspended) {
                    Text(
                        text = stringResource(R.string.magnet_background_suspended_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (item.trackerCount == 0) {
                    Text(
                        text = stringResource(R.string.magnet_no_tracker_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item.recoveryError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (item.metadataState == MagnetMetadataState.FAILED) {
                Text(
                    text = item.metadataError
                        ?: stringResource(R.string.magnet_status_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (item.metadataState == MagnetMetadataState.WAITING ||
                item.metadataState == MagnetMetadataState.FAILED
            ) {
                OutlinedButton(
                    onClick = onRetryResource,
                    enabled = supportedDevice && "retry-${item.id}" !in busyKeys,
                    modifier = Modifier.heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Text(stringResource(R.string.magnet_retry_metadata))
                }
                if (item.publicTrackersEnabled) {
                    Text(
                        text = stringResource(R.string.magnet_public_tracker_enabled),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.magnet_public_tracker_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { onSetPublicTrackers(false) },
                        enabled = supportedDevice &&
                            "public-tracker-${item.id}" !in busyKeys,
                        modifier = Modifier.heightIn(
                            min = AppDimens.magnetActionMinHeight
                        ),
                    ) {
                        Text(stringResource(R.string.magnet_public_tracker_disable))
                    }
                } else if (item.linkTrackerCount == 0 ||
                    item.trackerCount == 0
                ) {
                    OutlinedButton(
                        onClick = { onSetPublicTrackers(true) },
                        enabled = supportedDevice &&
                            "public-tracker-${item.id}" !in busyKeys,
                        modifier = Modifier.heightIn(
                            min = AppDimens.magnetActionMinHeight
                        ),
                    ) {
                        Text(stringResource(R.string.magnet_public_tracker_enable))
                    }
                }
            }
            if (item.metadataState == MagnetMetadataState.READY) {
                Text(
                    text = stringResource(
                        R.string.magnet_resource_summary,
                        item.fileCount,
                        ConvertUtils.formatFileSize(item.totalSizeBytes),
                    ) + " · " + stringResource(
                        R.string.magnet_file_count_video,
                        item.videoFileCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (item.expanded) {
                item.files.forEach { file ->
                    MagnetResourceFileRow(
                        file = file,
                        busy = file.fileId in busyKeys,
                        supportedDevice = supportedDevice,
                        onPlay = { onPlayFile(file) },
                        onDownload = { onDownloadFile(file) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MagnetResourceFileRow(
    file: MagnetResourceFileItem,
    busy: Boolean,
    supportedDevice: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppDimens.manageRowSpacing),
        verticalArrangement = Arrangement.spacedBy(AppDimens.manageRowSpacing),
    ) {
        Text(
            text = file.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (file.isVideo) {
                ConvertUtils.formatFileSize(file.sizeBytes) + file.downloadStatus?.let {
                    " · " + downloadStatusText(it, file.restoring)
                }.orEmpty()
            } else {
                ConvertUtils.formatFileSize(file.sizeBytes) + " · " +
                    stringResource(R.string.magnet_non_video_file)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (file.downloadStatus != null) {
            LinearProgressIndicator(
                progress = { file.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AppDimens.magnetProgressHeight),
            )
        }
        if (file.isVideo) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.manageActionSpacing),
            ) {
                Button(
                    onClick = onPlay,
                    enabled = supportedDevice && !busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                    )
                    Text(text = stringResource(R.string.magnet_play))
                }
                OutlinedButton(
                    onClick = onDownload,
                    enabled = supportedDevice && !busy &&
                        file.downloadStatus != MagnetDownloadStatus.COMPLETED,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                    )
                    Text(
                        text = stringResource(
                            when (file.downloadStatus) {
                                MagnetDownloadStatus.COMPLETED ->
                                    R.string.magnet_already_downloaded
                                MagnetDownloadStatus.DOWNLOADING,
                                MagnetDownloadStatus.QUEUED,
                                MagnetDownloadStatus.WAITING_METADATA ->
                                    R.string.magnet_downloading_action
                                else -> R.string.magnet_download
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun MagnetDownloadCard(
    item: MagnetDownloadItem,
    busy: Boolean,
    supportedDevice: Boolean,
    onPlay: () -> Unit,
    onPauseResume: () -> Unit,
    onDeleteTask: () -> Unit,
    onDeleteFile: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.manageCardPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.manageRowSpacing),
        ) {
            Text(
                text = item.fileName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.resourceTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = downloadStatusText(item.status, item.restoring),
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.status == MagnetDownloadStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            LinearProgressIndicator(
                progress = { item.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AppDimens.magnetProgressHeight),
            )
            Text(
                text = stringResource(
                    if (item.restoring) {
                        R.string.magnet_restoring_progress
                    } else {
                        R.string.magnet_download_progress
                    },
                    ConvertUtils.formatFileSize(item.downloadedBytes),
                    ConvertUtils.formatFileSize(item.totalBytes),
                    (item.progressFraction * 100).roundToInt(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!item.restoring &&
                item.status != MagnetDownloadStatus.COMPLETED &&
                item.status != MagnetDownloadStatus.PAUSED
            ) {
                Text(
                    text = if (item.etaSeconds != null) {
                        stringResource(
                            R.string.magnet_download_meta,
                            speedText(item.downloadRateBytesPerSecond),
                            item.peers,
                            etaText(item.etaSeconds),
                        )
                    } else {
                        stringResource(
                            R.string.magnet_download_meta_no_eta,
                            speedText(item.downloadRateBytesPerSecond),
                            item.peers,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.lastError?.takeIf {
                item.status == MagnetDownloadStatus.FAILED ||
                    item.status == MagnetDownloadStatus.PENDING_DELETE
            }?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.manageActionSpacing),
            ) {
                Button(
                    onClick = onPlay,
                    enabled = supportedDevice && !busy && !item.pendingDelete,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text(text = stringResource(R.string.magnet_play))
                }
                OutlinedButton(
                    onClick = onPauseResume,
                    enabled = !busy && !item.pendingDelete &&
                        item.status != MagnetDownloadStatus.COMPLETED,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Icon(
                        imageVector = if (item.desiredPaused) {
                            Icons.Filled.PlayArrow
                        } else {
                            Icons.Filled.Pause
                        },
                        contentDescription = null,
                    )
                    Text(
                        text = stringResource(
                            if (item.desiredPaused) R.string.magnet_resume
                            else R.string.magnet_pause
                        )
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.manageActionSpacing),
            ) {
                TextButton(
                    onClick = onDeleteTask,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Text(text = stringResource(R.string.magnet_delete_download_task))
                }
                TextButton(
                    onClick = onDeleteFile,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Text(text = stringResource(R.string.magnet_delete_local_file))
                }
            }
        }
    }
}

@Composable
fun MagnetHistoryCard(
    item: MagnetHistoryItem,
    busy: Boolean,
    supportedDevice: Boolean,
    onContinue: () -> Unit,
    onPlayFromStart: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.manageCardPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.manageRowSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete, enabled = !busy) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.magnet_delete_history),
                    )
                }
            }
            Text(
                text = historyAvailabilityText(item.availability),
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.canPlay) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            if (item.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = {
                        (item.positionMs.toFloat() / item.durationMs.toFloat())
                            .coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AppDimens.magnetProgressHeight),
                )
                Text(
                    text = stringResource(
                        R.string.magnet_history_progress,
                        durationText(item.positionMs),
                        durationText(item.durationMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.magnet_history_progress_unknown,
                        durationText(item.positionMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(
                    R.string.magnet_last_watched,
                    dateText(item.lastPlayedAtMs),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.manageActionSpacing),
            ) {
                Button(
                    onClick = onContinue,
                    enabled = supportedDevice && item.canPlay && !busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text(text = stringResource(R.string.magnet_continue_play))
                }
                OutlinedButton(
                    onClick = onPlayFromStart,
                    enabled = supportedDevice && item.canPlay && !busy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AppDimens.magnetActionMinHeight),
                ) {
                    Text(text = stringResource(R.string.magnet_play_from_start))
                }
            }
        }
    }
}

@Composable
fun MagnetEmptyCard(textResId: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Text(
            text = stringResource(textResId),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(AppDimens.manageCardPadding),
        )
    }
}

@Composable
fun MagnetCenterConfirmDialog(
    dialog: MagnetCenterDialog,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val titleResId: Int
    val message: String
    when (dialog) {
        is MagnetCenterDialog.DeleteDownload -> {
            titleResId = R.string.magnet_confirm_delete_download_title
            message = stringResource(
                R.string.magnet_confirm_delete_download_message,
                dialog.item.fileName,
            )
        }
        is MagnetCenterDialog.DeleteLocalFile -> {
            titleResId = R.string.magnet_confirm_delete_file_title
            message = stringResource(
                R.string.magnet_confirm_delete_file_message,
                dialog.item.fileName,
            )
        }
        is MagnetCenterDialog.DeleteResource -> {
            titleResId = R.string.magnet_confirm_delete_resource_title
            message = stringResource(
                R.string.magnet_confirm_delete_resource_message,
                dialog.item.title,
            )
        }
        is MagnetCenterDialog.DeleteHistory -> {
            titleResId = R.string.magnet_confirm_delete_history_title
            message = stringResource(
                R.string.magnet_confirm_delete_history_message,
                dialog.item.title,
            )
        }
        MagnetCenterDialog.ClearHistories -> {
            titleResId = R.string.magnet_confirm_clear_history_title
            message = stringResource(R.string.magnet_confirm_clear_history_message)
        }
        MagnetCenterDialog.ClearCache -> {
            titleResId = R.string.magnet_confirm_clear_title
            message = stringResource(R.string.magnet_confirm_clear_cache_message_center)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(titleResId)) },
        text = { Text(text = message) },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.ok))
            }
        },
    )
}

@Composable
private fun resourceStatusText(item: MagnetResourceItem): String = stringResource(
    when (item.metadataState) {
        MagnetMetadataState.WAITING -> R.string.magnet_status_waiting_metadata
        MagnetMetadataState.READY -> R.string.magnet_status_ready
        MagnetMetadataState.FAILED -> R.string.magnet_status_failed
    }
)

@Composable
private fun downloadStatusText(
    status: MagnetDownloadStatus,
    restoring: Boolean,
): String = stringResource(
    if (restoring) {
        R.string.magnet_status_restoring
    } else {
        when (status) {
            MagnetDownloadStatus.WAITING_METADATA ->
                R.string.magnet_status_waiting_metadata
            MagnetDownloadStatus.QUEUED -> R.string.magnet_status_queued
            MagnetDownloadStatus.DOWNLOADING -> R.string.magnet_status_downloading
            MagnetDownloadStatus.PAUSED -> R.string.magnet_status_paused
            MagnetDownloadStatus.COMPLETED -> R.string.magnet_status_completed
            MagnetDownloadStatus.FAILED -> R.string.magnet_status_failed
            MagnetDownloadStatus.MISSING -> R.string.magnet_status_missing
            MagnetDownloadStatus.PENDING_DELETE -> R.string.magnet_status_pending_delete
        }
    }
)

@Composable
private fun historyAvailabilityText(
    availability: MagnetHistoryAvailability,
): String = stringResource(
    when (availability) {
        MagnetHistoryAvailability.AVAILABLE -> R.string.magnet_history_available
        MagnetHistoryAvailability.DOWNLOADING -> R.string.magnet_history_downloading
        MagnetHistoryAvailability.MISSING -> R.string.magnet_history_missing
        MagnetHistoryAvailability.RESOURCE_DELETED ->
            R.string.magnet_history_resource_deleted
    }
)

private fun speedText(bytesPerSecond: Int): String =
    ConvertUtils.formatFileSize(bytesPerSecond.toLong()) + "/s"

@Composable
private fun etaText(seconds: Long): String = when {
    seconds < 60L -> stringResource(R.string.magnet_eta_seconds, seconds)
    seconds < 3600L -> stringResource(
        R.string.magnet_eta_minutes,
        (seconds + 59L) / 60L,
    )
    else -> stringResource(
        R.string.magnet_eta_hours,
        seconds / 3600L,
        (seconds % 3600L + 59L) / 60L,
    )
}

private fun durationText(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}

private fun dateText(timeMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timeMs))

@Composable
fun MagnetAddLinkCard(
    value: String,
    busy: Boolean,
    supportedDevice: Boolean,
    onValueChange: (String) -> Unit,
    onAdd: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(AppDimens.manageCardPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.manageRowSpacing),
        ) {
            Text(
                text = stringResource(R.string.magnet_add_link),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            androidx.compose.material3.OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(text = stringResource(R.string.magnet_link_hint)) },
                singleLine = false,
                minLines = 2,
                maxLines = 4,
            )
            Button(
                onClick = onAdd,
                enabled = supportedDevice && !busy && value.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppDimens.magnetActionMinHeight),
            ) {
                Text(text = stringResource(R.string.magnet_add))
            }
            if (!supportedDevice) {
                Text(
                    text = stringResource(R.string.magnet_unsupported_device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
