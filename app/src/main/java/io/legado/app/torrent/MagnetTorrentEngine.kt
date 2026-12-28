package io.legado.app.torrent

import android.os.Build
import android.os.SystemClock
import io.legado.app.constant.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.MetadataFailedAlert
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * BT 引擎门面。下载会话与 UI、GSY 播放器分离，本地 Range 服务通过此类调度分块。
 *
 * 任务身份统一使用规范化 info-hash：同一 torrent 的不同 dn/tr 参数、v1/v2/hybrid
 * 链接都合并到同一任务。事件始终携带 taskKey，UI 必须按当前任务过滤；
 * 已获取的元数据可通过 [cachedMetadata] 同步查询，不依赖事件重放。
 *
 * libtorrent4j 2.1.0-38 的 Android native 构建要求 Android 7.0（API 24）及以上，
 * 且只打包 ARM/ARM64。App 本身仍保持原有 minSdk；不支持的设备禁用磁力功能。
 */
object MagnetTorrentEngine {

    data class TorrentFile(
        val index: Int,
        val path: String,
        val name: String,
        val sizeBytes: Long,
        val isVideo: Boolean,
    )

    sealed interface Event {
        val taskKey: String
        val magnetUri: String

        data class MetadataReady(
            override val taskKey: String,
            override val magnetUri: String,
            val name: String,
            val files: List<TorrentFile>,
            val selectedFileIndex: Int?,
        ) : Event

        data class Failed(
            override val taskKey: String,
            override val magnetUri: String,
            val message: String,
            val recoverable: Boolean = false,
        ) : Event

        data class Completed(
            override val taskKey: String,
            override val magnetUri: String,
        ) : Event
    }

    enum class Phase {
        WAITING_METADATA,
        READY,
        DOWNLOADING,
        PAUSED,
        COMPLETED,
        FAILED,
    }

    data class TaskSnapshot(
        val taskKey: String,
        val phase: Phase,
        val selectedFileIndex: Int?,
        val hasMetadata: Boolean,
        val failedMessage: String? = null,
    )

    /** 元数据等待页的只读诊断快照；数值来自 libtorrent 当前状态，不做估算。 */
    data class Diagnostics(
        val phase: Phase,
        val handleValid: Boolean,
        val sessionStarted: Boolean,
        val trackerCount: Int,
        val peers: Int,
        val seeds: Int,
        val connections: Int,
        val knownPeers: Int,
        val knownSeeds: Int,
        val dhtNodes: Long,
        val downloadRateBytesPerSecond: Int,
        val announcingToDht: Boolean,
        val announcingToTrackers: Boolean,
        val recoveryError: String? = null,
    )

    private class TaskState(
        var parsed: ParsedMagnet,
        val generation: Long,
        var sessionGeneration: Long,
        var saveDirectory: File,
        var selectedFile: MagnetFileSelection?,
        var selectionUpdatedAtMs: Long,
        var desiredPaused: Boolean,
        var desiredPausedUpdatedAtMs: Long,
    ) {
        var handle: TorrentHandle? = null
        var metadata: Event.MetadataReady? = null
        var completed: Boolean = false
        var completedUpdatedAtMs: Long = 0L
        var failedMessage: String? = null
        var lastAppliedPauseState: Boolean? = null
        var lastPauseHandle: TorrentHandle? = null
        var deadlineRequests: List<PieceDeadlinePlanner.Request> = emptyList()
        var lastDeadlineMap: Map<Int, Int> = emptyMap()
        var lastDeadlineAppliedAtMs: Long = 0L
        var lastHandleRecoveryAttemptAtMs: Long = 0L
        var lastHandleRecoveryError: String? = null
        var backgroundSuspended: Boolean = false

        val taskKey: String get() = parsed.taskKey
        val magnetUri: String get() = parsed.toMagnetUri()

        fun phase(): Phase = when {
            failedMessage != null -> Phase.FAILED
            completed -> Phase.COMPLETED
            desiredPaused -> Phase.PAUSED
            metadata == null -> Phase.WAITING_METADATA
            selectedFile == null -> Phase.READY
            else -> Phase.DOWNLOADING
        }
    }

    private val lock = Any()

    // alert 串行处理，避免 Metadata/Error/Finished 在 IO 线程池上乱序覆盖状态。
    private val alertDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "magnet-alert").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val ioScope = CoroutineScope(SupervisorJob() + alertDispatcher)

    // 不重放旧事件：页面重进时用 cachedMetadata 查询当前任务，避免旧任务覆盖新页面。
    private val _events = MutableSharedFlow<Event>(replay = 0, extraBufferCapacity = 64)
    val events = _events.asSharedFlow()

    @Volatile
    private var sessionManager: SessionManager? = null

    @Volatile
    private var alertListener: AlertListener? = null

    private var sessionGeneration: Long = 0L
    private var nextTaskGeneration: Long = 0L
    // 后台宿主（UIDT Job / 前台 Service）是否已停止；逐任务挂起见 TaskState。
    private var backgroundHostSuspended: Boolean = false
    private val tasksByKey = linkedMapOf<String, TaskState>()
    private val aliasToTaskKey = mutableMapOf<String, String>()

    private const val DHT_BOOTSTRAP_NODES =
        "router.bittorrent.com:6881,router.utorrent.com:6881," +
            "dht.transmissionbt.com:6881,router.bitcomet.com:6881," +
            "dht.aelitis.com:6881,router.silotis.us:6881"

    private val videoExtensions = setOf(
        "mp4", "m4v", "mkv", "mov", "webm", "avi", "ts", "m2ts",
        "mpg", "mpeg", "flv", "wmv", "3gp", "ogv", "vob",
    )

    fun isStarted(): Boolean = sessionManager != null

    fun isSupportedDevice(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        // SUPPORTED_ABIS 按偏好排序，第一项是进程主 ABI；转译设备含 ARM 也不代表能加载。
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull()
        return primaryAbi == "arm64-v8a" || primaryAbi == "armeabi-v7a"
    }

    /**
     * 启动 DHT/Tracker 会话。必须从后台线程调用。
     */
    suspend fun start() = withContext(Dispatchers.IO) {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            "磁力播放需要 Android 7.0 或更高版本"
        }
        check(isSupportedDevice()) {
            "当前设备架构不支持磁力播放"
        }

        synchronized(lock) {
            if (sessionManager != null) return@synchronized

            val generation = ++sessionGeneration
            val manager = SessionManager()
            val listener = object : AlertListener {
                override fun types(): IntArray = intArrayOf(
                    AlertType.METADATA_RECEIVED.swig(),
                    AlertType.METADATA_FAILED.swig(),
                    AlertType.TORRENT_FINISHED.swig(),
                    AlertType.TORRENT_ERROR.swig(),
                    AlertType.FILE_ERROR.swig(),
                )

                override fun alert(alert: Alert<*>) {
                    ioScope.launch { handleAlert(alert, generation) }
                }
            }

            manager.addListener(listener)
            try {
                // SessionParams 默认已启用 DHT/UPnP/NAT-PMP；显式写清并补一组
                // 公共 DHT bootstrap，避免默认节点不可达时元数据长期无进展。
                // 不自动注入公共 tracker：元数据到达前无法判断 private torrent，
                // 擅自向第三方 tracker 宣告 info-hash 会改变任务的隐私边界。
                val settings = SettingsPack().apply {
                    setEnableDht(true)
                    setEnableLsd(true)
                    setDhtBootstrapNodes(DHT_BOOTSTRAP_NODES)
                }
                manager.start(SessionParams(settings))
                sessionManager = manager
                alertListener = listener
                backgroundHostSuspended = false
            } catch (error: Throwable) {
                manager.removeListener(listener)
                runCatching { manager.stop() }
                throw error
            }
        }
    }

    /**
     * 添加或合并磁力任务，并返回稳定 taskKey。
     *
     * 重复添加同一 info-hash 不会重复交给 libtorrent；新链接的 tracker 会合并到已有任务。
     * [selectedFile] 来自持久化记录时，只有其更新时间更新才覆盖内存中的选择状态。
     */
    fun addMagnet(
        magnetUri: String,
        saveDirectory: File,
        selectedFile: MagnetFileSelection? = null,
        selectionUpdatedAtMs: Long = selectedFile?.updatedAtMs ?: 0L,
        paused: Boolean = false,
        completed: Boolean = false,
        stateUpdatedAtMs: Long = 0L,
    ): String {
        val incoming = MagnetLink.parseOrThrow(magnetUri)
        if (!saveDirectory.exists() && !saveDirectory.mkdirs()) {
            error("无法创建磁力下载目录")
        }

        synchronized(lock) {
            // manager 与任务注册在同一把锁内，避免 shutdown 后把任务挂到已停止的 session。
            val manager = sessionManager ?: error("BT 引擎尚未启动")
            val existing = findTaskLocked(incoming)
            if (existing != null) {
                val oldKey = existing.taskKey
                val oldTrackers = existing.parsed.trackers.toSet()
                existing.parsed = existing.parsed.merge(incoming)
                existing.saveDirectory = saveDirectory
                existing.sessionGeneration = sessionGeneration
                if (existing.taskKey != oldKey) {
                    // 纯 v2 合并 hybrid 后 canonical key 变为 v1，必须 rekey。
                    tasksByKey.remove(oldKey)
                    tasksByKey[existing.taskKey] = existing
                    aliasToTaskKey.entries.forEach { entry ->
                        if (entry.value == oldKey) entry.setValue(existing.taskKey)
                    }
                    existing.metadata = existing.metadata?.copy(
                        taskKey = existing.taskKey,
                        magnetUri = existing.magnetUri,
                    )
                }
                registerAliasesLocked(existing)

                var selectionChanged = false
                if (selectionUpdatedAtMs > existing.selectionUpdatedAtMs) {
                    val validatedSelection = selectedFile?.takeIf { selection ->
                        existing.metadata?.files?.any { file ->
                            file.index == selection.fileIndex &&
                                file.path == selection.path &&
                                file.sizeBytes == selection.sizeBytes
                        } ?: true
                    }
                    val sameFile = validatedSelection?.isSameFile(existing.selectedFile) == true
                    selectionChanged = !sameFile ||
                        (validatedSelection == null && existing.selectedFile != null)
                    existing.selectedFile = validatedSelection
                    existing.selectionUpdatedAtMs = if (selectedFile != null &&
                        validatedSelection == null
                    ) {
                        maxOf(selectionUpdatedAtMs, System.currentTimeMillis())
                    } else {
                        selectionUpdatedAtMs
                    }
                    existing.completed = sameFile && (existing.completed ||
                        (completed && stateUpdatedAtMs >= existing.completedUpdatedAtMs))
                    if (existing.completed) {
                        existing.completedUpdatedAtMs =
                            maxOf(existing.completedUpdatedAtMs, stateUpdatedAtMs)
                    }
                } else if (completed &&
                    stateUpdatedAtMs >= existing.completedUpdatedAtMs &&
                    selectedFile?.isSameFile(existing.selectedFile) == true
                ) {
                    existing.completed = true
                    existing.completedUpdatedAtMs = stateUpdatedAtMs
                }

                // 周期同步只能应用不旧于引擎期望状态的暂停值，且不能清终态失败；
                // 失败只由用户显式恢复（setTaskPaused/resumeAll/selectFile）清除。
                if (stateUpdatedAtMs >= existing.desiredPausedUpdatedAtMs) {
                    val wasPaused = existing.desiredPaused
                    existing.desiredPaused = paused
                    existing.desiredPausedUpdatedAtMs =
                        maxOf(stateUpdatedAtMs, existing.desiredPausedUpdatedAtMs)
                    if (wasPaused && !paused) existing.failedMessage = null
                }

                if (backgroundHostSuspended) existing.backgroundSuspended = true
                val handleWasInvalid = existing.handle?.isValid() != true
                val handle = ensureHandleLocked(existing, manager)
                handle?.let { validHandle ->
                    val newTrackers = existing.parsed.trackers.filter { it !in oldTrackers }
                    newTrackers.forEach { tracker ->
                        runCatching { validHandle.addTracker(AnnounceEntry(tracker)) }
                    }
                    if (selectionChanged || handleWasInvalid || newTrackers.isNotEmpty()) {
                        applyFilePrioritiesLocked(existing, validHandle)
                    }
                    applyPauseStateLocked(existing, validHandle)
                }
                return existing.taskKey
            }

            val task = TaskState(
                parsed = incoming,
                generation = ++nextTaskGeneration,
                sessionGeneration = sessionGeneration,
                saveDirectory = saveDirectory,
                selectedFile = selectedFile,
                selectionUpdatedAtMs = selectionUpdatedAtMs,
                desiredPaused = paused,
                desiredPausedUpdatedAtMs = stateUpdatedAtMs,
            ).apply {
                this.backgroundSuspended = backgroundHostSuspended
                // 完成状态只对已选文件有意义；无选择时不能暂停元数据获取。
                this.completed = completed && selectedFile != null
                this.completedUpdatedAtMs = if (this.completed) stateUpdatedAtMs else 0L
            }
            // 先登记任务再交给 libtorrent，元数据 alert 即使立刻到达也能匹配到代次。
            tasksByKey[task.taskKey] = task
            registerAliasesLocked(task)
            try {
                manager.download(task.magnetUri, saveDirectory, torrent_flags_t())
            } catch (error: Throwable) {
                removeTaskLocked(task)
                throw error
            }
            // 元数据到达前也尽量拿到 handle，以便暂停/删除/合并 tracker 不必等元数据。
            runCatching {
                manager.find(Sha1Hash.parseHex(task.parsed.bestHash))
            }.getOrNull()?.takeIf { it.isValid() }?.let { handle ->
                task.handle = handle
                applyPauseStateLocked(task, handle)
            }
            return task.taskKey
        }
    }

    /**
     * handle 缺失/失效时在现有 session 内恢复。
     *
     * 真机日志证明：元数据已到达、用户已能选文件时，旧 handle 仍可能因 torrent
     * 被 session 移除（未知/迟到元数据清理、Job/Service 生命周期竞态等）而失效。
     * 此时任务记录和缓存元数据并未删除，不能直接报“任务已失效”；应先按 bestHash
     * 在 session 中找回，找不到再重新 download。终态失败只允许用户显式恢复时重试，
     * 已删除任务在调用方已由 requireTaskLocked 拦截，不会被这里复活。
     *
     * 重新加入后 torrentFile 可能暂时为空（元数据需再次从 peers 获取）；调用方
     * 应结合缓存元数据完成选择，publishMetadata 到达时再应用优先级与暂停状态。
     */
    private fun recoverHandleLocked(
        task: TaskState,
        explicitResume: Boolean = false,
        forceAttempt: Boolean = false,
    ): TorrentHandle? {
        task.handle?.takeIf { it.isValid() }?.let { return it }
        val manager = sessionManager
        val now = SystemClock.elapsedRealtime()
        val action = MagnetHandleRecovery.decide(
            MagnetHandleRecovery.Input(
                taskExists = tasksByKey[task.taskKey] === task,
                handleValid = false,
                sessionStarted = manager != null,
                terminalFailed = task.failedMessage != null,
                hasCachedMetadata = task.metadata != null,
                explicitResume = explicitResume,
                forceAttempt = forceAttempt,
                millisSinceLastAttempt = if (task.lastHandleRecoveryAttemptAtMs == 0L) {
                    Long.MAX_VALUE
                } else {
                    now - task.lastHandleRecoveryAttemptAtMs
                },
            )
        )
        if (action != MagnetHandleRecovery.Action.READD_TORRENT || manager == null) {
            return null
        }

        task.handle = null
        task.lastAppliedPauseState = null
        task.lastPauseHandle = null
        task.lastHandleRecoveryAttemptAtMs = now
        return try {
            if (!task.saveDirectory.exists() && !task.saveDirectory.mkdirs()) {
                error("无法创建磁力下载目录")
            }
            // torrent 可能还在 session 中，只是我们保存的 handle 对象已失效。
            var handle = runCatching {
                manager.find(Sha1Hash.parseHex(task.parsed.bestHash))
            }.getOrNull()?.takeIf { it.isValid() }
            if (handle == null) {
                manager.download(task.magnetUri, task.saveDirectory, torrent_flags_t())
                handle = runCatching {
                    manager.find(Sha1Hash.parseHex(task.parsed.bestHash))
                }.getOrNull()?.takeIf { it.isValid() }
            }
            task.handle = handle
            task.lastHandleRecoveryError = if (handle == null) {
                "磁力任务正在重新加入下载引擎，请稍后重试"
            } else {
                null
            }
            handle?.let { validHandle ->
                applyFilePrioritiesLocked(task, validHandle)
                applyPauseStateLocked(task, validHandle)
            }
            handle
        } catch (error: Throwable) {
            // 恢复失败不写成终态 failedMessage：缓存元数据仍可用于选文件，
            // Job 周期同步或用户再次点击播放时还能重试。
            task.lastHandleRecoveryError =
                error.localizedMessage ?: "磁力任务恢复失败，请稍后重试"
            null
        }
    }

    /** 周期同步使用的恢复入口；终态失败不自动重试。 */
    private fun ensureHandleLocked(
        task: TaskState,
        @Suppress("UNUSED_PARAMETER") manager: SessionManager,
    ): TorrentHandle? = recoverHandleLocked(task)

    /** 当前任务的连接诊断；handle 失效时仍返回任务/Tracker/DHT 层面的真实状态。 */
    fun diagnostics(magnetUriOrTaskKey: String): Diagnostics? {
        // status()/dhtNodes() 是同步 native 查询，先在锁内取快照引用，
        // 再到锁外查询，避免诊断刷新阻塞选文件与 alert 处理。
        val snapshot = synchronized(lock) {
            val task = findTaskLocked(magnetUriOrTaskKey) ?: return null
            DiagnosticsSnapshot(
                phase = task.phase(),
                manager = sessionManager,
                handle = task.handle?.takeIf { it.isValid() },
                trackerCount = task.parsed.trackers.size,
                recoveryError = task.lastHandleRecoveryError,
            )
        }
        val status = snapshot.handle
            ?.takeIf { it.isValid() }
            ?.let { runCatching { it.status() }.getOrNull() }
        return Diagnostics(
            phase = snapshot.phase,
            handleValid = snapshot.handle?.isValid() == true,
            sessionStarted = snapshot.manager != null,
            trackerCount = snapshot.trackerCount,
            peers = status?.numPeers() ?: 0,
            seeds = status?.numSeeds() ?: 0,
            connections = status?.numConnections() ?: 0,
            knownPeers = status?.listPeers() ?: 0,
            knownSeeds = status?.listSeeds() ?: 0,
            dhtNodes = snapshot.manager
                ?.let { runCatching { it.dhtNodes() }.getOrDefault(0L) } ?: 0L,
            downloadRateBytesPerSecond = status?.downloadRate() ?: 0,
            announcingToDht = status?.announcingToDht() ?: false,
            announcingToTrackers = status?.announcingToTrackers() ?: false,
            recoveryError = snapshot.recoveryError,
        )
    }

    private data class DiagnosticsSnapshot(
        val phase: Phase,
        val manager: SessionManager?,
        val handle: TorrentHandle?,
        val trackerCount: Int,
        val recoveryError: String?,
    )

    private fun cachedFileLocked(task: TaskState, fileIndex: Int): TorrentFile? =
        task.metadata?.files?.firstOrNull { it.index == fileIndex }

    /** 同步查询已缓存元数据；重复点击或页面重进时可立即展示文件列表。 */
    fun cachedMetadata(magnetUriOrTaskKey: String): Event.MetadataReady? =
        synchronized(lock) {
            findTaskLocked(magnetUriOrTaskKey)?.metadata
        }

    fun taskSnapshot(magnetUriOrTaskKey: String): TaskSnapshot? =
        synchronized(lock) {
            findTaskLocked(magnetUriOrTaskKey)?.let { task ->
                TaskSnapshot(
                    task.taskKey,
                    task.phase(),
                    task.selectedFile?.fileIndex,
                    hasMetadata = task.metadata != null,
                    failedMessage = task.failedMessage,
                )
            }
        }

    fun taskSnapshots(): List<TaskSnapshot> = synchronized(lock) {
        tasksByKey.values.map { task ->
            TaskSnapshot(
                task.taskKey,
                task.phase(),
                task.selectedFile?.fileIndex,
                hasMetadata = task.metadata != null,
                failedMessage = task.failedMessage,
            )
        }
    }

    private suspend fun handleAlert(alert: Alert<*>, generation: Long) {
        try {
            when (alert) {
                is MetadataReceivedAlert -> publishMetadata(alert.handle(), generation)
                is TorrentFinishedAlert -> markCompleted(alert.handle(), generation)
                is TorrentErrorAlert -> markFailed(
                    alert.handle(),
                    generation,
                    alert.message(),
                    recoverable = false,
                )
                is FileErrorAlert -> markFailed(
                    alert.handle(),
                    generation,
                    alert.message(),
                    recoverable = false,
                )
                is MetadataFailedAlert -> markFailed(
                    alert.handle(),
                    generation,
                    alert.message(),
                    recoverable = true,
                )
                else -> Unit
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // alert 处理失败不能拖垮引擎；任务身份不明时不向 UI 发无归属事件。
        }
    }

    private fun publishMetadata(handle: TorrentHandle, generation: Long) {
        if (!handle.isValid()) return
        val info = handle.torrentFile() ?: return
        val storage = info.files()
        val bestHash = runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }
            .getOrNull() ?: return

        val files = buildList {
            for (index in 0 until storage.numFiles()) {
                if (storage.padFileAt(index)) continue
                val path = storage.filePath(index)
                val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
                add(
                    TorrentFile(
                        index = index,
                        path = path,
                        name = storage.fileName(index),
                        sizeBytes = storage.fileSize(index),
                        isVideo = extension in videoExtensions,
                    )
                )
            }
        }

        var event: Event.MetadataReady? = null
        var removeUnknownHandle = false
        var managerForRemoval: SessionManager? = null
        synchronized(lock) {
            if (generation != sessionGeneration) return
            val task = aliasToTaskKey[bestHash]?.let { tasksByKey[it] }
            if (task == null) {
                // 已删除/已清理/未知任务的迟到元数据不能复活任务，也不能默认下载全部文件。
                removeUnknownHandle = true
                managerForRemoval = sessionManager
            } else {
                task.handle = handle
                validateSelectionLocked(task, files)
                val metadata = Event.MetadataReady(
                    taskKey = task.taskKey,
                    magnetUri = task.magnetUri,
                    name = info.name(),
                    files = files,
                    selectedFileIndex = task.selectedFile?.fileIndex,
                )
                task.metadata = metadata
                task.failedMessage = null
                task.lastHandleRecoveryError = null
                // 重复元数据事件按当前选择重新应用优先级，绝不把已选文件重置为 IGNORE。
                applyFilePrioritiesLocked(task, handle)
                applyPauseStateLocked(task, handle)
                event = metadata
            }
        }
        if (removeUnknownHandle) {
            runCatching { managerForRemoval?.remove(handle) }
        }
        event?.let { _events.tryEmit(it) }
    }

    private fun validateSelectionLocked(task: TaskState, files: List<TorrentFile>) {
        val selection = task.selectedFile ?: return
        val file = files.firstOrNull { it.index == selection.fileIndex }
        if (file == null || file.path != selection.path || file.sizeBytes != selection.sizeBytes) {
            task.selectedFile = null
            task.completed = false
            // bump 时间戳，Job 周期同步不能把持久化中的无效选择反复写回。
            task.selectionUpdatedAtMs =
                maxOf(task.selectionUpdatedAtMs, System.currentTimeMillis())
        }
    }

    private fun markCompleted(handle: TorrentHandle, generation: Long) {
        var event: Event.Completed? = null
        synchronized(lock) {
            if (generation != sessionGeneration) return
            val task = findTaskByHandleLocked(handle) ?: return
            task.handle = handle
            // 未选文件时全部 IGNORE 也可能触发 finished，不能误标完成。
            if (task.selectedFile == null) return
            task.completed = true
            task.completedUpdatedAtMs = System.currentTimeMillis()
            task.failedMessage = null
            task.lastHandleRecoveryError = null
            // 选中文件完成后停止做种，避免后台无限上传；本地文件仍可播放。
            runCatching { handle.pause() }
            event = Event.Completed(task.taskKey, task.magnetUri)
        }
        event?.let { _events.tryEmit(it) }
    }

    private fun markFailed(
        handle: TorrentHandle,
        generation: Long,
        message: String?,
        recoverable: Boolean,
    ) {
        var event: Event.Failed? = null
        synchronized(lock) {
            if (generation != sessionGeneration) return
            val task = findTaskByHandleLocked(handle) ?: return
            task.handle = handle
            val text = message?.takeIf { it.isNotBlank() } ?: "磁力任务失败"
            if (!recoverable) {
                task.failedMessage = text
                runCatching { handle.pause() }
            }
            event = Event.Failed(task.taskKey, task.magnetUri, text, recoverable)
        }
        event?.let { _events.tryEmit(it) }
    }


    /**
     * 选择要下载/播放的文件。未选择的文件保持 IGNORE，不会被整包下载。
     * 用户主动播放时默认恢复该任务；已完成任务保持暂停，只读本地文件。
     */
    fun selectFile(
        taskKey: String,
        fileIndex: Int,
        resumeTask: Boolean = true,
    ): MagnetFileSelection {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val now = System.currentTimeMillis()
            if (resumeTask) {
                // 用户点选文件是显式恢复：只清该任务的终态失败与后台挂起，
                // 再尝试找回 handle。READY 待选时 Job 已正常结束并挂起任务，
                // resumeTask 调度也可能失败；前台播放不能因此被旧挂起状态卡死，
                // 但其他任务仍保持挂起，等待后台宿主真正恢复。
                val selectAction = MagnetSuspendPolicy.onSelectFile(
                    taskExists = true,
                    backgroundSuspended = task.backgroundSuspended,
                    explicitResume = true,
                )
                if (selectAction ==
                    MagnetSuspendPolicy.SelectAction.CLEAR_SUSPEND_AND_CONTINUE
                ) {
                    task.backgroundSuspended = false
                    AppLog.putDebug(
                        "[磁力播放诊断] 点选文件清除后台挂起：fileIndex=$fileIndex, " +
                            "hostSuspended=$backgroundHostSuspended"
                    )
                }
                task.failedMessage = null
                if (!task.completed) {
                    task.desiredPaused = false
                    task.desiredPausedUpdatedAtMs = now
                }
            }
            val handle = recoverHandleLocked(
                task,
                explicitResume = resumeTask,
                forceAttempt = true,
            )
            val storage = handle?.torrentFile()?.files()
            val cachedFile = cachedFileLocked(task, fileIndex)
            val selection = when {
                storage != null -> {
                    require(fileIndex in 0 until storage.numFiles()) { "视频文件索引无效" }
                    require(!storage.padFileAt(fileIndex)) { "不能选择填充文件" }
                    MagnetFileSelection(
                        fileIndex = fileIndex,
                        path = storage.filePath(fileIndex),
                        sizeBytes = storage.fileSize(fileIndex),
                        updatedAtMs = now,
                    )
                }
                cachedFile != null -> MagnetFileSelection(
                    fileIndex = cachedFile.index,
                    path = cachedFile.path,
                    sizeBytes = cachedFile.sizeBytes,
                    updatedAtMs = now,
                )
                else -> error(
                    task.lastHandleRecoveryError
                        ?: task.failedMessage
                        ?: "种子元数据尚未就绪，请稍后重试"
                )
            }
            val sameFile = selection.isSameFile(task.selectedFile)
            task.selectedFile = selection
            task.selectionUpdatedAtMs = now
            if (!sameFile) {
                task.completed = false
                task.completedUpdatedAtMs = now
            }
            if (resumeTask) task.failedMessage = null
            task.deadlineRequests = emptyList()
            task.lastDeadlineMap = emptyMap()
            // handle 刚恢复但 torrentFile 暂时为空时这里会安全跳过；
            // 元数据再次到达的 publishMetadata 会按已保存选择重新应用。
            handle?.let { validHandle ->
                applyFilePrioritiesLocked(task, validHandle)
                applyPauseStateLocked(task, validHandle)
            }
            task.metadata = task.metadata?.copy(selectedFileIndex = fileIndex)
            return selection
        }
    }

    fun clearSelection(taskKey: String) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            task.selectedFile = null
            task.selectionUpdatedAtMs = System.currentTimeMillis()
            task.completed = false
            task.completedUpdatedAtMs = task.selectionUpdatedAtMs
            task.handle?.takeIf { it.isValid() }?.let { handle ->
                applyFilePrioritiesLocked(task, handle)
            }
            task.metadata = task.metadata?.copy(selectedFileIndex = null)
        }
    }

    private fun applyFilePrioritiesLocked(task: TaskState, handle: TorrentHandle) {
        val info = handle.torrentFile() ?: return
        val storage = info.files()
        val priorities = Priority.array(Priority.IGNORE, storage.numFiles())
        val selectedIndex = task.selectedFile?.fileIndex
        if (selectedIndex != null && selectedIndex in 0 until storage.numFiles() &&
            !storage.padFileAt(selectedIndex)
        ) {
            priorities[selectedIndex] = Priority.DEFAULT
        }
        handle.prioritizeFiles(priorities)

        if (selectedIndex != null && selectedIndex in 0 until storage.numFiles()) {
            val firstPiece = storage.pieceIndexAtFile(selectedIndex)
            val lastPiece = lastPieceOfFile(handle, selectedIndex)
            if (firstPiece in 0 until info.numPieces() && lastPiece >= firstPiece) {
                runCatching { handle.setSequentialRange(firstPiece, lastPiece) }
                // 头部正文与尾部容器元数据同时保留优先级。
                prioritizeRangeLocked(
                    task = task,
                    handle = handle,
                    fileIndex = selectedIndex,
                    start = 0L,
                    length = minOf(storage.fileSize(selectedIndex), 64L * 1024L),
                )
            }
        }
    }

    /**
     * 返回所选视频在 BT 保存目录中的真实文件路径。
     */
    fun streamFile(taskKey: String, fileIndex: Int): File {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val selection = task.selectedFile
            require(selection?.fileIndex == fileIndex) { "请先选择视频文件" }
            val handle = recoverHandleLocked(task)
            val storage = handle?.torrentFile()?.files()
            if (handle != null && storage != null &&
                fileIndex in 0 until storage.numFiles()
            ) {
                return File(storage.filePath(fileIndex, handle.savePath()))
            }
            // handle 恢复中但元数据尚未再次到达时，已选文件的落盘路径仍可由
            // 缓存选择确定；awaitRangeDownloaded 会等 piece 就绪后再真正读取。
            val base = task.saveDirectory.canonicalFile
            val file = File(base, selection.path).canonicalFile
            require(file.path == base.path || file.path.startsWith(base.path + File.separator)) {
                "磁力文件路径无效"
            }
            return file
        }
    }

    /**
     * 为播放器请求的字节范围设置 piece deadline。
     * 保留头/尾/当前位置三类请求并向前预取窗口，避免并发 Range 互相清优先级。
     */
    fun prioritizeRange(taskKey: String, fileIndex: Int, start: Long, length: Long) {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            require(task.selectedFile?.fileIndex == fileIndex) {
                "请求的不是当前选中的视频文件"
            }
            task.failedMessage?.let { error("磁力任务失败：$it") }
            // handle 恢复中时先保留选择与请求语义，不让本地流一请求就死；
            // 元数据再次到达后 publishMetadata 会应用文件优先级，
            // 后续 Range 请求也会再次进入这里设置 piece deadline。
            val handle = recoverHandleLocked(task) ?: return
            prioritizeRangeLocked(task, handle, fileIndex, start, length)
        }
    }

    private fun prioritizeRangeLocked(
        task: TaskState,
        handle: TorrentHandle,
        fileIndex: Int,
        start: Long,
        length: Long,
    ) {
        val info = handle.torrentFile() ?: return
        val storage = info.files()
        require(fileIndex in 0 until storage.numFiles()) { "文件索引无效" }
        val fileSize = storage.fileSize(fileIndex)
        if (fileSize <= 0L || start < 0L || start >= fileSize || length <= 0L) return
        val pieceLength = info.pieceLength().toLong()
        if (pieceLength <= 0L) return

        val safeLength = minOf(length, fileSize - start)
        val safeEnd = start + safeLength - 1L
        val fileOffset = storage.fileOffset(fileIndex)
        val firstPiece = ((fileOffset + start) / pieceLength).toInt()
        val lastPiece = ((fileOffset + safeEnd) / pieceLength).toInt()
        val fileFirstPiece = storage.pieceIndexAtFile(fileIndex)
        val fileLastPiece = lastPieceOfFile(handle, fileIndex)
        if (fileFirstPiece < 0 || fileLastPiece < fileFirstPiece) return

        val now = SystemClock.elapsedRealtime()
        val request = PieceDeadlinePlanner.Request(
            bucket = PieceDeadlinePlanner.bucketFor(start, safeEnd, fileSize),
            firstPiece = firstPiece,
            lastPiece = lastPiece,
            baseDeadlineMs = 0,
            expiresAtMs = now,
        )
        task.deadlineRequests = PieceDeadlinePlanner.plan(
            request = request,
            fileFirstPiece = fileFirstPiece,
            fileLastPiece = fileLastPiece,
            nowMs = now,
            existing = task.deadlineRequests,
        )
        val deadlines = PieceDeadlinePlanner.deadlines(task.deadlineRequests, now)
            .filterKeys { piece ->
                piece in 0 until info.numPieces() && !handle.havePiece(piece)
            }
        if (deadlines == task.lastDeadlineMap &&
            now - task.lastDeadlineAppliedAtMs < 5_000L
        ) {
            return
        }
        handle.clearPieceDeadlines()
        deadlines.forEach { (piece, deadlineMs) ->
            handle.setPieceDeadline(piece, deadlineMs)
        }
        task.lastDeadlineMap = deadlines
        task.lastDeadlineAppliedAtMs = now
    }

    private fun lastPieceOfFile(handle: TorrentHandle, fileIndex: Int): Int {
        val info = handle.torrentFile() ?: return -1
        val storage = info.files()
        val fileSize = storage.fileSize(fileIndex)
        if (fileSize <= 0L) return storage.pieceIndexAtFile(fileIndex)
        val pieceLength = info.pieceLength().toLong()
        if (pieceLength <= 0L) return -1
        val torrentEnd = storage.fileOffset(fileIndex) + fileSize - 1L
        return (torrentEnd / pieceLength).toInt()
            .coerceAtMost(info.numPieces() - 1)
    }

    /**
     * 判断某个文件字节范围涉及的 piece 是否全部通过校验。
     */
    fun isRangeDownloaded(
        taskKey: String,
        fileIndex: Int,
        start: Long,
        length: Long,
    ): Boolean {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val handle = recoverHandleLocked(task)
            val info = handle?.torrentFile()
            if (handle == null || info == null) {
                // 已完成文件在 handle 恢复期间仍可按落盘长度判断，避免本地播放被卡住。
                val selection = task.selectedFile?.takeIf { it.fileIndex == fileIndex }
                    ?: return false
                if (!task.completed || start < 0L || length <= 0L ||
                    start >= selection.sizeBytes
                ) {
                    return false
                }
                val file = runCatching { streamFile(taskKey, fileIndex) }.getOrNull()
                    ?: return false
                return file.isFile && file.length() >= selection.sizeBytes
            }
            val storage = info.files()
            if (fileIndex !in 0 until storage.numFiles()) return false
            val fileSize = storage.fileSize(fileIndex)
            if (fileSize <= 0L || start < 0L || start >= fileSize || length <= 0L) return false

            val safeLength = minOf(length, fileSize - start)
            val safeEnd = start + safeLength - 1L
            val pieceLength = info.pieceLength().toLong()
            if (pieceLength <= 0L) return false

            val torrentStart = storage.fileOffset(fileIndex) + start
            val torrentEnd = storage.fileOffset(fileIndex) + safeEnd
            val firstPiece = (torrentStart / pieceLength).toInt()
            val lastPiece = (torrentEnd / pieceLength).toInt()
            if (firstPiece < 0 || lastPiece >= info.numPieces() || firstPiece > lastPiece) {
                return false
            }
            return (firstPiece..lastPiece).all { handle.havePiece(it) }
        }
    }

    fun fileSize(taskKey: String, fileIndex: Int): Long {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val handle = recoverHandleLocked(task)
            val storage = handle?.torrentFile()?.files()
            if (storage != null) {
                require(fileIndex in 0 until storage.numFiles()) { "文件索引无效" }
                return storage.fileSize(fileIndex)
            }
            return cachedFileLocked(task, fileIndex)?.sizeBytes
                ?: task.selectedFile?.takeIf { it.fileIndex == fileIndex }?.sizeBytes
                ?: error(
                    task.lastHandleRecoveryError
                        ?: task.failedMessage
                        ?: "种子元数据尚未就绪，请稍后重试"
                )
        }
    }

    /**
     * 在 HTTP 流读取线程中等待当前字节范围涉及的 piece 下载完成。
     *
     * 后台宿主在播放期间被系统停止时，只要本地流租约仍活跃且用户没有
     * 暂停/删除任务，就恢复该任务并继续等待；进程内 session 仍可继续下载后续分块。
     * 用户暂停、系统任务管理器停止 UIDT（落 desiredPaused）、删除/清缓存
     * 或终态失败时立即抛错，避免播放器无提示等满超时或擅自复活任务。
     */
    fun awaitRangeDownloaded(
        taskKey: String,
        fileIndex: Int,
        start: Long,
        length: Long,
        timeoutMs: Long = 120_000L,
    ): Boolean {
        if (isRangeDownloaded(taskKey, fileIndex, start, length)) return true
        prioritizeRange(taskKey, fileIndex, start, length)
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var loggedSuspendRecovery = false
        while (SystemClock.elapsedRealtime() < deadline) {
            synchronized(lock) {
                val task = findTaskLocked(taskKey)
                val action = MagnetSuspendPolicy.onAwaitRange(
                    MagnetSuspendPolicy.AwaitInput(
                        taskExists = task != null,
                        desiredPaused = task?.desiredPaused == true,
                        backgroundSuspended = task?.backgroundSuspended == true,
                        activeStreamMatches = task != null &&
                            isActiveStreamLocked(task, fileIndex),
                        terminalFailed = task?.failedMessage != null,
                    )
                )
                when (action) {
                    MagnetSuspendPolicy.AwaitAction.FAIL_TASK_GONE ->
                        error("找不到磁力任务")
                    MagnetSuspendPolicy.AwaitAction.FAIL_PAUSED ->
                        error("磁力任务已暂停")
                    MagnetSuspendPolicy.AwaitAction.FAIL_TERMINAL ->
                        error("磁力任务失败：${task?.failedMessage}")
                    MagnetSuspendPolicy.AwaitAction.FAIL_SUSPENDED ->
                        error("磁力后台任务已被系统停止")
                    MagnetSuspendPolicy.AwaitAction.RECOVER_AND_CONTINUE -> {
                        val activeTask = requireNotNull(task)
                        activeTask.backgroundSuspended = false
                        recoverHandleLocked(activeTask)?.let { handle ->
                            applyFilePrioritiesLocked(activeTask, handle)
                            applyPauseStateLocked(activeTask, handle)
                        }
                        if (!loggedSuspendRecovery) {
                            loggedSuspendRecovery = true
                            AppLog.putDebug(
                                "[磁力播放诊断] 后台宿主停止但本地流活跃，恢复等待分块：" +
                                    "fileIndex=$fileIndex, offset=$start"
                            )
                        }
                    }
                    MagnetSuspendPolicy.AwaitAction.CONTINUE -> Unit
                }
                val currentTask = requireNotNull(task)
                if (currentTask.completed) {
                    // 已完成但本地 piece 缺失（缓存被外部删除等）：清完成状态重新下载，
                    // 而不是永久报错只能删任务。
                    currentTask.completed = false
                    currentTask.completedUpdatedAtMs = System.currentTimeMillis()
                    recoverHandleLocked(currentTask)?.let { handle ->
                        applyFilePrioritiesLocked(currentTask, handle)
                        applyPauseStateLocked(currentTask, handle)
                    }
                }
            }
            if (isRangeDownloaded(taskKey, fileIndex, start, length)) return true
            try {
                Thread.sleep(150L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    fun prioritizePlaybackPosition(
        taskKey: String,
        fileIndex: Int,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (durationMs <= 0L) return
        val fileSize = fileSize(taskKey, fileIndex)
        if (fileSize <= 0L) return
        val ratio = positionMs.coerceIn(0L, durationMs).toDouble() / durationMs.toDouble()
        val bytePosition = (fileSize.toDouble() * ratio).toLong().coerceIn(0L, fileSize - 1L)
        prioritizeRange(taskKey, fileIndex, bytePosition, 2L * 1024L * 1024L)
    }

    fun setTaskPaused(taskKey: String, paused: Boolean) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            task.desiredPaused = paused
            task.desiredPausedUpdatedAtMs = System.currentTimeMillis()
            if (!paused) {
                task.failedMessage = null
                // 只清该任务的后台挂起；调度失败时前台播放仍可继续，
                // 其他任务不因单任务恢复而被擅自唤醒。
                task.backgroundSuspended = false
                // 用户显式恢复时立即尝试找回失效 handle，不等 Job 周期同步。
                recoverHandleLocked(task, explicitResume = true, forceAttempt = true)
                    ?.let { applyPauseStateLocked(task, it) }
            } else {
                task.handle?.takeIf { it.isValid() }
                    ?.let { applyPauseStateLocked(task, it) }
            }
        }
    }

    fun pause(taskKey: String) = setTaskPaused(taskKey, true)

    fun resume(taskKey: String) = setTaskPaused(taskKey, false)

    /** 暂停全部已知任务的期望状态；新任务按自己的记录状态加入，不被全局开关卡住。 */
    fun pauseAll() {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            tasksByKey.values.forEach { task ->
                task.desiredPaused = true
                task.desiredPausedUpdatedAtMs = now
                task.handle?.takeIf { it.isValid() }?.let { applyPauseStateLocked(task, it) }
            }
        }
    }

    /** 恢复全部任务；已完成任务仍保持暂停以停止做种。 */
    fun resumeAll() {
        synchronized(lock) {
            backgroundHostSuspended = false
            val now = System.currentTimeMillis()
            tasksByKey.values.forEach { task ->
                task.backgroundSuspended = false
                task.desiredPaused = false
                task.desiredPausedUpdatedAtMs = now
                task.failedMessage = null
                recoverHandleLocked(task, explicitResume = true, forceAttempt = true)
                    ?.let { applyPauseStateLocked(task, it) }
            }
        }
    }

    /**
     * Job/Service 宿主停止时的临时挂起，不改用户期望的暂停状态。
     *
     * 正在播放的任务保留逐任务挂起标记但豁免实际暂停：本地流租约活跃时
     * 继续下载，租约释放后由 [onPlaybackStreamStopped] 重新挂起。
     * 用户明确暂停的任务不享受豁免。
     */
    fun suspendAll(reason: String = "background_host_stopped") {
        synchronized(lock) {
            backgroundHostSuspended = true
            var keptPlayback = false
            tasksByKey.values.forEach { task ->
                task.backgroundSuspended = true
                val action = MagnetSuspendPolicy.onHostStopped(
                    taskExists = true,
                    desiredPaused = task.desiredPaused,
                    activeStreamMatches = isActiveStreamLocked(task),
                )
                if (action ==
                    MagnetSuspendPolicy.HostStopAction.KEEP_ACTIVE_PLAYBACK
                ) {
                    keptPlayback = true
                }
                task.handle?.takeIf { it.isValid() }
                    ?.let { applyPauseStateLocked(task, it) }
            }
            AppLog.putDebug(
                "[磁力后台诊断] 宿主停止挂起：reason=$reason, " +
                    "tasks=${tasksByKey.size}, keptActivePlayback=$keptPlayback"
            )
        }
    }

    /** 后台宿主重新启动后清全部逐任务挂起；用户暂停状态仍由 desiredPaused 决定。 */
    fun resumeFromSuspend() {
        synchronized(lock) {
            backgroundHostSuspended = false
            tasksByKey.values.forEach { task ->
                task.backgroundSuspended = false
                task.handle?.takeIf { it.isValid() }
                    ?.let { applyPauseStateLocked(task, it) }
            }
        }
    }

    /**
     * 本地流租约释放后的收尾。后台宿主仍停止时重新挂起播放任务，
     * 避免播放豁免变成无宿主的无限后台下载；任务已删除时不复活。
     */
    fun onPlaybackStreamStopped(identity: MagnetStreamIdentity) {
        synchronized(lock) {
            val task = findTaskLocked(identity.taskKey)
            val action = MagnetSuspendPolicy.onStreamStopped(
                taskExists = task != null,
                backgroundHostSuspended = backgroundHostSuspended,
                desiredPaused = task?.desiredPaused == true,
                activeStreamForTask = task != null && isActiveStreamLocked(task),
            )
            if (action ==
                MagnetSuspendPolicy.StreamStoppedAction.SUSPEND_AFTER_PLAYBACK &&
                task != null
            ) {
                task.backgroundSuspended = true
                task.handle?.takeIf { it.isValid() }
                    ?.let { applyPauseStateLocked(task, it) }
                AppLog.putDebug(
                    "[磁力后台诊断] 本地流结束且宿主仍停止，重新挂起播放任务：" +
                        "fileIndex=${identity.fileIndex}"
                )
            }
        }
    }

    private fun isActiveStreamLocked(
        task: TaskState,
        fileIndex: Int? = task.selectedFile?.fileIndex,
    ): Boolean {
        val identity = TorrentStreamServer.activeIdentity() ?: return false
        val sameTask = identity.taskKey == task.taskKey ||
            identity.taskKey in task.parsed.identityAliases
        return sameTask && (fileIndex == null || identity.fileIndex == fileIndex)
    }

    private fun applyPauseStateLocked(task: TaskState, handle: TorrentHandle) {
        // 已完成任务重启后仍需先拿回元数据才能展示/播放本地文件；元数据到达后再暂停做种。
        val completedWithMetadata = task.completed && task.metadata != null
        val hostSuspended = task.backgroundSuspended && !isActiveStreamLocked(task)
        val shouldPause = hostSuspended || task.desiredPaused || completedWithMetadata ||
            task.failedMessage != null
        if (task.lastAppliedPauseState == shouldPause && task.lastPauseHandle === handle) {
            return
        }
        task.lastAppliedPauseState = shouldPause
        task.lastPauseHandle = handle
        if (shouldPause) {
            runCatching { handle.pause() }
        } else {
            runCatching { handle.resume() }
        }
    }

    /** 按磁力链接或 taskKey 移除任务；迟到元数据会被未知任务检查拦截。 */
    fun removeMagnet(magnetUriOrTaskKey: String) {
        var handleToRemove: TorrentHandle? = null
        var manager: SessionManager? = null
        synchronized(lock) {
            val task = findTaskLocked(magnetUriOrTaskKey)
            if (task != null) {
                manager = sessionManager
                handleToRemove = task.handle?.takeIf { it.isValid() }
                    ?: manager?.let { current ->
                        runCatching {
                            current.find(Sha1Hash.parseHex(task.parsed.bestHash))
                        }.getOrNull()?.takeIf { it.isValid() }
                    }
                removeTaskLocked(task)
            }
        }
        handleToRemove?.takeIf { it.isValid() }?.let { handle ->
            runCatching { manager?.remove(handle) }
        }
    }

    fun remove(taskKey: String) = removeMagnet(taskKey)

    /** 移除当前会话中的全部任务，但保留会话本身。 */
    fun removeAll() {
        var manager: SessionManager? = null
        val handles = synchronized(lock) {
            val current = tasksByKey.values.mapNotNull { it.handle }
            manager = sessionManager
            tasksByKey.clear()
            aliasToTaskKey.clear()
            current
        }
        handles.filter { it.isValid() }.forEach { handle ->
            runCatching { manager?.remove(handle) }
        }
    }

    private fun registerAliasesLocked(task: TaskState) {
        task.parsed.identityAliases.forEach { alias ->
            aliasToTaskKey[alias] = task.taskKey
        }
        // 截断 v2 只作 handle best-hash 查找，且不覆盖已有 v1 身份映射。
        task.parsed.aliases.forEach { alias ->
            if (alias !in task.parsed.identityAliases &&
                aliasToTaskKey[alias] == null
            ) {
                aliasToTaskKey[alias] = task.taskKey
            }
        }
    }

    private fun removeTaskLocked(task: TaskState) {
        tasksByKey.entries.removeAll { it.value === task }
        aliasToTaskKey.entries.removeAll { it.value == task.taskKey }
    }

    private fun findTaskLocked(parsed: ParsedMagnet): TaskState? =
        tasksByKey.values.firstOrNull { it.parsed.overlaps(parsed) }

    private fun findTaskLocked(magnetUriOrTaskKey: String): TaskState? {
        MagnetLink.parse(magnetUriOrTaskKey)?.let { parsed ->
            findTaskLocked(parsed)?.let { return it }
        }
        val key = magnetUriOrTaskKey.trim().lowercase(Locale.ROOT)
        tasksByKey[key]?.let { return it }
        // 只按完整身份别名匹配，截断 v2 不得误命中 v1 任务。
        return tasksByKey.values.firstOrNull { key in it.parsed.identityAliases }
    }

    private fun findTaskByHandleLocked(handle: TorrentHandle): TaskState? {
        val bestHash = runCatching {
            handle.infoHash().toHex().lowercase(Locale.ROOT)
        }.getOrNull() ?: return null
        return aliasToTaskKey[bestHash]?.let { tasksByKey[it] }
    }

    private fun requireTaskLocked(taskKey: String): TaskState =
        findTaskLocked(taskKey) ?: error("找不到磁力任务")


    /**
     * 释放 BT 会话。正常后台下载期间不要调用。
     * 代次递增后，旧会话迟到的 alert 不会复活已清理任务。
     */
    suspend fun shutdown() = withContext(Dispatchers.IO) {
        val manager = synchronized(lock) {
            val current = sessionManager
            alertListener?.let { current?.removeListener(it) }
            sessionManager = null
            alertListener = null
            sessionGeneration += 1L
            backgroundHostSuspended = false
            tasksByKey.clear()
            aliasToTaskKey.clear()
            current
        }
        manager?.stop()
    }
}
