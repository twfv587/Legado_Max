package io.legado.app.ui.video.magnet

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.domain.model.MagnetCenterData
import io.legado.app.domain.model.MagnetDownloadIntent
import io.legado.app.domain.model.MagnetDownloadStatus
import io.legado.app.domain.model.MagnetHistoryAvailability
import io.legado.app.domain.model.MagnetMetadataState
import io.legado.app.service.MagnetCenterCoordinator
import io.legado.app.torrent.MagnetCenterPolicy
import io.legado.app.torrent.MagnetTorrentEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.init.appCtx

enum class MagnetCenterTab {
    RESOURCES,
    DOWNLOADS,
    HISTORY,
}

@Immutable
data class MagnetResourceFileItem(
    val resourceId: String,
    val fileId: String,
    val fileIndex: Int,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val downloadStatus: MagnetDownloadStatus?,
    val downloadedBytes: Long,
    val progressFraction: Float,
    val restoring: Boolean,
)

@Immutable
data class MagnetResourceItem(
    val id: String,
    val magnetUri: String,
    val title: String,
    val metadataState: MagnetMetadataState,
    val metadataError: String?,
    val totalSizeBytes: Long,
    val fileCount: Int,
    val videoFileCount: Int,
    val peers: Int,
    val seeds: Int,
    val knownPeers: Int,
    val dhtNodes: Long,
    val trackerCount: Int,
    val publicTrackersEnabled: Boolean,
    val linkTrackerCount: Int,
    val downloadRateBytesPerSecond: Int,
    val effectivePeers: Int,
    val payloadDownloadRateBytesPerSecond: Int,
    val handleValid: Boolean,
    val recoveryError: String?,
    val backgroundSuspended: Boolean,
    val expanded: Boolean,
    val files: List<MagnetResourceFileItem>,
)

@Immutable
data class MagnetDownloadItem(
    val id: String,
    val resourceId: String,
    val fileId: String,
    val resourceTitle: String,
    val fileName: String,
    val status: MagnetDownloadStatus,
    val desiredPaused: Boolean,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val progressFraction: Float,
    val downloadRateBytesPerSecond: Int,
    val effectivePeers: Int,
    val payloadDownloadRateBytesPerSecond: Int,
    val peers: Int,
    val seeds: Int,
    val etaSeconds: Long?,
    val lastError: String?,
    val restoring: Boolean,
    val pendingDelete: Boolean,
)

@Immutable
data class MagnetHistoryItem(
    val id: String,
    val resourceId: String?,
    val fileId: String?,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAtMs: Long,
    val finished: Boolean,
    val availability: MagnetHistoryAvailability,
    val canPlay: Boolean,
)

sealed interface MagnetCenterDialog {
    data class DeleteDownload(val item: MagnetDownloadItem) : MagnetCenterDialog
    data class DeleteLocalFile(val item: MagnetDownloadItem) : MagnetCenterDialog
    data class DeleteResource(val item: MagnetResourceItem) : MagnetCenterDialog
    data class DeleteHistory(val item: MagnetHistoryItem) : MagnetCenterDialog
    data object ClearHistories : MagnetCenterDialog
    data object ClearCache : MagnetCenterDialog
}

@Immutable
data class MagnetCenterUiState(
    val loading: Boolean = true,
    val supportedDevice: Boolean = true,
    val selectedTab: MagnetCenterTab = MagnetCenterTab.RESOURCES,
    val linkInput: String = "",
    val resources: List<MagnetResourceItem> = emptyList(),
    val downloads: List<MagnetDownloadItem> = emptyList(),
    val histories: List<MagnetHistoryItem> = emptyList(),
    val busyKeys: Set<String> = emptySet(),
    val maxConcurrentDownloads: Int = 3,
    val dialog: MagnetCenterDialog? = null,
)

sealed interface MagnetCenterEvent {
    data class Toast(val resId: Int, val args: List<Any> = emptyList()) : MagnetCenterEvent
    data class Play(val request: MagnetCenterCoordinator.PlaybackRequest) : MagnetCenterEvent
    data class OpenDownloadDirectory(val path: String) : MagnetCenterEvent
}

/**
 * 磁力中心 ViewModel。
 *
 * Room 数据流是列表事实来源；运行时 peers/速度/fileProgress 每秒从引擎快照合并，
 * 不落库。重启后 snapshot 尚未恢复或 handle 无效时标记 restoring，UI 显示
 * “恢复/校验中 + 上次进度”，不把旧进度伪装成实时进度。resume data 本期后置，
 * 因此恢复时 libtorrent 可能重新校验已有 piece。
 */
class MagnetCenterViewModel(
    private val appContext: Context = appCtx,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MagnetCenterUiState(
            supportedDevice = MagnetTorrentEngine.isSupportedDevice(),
            maxConcurrentDownloads =
                MagnetCenterCoordinator.maxConcurrentDownloads(appContext),
        )
    )
    val uiState: StateFlow<MagnetCenterUiState> = _uiState.asStateFlow()

    private val _events = Channel<MagnetCenterEvent>(Channel.UNLIMITED)
    val events = _events.receiveAsFlow()

    private var latestData = MagnetCenterData()
    private var latestRuntime: List<MagnetTorrentEngine.RuntimeSnapshot> = emptyList()
    private val expandedResourceIds = mutableSetOf<String>()
    private var expandedInitialized = false

    init {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.ensureLegacyImported(appContext)
                    MagnetCenterCoordinator.syncEngineFromStore(
                        appContext,
                        clearSuspend = false,
                    )
                    MagnetCenterCoordinator.scheduleIfActive(appContext)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                toastError(error)
            }
            launch {
                // Room Flow 异常不能穿透 viewModelScope 导致进程退出回首页；
                // 记录并提示后结束订阅，页面保留当前状态供用户重试/返回。
                runCatching {
                    MagnetCenterCoordinator.observe().collect { data ->
                        latestData = data
                        if (!expandedInitialized && data.resources.isNotEmpty()) {
                            expandedInitialized = true
                            data.resources.firstOrNull {
                                it.metadataState == MagnetMetadataState.READY
                            }?.let { expandedResourceIds += it.id }
                        }
                        publishState(loading = false)
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    AppLog.put(
                        "磁力中心数据订阅失败: ${error.localizedMessage}",
                        error,
                        true,
                    )
                    toastError(error)
                }
            }
            launch {
                var tick = 0
                while (isActive) {
                    // native 快照/状态合并单次失败只跳过本 tick，不能杀死页面协程。
                    runCatching {
                        latestRuntime = withContext(Dispatchers.IO) {
                            MagnetCenterCoordinator.runtimeSnapshots()
                        }
                        publishState(loading = false)
                        tick += 1
                        if (tick % 5 == 0) {
                            withContext(Dispatchers.IO) {
                                MagnetCenterCoordinator.persistRuntime(appContext)
                            }
                        }
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        AppLog.put(
                            "磁力中心运行时刷新失败: ${error.localizedMessage}",
                            error,
                            true,
                        )
                    }
                    delay(1_000L)
                }
            }
        }
    }

    fun onTabSelected(tab: MagnetCenterTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun onLinkInputChanged(value: String) {
        _uiState.update { it.copy(linkInput = value) }
    }

    fun toggleResourceExpanded(resourceId: String) {
        if (resourceId in expandedResourceIds) {
            expandedResourceIds.remove(resourceId)
        } else {
            expandedResourceIds += resourceId
        }
        publishState()
    }

    fun addMagnetFromInput() {
        val link = _uiState.value.linkInput.trim()
        if (link.isBlank()) {
            _events.trySend(MagnetCenterEvent.Toast(R.string.magnet_invalid_link))
            return
        }
        addMagnet(link, clearInput = true)
    }

    /** magnet scheme / SEND 入口；配置重建由 Activity 避免重复调用。 */
    fun handleExternalLink(link: String?) {
        if (link.isNullOrBlank()) return
        _uiState.update {
            it.copy(selectedTab = MagnetCenterTab.RESOURCES, linkInput = link)
        }
        addMagnet(link, clearInput = true)
    }

    private fun addMagnet(link: String, clearInput: Boolean) {
        launchBusy("add") {
            val result = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.addMagnet(appContext, link, resumeResource = true)
            }
            expandedResourceIds += result.resource.id
            if (clearInput) _uiState.update { it.copy(linkInput = "") }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (result.scheduled) {
                        R.string.magnet_added
                    } else {
                        R.string.magnet_schedule_failed_center
                    }
                )
            )
            refreshRuntime()
        }
    }

    fun retryResource(item: MagnetResourceItem) {
        launchBusy("retry-${item.id}") {
            val result = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.addMagnet(
                    appContext,
                    item.magnetUri,
                    resumeResource = true,
                )
            }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (result.scheduled) {
                        R.string.magnet_added
                    } else {
                        R.string.magnet_schedule_failed_center
                    }
                )
            )
            refreshRuntime()
        }
    }

    fun setPublicTrackers(item: MagnetResourceItem, enabled: Boolean) {
        launchBusy("public-tracker-${item.id}") {
            val result = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.setPublicTrackersEnabled(appContext, item.id, enabled)
            }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (result.scheduled) {
                        if (enabled) {
                            R.string.magnet_public_tracker_enabled
                        } else {
                            R.string.magnet_public_tracker_disabled
                        }
                    } else {
                        R.string.magnet_schedule_failed_center
                    }
                )
            )
            refreshRuntime()
        }
    }

    fun setMaxConcurrentDownloads(value: Int) {
        MagnetCenterCoordinator.setMaxConcurrentDownloads(appContext, value)
        _uiState.update { it.copy(maxConcurrentDownloads = value.coerceIn(1, 10)) }
        launchBusy("max-concurrent") {
            withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.syncEngineFromStore(appContext, clearSuspend = false)
            }
            refreshRuntime()
        }
    }

    fun openDownloadDirectory() {
        val dir = MagnetCenterCoordinator.saveDirectory(appContext)
        runCatching { if (!dir.exists()) dir.mkdirs() }
        _events.trySend(MagnetCenterEvent.OpenDownloadDirectory(dir.absolutePath))
    }

    fun downloadFile(resourceId: String, fileId: String) {
        launchBusy(fileId) {
            val result = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.prepareDownload(
                    appContext,
                    resourceId,
                    fileId,
                    MagnetDownloadIntent.DOWNLOAD,
                )
            }
            _uiState.update { it.copy(selectedTab = MagnetCenterTab.DOWNLOADS) }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (result.scheduled) {
                        R.string.magnet_download_started
                    } else {
                        R.string.magnet_schedule_failed_center
                    }
                )
            )
            refreshRuntime()
        }
    }

    fun playFile(resourceId: String, fileId: String, startFromBeginning: Boolean = false) {
        launchBusy(fileId) {
            val request = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.preparePlayback(
                    appContext,
                    resourceId,
                    fileId,
                    startFromBeginning,
                )
            }
            if (!request.scheduled) {
                _events.trySend(
                    MagnetCenterEvent.Toast(R.string.magnet_schedule_failed_center)
                )
            }
            _events.trySend(MagnetCenterEvent.Play(request))
            refreshRuntime()
        }
    }

    fun playHistory(item: MagnetHistoryItem, startFromBeginning: Boolean) {
        val resourceId = item.resourceId
        val fileId = item.fileId
        if (!item.canPlay || resourceId == null || fileId == null) {
            _events.trySend(
                MagnetCenterEvent.Toast(R.string.magnet_history_unavailable_toast)
            )
            return
        }
        playFile(resourceId, fileId, startFromBeginning)
    }

    fun setDownloadPaused(item: MagnetDownloadItem, paused: Boolean) {
        launchBusy(item.id) {
            withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.setDownloadPaused(appContext, item.id, paused)
            }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (paused) R.string.magnet_download_paused
                    else R.string.magnet_download_resumed
                )
            )
            refreshRuntime()
        }
    }

    fun pauseAll() {
        launchBusy("pause-all") {
            withContext(Dispatchers.IO) { MagnetCenterCoordinator.pauseAll(appContext) }
            _events.trySend(MagnetCenterEvent.Toast(R.string.magnet_tasks_paused))
            refreshRuntime()
        }
    }

    fun resumeAll() {
        launchBusy("resume-all") {
            val scheduled = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.resumeAll(appContext)
            }
            _events.trySend(
                MagnetCenterEvent.Toast(
                    if (scheduled) R.string.magnet_tasks_resumed
                    else R.string.magnet_schedule_failed_center
                )
            )
            refreshRuntime()
        }
    }

    fun showDialog(dialog: MagnetCenterDialog) {
        _uiState.update { it.copy(dialog = dialog) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(dialog = null) }
    }

    fun confirmDialog() {
        val dialog = _uiState.value.dialog ?: return
        dismissDialog()
        when (dialog) {
            is MagnetCenterDialog.DeleteDownload -> launchBusy(dialog.item.id) {
                withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.deleteDownload(appContext, dialog.item.id)
                }
                _events.trySend(
                    MagnetCenterEvent.Toast(R.string.magnet_download_task_deleted)
                )
                refreshRuntime()
            }

            is MagnetCenterDialog.DeleteLocalFile -> launchBusy(dialog.item.id) {
                val result = withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.deleteLocalFile(appContext, dialog.item.id)
                }
                _events.trySend(
                    MagnetCenterEvent.Toast(
                        when (result) {
                            MagnetCenterCoordinator.DeleteFileResult.DELETED ->
                                R.string.magnet_local_file_deleted
                            MagnetCenterCoordinator.DeleteFileResult.PENDING_DELETE ->
                                R.string.magnet_local_file_pending_delete
                            MagnetCenterCoordinator.DeleteFileResult.BLOCKED_ACTIVE_STREAM ->
                                R.string.magnet_local_file_blocked_stream
                            MagnetCenterCoordinator.DeleteFileResult.FAILED,
                            MagnetCenterCoordinator.DeleteFileResult.NOT_FOUND ->
                                R.string.magnet_local_file_delete_failed
                        }
                    )
                )
                refreshRuntime()
            }

            is MagnetCenterDialog.DeleteResource -> launchBusy(dialog.item.id) {
                withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.deleteResource(appContext, dialog.item.id)
                }
                expandedResourceIds.remove(dialog.item.id)
                _events.trySend(
                    MagnetCenterEvent.Toast(R.string.magnet_resource_deleted)
                )
                refreshRuntime()
            }

            is MagnetCenterDialog.DeleteHistory -> launchBusy(dialog.item.id) {
                withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.deleteHistory(appContext, dialog.item.id)
                }
                _events.trySend(
                    MagnetCenterEvent.Toast(R.string.magnet_history_deleted)
                )
            }

            MagnetCenterDialog.ClearHistories -> launchBusy("clear-history") {
                withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.clearHistories(appContext)
                }
                _events.trySend(
                    MagnetCenterEvent.Toast(R.string.magnet_histories_cleared)
                )
            }

            MagnetCenterDialog.ClearCache -> launchBusy("clear-cache") {
                val result = withContext(Dispatchers.IO) {
                    MagnetCenterCoordinator.clearAllAndCache(appContext)
                }
                expandedResourceIds.clear()
                _events.trySend(
                    MagnetCenterEvent.Toast(
                        if (result.cacheDeleted) R.string.magnet_cache_cleared
                        else R.string.magnet_cache_clear_failed
                    )
                )
                refreshRuntime()
            }
        }
    }

    private suspend fun refreshRuntime() {
        runCatching {
            latestRuntime = withContext(Dispatchers.IO) {
                MagnetCenterCoordinator.runtimeSnapshots()
            }
            publishState(loading = false)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            AppLog.put(
                "磁力中心运行时刷新失败: ${error.localizedMessage}",
                error,
                true,
            )
        }
    }

    private fun launchBusy(key: String, block: suspend () -> Unit) {
        if (key in _uiState.value.busyKeys) return
        _uiState.update { it.copy(busyKeys = it.busyKeys + key) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (error is IllegalArgumentException) {
                    _events.trySend(
                        MagnetCenterEvent.Toast(R.string.magnet_invalid_link)
                    )
                } else {
                    toastError(error)
                }
            } finally {
                _uiState.update { it.copy(busyKeys = it.busyKeys - key) }
                publishState(loading = false)
            }
        }
    }

    private fun toastError(error: Throwable) {
        _events.trySend(
            MagnetCenterEvent.Toast(
                R.string.magnet_operation_failed,
                listOf(error.localizedMessage ?: error.javaClass.simpleName),
            )
        )
    }

    private fun publishState(loading: Boolean = _uiState.value.loading) {
        try {
            publishStateInternal(loading)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            AppLog.put(
                "磁力中心状态合并失败: ${error.localizedMessage}",
                error,
                true,
            )
        }
    }

    private fun publishStateInternal(loading: Boolean) {
        val data = latestData
        val runtimeByTaskKey = latestRuntime.associateBy { it.taskKey }
        val downloadsByFileId = data.downloads.associateBy { it.fileId }
        val filesById = data.files.associateBy { it.id }
        val resourcesById = data.resources.associateBy { it.id }

        val resources = data.resources.map { resource ->
            val snapshot = runtimeByTaskKey[resource.taskKey]
                ?: resource.identityAliases.firstNotNullOfOrNull { runtimeByTaskKey[it] }
            val resourceFiles = data.files
                .filter { it.resourceId == resource.id }
                .sortedBy { it.fileIndex }
            val runtimeFiles = snapshot?.files?.associateBy { it.fileIndex }.orEmpty()
            MagnetResourceItem(
                id = resource.id,
                magnetUri = resource.magnetUri,
                title = resource.displayName?.takeIf { it.isNotBlank() }
                    ?: resource.taskKey,
                metadataState = resource.metadataState,
                metadataError = resource.metadataError,
                totalSizeBytes = resource.totalSizeBytes,
                fileCount = resource.fileCount,
                videoFileCount = resourceFiles.count { it.isVideo },
                peers = snapshot?.peers ?: 0,
                seeds = snapshot?.seeds ?: 0,
                knownPeers = snapshot?.knownPeers ?: 0,
                dhtNodes = snapshot?.dhtNodes ?: 0L,
                trackerCount = snapshot?.trackerCount ?: 0,
                publicTrackersEnabled = run {
                    val parsed = io.legado.app.torrent.MagnetLink
                        .parse(resource.magnetUri)
                    snapshot?.isPrivate != true &&
                        MagnetCenterPolicy.publicTrackersEnabled(
                            parsed?.trackers.orEmpty(),
                            parsed?.extraParams.orEmpty(),
                        )
                },
                linkTrackerCount = io.legado.app.torrent.MagnetLink
                    .parse(resource.magnetUri)?.trackers?.size ?: 0,
                downloadRateBytesPerSecond = snapshot?.downloadRateBytesPerSecond ?: 0,
                effectivePeers = snapshot?.effectivePeers ?: 0,
                payloadDownloadRateBytesPerSecond =
                    snapshot?.payloadDownloadRateBytesPerSecond ?: 0,
                handleValid = snapshot?.handleValid == true,
                recoveryError = snapshot?.recoveryError,
                backgroundSuspended = snapshot?.backgroundSuspended == true,
                expanded = resource.id in expandedResourceIds,
                files = resourceFiles.map { file ->
                    val download = downloadsByFileId[file.id]
                    val runtime = runtimeFiles[file.fileIndex]
                    val restoring = download != null && download.hasActiveIntent &&
                        isRestoring(resource.metadataState, snapshot)
                    val downloaded = when {
                        download?.isCompleted == true -> file.sizeBytes
                        restoring -> download?.downloadedBytes ?: 0L
                        snapshot?.handleValid == true && snapshot.nativeHasMetadata &&
                            runtime != null -> runtime.downloadedBytes
                        else -> download?.downloadedBytes ?: 0L
                    }.coerceIn(0L, file.sizeBytes.coerceAtLeast(0L))
                    MagnetResourceFileItem(
                        resourceId = resource.id,
                        fileId = file.id,
                        fileIndex = file.fileIndex,
                        name = file.displayName,
                        path = file.relativePath,
                        sizeBytes = file.sizeBytes,
                        isVideo = file.isVideo,
                        downloadStatus = download?.status,
                        downloadedBytes = downloaded,
                        progressFraction = MagnetCenterPolicy.progressFraction(
                            downloaded,
                            file.sizeBytes,
                        ),
                        restoring = restoring,
                    )
                },
            )
        }

        val activeDownloadsByResource = data.downloads
            .filter { it.hasActiveIntent }
            .groupingBy { it.resourceId }
            .eachCount()
        val downloads = data.downloads.mapNotNull { download ->
            val resource = resourcesById[download.resourceId] ?: return@mapNotNull null
            val file = filesById[download.fileId] ?: return@mapNotNull null
            val snapshot = runtimeByTaskKey[resource.taskKey]
                ?: resource.identityAliases.firstNotNullOfOrNull { runtimeByTaskKey[it] }
            val runtime = snapshot?.files?.firstOrNull { it.fileIndex == download.fileIndex }
            val restoring = download.hasActiveIntent &&
                isRestoring(resource.metadataState, snapshot)
            val downloaded = when {
                download.isCompleted -> download.totalBytes
                restoring -> download.downloadedBytes
                snapshot?.handleValid == true && snapshot.nativeHasMetadata && runtime != null ->
                    runtime.downloadedBytes
                else -> download.downloadedBytes
            }.coerceIn(0L, download.totalBytes.coerceAtLeast(0L))
            // 下载任务显示文件级速度，不能把同一个 Torrent 总速度复制给每个文件。
            val rate = if (restoring) 0 else runtime?.downloadRateBytesPerSecond ?: 0
            val eta = if (!restoring && activeDownloadsByResource[resource.id] == 1) {
                MagnetCenterPolicy.etaSeconds(
                    downloaded,
                    download.totalBytes,
                    rate.toLong(),
                )
            } else {
                null
            }
            MagnetDownloadItem(
                id = download.id,
                resourceId = resource.id,
                fileId = file.id,
                resourceTitle = resource.displayName?.takeIf { it.isNotBlank() }
                    ?: resource.taskKey,
                fileName = file.displayName,
                status = download.status,
                desiredPaused = download.desiredPaused,
                downloadedBytes = downloaded,
                totalBytes = download.totalBytes,
                progressFraction = MagnetCenterPolicy.progressFraction(
                    downloaded,
                    download.totalBytes,
                ),
                downloadRateBytesPerSecond = rate,
                effectivePeers = if (restoring) 0 else snapshot?.effectivePeers ?: 0,
                payloadDownloadRateBytesPerSecond = if (restoring) 0 else {
                    snapshot?.payloadDownloadRateBytesPerSecond ?: 0
                },
                peers = if (restoring) 0 else snapshot?.peers ?: 0,
                seeds = if (restoring) 0 else snapshot?.seeds ?: 0,
                etaSeconds = eta,
                lastError = download.lastError ?: snapshot?.failedMessage,
                restoring = restoring,
                pendingDelete = download.pendingDelete,
            )
        }

        val histories = data.histories.map { history ->
            val resourceExists = history.resourceId != null &&
                history.resourceId in resourcesById
            val fileExists = history.fileId != null && history.fileId in filesById
            MagnetHistoryItem(
                id = history.id,
                resourceId = history.resourceId,
                fileId = history.fileId,
                title = history.displayNameSnapshot.ifBlank { history.taskKeySnapshot },
                positionMs = history.positionMs,
                durationMs = history.durationMs,
                lastPlayedAtMs = history.lastPlayedAtMs,
                finished = history.finished,
                availability = history.availability,
                canPlay = resourceExists && fileExists &&
                    history.availability != MagnetHistoryAvailability.MISSING &&
                    history.availability != MagnetHistoryAvailability.RESOURCE_DELETED,
            )
        }

        _uiState.update { current ->
            current.copy(
                loading = loading,
                resources = resources,
                downloads = downloads,
                histories = histories,
            )
        }
    }

    private fun isRestoring(
        metadataState: MagnetMetadataState,
        snapshot: MagnetTorrentEngine.RuntimeSnapshot?,
    ): Boolean {
        if (snapshot == null) return true
        if (!snapshot.sessionStarted || !snapshot.handleValid) return true
        if (snapshot.recoveryError != null) return true
        return metadataState == MagnetMetadataState.READY && !snapshot.nativeHasMetadata
    }

    companion object {
        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MagnetCenterViewModel() as T
            }
        }
    }
}
