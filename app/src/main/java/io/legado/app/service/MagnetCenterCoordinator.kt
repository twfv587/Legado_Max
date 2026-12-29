package io.legado.app.service

import android.content.Context
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.repository.MagnetCenterRepository
import io.legado.app.domain.gateway.MagnetCenterGateway
import io.legado.app.domain.model.MagnetCenterData
import io.legado.app.domain.model.MagnetDownloadIntent
import io.legado.app.domain.model.MagnetDownloadModel
import io.legado.app.domain.model.MagnetDownloadStatus
import io.legado.app.domain.model.MagnetFileModel
import io.legado.app.domain.model.MagnetHistoryAvailability
import io.legado.app.domain.model.MagnetHistoryModel
import io.legado.app.domain.model.MagnetMetadataState
import io.legado.app.domain.model.MagnetResourceModel
import io.legado.app.help.CacheManager
import io.legado.app.torrent.MagnetBreadcrumb
import io.legado.app.torrent.MagnetCenterPolicy
import io.legado.app.torrent.MagnetEnginePort
import io.legado.app.torrent.MagnetFileSelection
import io.legado.app.torrent.MagnetLink
import io.legado.app.torrent.MagnetStreamIdentity
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.ParsedMagnet
import io.legado.app.torrent.TorrentStreamServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 磁力中心统一协调器。
 *
 * Room 保存资源/文件目录/下载意图/观看记录，[MagnetTorrentEngine] 保存运行时
 * handle/peers/速度/fileProgress，文件系统保存实际字节。UI、UIDT Job、前台
 * Service 和播放器都经这里读写，避免各入口各维护一份单文件状态。
 *
 * 删除语义：
 * - 删观看记录只删 history；
 * - 删下载任务只移出 wanted set 并删 download 行，不删字节/资源/记录；
 * - 删本地文件才删落盘字节，同种子忙时先标记待清理；
 * - 删资源删目录与下载任务，历史保留快照，本地字节默认保留；
 * - 清理全部缓存才删除磁力专属目录。
 */
object MagnetCenterCoordinator {

    /**
     * 引擎端口：同步路径（syncEngineFromStore/runtimeSnapshots）经此
     * 接口访问引擎，后续 resume data/preview 与其余调用点逐步迁移；
     * 当前实现仍是 [MagnetTorrentEngine] 单例。
     */
    private val engine: MagnetEnginePort = MagnetTorrentEngine

    data class AddResult(
        val resource: MagnetResourceModel,
        val scheduled: Boolean,
    )

    data class DownloadResult(
        val download: MagnetDownloadModel,
        val scheduled: Boolean,
    )

    data class PlaybackRequest(
        val url: String,
        val title: String,
        val generation: Long,
        val startPositionMs: Long,
        val scheduled: Boolean,
    )

    enum class DeleteFileResult {
        DELETED,
        PENDING_DELETE,
        BLOCKED_ACTIVE_STREAM,
        FAILED,
        NOT_FOUND,
    }

    data class ClearResult(
        val cacheDeleted: Boolean,
    )

    private const val PREFERENCES = "magnet_download_service"
    private const val KEY_CENTER_IMPORTED = "magnet_center_imported_v1"
    private const val PROGRESS_PERSIST_INTERVAL_MS = 5_000L
    private const val KEY_MAX_CONCURRENT = "magnet_max_concurrent_downloads"
    const val DEFAULT_MAX_CONCURRENT = 3

    /** 同时下载任务数：用户可选 1-10，默认 3（2026-12-29 确认）。 */
    fun maxConcurrentDownloads(context: Context): Int =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(KEY_MAX_CONCURRENT, DEFAULT_MAX_CONCURRENT)
            .coerceIn(1, 10)

    fun setMaxConcurrentDownloads(context: Context, value: Int) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putInt(KEY_MAX_CONCURRENT, value.coerceIn(1, 10)).apply()
        markHostWorkDesired()
    }

    val gateway: MagnetCenterGateway by lazy {
        MagnetCenterRepository(appDb.magnetCenterDao)
    }

    private val importMutex = Mutex()
    private val syncMutex = Mutex()
    private val migratedResourceIds = mutableSetOf<String>()
    private val eventCollectorStarted = AtomicBoolean(false)

    /**
     * 最近一次确认的后台宿主工作意图。
     *
     * 旧 Job 判定无工作并走向销毁时，用户添加新资源会先把这里置位再调度；
     * 旧宿主 onDestroy 据此跳过 suspendAll，避免误挂起刚添加的元数据任务。
     * [hasActiveWork] 每次复核都会刷新它，全部终态/待选后自然落回 false。
     */
    private val hostWorkDesired = AtomicBoolean(false)
    private val hostGeneration = AtomicLong(0L)

    fun isHostWorkDesired(): Boolean = hostWorkDesired.get()

    fun currentHostGeneration(): Long = hostGeneration.get()

    /** 旧宿主代次落后于最新工作意图时不得挂起新任务。 */
    fun shouldSuspendHost(generation: Long): Boolean =
        generation == hostGeneration.get() &&
            MagnetCenterPolicy.shouldSuspendOnHostDestroy(hostWorkDesired.get())

    private fun markHostWorkDesired() {
        hostGeneration.incrementAndGet()
        hostWorkDesired.set(true)
    }

    private val coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observe(): Flow<MagnetCenterData> = gateway.observe()

    suspend fun getData(context: Context): MagnetCenterData {
        ensureLegacyImported(context)
        return gateway.getData()
    }

    /**
     * 下载目录放在应用专属外部目录，系统文件管理器可直接打开；
     * 外部存储不可用时回退内部目录。旧内部目录文件在同步时迁移。
     */
    fun saveDirectory(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "magnet_torrents")

    private fun legacyInternalDirectory(context: Context): File =
        File(context.filesDir, "magnet_torrents")

    /**
     * 每个 Room 资源使用独立目录。目录身份基于不可变 resource.id，而不是 taskKey：
     * hybrid 链接补齐 v1/v2 哈希时 taskKey 可能变化，存储位置不能随之改变。
     */
    private fun saveDirectory(context: Context, resource: MagnetResourceModel): File {
        val stableDirectoryName = resource.id.substringAfter(':')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(saveDirectory(context), stableDirectoryName)
    }

    /**
     * 从旧版共享目录迁移可明确归属的文件。若相对路径也被其他资源使用，则不移动，
     * 让该资源重新校验/下载，避免把另一种子的同名文件当成自己的数据。
     * 迁移只 rename，不覆盖目标，也不删除任何无法明确归属的旧文件。
     */
    private fun migrateLegacyFiles(
        context: Context,
        resource: MagnetResourceModel,
        files: List<MagnetFileModel>,
        allFiles: List<MagnetFileModel>,
    ) {
        val legacyRoot = legacyInternalDirectory(context).canonicalFile
        val resourceRoot = saveDirectory(context, resource).canonicalFile
        if (legacyRoot == saveDirectory(context).canonicalFile) return
        val stableName = resourceRoot.name
        val legacyResourceRoot = File(legacyRoot, stableName).canonicalFile
        files.forEach { file ->
            val sharedByOtherResource = allFiles.any {
                it.resourceId != resource.id && it.relativePath == file.relativePath
            }
            val target = safeChild(resourceRoot, file.relativePath)
            if (target.exists()) return@forEach
            // 优先旧版按资源目录，其次更早的共享目录（共享时需防同名碰撞）。
            val legacy = safeChild(legacyResourceRoot, file.relativePath)
                .takeIf { it.isFile }
                ?: if (!sharedByOtherResource) {
                    safeChild(legacyRoot, file.relativePath).takeIf { it.isFile }
                } else {
                    null
                }
                ?: return@forEach
            target.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs()) return@forEach
            }
            runCatching {
                if (!legacy.renameTo(target)) {
                    legacy.copyTo(target, overwrite = false)
                    legacy.delete()
                }
            }.onFailure { error ->
                AppLog.put(
                    "磁力文件迁移到外部目录失败: ${file.relativePath} " +
                        "${error.localizedMessage}",
                    error,
                    true,
                )
            }
        }
    }

    private fun safeChild(root: File, relativePath: String): File {
        val base = root.canonicalFile
        val child = File(base, relativePath).canonicalFile
        require(child.path == base.path || child.path.startsWith(base.path + File.separator)) {
            "磁力文件路径无效"
        }
        return child
    }

    /**
     * 旧 MagnetTaskStore + CacheManager 播放位置一次性导入 Room。
     * 导入成功后保留旧 SharedPreferences 一个版本周期做回滚兜底，不立即删除；
     * 标记只在全部记录处理完后写入，失败可重试且不会重复创建下载任务。
     */
    suspend fun ensureLegacyImported(context: Context) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_CENTER_IMPORTED, false)) {
            startEventCollector(context.applicationContext)
            return
        }
        importMutex.withLock {
            if (preferences.getBoolean(KEY_CENTER_IMPORTED, false)) return
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                var data = gateway.getData()
                MagnetTaskStore.getAllRecords(context).forEach { record ->
                    val existing = data.resources.firstOrNull { resource ->
                        resource.identityAliases.any { it in record.parsed.identityAliases }
                    }
                    val resource = if (existing == null) {
                        MagnetResourceModel(
                            id = resourceId(record.parsed),
                            v1Hash = record.parsed.v1Hash,
                            v2Hash = record.parsed.v2Hash,
                            magnetUri = record.magnetUri,
                            displayName = record.parsed.displayName,
                            // 旧任务若明确处于暂停且没有选中文件，不能在导入后
                            // 被“无文件任务的 WAITING 资源”逻辑自动重新激活。
                            metadataState = if (record.paused && record.selectedFile == null) {
                                MagnetMetadataState.FAILED
                            } else {
                                MagnetMetadataState.WAITING
                            },
                            metadataError = if (record.paused && record.selectedFile == null) {
                                "旧任务已暂停，需要用户手动恢复"
                            } else {
                                null
                            },
                            createdAtMs = record.updatedAtMs.takeIf { it > 0L } ?: now,
                            updatedAtMs = record.updatedAtMs.takeIf { it > 0L } ?: now,
                            lastActiveAtMs = record.updatedAtMs.takeIf { it > 0L } ?: now,
                        ).also { gateway.upsertResource(it) }
                    } else {
                        mergeResource(existing, record.parsed, now).also {
                            gateway.upsertResource(it)
                        }
                    }
                    val selection = record.selectedFile
                    if (selection != null) {
                        val file = MagnetFileModel(
                            id = fileId(resource.id, selection.fileIndex),
                            resourceId = resource.id,
                            fileIndex = selection.fileIndex,
                            relativePath = selection.path,
                            displayName = selection.path.substringAfterLast('/'),
                            sizeBytes = selection.sizeBytes,
                            isVideo = true,
                            metadataUpdatedAtMs = selection.updatedAtMs,
                        )
                        gateway.upsertFiles(listOf(file))
                        if (data.downloadByFileId(file.id) == null) {
                            gateway.upsertDownload(
                                MagnetDownloadModel(
                                    id = downloadId(file.id),
                                    fileId = file.id,
                                    resourceId = resource.id,
                                    fileIndex = selection.fileIndex,
                                    intent = MagnetDownloadIntent.PLAYBACK_DOWNLOAD,
                                    status = when {
                                        record.completed -> MagnetDownloadStatus.COMPLETED
                                        record.paused -> MagnetDownloadStatus.PAUSED
                                        else -> MagnetDownloadStatus.QUEUED
                                    },
                                    desiredPaused = record.paused,
                                    downloadedBytes = if (record.completed) {
                                        selection.sizeBytes
                                    } else {
                                        0L
                                    },
                                    totalBytes = selection.sizeBytes,
                                    createdAtMs = selection.updatedAtMs.takeIf { it > 0L } ?: now,
                                    updatedAtMs = record.updatedAtMs.takeIf { it > 0L } ?: now,
                                    completedAtMs = if (record.completed) {
                                        record.updatedAtMs.takeIf { it > 0L } ?: now
                                    } else {
                                        null
                                    },
                                    lastProgressAtMs = record.updatedAtMs,
                                )
                            )
                        }
                        val stableKey = "magnet:${record.taskKey}:${selection.fileIndex}"
                        val legacyPosition = CacheManager.getLong("video_pos_$stableKey")
                        if (legacyPosition != null &&
                            data.histories.none { it.stableKey == stableKey }
                        ) {
                            gateway.upsertHistory(
                                MagnetHistoryModel(
                                    id = historyId(stableKey),
                                    stableKey = stableKey,
                                    fileId = file.id,
                                    resourceId = resource.id,
                                    taskKeySnapshot = record.taskKey,
                                    fileIndexSnapshot = selection.fileIndex,
                                    displayNameSnapshot = file.displayName,
                                    relativePathSnapshot = selection.path,
                                    fileSizeBytesSnapshot = selection.sizeBytes,
                                    positionMs = legacyPosition.coerceAtLeast(0L),
                                    durationMs = 0L,
                                    lastPlayedAtMs = record.updatedAtMs.takeIf { it > 0L } ?: now,
                                    finished = false,
                                    availability = if (record.completed) {
                                        MagnetHistoryAvailability.AVAILABLE
                                    } else {
                                        MagnetHistoryAvailability.DOWNLOADING
                                    },
                                )
                            )
                        }
                    }
                    data = gateway.getData()
                }
                preferences.edit().putBoolean(KEY_CENTER_IMPORTED, true).commit()
            }
        }
        startEventCollector(context.applicationContext)
    }

    private fun startEventCollector(context: Context) {
        if (!eventCollectorStarted.compareAndSet(false, true)) return
        coordinatorScope.launch {
            MagnetTorrentEngine.events.collect { event ->
                runCatching { handleEngineEvent(context, event) }
                    .onFailure { error ->
                        AppLog.put(
                            "处理磁力引擎事件失败: ${error.localizedMessage}",
                            error,
                            true,
                        )
                    }
            }
        }
    }

    suspend fun handleEngineEvent(context: Context, event: MagnetTorrentEngine.Event) {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val resource = data.resources.firstOrNull { event.taskKey in it.identityAliases }
            ?: return
        val now = System.currentTimeMillis()
        when (event) {
            is MagnetTorrentEngine.Event.MetadataReady -> {
                val files = event.files.map { file ->
                    MagnetFileModel(
                        id = fileId(resource.id, file.index),
                        resourceId = resource.id,
                        fileIndex = file.index,
                        relativePath = file.path,
                        displayName = file.name,
                        sizeBytes = file.sizeBytes,
                        isVideo = file.isVideo,
                        metadataUpdatedAtMs = now,
                    )
                }
                val updatedResource = gateway.updateResourceIfUnchanged(
                    resource.copy(
                        displayName = event.name.takeIf { it.isNotBlank() }
                            ?: resource.displayName,
                        totalSizeBytes = files.sumOf { it.sizeBytes },
                        fileCount = files.size,
                        metadataState = MagnetMetadataState.READY,
                        metadataError = null,
                        updatedAtMs = maxOf(now, resource.updatedAtMs + 1L),
                        lastActiveAtMs = maxOf(resource.lastActiveAtMs, now),
                    ),
                    expectedUpdatedAtMs = resource.updatedAtMs,
                )
                // 资源已被用户删除时，迟到的 MetadataReady 事件不得重建资源或文件目录。
                if (updatedResource == 0) return
                gateway.replaceResourceFiles(resource.id, files)
                val filesByIndex = files.associateBy { it.fileIndex }
                data.downloads.filter { it.resourceId == resource.id }.forEach { download ->
                    val file = filesByIndex[download.fileIndex]
                    val catalogFile = data.fileById(download.fileId)
                    if (file == null || catalogFile == null ||
                        file.relativePath != catalogFile.relativePath ||
                        file.sizeBytes != catalogFile.sizeBytes
                    ) {
                        gateway.updateDownloadIfUnchanged(
                            download.copy(
                                status = MagnetDownloadStatus.FAILED,
                                desiredPaused = true,
                                lastError = "种子文件目录已变化，请重新选择文件",
                                updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                            ),
                            expectedUpdatedAtMs = download.updatedAtMs,
                        )
                    } else if (download.status == MagnetDownloadStatus.WAITING_METADATA) {
                        gateway.updateDownloadIfUnchanged(
                            download.copy(
                                status = if (download.desiredPaused) {
                                    MagnetDownloadStatus.PAUSED
                                } else {
                                    MagnetDownloadStatus.DOWNLOADING
                                },
                                totalBytes = file.sizeBytes,
                                updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                            ),
                            expectedUpdatedAtMs = download.updatedAtMs,
                        )
                    }
                }
            }

            is MagnetTorrentEngine.Event.Failed -> {
                if (!event.recoverable) {
                    val updatedResource = gateway.updateResourceIfUnchanged(
                        resource.copy(
                            metadataState = if (resource.metadataState ==
                                MagnetMetadataState.READY
                            ) {
                                MagnetMetadataState.READY
                            } else {
                                MagnetMetadataState.FAILED
                            },
                            metadataError = event.message,
                            updatedAtMs = maxOf(now, resource.updatedAtMs + 1L),
                        ),
                        expectedUpdatedAtMs = resource.updatedAtMs,
                    )
                    if (updatedResource == 0) return
                    data.downloads
                        .filter { it.resourceId == resource.id && !it.isCompleted }
                        .forEach { download ->
                            gateway.updateDownloadIfUnchanged(
                                download.copy(
                                    status = MagnetDownloadStatus.FAILED,
                                    lastError = event.message,
                                    updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                                ),
                                expectedUpdatedAtMs = download.updatedAtMs,
                            )
                        }
                }
            }

            is MagnetTorrentEngine.Event.ResumeDataReady -> {
                gateway.upsertResumeData(resource.id, event.data, now)
            }

            is MagnetTorrentEngine.Event.Completed -> {
                val indexes = event.fileIndexes.toSet()
                data.downloads
                    .filter {
                        it.resourceId == resource.id &&
                            (indexes.isEmpty() || it.fileIndex in indexes)
                    }
                    .forEach { download ->
                        gateway.updateDownloadIfUnchanged(
                            download.copy(
                                status = MagnetDownloadStatus.COMPLETED,
                                downloadedBytes = download.totalBytes,
                                lastError = null,
                                updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                                completedAtMs = download.completedAtMs ?: now,
                                lastProgressAtMs = now,
                            ),
                            expectedUpdatedAtMs = download.updatedAtMs,
                        )
                        updateHistoryAvailability(
                            data,
                            download.fileId,
                            MagnetHistoryAvailability.AVAILABLE,
                        )
                    }
            }
        }
    }

    suspend fun addMagnet(
        context: Context,
        magnetUri: String,
        resumeResource: Boolean = true,
    ): AddResult {
        MagnetBreadcrumb.mark("coordinator.addMagnet.start")
        ensureLegacyImported(context)
        val parsed = MagnetLink.parseOrThrow(magnetUri)
        val now = System.currentTimeMillis()
        val data = gateway.getData()
        val existing = data.resources.firstOrNull { resource ->
            resource.identityAliases.any { it in parsed.identityAliases }
        }
        val resource = if (existing == null) {
            MagnetResourceModel(
                id = resourceId(parsed),
                v1Hash = parsed.v1Hash,
                v2Hash = parsed.v2Hash,
                magnetUri = parsed.toMagnetUri(),
                displayName = parsed.displayName,
                metadataState = MagnetMetadataState.WAITING,
                createdAtMs = now,
                updatedAtMs = now,
                lastActiveAtMs = now,
            )
        } else {
            mergeResource(existing, parsed, now).copy(
                metadataState = when {
                    !resumeResource -> existing.metadataState
                    existing.metadataState == MagnetMetadataState.FAILED ->
                        MagnetMetadataState.WAITING
                    // Room READY 且文件目录已落库时保留 READY：同步会把
                    // 目录恢复到引擎缓存，native 未就绪由 nativeHasMetadata
                    // 单独判断并继续 nudge。降级 WAITING 会让恢复失效、
                    // 反复等待元数据。无文件目录的 READY 是不一致状态，
                    // 才回到 WAITING 重新获取。
                    existing.metadataState == MagnetMetadataState.READY &&
                        data.files.none { it.resourceId == existing.id } ->
                        MagnetMetadataState.WAITING
                    else -> existing.metadataState
                },
                metadataError = if (resumeResource) null else existing.metadataError,
                lastActiveAtMs = now,
            )
        }
        gateway.upsertResource(resource)
        if (resumeResource) markHostWorkDesired()
        MagnetBreadcrumb.mark("coordinator.addMagnet.beforeSchedule")
        val scheduled = MagnetHostScheduler.schedule(context)
        MagnetBreadcrumb.mark("coordinator.addMagnet.afterSchedule scheduled=$scheduled")
        // 无论调度是否成功、引擎是否已启动，都在前台同步一次：确保新任务已
        // 注册到引擎，且不依赖 Job 循环首轮同步（同 ID 调度可能与旧 Job
        // 结束竞态合并）。同步后只清该任务的后台挂起，已暂停下载不连带恢复。
        runCatching { syncEngineFromStore(context, clearSuspend = false) }
            .onFailure { error ->
                AppLog.put(
                    "添加磁力资源后同步引擎失败: ${error.localizedMessage}",
                    error,
                    true,
                )
            }
        if (resumeResource) {
            withContext(Dispatchers.IO) {
                MagnetTorrentEngine.setTaskPaused(resource.taskKey, paused = false)
            }
            for (download in gateway.getData().downloads.filter {
                it.resourceId == resource.id && it.desiredPaused
            }) {
                withContext(Dispatchers.IO) {
                    MagnetTorrentEngine.setFilePaused(
                        resource.taskKey,
                        download.fileIndex,
                        paused = true,
                    )
                }
            }
        }
        AppLog.putDebug(
            "[磁力后台诊断] 已添加资源并同步引擎：" +
                "metadataState=${resource.metadataState}, scheduled=$scheduled, " +
                "engineStarted=${MagnetTorrentEngine.isStarted()}"
        )
        return AddResult(resource, scheduled)
    }

    /**
     * 公共 Tracker 默认开启，用户可对单个资源关闭。
     * 选择持久化在资源 magnetUri 中，重启后仍生效；
     * 元数据到达后若为 private torrent，引擎会移除公共 tracker。
     */
    suspend fun setPublicTrackersEnabled(
        context: Context,
        resourceId: String,
        enabled: Boolean,
    ): AddResult {
        val data = gateway.getData()
        val resource = data.resourceById(resourceId)
            ?: error("找不到磁力资源")
        val parsed = MagnetLink.parseOrThrow(resource.magnetUri)
        val extra = parsed.extraParams.filter {
            it.first != MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_KEY
        } + if (enabled) {
            emptyList()
        } else {
            listOf(
                MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_KEY to
                    MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_VALUE
            )
        }
        val merged = parsed.copy(
            trackers = MagnetCenterPolicy.mergeTrackers(
                existing = parsed.trackers,
                publicTrackerEnabled = enabled,
                isPrivate = false,
            ),
            extraParams = extra,
        )
        val result = addMagnet(context, merged.toMagnetUri(), resumeResource = true)
        withContext(Dispatchers.IO) {
            MagnetTorrentEngine.setPublicTrackers(result.resource.taskKey, enabled)
        }
        return result
    }

    /** 默认开启：无自带 tracker 且未关闭的资源自动补公共 tracker 并持久化。 */
    private fun withDefaultPublicTrackers(resource: MagnetResourceModel): MagnetResourceModel {
        val parsed = MagnetLink.parse(resource.magnetUri) ?: return resource
        val optOut = parsed.extraParams.any {
            it.first == MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_KEY &&
                it.second == MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_VALUE
        }
        if (!MagnetCenterPolicy.shouldUsePublicTrackers(parsed.trackers, optOut, false)) {
            return resource
        }
        if (MagnetCenterPolicy.hasPublicTrackers(parsed.trackers)) return resource
        return resource.copy(
            magnetUri = parsed.copy(
                trackers = MagnetCenterPolicy.mergeTrackers(
                    existing = parsed.trackers,
                    publicTrackerEnabled = true,
                    isPrivate = false,
                ),
            ).toMagnetUri(),
        )
    }

    /**
     * 把 Room 中的全部资源与 wanted set 同步到引擎。后台宿主每 2 秒调用，
     * 前台播放/下载操作也会调用；单资源失败只记录并跳过，不毒化其他任务。
     */
    suspend fun syncEngineFromStore(
        context: Context,
        clearSuspend: Boolean,
        includeResourceId: String? = null,
    ): MagnetCenterData = syncMutex.withLock {
        // 三路同步串行化且固定 IO 线程：native API 同步等待单线程
        // 执行器，绝不能在主线程调用。
        withContext(Dispatchers.IO) {
            syncEngineFromStoreLocked(context, clearSuspend, includeResourceId)
        }
    }

    private suspend fun syncEngineFromStoreLocked(
        context: Context,
        clearSuspend: Boolean,
        includeResourceId: String?,
    ): MagnetCenterData {
        MagnetBreadcrumb.mark("coordinator.sync.start clearSuspend=$clearSuspend")
        ensureLegacyImported(context)
        val data = gateway.getData()
        if (!engine.isSupportedDevice()) return data
        if (!engine.isStarted()) {
            engine.start()
        }
        if (clearSuspend) engine.resumeFromSuspend()
        val generationCutoff = engine.taskGenerationSnapshot()
        val allowedAliases = mutableSetOf<String>()
        val resumeDataByResource = gateway.getResumeData()
        val filesById = data.files.associateBy { it.id }
        // 并发上限调度：播放中任务优先，其余按最近活跃；超上限的
        // 活跃下载以暂停态进引擎排队，不占连接，轮到时自动恢复。
        val maxConcurrent = maxConcurrentDownloads(context)
        val activeResourceIds = data.resources.filter { resource ->
            data.downloads.any { it.resourceId == resource.id && it.hasActiveIntent }
        }.sortedWith(
            compareByDescending<MagnetResourceModel> { resource ->
                TorrentStreamServer.activeIdentity()?.taskKey in resource.identityAliases
            }.thenByDescending { it.lastActiveAtMs }
        ).map { it.id }
        val queuedResourceIds = activeResourceIds.drop(maxConcurrent).toSet()
        data.resources.forEach { resource ->
            runCatching {
                val allDownloads = data.downloads.filter { it.resourceId == resource.id }
                // FAILED（待用户重试）与全部待删的资源不进引擎；否则周期
                // 同步会把 cleanup 刚 remove 的 torrent 反复 re-add，
                // 造成 TORRENT_REMOVED 与 peers 掉到 0 的连接 churn。
                if (!MagnetCenterPolicy.shouldSyncResource(
                        metadataFailed = resource.metadataState ==
                            MagnetMetadataState.FAILED,
                        hasDownloads = allDownloads.isNotEmpty(),
                        allDownloadsPendingDelete = allDownloads.isNotEmpty() &&
                            allDownloads.all { it.pendingDelete },
                    )
                ) {
                    return@runCatching
                }
                // 启动削峰：已完成/全暂停/READY 待选历史资源不进 session，
                // 避免无 resume data 时全量重拿元数据与 piece 校验。
                val hasActive = allDownloads.any { it.hasActiveIntent }
                val waiting = resource.metadataState == MagnetMetadataState.WAITING
                if (!waiting && !hasActive && resource.id != includeResourceId &&
                    TorrentStreamServer.activeIdentity()?.taskKey !in resource.identityAliases
                ) {
                    return@runCatching
                }
                allowedAliases += resource.identityAliases
                val downloads = allDownloads.filter { !it.pendingDelete }
                val wanted = downloads.mapNotNull { download ->
                    val file = filesById[download.fileId] ?: return@mapNotNull null
                    MagnetTorrentEngine.WantedFile(
                        selection = MagnetFileSelection(
                            fileIndex = file.fileIndex,
                            path = file.relativePath,
                            sizeBytes = file.sizeBytes,
                            updatedAtMs = download.updatedAtMs,
                        ),
                        desiredPaused = download.desiredPaused,
                        completed = download.isCompleted,
                        playbackIntent = download.intent ==
                            MagnetDownloadIntent.PLAYBACK_DOWNLOAD,
                    )
                }
                val playbackIndex = TorrentStreamServer.activeIdentity()
                    ?.takeIf { it.taskKey in resource.identityAliases }
                    ?.fileIndex
                    ?: downloads.firstOrNull {
                        it.intent == MagnetDownloadIntent.PLAYBACK_DOWNLOAD &&
                            !it.isCompleted
                    }?.fileIndex
                if (synchronized(migratedResourceIds) {
                        migratedResourceIds.add(resource.id)
                    }
                ) {
                    withContext(Dispatchers.IO) {
                        migrateLegacyFiles(
                            context,
                            resource,
                            data.files.filter { it.resourceId == resource.id },
                            data.files,
                        )
                    }
                }
                val effectiveResource = withDefaultPublicTrackers(resource)
                if (effectiveResource.magnetUri != resource.magnetUri) {
                    gateway.upsertResource(effectiveResource)
                }
                engine.addMagnet(
                    magnetUri = effectiveResource.magnetUri,
                    saveDirectory = saveDirectory(context, resource),
                    paused = resource.id in queuedResourceIds ||
                        (downloads.isNotEmpty() && downloads.all {
                            it.desiredPaused || it.isCompleted
                        }),
                    stateUpdatedAtMs = maxOf(
                        resource.updatedAtMs,
                        downloads.maxOfOrNull { it.updatedAtMs } ?: 0L,
                    ),
                    wantedFiles = wanted,
                    playbackFileIndex = playbackIndex,
                    resumeData = resumeDataByResource[resource.id],
                )
                // Room 已有文件目录时先恢复引擎缓存，重启后可立即选文件/
                // 播放，不必等 native 元数据再次从 peers 到达。
                if (resource.metadataState == MagnetMetadataState.READY) {
                    val roomFiles = data.files.filter { it.resourceId == resource.id }
                    if (roomFiles.isNotEmpty()) {
                        engine.restoreCachedMetadata(
                            taskKey = resource.taskKey,
                            name = resource.displayName,
                            files = roomFiles.map { file ->
                                MagnetTorrentEngine.TorrentFile(
                                    index = file.fileIndex,
                                    path = file.relativePath,
                                    name = file.displayName,
                                    sizeBytes = file.sizeBytes,
                                    isVideo = file.isVideo,
                                )
                            },
                        )
                    }
                }
                val nativeMetadataReady = engine.hasNativeMetadata(resource.taskKey)
                val needsMetadata = resource.metadataState == MagnetMetadataState.WAITING ||
                    (resource.metadataState == MagnetMetadataState.READY &&
                        !nativeMetadataReady &&
                        (downloads.isEmpty() || downloads.any { it.hasActiveIntent }))
                if (needsMetadata) {
                    // 前台页面/后台宿主周期同步都恢复该任务并节流重新 announce；
                    // 旧 UIDT Job 误挂起后不必等用户重新添加链接。
                    engine.resumeAndNudgeMetadata(resource.taskKey)
                }
                // 元数据可能在 UI/宿主启动前已到达；同步查询补写目录，避免等下一次事件。
                if (resource.metadataState != MagnetMetadataState.READY) {
                    engine.cachedMetadata(resource.taskKey)?.let { metadata ->
                        handleEngineEvent(context, metadata)
                    }
                }
            }.onFailure { error ->
                AppLog.put(
                    "同步磁力资源到引擎失败: ${error.localizedMessage}",
                    error,
                    true,
                )
            }
        }
        // 删除/同步竞态产生的引擎孤儿任务在此回收，不再永久占连接。
        engine.retainTasks(allowedAliases, generationCutoff)
        return gateway.getData()
    }

    fun runtimeSnapshots(): List<MagnetTorrentEngine.RuntimeSnapshot> =
        if (engine.isStarted()) {
            engine.runtimeSnapshots()
        } else {
            emptyList()
        }

    /**
     * 把运行时进度节流落库，并处理待删文件清理。列表页只读 runtimeSnapshots
     * 做 1 秒刷新；后台宿主调用本方法做 5 秒落盘和状态收口。
     */
    suspend fun persistRuntime(context: Context, force: Boolean = false) {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val snapshots = runtimeSnapshots().associateBy { it.taskKey }
        val now = System.currentTimeMillis()
        data.resources.forEach { resource ->
            val snapshot = snapshots[resource.taskKey]
                ?: resource.identityAliases.firstNotNullOfOrNull { snapshots[it] }
                ?: return@forEach
            if (snapshot.failedMessage != null &&
                resource.metadataState != MagnetMetadataState.READY
            ) {
                gateway.updateResourceIfUnchanged(
                    resource.copy(
                        metadataState = MagnetMetadataState.FAILED,
                        metadataError = snapshot.failedMessage,
                        updatedAtMs = maxOf(now, resource.updatedAtMs + 1L),
                    ),
                    expectedUpdatedAtMs = resource.updatedAtMs,
                )
            }
            engine.requestResumeData(resource.taskKey, force = force)
            val runtimeByIndex = snapshot.files.associateBy { it.fileIndex }
            data.downloads.filter { it.resourceId == resource.id }.forEach { download ->
                if (download.pendingDelete) return@forEach
                val runtime = runtimeByIndex[download.fileIndex] ?: return@forEach
                // handle 失效/元数据未恢复时 runtime 进度是占位 0，不能覆盖落盘进度。
                if (!snapshot.handleValid && !runtime.completed &&
                    snapshot.failedMessage == null
                ) {
                    return@forEach
                }
                val completed = runtime.completed
                val status = when {
                    completed -> MagnetDownloadStatus.COMPLETED
                    snapshot.failedMessage != null -> MagnetDownloadStatus.FAILED
                    download.desiredPaused -> MagnetDownloadStatus.PAUSED
                    !snapshot.nativeHasMetadata -> MagnetDownloadStatus.WAITING_METADATA
                    else -> MagnetDownloadStatus.DOWNLOADING
                }
                val shouldPersist = force || status != download.status ||
                    completed != download.isCompleted ||
                    now - download.lastProgressAtMs >= PROGRESS_PERSIST_INTERVAL_MS
                if (shouldPersist) {
                    gateway.updateDownloadIfUnchanged(
                        download.copy(
                            status = status,
                            // 恢复校验期 fileProgress 可能暂时为 0；落盘进度只增不减，
                            // UI 用 restoring 状态区分上次进度与实时进度。
                            downloadedBytes = maxOf(
                                download.downloadedBytes,
                                runtime.downloadedBytes,
                            ).coerceAtMost(download.totalBytes),
                            lastError = snapshot.failedMessage ?: download.lastError
                                .takeIf { status == MagnetDownloadStatus.FAILED },
                            updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                            completedAtMs = if (completed) {
                                download.completedAtMs ?: now
                            } else {
                                null
                            },
                            lastProgressAtMs = now,
                        ),
                        expectedUpdatedAtMs = download.updatedAtMs,
                    )
                    if (completed) {
                        updateHistoryAvailability(
                            data,
                            download.fileId,
                            MagnetHistoryAvailability.AVAILABLE,
                        )
                    }
                }
            }
        }
        cleanupPendingDeletes(context)
    }

    suspend fun hasActiveWork(context: Context): Boolean {
        val data = getData(context)
        val snapshots = runtimeSnapshots().associateBy { it.taskKey }
        val active = MagnetCenterPolicy.hasActiveWork(
            waitingMetadata = data.resources.any { resource ->
                if (resource.metadataState != MagnetMetadataState.WAITING) {
                    false
                } else {
                    val resourceDownloads = data.downloads.filter {
                        it.resourceId == resource.id
                    }
                    // 没有文件任务的 WAITING 资源代表用户刚添加、正在获取元数据；
                    // 一旦已有文件任务全部暂停/完成/失败/待删，就不再保持后台宿主。
                    resourceDownloads.isEmpty() ||
                        resourceDownloads.any { it.hasActiveIntent }
                }
            },
            // READY 只是 Room 历史状态；引擎会话尚未拿回元数据时仍在获取中，
            // 宿主不能结束。终态失败已由 persistRuntime 落为 FAILED，不在此列。
            restoringMetadata = data.resources.any { resource ->
                if (resource.metadataState != MagnetMetadataState.READY ||
                    data.downloads.none { it.resourceId == resource.id && it.hasActiveIntent }
                ) {
                    false
                } else {
                    val snapshot = snapshots[resource.taskKey]
                        ?: resource.identityAliases.firstNotNullOfOrNull {
                            snapshots[it]
                        }
                    snapshot == null ||
                        (!snapshot.nativeHasMetadata && snapshot.failedMessage == null)
                }
            },
            activeDownload = data.downloads.any { it.hasActiveIntent },
            pendingDelete = data.downloads.any { it.pendingDelete },
            activeStream = TorrentStreamServer.hasActiveStream(),
        )
        hostWorkDesired.set(active)
        return active
    }

    /** 进入磁力中心时恢复后台宿主；无 active work 时不调度，避免常驻通知。 */
    suspend fun scheduleIfActive(context: Context): Boolean {
        ensureLegacyImported(context)
        return if (hasActiveWork(context)) {
            MagnetHostScheduler.schedule(context)
        } else {
            true
        }
    }

    /**
     * 播放器退出、本地流租约释放后调用：边下边播的下载意图仍在，
     * 必须清宿主挂起并重新调度后台宿主继续下载。此前只重新挂起
     * 播放任务且无人调度，wanted=1 的任务 nativePaused=true 停滞，
     * awaitRange 抛“磁力后台任务已被系统停止”。
     */
    suspend fun onPlaybackExited(context: Context) {
        syncEngineFromStore(context, clearSuspend = true)
        scheduleIfActive(context)
    }

    suspend fun prepareDownload(
        context: Context,
        resourceId: String,
        fileId: String,
        intent: MagnetDownloadIntent,
    ): DownloadResult {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val resource = data.resourceById(resourceId) ?: error("找不到磁力资源")
        val file = data.fileById(fileId) ?: error("找不到种子文件")
        require(file.resourceId == resource.id) { "文件不属于该磁力资源" }
        val now = System.currentTimeMillis()
        val existing = data.downloadByFileId(file.id)
        // 在检查完成文件前先迁移旧共享目录中可明确归属的文件，避免把旧版已完成文件
        // 误判为缺失并将已保存进度重置为 0。
        withContext(Dispatchers.IO) {
            migrateLegacyFiles(
                context,
                resource,
                data.files.filter { it.resourceId == resource.id },
                data.files,
            )
        }
        val physicalFile = physicalFile(context, resource, file.relativePath)
        val completedStillPresent = existing?.isCompleted == true &&
            physicalFile.isFile && physicalFile.length() >= file.sizeBytes
        val download = (existing ?: MagnetDownloadModel(
            id = downloadId(file.id),
            fileId = file.id,
            resourceId = resource.id,
            fileIndex = file.fileIndex,
            intent = intent,
            status = MagnetDownloadStatus.QUEUED,
            totalBytes = file.sizeBytes,
            createdAtMs = now,
            updatedAtMs = now,
        )).copy(
            intent = if (intent == MagnetDownloadIntent.PLAYBACK_DOWNLOAD) {
                MagnetDownloadIntent.PLAYBACK_DOWNLOAD
            } else {
                existing?.intent ?: intent
            },
            status = when {
                completedStillPresent -> MagnetDownloadStatus.COMPLETED
                resource.metadataState == MagnetMetadataState.READY ->
                    MagnetDownloadStatus.DOWNLOADING
                else -> MagnetDownloadStatus.WAITING_METADATA
            },
            desiredPaused = false,
            downloadedBytes = if (completedStillPresent) {
                file.sizeBytes
            } else if (existing?.isCompleted == true) {
                0L
            } else {
                existing?.downloadedBytes ?: 0L
            },
            totalBytes = file.sizeBytes,
            lastError = null,
            pendingDelete = false,
            updatedAtMs = now,
            completedAtMs = if (completedStillPresent) {
                existing?.completedAtMs ?: now
            } else {
                null
            },
        )
        gateway.upsertDownload(download)
        gateway.upsertResource(
            resource.copy(
                metadataError = null,
                metadataState = if (resource.metadataState == MagnetMetadataState.FAILED) {
                    MagnetMetadataState.WAITING
                } else {
                    resource.metadataState
                },
                updatedAtMs = now,
                lastActiveAtMs = now,
            )
        )
        markHostWorkDesired()
        val scheduled = MagnetHostScheduler.schedule(context)
        // 前台操作立即同步引擎：调度失败时进程内 session 也能开始下载/播放。
        runCatching {
            syncEngineFromStore(
                context,
                clearSuspend = false,
                includeResourceId = resource.id,
            )
        }.onFailure { error ->
            AppLog.put(
                "准备下载同步引擎失败: ${error.localizedMessage}",
                error,
                true,
            )
        }
        MagnetTorrentEngine.setWantedFile(
            taskKey = resource.taskKey,
            wanted = MagnetTorrentEngine.WantedFile(
                selection = MagnetFileSelection(
                    fileIndex = file.fileIndex,
                    path = file.relativePath,
                    sizeBytes = file.sizeBytes,
                    updatedAtMs = now,
                ),
                desiredPaused = false,
                completed = download.isCompleted,
                playbackIntent = download.intent ==
                    MagnetDownloadIntent.PLAYBACK_DOWNLOAD,
            ),
            explicitResume = true,
        )
        return DownloadResult(download, scheduled)
    }

    suspend fun preparePlayback(
        context: Context,
        resourceId: String,
        fileId: String,
        startFromBeginning: Boolean = false,
    ): PlaybackRequest {
        val result = prepareDownload(
            context,
            resourceId,
            fileId,
            MagnetDownloadIntent.PLAYBACK_DOWNLOAD,
        )
        val data = gateway.getData()
        val resource = data.resourceById(resourceId) ?: error("找不到磁力资源")
        val file = data.fileById(fileId) ?: error("找不到种子文件")
        withContext(Dispatchers.IO) {
            MagnetTorrentEngine.selectFile(resource.taskKey, file.fileIndex)
        }
        val session = withContext(Dispatchers.IO) {
            TorrentStreamServer.start(
                infoHash = resource.taskKey,
                fileIndex = file.fileIndex,
                fileSize = file.sizeBytes,
                fileName = file.displayName,
            )
        }
        val stableKey = session.identity.stableKey
        val existingHistory = data.histories.firstOrNull {
            it.fileId == file.id || it.stableKey == stableKey
        }
        val startPosition = if (startFromBeginning || existingHistory?.finished == true) {
            0L
        } else {
            existingHistory?.positionMs ?: 0L
        }
        val now = System.currentTimeMillis()
        gateway.upsertHistory(
            MagnetHistoryModel(
                id = existingHistory?.id ?: historyId(stableKey),
                stableKey = stableKey,
                fileId = file.id,
                resourceId = resource.id,
                taskKeySnapshot = resource.taskKey,
                fileIndexSnapshot = file.fileIndex,
                displayNameSnapshot = file.displayName,
                relativePathSnapshot = file.relativePath,
                fileSizeBytesSnapshot = file.sizeBytes,
                positionMs = startPosition,
                durationMs = existingHistory?.durationMs ?: 0L,
                lastPlayedAtMs = now,
                finished = false,
                availability = if (result.download.isCompleted) {
                    MagnetHistoryAvailability.AVAILABLE
                } else {
                    MagnetHistoryAvailability.DOWNLOADING
                },
            )
        )
        return PlaybackRequest(
            url = session.url,
            title = file.displayName,
            generation = session.generation,
            startPositionMs = startPosition,
            scheduled = result.scheduled,
        )
    }

    suspend fun setDownloadPaused(
        context: Context,
        downloadId: String,
        paused: Boolean,
    ): Boolean {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val download = data.downloads.firstOrNull { it.id == downloadId } ?: return false
        val resource = data.resourceById(download.resourceId) ?: return false
        val now = System.currentTimeMillis()
        val updated = gateway.updateDownloadIfUnchanged(
            download.copy(
                desiredPaused = paused,
                status = when {
                    download.isCompleted -> MagnetDownloadStatus.COMPLETED
                    paused -> MagnetDownloadStatus.PAUSED
                    resource.metadataState == MagnetMetadataState.READY ->
                        MagnetDownloadStatus.DOWNLOADING
                    else -> MagnetDownloadStatus.WAITING_METADATA
                },
                lastError = if (paused) download.lastError else null,
                updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
            ),
            expectedUpdatedAtMs = download.updatedAtMs,
        )
        if (updated == 0) return false
        if (!paused) {
            markHostWorkDesired()
            MagnetHostScheduler.schedule(context)
            syncEngineFromStore(context, clearSuspend = false)
        }
        MagnetTorrentEngine.setFilePaused(resource.taskKey, download.fileIndex, paused)
        return true
    }

    suspend fun pauseAll(context: Context) {
        ensureLegacyImported(context)
        val now = System.currentTimeMillis()
        gateway.pauseAllActiveDownloads(now)
        MagnetTorrentEngine.pauseAll()
        hostWorkDesired.set(false)
    }

    suspend fun resumeAll(context: Context): Boolean {
        ensureLegacyImported(context)
        val now = System.currentTimeMillis()
        val data = gateway.getData()
        data.downloads.forEach { download ->
            if (!download.isCompleted && !download.pendingDelete) {
                gateway.updateDownloadIfUnchanged(
                    download.copy(
                        desiredPaused = false,
                        status = MagnetDownloadStatus.DOWNLOADING,
                        lastError = null,
                        updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                    ),
                    expectedUpdatedAtMs = download.updatedAtMs,
                )
            }
        }
        markHostWorkDesired()
        val scheduled = MagnetHostScheduler.schedule(context)
        syncEngineFromStore(context, clearSuspend = false)
        MagnetTorrentEngine.resumeAll()
        // resumeAll 会恢复逐文件暂停；与 Room 中已完成/待删状态对齐。
        syncEngineFromStore(context, clearSuspend = false)
        return scheduled
    }

    /** 删除下载任务：移出 wanted set 并删 download 行，不删字节/资源/记录。 */
    suspend fun deleteDownload(context: Context, downloadId: String): Boolean {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val download = data.downloads.firstOrNull { it.id == downloadId } ?: return false
        val resource = data.resourceById(download.resourceId)
        if (resource != null) {
            MagnetTorrentEngine.removeWantedFile(resource.taskKey, download.fileIndex)
        }
        gateway.deleteDownload(download.id)
        updateHistoryAvailability(
            data,
            download.fileId,
            if (download.isCompleted) {
                MagnetHistoryAvailability.AVAILABLE
            } else {
                MagnetHistoryAvailability.DOWNLOADING
            },
        )
        return true
    }

    /**
     * 删除本地文件。正在播放时拒绝；同种子还有活跃下载时标记待清理；
     * 否则移除 torrent handle 后删物理文件，成功才删 download 行。
     */
    suspend fun deleteLocalFile(context: Context, downloadId: String): DeleteFileResult {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val download = data.downloads.firstOrNull { it.id == downloadId }
            ?: return DeleteFileResult.NOT_FOUND
        val resource = data.resourceById(download.resourceId)
            ?: return DeleteFileResult.NOT_FOUND
        val file = data.fileById(download.fileId) ?: return DeleteFileResult.NOT_FOUND
        val activeStreamMatches = TorrentStreamServer.isActiveStream(
            resource.taskKey,
            download.fileIndex,
        ) || resource.identityAliases.any {
            TorrentStreamServer.isActiveStream(it, download.fileIndex)
        }
        val otherActive = data.downloads.any {
            it.resourceId == resource.id && it.id != download.id && it.hasActiveIntent
        }
        val action = MagnetCenterPolicy.deleteFileAction(activeStreamMatches, otherActive)
        val now = System.currentTimeMillis()
        return when (action) {
            MagnetCenterPolicy.DeleteFileAction.BLOCK_ACTIVE_STREAM ->
                DeleteFileResult.BLOCKED_ACTIVE_STREAM

            MagnetCenterPolicy.DeleteFileAction.MARK_PENDING_DELETE -> {
                val marked = gateway.updateDownloadIfUnchanged(
                    download.copy(
                        desiredPaused = true,
                        status = MagnetDownloadStatus.PENDING_DELETE,
                        pendingDelete = true,
                        updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                    ),
                    expectedUpdatedAtMs = download.updatedAtMs,
                )
                if (marked == 0) return DeleteFileResult.NOT_FOUND
                MagnetTorrentEngine.removeWantedFile(resource.taskKey, download.fileIndex)
                updateHistoryAvailability(
                    data,
                    download.fileId,
                    MagnetHistoryAvailability.MISSING,
                )
                DeleteFileResult.PENDING_DELETE
            }

            MagnetCenterPolicy.DeleteFileAction.DELETE_NOW -> {
                val marked = gateway.updateDownloadIfUnchanged(
                    download.copy(
                        desiredPaused = true,
                        status = MagnetDownloadStatus.PENDING_DELETE,
                        pendingDelete = true,
                        updatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                    ),
                    expectedUpdatedAtMs = download.updatedAtMs,
                )
                if (marked == 0) return DeleteFileResult.NOT_FOUND
                withContext(Dispatchers.IO) {
                    // 先把删除意图持久化，再移除 torrent 释放文件句柄，防止并发恢复
                    // 操作把即将删除的文件重新加入 wanted set。
                    MagnetTorrentEngine.removeMagnet(resource.taskKey, reason = "delete-local-file")
                    val physical = physicalFile(context, resource, file.relativePath)
                    val deleted = !physical.exists() || physical.delete()
                    if (deleted) {
                        gateway.deleteDownload(download.id)
                        updateHistoryAvailability(
                            data,
                            download.fileId,
                            MagnetHistoryAvailability.MISSING,
                        )
                        DeleteFileResult.DELETED
                    } else {
                        gateway.updateDownloadIfUnchanged(
                            download.copy(
                                desiredPaused = true,
                                status = MagnetDownloadStatus.PENDING_DELETE,
                                pendingDelete = true,
                                lastError = "本地文件删除失败，已标记待清理",
                                updatedAtMs = maxOf(
                                    System.currentTimeMillis(),
                                    download.updatedAtMs + 2L,
                                ),
                            ),
                            expectedUpdatedAtMs = maxOf(now, download.updatedAtMs + 1L),
                        )
                        DeleteFileResult.FAILED
                    }
                }
            }
        }
    }

    private suspend fun cleanupPendingDeletes(context: Context) {
        val data = gateway.getData()
        val pending = data.downloads.filter { it.pendingDelete }
        if (pending.isEmpty()) return
        pending.groupBy { it.resourceId }.forEach { (resourceId, downloads) ->
            val resource = data.resourceById(resourceId) ?: return@forEach
            val otherActive = data.downloads.any {
                it.resourceId == resourceId && !it.pendingDelete && it.hasActiveIntent
            }
            val activeStream = TorrentStreamServer.activeIdentity()
                ?.taskKey in resource.identityAliases
            if (otherActive || activeStream) return@forEach
            withContext(Dispatchers.IO) {
                MagnetTorrentEngine.removeMagnet(resource.taskKey, reason = "cleanup-pending-delete")
                downloads.forEach { download ->
                    val file = data.fileById(download.fileId) ?: return@forEach
                    val physical = physicalFile(context, resource, file.relativePath)
                    if (!physical.exists() || physical.delete()) {
                        gateway.deleteDownload(download.id)
                        updateHistoryAvailability(
                            data,
                            download.fileId,
                            MagnetHistoryAvailability.MISSING,
                        )
                    }
                }
            }
        }
    }

    /** 删除资源：停流、移除 torrent、删目录与下载任务；历史保留，字节默认保留。 */
    suspend fun deleteResource(context: Context, resourceId: String): Boolean {
        ensureLegacyImported(context)
        val data = gateway.getData()
        val resource = data.resourceById(resourceId) ?: return false
        TorrentStreamServer.activeIdentity()
            ?.takeIf { it.taskKey in resource.identityAliases }
            ?.let { TorrentStreamServer.stopIfMatches(it) }
        MagnetTorrentEngine.removeMagnet(resource.taskKey, reason = "delete-resource")
        gateway.deleteResource(resource.id)
        return true
    }

    suspend fun deleteHistory(context: Context, historyId: String) {
        ensureLegacyImported(context)
        gateway.deleteHistory(historyId)
    }

    suspend fun clearHistories(context: Context) {
        ensureLegacyImported(context)
        gateway.clearHistories()
    }

    suspend fun clearAllAndCache(context: Context): ClearResult {
        ensureLegacyImported(context)
        hostWorkDesired.set(false)
        MagnetHostScheduler.cancelAndStop(context)
        TorrentStreamServer.stop()
        MagnetTorrentEngine.shutdown()
        gateway.clearResourcesKeepHistories()
        MagnetTaskStore.clear(context)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CENTER_IMPORTED, true)
            .commit()
        val cacheDirs = listOf(saveDirectory(context), legacyInternalDirectory(context))
            .distinctBy { it.canonicalPath }
        val deleted = withContext(Dispatchers.IO) {
            cacheDirs.all { !it.exists() || it.deleteRecursively() }
        }
        if (!deleted) AppLog.put("清理磁力缓存目录失败", null, true)
        return ClearResult(cacheDeleted = deleted)
    }

    /**
     * 播放器保存位置时同步写观看记录。调用方可能在主线程，实际写库切 IO；
     * 这里提供 suspend 版本给协调器内部和测试使用。
     */
    suspend fun savePlaybackHistory(
        identity: MagnetStreamIdentity,
        positionMs: Long,
        durationMs: Long,
        title: String?,
        finished: Boolean = false,
    ) {
        ensureLegacyImported(appCtx)
        val data = gateway.getData()
        val resource = data.resources.firstOrNull { identity.taskKey in it.identityAliases }
        val file = resource?.let { res ->
            data.files.firstOrNull {
                it.resourceId == res.id && it.fileIndex == identity.fileIndex
            }
        }
        val existing = data.histories.firstOrNull {
            it.stableKey == identity.stableKey ||
                (file != null && it.fileId == file.id)
        }
        if (resource == null && existing == null) return
        val now = System.currentTimeMillis()
        val download = file?.let { data.downloadByFileId(it.id) }
        gateway.upsertHistory(
            MagnetHistoryModel(
                id = existing?.id ?: historyId(identity.stableKey),
                stableKey = identity.stableKey,
                fileId = file?.id ?: existing?.fileId,
                resourceId = resource?.id ?: existing?.resourceId,
                taskKeySnapshot = resource?.taskKey ?: existing?.taskKeySnapshot
                    ?: identity.taskKey,
                fileIndexSnapshot = identity.fileIndex,
                displayNameSnapshot = file?.displayName ?: title
                    ?: existing?.displayNameSnapshot ?: "",
                relativePathSnapshot = file?.relativePath
                    ?: existing?.relativePathSnapshot ?: "",
                fileSizeBytesSnapshot = file?.sizeBytes
                    ?: existing?.fileSizeBytesSnapshot ?: 0L,
                positionMs = if (finished) 0L else positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(existing?.durationMs ?: 0L),
                lastPlayedAtMs = now,
                finished = finished,
                availability = when {
                    resource == null -> MagnetHistoryAvailability.RESOURCE_DELETED
                    download?.isCompleted == true -> MagnetHistoryAvailability.AVAILABLE
                    download?.pendingDelete == true -> MagnetHistoryAvailability.MISSING
                    else -> MagnetHistoryAvailability.DOWNLOADING
                },
            )
        )
    }

    /** 播放器非协程调用点使用：异步写记录，不阻塞退出/暂停。 */
    fun savePlaybackHistoryAsync(
        identity: MagnetStreamIdentity,
        positionMs: Long,
        durationMs: Long,
        title: String?,
        finished: Boolean = false,
    ) {
        coordinatorScope.launch {
            runCatching {
                savePlaybackHistory(identity, positionMs, durationMs, title, finished)
            }.onFailure { error ->
                AppLog.put("保存磁力观看记录失败: ${error.localizedMessage}", error, true)
            }
        }
    }

    suspend fun playbackPosition(identity: MagnetStreamIdentity): Long? {
        ensureLegacyImported(appCtx)
        val history = gateway.getData().histories.firstOrNull {
            it.stableKey == identity.stableKey
        } ?: return null
        return if (history.finished) 0L else history.positionMs
    }

    private suspend fun updateHistoryAvailability(
        data: MagnetCenterData,
        fileId: String,
        availability: MagnetHistoryAvailability,
    ) {
        data.histories.firstOrNull { it.fileId == fileId }?.let { history ->
            gateway.upsertHistory(history.copy(availability = availability))
        }
    }

    private fun mergeResource(
        existing: MagnetResourceModel,
        parsed: ParsedMagnet,
        now: Long,
    ): MagnetResourceModel {
        val mergedParsed = ParsedMagnet(
            v1Hash = existing.v1Hash,
            v2Hash = existing.v2Hash,
            displayName = existing.displayName,
            trackers = MagnetLink.parse(existing.magnetUri)?.trackers.orEmpty(),
            extraParams = MagnetLink.parse(existing.magnetUri)?.extraParams.orEmpty(),
        ).merge(parsed)
        return existing.copy(
            v1Hash = mergedParsed.v1Hash,
            v2Hash = mergedParsed.v2Hash,
            magnetUri = mergedParsed.toMagnetUri(),
            displayName = mergedParsed.displayName ?: existing.displayName,
            updatedAtMs = now,
        )
    }

    private fun physicalFile(
        context: Context,
        resource: MagnetResourceModel,
        relativePath: String,
    ): File = safeChild(saveDirectory(context, resource), relativePath)

    private fun resourceId(parsed: ParsedMagnet): String =
        "magnet-resource:${parsed.taskKey}"

    private fun fileId(resourceId: String, fileIndex: Int): String =
        "$resourceId:$fileIndex"

    private fun downloadId(fileId: String): String = "magnet-download:$fileId"

    private fun historyId(stableKey: String): String = "magnet-history:$stableKey"
}
