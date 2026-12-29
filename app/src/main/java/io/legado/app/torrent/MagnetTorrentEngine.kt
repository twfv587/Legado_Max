package io.legado.app.torrent

import android.os.Build
import android.os.Process
import android.os.SystemClock
import io.legado.app.constant.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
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
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.DhtBootstrapAlert
import org.libtorrent4j.alerts.DhtErrorAlert
import org.libtorrent4j.alerts.DhtGetPeersReplyAlert
import org.libtorrent4j.alerts.DhtOutgoingGetPeersAlert
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.MetadataFailedAlert
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.PeerConnectAlert
import org.libtorrent4j.alerts.PeerDisconnectedAlert
import org.libtorrent4j.alerts.TorrentAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.alerts.TorrentPausedAlert
import org.libtorrent4j.alerts.TorrentRemovedAlert
import org.libtorrent4j.alerts.TorrentResumedAlert
import org.libtorrent4j.alerts.TrackerErrorAlert
import org.libtorrent4j.alerts.TrackerReplyAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.SaveResumeDataFailedAlert
import org.libtorrent4j.alerts.StateChangedAlert
import org.libtorrent4j.alerts.PieceFinishedAlert
import org.libtorrent4j.alerts.FastresumeRejectedAlert
import org.libtorrent4j.swig.settings_pack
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
object MagnetTorrentEngine : MagnetEnginePort {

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

        data class ResumeDataReady(
            override val taskKey: String,
            override val magnetUri: String,
            val data: ByteArray,
        ) : Event {
            override fun equals(other: Any?): Boolean =
                other is ResumeDataReady && taskKey == other.taskKey &&
                    magnetUri == other.magnetUri && data.contentEquals(other.data)

            override fun hashCode(): Int =
                31 * (31 * taskKey.hashCode() + magnetUri.hashCode()) +
                    data.contentHashCode()
        }

        data class Completed(
            override val taskKey: String,
            override val magnetUri: String,
            val fileIndexes: List<Int> = emptyList(),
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
        val wantedFileIndexes: List<Int> = emptyList(),
        val playbackFileIndex: Int? = null,
        val completedFileIndexes: List<Int> = emptyList(),
    )

    /** 协调器同步到引擎的单个 wanted 文件状态。 */
    data class WantedFile(
        val selection: MagnetFileSelection,
        val desiredPaused: Boolean = false,
        val completed: Boolean = false,
        val playbackIntent: Boolean = false,
    )

    data class FileRuntime(
        val fileIndex: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val desiredPaused: Boolean,
        val completed: Boolean,
        val playbackIntent: Boolean,
        /** 文件累计进度采样得到的文件级 payload 速度，不是 Torrent 总速度。 */
        val downloadRateBytesPerSecond: Int = 0,
    )

    /**
     * 批量运行时快照。列表页和后台宿主只读这一份数据，不直接接触 TorrentHandle；
     * peers/速度/fileProgress 都是 libtorrent 当前值，持久化进度由协调器节流落库。
     */
    data class RuntimeSnapshot(
        val taskKey: String,
        val phase: Phase,
        val hasMetadata: Boolean,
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
        val uploadRateBytesPerSecond: Int,
        /** 上一采样窗口内实际增加 payload 字节的 Peer 数。 */
        val effectivePeers: Int = 0,
        /** libtorrent TorrentStatus 的 payload-only 总下载速度，不含协议 chatter。 */
        val payloadDownloadRateBytesPerSecond: Int = 0,
        /** 按 Peer 累计 payload 差值独立求和，用于与 native 总 payload 速率交叉诊断。 */
        val peerPayloadDownloadRateBytesPerSecond: Int = 0,
        val payloadUploadRateBytesPerSecond: Int = 0,
        val totalWantedDoneBytes: Long,
        val totalWantedBytes: Long,
        val files: List<FileRuntime>,
        val playbackFileIndex: Int?,
        val failedMessage: String? = null,
        val recoveryError: String? = null,
        /** Room 恢复的目录不等于 native 已拿回 torrentFile；后者决定优先级能否应用。 */
        val nativeHasMetadata: Boolean = false,
        /** 后台宿主已停止、torrent 被挂起：此时 Peers 为 0 不代表资源无做种。 */
        val backgroundSuspended: Boolean = false,
        /** 元数据确认后才有值；private 资源必须禁止公共 announce/discovery。 */
        val isPrivate: Boolean? = null,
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
        val uploadRateBytesPerSecond: Int = 0,
        val announcingToDht: Boolean,
        val announcingToTrackers: Boolean,
        val recoveryError: String? = null,
        val backgroundSuspended: Boolean = false,
        val isPrivate: Boolean? = null,
    )

    private class WantedState(
        var selection: MagnetFileSelection,
        var desiredPaused: Boolean,
        var completed: Boolean,
        var playbackIntent: Boolean,
    )

    private class TaskState(
        var parsed: ParsedMagnet,
        val generation: Long,
        var sessionGeneration: Long,
        var saveDirectory: File,
        initialWantedFiles: Collection<WantedFile>,
        var wantedUpdatedAtMs: Long,
        var desiredPaused: Boolean,
        var desiredPausedUpdatedAtMs: Long,
        var playbackFileIndex: Int?,
        var publicTrackerEnabled: Boolean,
    ) {
        val wantedFiles: LinkedHashMap<Int, WantedState> = linkedMapOf<Int, WantedState>().apply {
            initialWantedFiles.forEach { wanted ->
                put(
                    wanted.selection.fileIndex,
                    WantedState(
                        selection = wanted.selection,
                        desiredPaused = wanted.desiredPaused,
                        completed = wanted.completed,
                        playbackIntent = wanted.playbackIntent,
                    ),
                )
            }
        }
        var handle: TorrentHandle? = null
        var limitsConfiguredHandle: TorrentHandle? = null
        var metadata: Event.MetadataReady? = null
        var nativeMetadataReady: Boolean = false
        /** 元数据确认前未知；private 资源不得参与公共发现或公共 Tracker。 */
        var isPrivate: Boolean? = null
        var failedMessage: String? = null
        var lastAppliedPauseState: Boolean? = null
        var lastPauseHandle: TorrentHandle? = null
        var deadlineRequests: List<PieceDeadlinePlanner.Request> = emptyList()
        var lastDeadlineMap: Map<Int, Int> = emptyMap()
        var lastDeadlineAppliedAtMs: Long = 0L
        val peerPayloadRateTracker = PeerPayloadRateTracker()
        val filePayloadRateTracker = FilePayloadRateTracker()
        var lastHandleRecoveryAttemptAtMs: Long = 0L
        var lastHandleRecoveryError: String? = null
        var backgroundSuspended: Boolean = false
        var lastMetadataNudgeAtMs: Long = 0L
        var lastMetadataResumeAtMs: Long = 0L
        var resumeData: ByteArray? = null
        var lastResumeSaveAtMs: Long = 0L
        var resumeSaveInFlight: Boolean = false

        val taskKey: String get() = parsed.taskKey
        val magnetUri: String get() = parsed.toMagnetUri()

        /** 兼容旧单文件语义：当前播放文件优先，其次第一个 wanted 文件。 */
        val selectedFile: MagnetFileSelection?
            get() = playbackFileIndex?.let { wantedFiles[it]?.selection }
                ?: wantedFiles.values.firstOrNull()?.selection

        val completed: Boolean
            get() = wantedFiles.isNotEmpty() && wantedFiles.values.all { it.completed }

        fun phase(): Phase = when {
            failedMessage != null -> Phase.FAILED
            metadata == null -> Phase.WAITING_METADATA
            wantedFiles.isEmpty() -> Phase.READY
            completed -> Phase.COMPLETED
            desiredPaused || wantedFiles.values.all { it.desiredPaused || it.completed } ->
                Phase.PAUSED
            else -> Phase.DOWNLOADING
        }
    }

    private val lock = Any()

    // LibreTorrent 核心：全部 native session/handle 调用与关键 alert
    // 处理只在单线程执行器串行执行；诊断 alert 有界丢弃。
    private val nativeExecutor = LibreTorrentCore.NativeExecutor()
    private val sessionAdds = LibreTorrentCore.SessionAdds()

    private fun <T> nativeCall(block: () -> T): T = nativeExecutor.call(block)

    // 不重放旧事件：页面重进时用 cachedMetadata 查询当前任务，避免旧任务覆盖新页面。
    private val _events = MutableSharedFlow<Event>(replay = 0, extraBufferCapacity = 64)
    override val events: SharedFlow<Event> = _events.asSharedFlow()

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
    // 诊断日志按任务与事件类型节流，避免 DHT/Peer 高频事件撑爆调试日志。
    private val diagnosticLogTimes = mutableMapOf<String, Long>()

    private val videoExtensions = setOf(
        "mp4", "m4v", "mkv", "mov", "webm", "avi", "ts", "m2ts",
        "mpg", "mpeg", "flv", "wmv", "3gp", "ogv", "vob",
    )

    override fun isStarted(): Boolean = sessionManager != null

    override fun isSupportedDevice(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        // SUPPORTED_ABIS 按偏好排序，第一项是进程主 ABI；转译设备含 ARM 也不代表能加载。
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull()
        return primaryAbi == "arm64-v8a" || primaryAbi == "armeabi-v7a"
    }

    /**
     * 启动 DHT/Tracker 会话。必须从后台线程调用。
     */
    override suspend fun start() = withContext(Dispatchers.IO) { nativeCall {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            "磁力播放需要 Android 7.0 或更高版本"
        }
        check(isSupportedDevice()) {
            "当前设备架构不支持磁力播放"
        }

        synchronized(lock) {
            if (sessionManager != null) return@synchronized

            val generation = ++sessionGeneration
            MagnetBreadcrumb.mark("engine.start.beforeSessionManager")
            val manager = SessionManager()
            MagnetBreadcrumb.mark("engine.start.afterSessionManager")
            val listener = object : AlertListener {
                override fun types(): IntArray = intArrayOf(
                    AlertType.METADATA_RECEIVED.swig(),
                    AlertType.METADATA_FAILED.swig(),
                    AlertType.TORRENT_FINISHED.swig(),
                    AlertType.TORRENT_ERROR.swig(),
                    AlertType.FILE_ERROR.swig(),
                    AlertType.DHT_BOOTSTRAP.swig(),
                    AlertType.DHT_ERROR.swig(),
                    AlertType.PEER_CONNECT.swig(),
                    AlertType.PEER_DISCONNECTED.swig(),
                    AlertType.DHT_OUTGOING_GET_PEERS.swig(),
                    AlertType.DHT_GET_PEERS_REPLY.swig(),
                    AlertType.ADD_TORRENT.swig(),
                    AlertType.TORRENT_REMOVED.swig(),
                    AlertType.TORRENT_PAUSED.swig(),
                    AlertType.TORRENT_RESUMED.swig(),
                    AlertType.TRACKER_ERROR.swig(),
                    AlertType.TRACKER_REPLY.swig(),
                    AlertType.SAVE_RESUME_DATA.swig(),
                    AlertType.SAVE_RESUME_DATA_FAILED.swig(),
                    AlertType.STATE_CHANGED.swig(),
                    AlertType.PIECE_FINISHED.swig(),
                    AlertType.FASTRESUME_REJECTED.swig(),
                )

                override fun alert(alert: Alert<*>) {
                    // libtorrent alert 指针只在下一次 pop_alerts 前有效，回调返回后
                    // 不能把 Alert 对象留到协程里再读。必须在回调线程同步提取
                    // 类型/info-hash/message/handle，再把不可变快照交给串行队列。
                    val snapshot = runCatching { extractAlert(alert) }
                        .onFailure { error ->
                            AppLog.put(
                                "提取磁力引擎事件失败: ${error.localizedMessage}",
                                error,
                                true,
                            )
                        }
                        .getOrNull() ?: return
                    // Peer/DHT/Tracker 诊断 alert 在入队前节流：连接 churn
                    // 与 8 个公共 tracker 的 error/reply 若全部进入单线程
                    // 队列，MetadataReceived 会被诊断日志淹没延迟。
                    // Peer/Tracker 按 task+type 30 秒节流：真机 Peer 每约
                    // 3 秒 connect/reset 一轮，3 秒节流等于全量刷屏且挤占
                    // alert 队列；DHT 诊断 3 秒。
                    val diagnosticKind = when (snapshot.type) {
                        AlertType.PEER_CONNECT -> "Peer 连接"
                        AlertType.PEER_DISCONNECTED -> "Peer 断开"
                        AlertType.DHT_OUTGOING_GET_PEERS -> "DHT 查询"
                        AlertType.DHT_GET_PEERS_REPLY -> "DHT 回复"
                        AlertType.TRACKER_ERROR -> "Tracker 错误"
                        AlertType.TRACKER_REPLY -> "Tracker 回复"
                        else -> null
                    }
                    val sessionDiagnosticKind = when (snapshot.type) {
                        AlertType.DHT_BOOTSTRAP -> "DHT 引导"
                        AlertType.DHT_ERROR -> "DHT 错误"
                        else -> null
                    }
                    if (sessionDiagnosticKind != null &&
                        !shouldLogSessionDiagnostic(sessionDiagnosticKind)
                    ) {
                        return
                    }
                    if (diagnosticKind != null &&
                        !shouldLogTaskDiagnostic(
                            snapshot.infoHash,
                            diagnosticKind,
                            intervalMs = if (snapshot.type == AlertType.DHT_OUTGOING_GET_PEERS ||
                                snapshot.type == AlertType.DHT_GET_PEERS_REPLY
                            ) {
                                3_000L
                            } else if (snapshot.type == AlertType.PEER_CONNECT ||
                                snapshot.type == AlertType.PEER_DISCONNECTED ||
                                snapshot.type == AlertType.TRACKER_ERROR ||
                                snapshot.type == AlertType.TRACKER_REPLY
                            ) {
                                30_000L
                            } else {
                                3_000L
                            },
                        )
                    ) {
                        return
                    }
                    if (diagnosticKind != null || sessionDiagnosticKind != null) {
                        // 诊断队列有界且允许丢弃；真实状态以周期对账为准。
                        nativeExecutor.postDiagnostic { handleAlert(snapshot, generation) }
                    } else {
                        // 关键状态事件必须进入有界关键队列；队列满时由执行器背压，
                        // 不得静默丢弃 MetadataReceived/Removed/Finished 等生命周期事件。
                        val accepted = nativeExecutor.postCritical {
                            handleAlert(snapshot, generation)
                        }
                        if (!accepted) {
                            AppLog.put(
                                "[磁力引擎] 关键 Alert 未能入队：" +
                                    "type=${snapshot.type}, hash=${snapshot.infoHash}",
                                null,
                                true,
                            )
                        }
                    }
                }
            }

            manager.addListener(listener)
            try {
                val listenPort = (LibreTorrentCore.Settings.PORT_RANGE_FIRST..
                    LibreTorrentCore.Settings.PORT_RANGE_SECOND).random()
                val settings = LibreTorrentCore.buildSettingsPack(listenPort)
                MagnetBreadcrumb.mark("engine.start.beforeManagerStart")
                manager.start(SessionParams(settings))
                MagnetBreadcrumb.mark("engine.start.afterManagerStart")
                AppLog.putDebug(
                    "[磁力网络诊断] BT 会话已启动（LibreTorrent 核心，非 auto-managed）" +
                        "pid=${Process.myPid()}, listenPort=$listenPort, " +
                        "announceAllTrackers=true, announceAllTiers=true, " +
                        "dhtBootstrap=ipv4-fallback, alertQueue=5000"
                )
                sessionManager = manager
                alertListener = listener
                backgroundHostSuspended = false
            } catch (error: Throwable) {
                manager.removeListener(listener)
                runCatching { manager.stop() }
                throw error
            }
        }
    } }

    /**
     * 添加或合并磁力任务，并返回稳定 taskKey。
     *
     * 重复添加同一 info-hash 不会重复交给 libtorrent；新链接的 tracker 会合并到已有任务。
     * [wantedFiles] 是磁力中心的多文件下载意图：非 null 时按 [stateUpdatedAtMs]
     * 与内存状态比较后整体替换 wanted set；null 表示本次只合并链接/暂停状态，
     * 不覆盖已有下载意图。[selectedFile] 仅保留给旧单文件调用兼容。
     */
    // 参数默认值见 MagnetEnginePort.addMagnet，override 不得重复声明。
    override fun addMagnet(
        magnetUri: String,
        saveDirectory: File,
        selectedFile: MagnetFileSelection?,
        selectionUpdatedAtMs: Long,
        paused: Boolean,
        completed: Boolean,
        stateUpdatedAtMs: Long,
        wantedFiles: List<WantedFile>?,
        playbackFileIndex: Int?,
        resumeData: ByteArray?,
    ): String = nativeCall { addMagnetNative(
        magnetUri, saveDirectory, selectedFile, selectionUpdatedAtMs, paused,
        completed, stateUpdatedAtMs, wantedFiles, playbackFileIndex, resumeData,
    ) }

    private fun addMagnetNative(
        magnetUri: String,
        saveDirectory: File,
        selectedFile: MagnetFileSelection?,
        selectionUpdatedAtMs: Long,
        paused: Boolean,
        completed: Boolean,
        stateUpdatedAtMs: Long,
        wantedFiles: List<WantedFile>?,
        playbackFileIndex: Int?,
        resumeData: ByteArray?,
    ): String {
        val incoming = MagnetLink.parseOrThrow(magnetUri)
        if (!saveDirectory.exists() && !saveDirectory.mkdirs()) {
            error("无法创建磁力下载目录")
        }
        val incomingWanted = wantedFiles ?: selectedFile?.let { selection ->
            listOf(
                WantedFile(
                    selection = selection,
                    desiredPaused = paused,
                    completed = completed,
                    playbackIntent = true,
                )
            )
        }
        val incomingWantedUpdatedAtMs = if (wantedFiles != null) {
            stateUpdatedAtMs
        } else {
            selectionUpdatedAtMs
        }

        synchronized(lock) {
            // manager 与任务注册在同一把锁内，避免 shutdown 后把任务挂到已停止的 session。
            val manager = sessionManager ?: error("BT 引擎尚未启动")
            val existing = findTaskLocked(incoming)
            if (existing != null) {
                val oldKey = existing.taskKey
                val oldTrackers = existing.parsed.trackers.toSet()
                existing.parsed = existing.parsed.merge(incoming)
                existing.publicTrackerEnabled = MagnetCenterPolicy.publicTrackersEnabled(
                    existing.parsed.trackers,
                    existing.parsed.extraParams,
                )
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

                var wantedChanged = false
                if (incomingWanted != null &&
                    incomingWantedUpdatedAtMs >= existing.wantedUpdatedAtMs
                ) {
                    val validated = incomingWanted.filter { wanted ->
                        existing.metadata?.files?.any { file ->
                            file.index == wanted.selection.fileIndex &&
                                file.path == wanted.selection.path &&
                                file.sizeBytes == wanted.selection.sizeBytes
                        } ?: true
                    }
                    if (MagnetCenterPolicy.shouldKeepExistingWanted(
                            incomingCount = incomingWanted.size,
                            validatedCount = validated.size,
                            existingCount = existing.wantedFiles.size,
                        )
                    ) {
                        // incoming 非空却全被元数据校验过滤：多为 path/size
                        // 快照暂时不一致，清空会让下载意图无声消失。
                        // 保留已有 wanted，待协调器按最新元数据重新同步。
                        AppLog.putDebug(
                            "[磁力网络诊断] wanted 校验全过滤，保留已有下载意图：" +
                                "task=${existing.taskKey}, " +
                                "incoming=${incomingWanted.size}, " +
                                "existing=${existing.wantedFiles.size}"
                        )
                    } else {
                        wantedChanged = !sameWanted(existing, validated)
                        replaceWantedLocked(existing, validated)
                    }
                    existing.wantedUpdatedAtMs = maxOf(
                        incomingWantedUpdatedAtMs,
                        existing.wantedUpdatedAtMs,
                    )
                    if (existing.playbackFileIndex !in existing.wantedFiles) {
                        existing.playbackFileIndex = null
                    }
                }
                if (playbackFileIndex != null && playbackFileIndex in existing.wantedFiles) {
                    if (existing.playbackFileIndex != playbackFileIndex) wantedChanged = true
                    existing.playbackFileIndex = playbackFileIndex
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
                if (resumeData != null && existing.resumeData == null) {
                    existing.resumeData = resumeData
                }
                val handleWasInvalid = existing.handle?.isValid() != true
                val handle = ensureHandleLocked(existing, manager)
                handle?.let { validHandle ->
                    val newTrackers = existing.parsed.trackers.filter {
                        it !in oldTrackers && it !in MagnetCenterPolicy.publicTrackers
                    }
                    newTrackers.forEach { tracker ->
                        runCatching { validHandle.addTracker(AnnounceEntry(tracker)) }
                    }
                    if (wantedChanged || handleWasInvalid || newTrackers.isNotEmpty()) {
                        applyFilePrioritiesLocked(existing, validHandle)
                    }
                    applyPauseStateLocked(existing, validHandle)
                    applyTorrentPrivacyLocked(existing, validHandle)
                    applyPublicTrackerPolicyLocked(existing, validHandle)
                }
                existing.metadata = existing.metadata?.copy(
                    selectedFileIndex = existing.selectedFile?.fileIndex,
                )
                return existing.taskKey
            }

            val initialWanted = incomingWanted.orEmpty()
            val task = TaskState(
                parsed = incoming,
                generation = ++nextTaskGeneration,
                sessionGeneration = sessionGeneration,
                saveDirectory = saveDirectory,
                initialWantedFiles = initialWanted,
                wantedUpdatedAtMs = incomingWantedUpdatedAtMs,
                desiredPaused = paused,
                desiredPausedUpdatedAtMs = stateUpdatedAtMs,
                playbackFileIndex = playbackFileIndex
                    ?.takeIf { index -> initialWanted.any { it.selection.fileIndex == index } }
                    ?: initialWanted.firstOrNull { it.playbackIntent }?.selection?.fileIndex,
                publicTrackerEnabled = MagnetCenterPolicy.publicTrackersEnabled(
                    incoming.trackers,
                    incoming.extraParams,
                ),
            ).apply {
                this.backgroundSuspended = backgroundHostSuspended
                this.resumeData = resumeData
            }
            // 先登记任务再交给 libtorrent，元数据 alert 即使立刻到达也能匹配到代次。
            // LibreTorrent 机制：不传 AUTO_MANAGED（空 flags）。注意
            // SessionManager.download 对 parse_magnet_uri 默认 flags 做 OR，
            // 默认仍含 auto_managed|paused，空 flags 清不掉；handle 拿到后
            // 必须由 applyPauseStateLocked 清 AUTO_MANAGED 并按两层暂停
            // 决定清/设 PAUSED，ADD_TORRENT alert 到达时同样校正。
            tasksByKey[task.taskKey] = task
            registerAliasesLocked(task)
            try {
                asyncAddLocked(task, manager)
            } catch (error: Throwable) {
                sessionAdds.abort(task.taskKey)
                removeTaskLocked(task)
                throw error
            }
            return task.taskKey
        }
    }

    private fun sameWanted(task: TaskState, incoming: List<WantedFile>): Boolean {
        if (task.wantedFiles.size != incoming.size) return false
        return incoming.all { wanted ->
            val current = task.wantedFiles[wanted.selection.fileIndex] ?: return@all false
            current.selection.isSameFile(wanted.selection) &&
                current.desiredPaused == wanted.desiredPaused &&
                current.completed == wanted.completed &&
                current.playbackIntent == wanted.playbackIntent
        }
    }

    private fun replaceWantedLocked(task: TaskState, incoming: List<WantedFile>) {
        task.wantedFiles.clear()
        incoming.forEach { wanted ->
            task.wantedFiles[wanted.selection.fileIndex] = WantedState(
                selection = wanted.selection,
                desiredPaused = wanted.desiredPaused,
                completed = wanted.completed,
                playbackIntent = wanted.playbackIntent,
            )
        }
        if (task.playbackFileIndex !in task.wantedFiles) {
            task.playbackFileIndex =
                incoming.firstOrNull { it.playbackIntent }?.selection?.fileIndex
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
    private fun addModeLocked(task: TaskState): LibreTorrentCore.AddMode = when {
        task.desiredPaused || task.backgroundSuspended && !isActiveStreamLocked(task) ||
            task.failedMessage != null || task.completed ||
            (task.wantedFiles.isNotEmpty() &&
                task.wantedFiles.values.all { it.desiredPaused || it.completed }) ->
            LibreTorrentCore.AddMode.PAUSED
        task.wantedFiles.isEmpty() -> LibreTorrentCore.AddMode.METADATA
        else -> LibreTorrentCore.AddMode.DOWNLOAD
    }

    /** 上游 async_add_torrent：flags 添加前设对，handle 由 ADD_TORRENT 到达。 */
    private fun asyncAddLocked(task: TaskState, manager: SessionManager) {
        if (!sessionAdds.tryBegin(task.taskKey, task.parsed.identityAliases)) return
        try {
            MagnetBreadcrumb.mark("engine.addMagnet.beforeAsyncAdd")
            // Magnet links cannot reveal the private bit before metadata arrives.
            // Strip known public trackers from the initial add and attach them only
            // after the torrent is confirmed public.
            val safeTrackers = task.parsed.trackers.filterNot {
                it in MagnetCenterPolicy.publicTrackers
            }
            val safeMagnetUri = task.parsed.copy(trackers = safeTrackers).toMagnetUri()
            val params = LibreTorrentCore.buildAddParams(
                magnetUri = safeMagnetUri,
                saveDirectory = task.saveDirectory,
                trackers = safeTrackers,
                mode = addModeLocked(task),
                resumeData = task.resumeData,
            )
            LibreTorrentCore.asyncAdd(manager, params)
            MagnetBreadcrumb.mark("engine.addMagnet.afterAsyncAdd")
        } catch (error: Throwable) {
            sessionAdds.abort(task.taskKey)
            throw error
        }
    }

    override fun requestResumeData(taskKey: String, force: Boolean) {
        nativeExecutor.execute {
            synchronized(lock) {
                val task = findTaskLocked(taskKey) ?: return@synchronized
                requestResumeDataLocked(task, force)
            }
        }
    }

    private fun requestResumeDataLocked(task: TaskState, force: Boolean) {
        val handle = task.handle?.takeIf { it.isValid() } ?: return
        val now = SystemClock.elapsedRealtime()
        if (task.resumeSaveInFlight) return
        if (!force && now - task.lastResumeSaveAtMs <
            LibreTorrentCore.Settings.SAVE_RESUME_INTERVAL_MS
        ) return
        task.resumeSaveInFlight = true
        task.lastResumeSaveAtMs = now
        runCatching { handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
            .onFailure { task.resumeSaveInFlight = false }
    }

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
        task.limitsConfiguredHandle = null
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
                asyncAddLocked(task, manager)
                task.lastHandleRecoveryError = "磁力任务正在重新加入下载引擎，请稍后重试"
                return null
            }
            task.handle = handle
            task.lastHandleRecoveryError = if (handle == null) {
                "磁力任务正在重新加入下载引擎，请稍后重试"
            } else {
                null
            }
            handle?.let { validHandle ->
                applyFilePrioritiesLocked(task, validHandle)
                applyPauseStateLocked(task, validHandle, explicitResume = explicitResume)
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
    fun diagnostics(magnetUriOrTaskKey: String): Diagnostics? = nativeCall { diagnosticsNative(magnetUriOrTaskKey) }

    private fun diagnosticsNative(magnetUriOrTaskKey: String): Diagnostics? {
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
                backgroundSuspended = task.backgroundSuspended,
                isPrivate = task.isPrivate,
            )
        }
        val handleValid = snapshot.handle
            ?.let { runCatching { it.isValid() }.getOrDefault(false) } == true
        val status = snapshot.handle
            ?.takeIf { handleValid }
            ?.let { runCatching { it.status() }.getOrNull() }
        fun <T> statusValue(block: () -> T, fallback: T): T =
            runCatching(block).getOrDefault(fallback)
        return Diagnostics(
            phase = snapshot.phase,
            handleValid = handleValid,
            sessionStarted = snapshot.manager != null,
            trackerCount = snapshot.trackerCount,
            peers = status?.let { statusValue({ it.numPeers() }, 0) } ?: 0,
            seeds = status?.let { statusValue({ it.numSeeds() }, 0) } ?: 0,
            connections = status?.let { statusValue({ it.numConnections() }, 0) } ?: 0,
            knownPeers = status?.let { statusValue({ it.listPeers() }, 0) } ?: 0,
            knownSeeds = status?.let { statusValue({ it.listSeeds() }, 0) } ?: 0,
            dhtNodes = snapshot.manager
                ?.let { runCatching { it.dhtNodes() }.getOrDefault(0L) } ?: 0L,
            downloadRateBytesPerSecond =
                status?.let { statusValue({ it.downloadRate() }, 0) } ?: 0,
            uploadRateBytesPerSecond =
                status?.let { statusValue({ it.uploadRate() }, 0) } ?: 0,
            announcingToDht =
                status?.let { statusValue({ it.announcingToDht() }, false) } ?: false,
            announcingToTrackers =
                status?.let { statusValue({ it.announcingToTrackers() }, false) } ?: false,
            recoveryError = snapshot.recoveryError,
            backgroundSuspended = snapshot.backgroundSuspended,
            isPrivate = snapshot.isPrivate,
        )
    }

    private data class DiagnosticsSnapshot(
        val phase: Phase,
        val manager: SessionManager?,
        val handle: TorrentHandle?,
        val trackerCount: Int,
        val recoveryError: String?,
        val backgroundSuspended: Boolean,
        val isPrivate: Boolean?,
    )

    private fun cachedFileLocked(task: TaskState, fileIndex: Int): TorrentFile? =
        task.metadata?.files?.firstOrNull { it.index == fileIndex }

    /** 同步查询已缓存元数据；重复点击或页面重进时可立即展示文件列表。 */
    override fun cachedMetadata(magnetUriOrTaskKey: String): Event.MetadataReady? =
        synchronized(lock) {
            findTaskLocked(magnetUriOrTaskKey)?.metadata
        }

    /**
     * 进程重启后用 Room 已落库文件目录恢复引擎缓存元数据。
     * 只恢复 UI/选文件所需的目录，不冒充 native torrentFile：
     * nativeMetadataReady 仍为 false，协调器继续 nudge，元数据
     * 真正到达后 publishMetadata 再应用文件优先级。
     */
    override fun restoreCachedMetadata(
        taskKey: String,
        name: String?,
        files: List<TorrentFile>,
    ): Boolean = synchronized(lock) {
        val task = findTaskLocked(taskKey) ?: return@synchronized false
        if (files.isEmpty() || task.nativeMetadataReady) return@synchronized false
        val restored = Event.MetadataReady(
            taskKey = task.taskKey,
            magnetUri = task.magnetUri,
            name = name?.takeIf { it.isNotBlank() } ?: task.parsed.displayName ?: "",
            files = files.sortedBy { it.index },
            selectedFileIndex = task.selectedFile?.fileIndex,
        )
        if (task.metadata == restored) return@synchronized false
        task.metadata = restored
        AppLog.putDebug(
            "[磁力网络诊断] 已从 Room 恢复文件目录：task=${task.taskKey.take(12)}, " +
                "files=${files.size}, wanted=${task.wantedFiles.size}, nativeMetadata=false"
        )
        true
    }

    override fun hasNativeMetadata(taskKey: String): Boolean = synchronized(lock) {
        findTaskLocked(taskKey)?.nativeMetadataReady == true
    }

    fun taskSnapshot(magnetUriOrTaskKey: String): TaskSnapshot? =
        synchronized(lock) {
            findTaskLocked(magnetUriOrTaskKey)?.let { task -> task.toSnapshotLocked() }
        }

    fun taskSnapshots(): List<TaskSnapshot> = synchronized(lock) {
        tasksByKey.values.map { task -> task.toSnapshotLocked() }
    }

    private fun TaskState.toSnapshotLocked(): TaskSnapshot = TaskSnapshot(
        taskKey = taskKey,
        phase = phase(),
        selectedFileIndex = selectedFile?.fileIndex,
        hasMetadata = metadata != null,
        failedMessage = failedMessage,
        wantedFileIndexes = wantedFiles.keys.toList(),
        playbackFileIndex = playbackFileIndex,
        completedFileIndexes = wantedFiles.values
            .filter { it.completed }
            .map { it.selection.fileIndex },
    )

    private data class RuntimeCapture(
        val task: TaskState,
        val taskKey: String,
        val phase: Phase,
        val hasMetadata: Boolean,
        val manager: SessionManager?,
        val handle: TorrentHandle?,
        val trackerCount: Int,
        val wanted: List<WantedStateSnapshot>,
        val playbackFileIndex: Int?,
        val failedMessage: String?,
        val recoveryError: String?,
        val backgroundSuspended: Boolean,
        val nativeMetadataReady: Boolean,
        val isPrivate: Boolean?,
    )

    private data class WantedStateSnapshot(
        val selection: MagnetFileSelection,
        val desiredPaused: Boolean,
        val completed: Boolean,
        val playbackIntent: Boolean,
    )

    /**
     * 批量读取运行时进度。native status/fileProgress 在锁外执行，避免列表刷新
     * 阻塞选文件、alert 和本地流 Range 调度；读回后再把文件级完成状态写回内存。
     * 调用方应在 IO 线程调用并节流（列表 1 秒、后台宿主 2 秒）。
     */
    override fun runtimeSnapshots(): List<RuntimeSnapshot> = nativeCall { runtimeSnapshotsNative() }

    private fun samplePeerPayloadStats(
        task: TaskState,
        handle: TorrentHandle,
    ): PeerPayloadRateTracker.Snapshot {
        val peers = runCatching { handle.peerInfo() }.getOrDefault(emptyList())
        val samples = peers.mapIndexed { index, peer ->
            PeerPayloadRateTracker.PeerSample(
                // IP 只作为内存中的短期采样键，不写日志、不持久化、不返回 UI。
                id = peer.ip().ifBlank { "peer-$index" },
                downloadedPayloadBytes = peer.totalDownload(),
            )
        }
        return task.peerPayloadRateTracker.sample(
            peers = samples,
            nowMs = SystemClock.elapsedRealtime(),
        )
    }

    private fun runtimeSnapshotsNative(): List<RuntimeSnapshot> {
        val captures = synchronized(lock) {
            tasksByKey.values.map { task ->
                RuntimeCapture(
                    task = task,
                    taskKey = task.taskKey,
                    phase = task.phase(),
                    hasMetadata = task.metadata != null,
                    manager = sessionManager,
                    handle = task.handle?.takeIf { it.isValid() },
                    trackerCount = task.parsed.trackers.size,
                    wanted = task.wantedFiles.values.map { wanted ->
                        WantedStateSnapshot(
                            selection = wanted.selection,
                            desiredPaused = wanted.desiredPaused,
                            completed = wanted.completed,
                            playbackIntent = wanted.playbackIntent,
                        )
                    },
                    playbackFileIndex = task.playbackFileIndex,
                    failedMessage = task.failedMessage,
                    recoveryError = task.lastHandleRecoveryError,
                    backgroundSuspended = task.backgroundSuspended,
                    nativeMetadataReady = task.nativeMetadataReady,
                    isPrivate = task.isPrivate,
                )
            }
        }
        return captures.map { capture ->
            val handle = capture.handle
                ?.takeIf { runCatching { it.isValid() }.getOrDefault(false) }
            val status = handle?.let { runCatching { it.status() }.getOrNull() }
            val nativeHasMetadata = status
                ?.let { runCatching { it.hasMetadata() }.getOrDefault(false) } == true
            if (handle != null && nativeHasMetadata && !capture.nativeMetadataReady) {
                // MetadataReceived alert 可能迟到/丢失；native 已有元数据时直接补发布，
                // 不能让页面永久停在等待元数据。
                runCatching { publishMetadata(handle, sessionGeneration) }
                    .onFailure { error ->
                        AppLog.put(
                            "补发布磁力元数据失败: ${error.localizedMessage}",
                            error,
                            true,
                        )
                    }
            }
            val hasMetadata = capture.hasMetadata || nativeHasMetadata
            fun <T> statusValue(block: () -> T, fallback: T): T =
                runCatching(block).getOrDefault(fallback)
            val peerPayloadStats = if (handle != null &&
                (status?.let { statusValue({ it.numPeers() }, 0) } ?: 0) > 0
            ) {
                samplePeerPayloadStats(capture.task, handle)
            } else {
                capture.task.peerPayloadRateTracker.sample(
                    peers = emptyList(),
                    nowMs = SystemClock.elapsedRealtime(),
                )
            }
            val fileProgress = handle
                ?.takeIf { nativeHasMetadata }
                ?.let { runCatching { it.fileProgress() }.getOrNull() }
            val fileRates = capture.task.filePayloadRateTracker.sample(
                downloadedBytesByFile = capture.wanted.associate { wanted ->
                    wanted.selection.fileIndex to
                        (fileProgress?.getOrNull(wanted.selection.fileIndex) ?: 0L)
                },
                nowMs = SystemClock.elapsedRealtime(),
            )
            val files = capture.wanted.map { wanted ->
                val total = wanted.selection.sizeBytes
                val downloaded = fileProgress
                    ?.getOrNull(wanted.selection.fileIndex)
                    ?.coerceIn(0L, total.coerceAtLeast(0L))
                    ?: if (wanted.completed) total else 0L
                FileRuntime(
                    fileIndex = wanted.selection.fileIndex,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    desiredPaused = wanted.desiredPaused,
                    completed = wanted.completed ||
                        MagnetCenterPolicy.isFileCompleted(downloaded, total),
                    playbackIntent = wanted.playbackIntent,
                    downloadRateBytesPerSecond = fileRates[wanted.selection.fileIndex] ?: 0,
                )
            }
            if (files.any { it.completed }) {
                synchronized(lock) {
                    if (tasksByKey[capture.taskKey] === capture.task) {
                        files.filter { it.completed }.forEach { file ->
                            capture.task.wantedFiles[file.fileIndex]?.completed = true
                        }
                        if (capture.task.completed) {
                            capture.handle?.takeIf { it.isValid() }
                                ?.let { applyPauseStateLocked(capture.task, it) }
                        }
                    }
                }
            }
            RuntimeSnapshot(
                taskKey = capture.taskKey,
                phase = if (hasMetadata && capture.phase == Phase.WAITING_METADATA) {
                    Phase.READY
                } else {
                    capture.phase
                },
                hasMetadata = hasMetadata,
                handleValid = handle
                    ?.let { runCatching { it.isValid() }.getOrDefault(false) } == true,
                sessionStarted = capture.manager != null,
                trackerCount = capture.trackerCount,
                peers = status?.let { statusValue({ it.numPeers() }, 0) } ?: 0,
                seeds = status?.let { statusValue({ it.numSeeds() }, 0) } ?: 0,
                connections = status?.let { statusValue({ it.numConnections() }, 0) } ?: 0,
                knownPeers = status?.let { statusValue({ it.listPeers() }, 0) } ?: 0,
                knownSeeds = status?.let { statusValue({ it.listSeeds() }, 0) } ?: 0,
                dhtNodes = capture.manager
                    ?.let { runCatching { it.dhtNodes() }.getOrDefault(0L) } ?: 0L,
                downloadRateBytesPerSecond =
                    status?.let { statusValue({ it.downloadRate() }, 0) } ?: 0,
                uploadRateBytesPerSecond =
                    status?.let { statusValue({ it.uploadRate() }, 0) } ?: 0,
                effectivePeers = peerPayloadStats.effectivePeers,
                payloadDownloadRateBytesPerSecond =
                    status?.let { statusValue({ it.downloadPayloadRate() }, 0) } ?: 0,
                peerPayloadDownloadRateBytesPerSecond = peerPayloadStats.payloadBytesPerSecond,
                payloadUploadRateBytesPerSecond =
                    status?.let { statusValue({ it.uploadPayloadRate() }, 0) } ?: 0,
                totalWantedDoneBytes =
                    status?.let { statusValue({ it.totalWantedDone() }, -1L) }
                        ?.takeIf { it >= 0L } ?: files.sumOf { it.downloadedBytes },
                totalWantedBytes =
                    status?.let { statusValue({ it.totalWanted() }, -1L) }
                        ?.takeIf { it >= 0L } ?: files.sumOf { it.totalBytes },
                files = files,
                playbackFileIndex = capture.playbackFileIndex,
                failedMessage = capture.failedMessage,
                recoveryError = capture.recoveryError,
                backgroundSuspended = capture.backgroundSuspended,
                nativeHasMetadata = capture.nativeMetadataReady || nativeHasMetadata,
                isPrivate = capture.task.isPrivate,
            )
        }
    }

    fun runtimeSnapshot(magnetUriOrTaskKey: String): RuntimeSnapshot? {
        val taskKey = synchronized(lock) {
            findTaskLocked(magnetUriOrTaskKey)?.taskKey
        } ?: return null
        return runtimeSnapshots().firstOrNull { it.taskKey == taskKey }
    }

    private data class AlertSnapshot(
        val type: AlertType,
        val infoHash: String = "",
        val message: String = "",
        val numPeers: Int = 0,
        val detail: String = "",
        val resumeData: ByteArray? = null,
    )

    /** 在 libtorrent 回调线程同步提取；返回后不再持有 Alert 原生对象。 */
    private fun extractAlert(alert: Alert<*>): AlertSnapshot {
        fun handleHash(handle: TorrentHandle): String =
            runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }
                .getOrDefault("")
        return when (alert) {
            is DhtBootstrapAlert -> AlertSnapshot(alert.type(), message = alert.message())
            is DhtOutgoingGetPeersAlert -> AlertSnapshot(
                alert.type(),
                infoHash = alert.infoHash().toHex().lowercase(Locale.ROOT),
            )
            is DhtGetPeersReplyAlert -> AlertSnapshot(
                alert.type(),
                infoHash = alert.infoHash().toHex().lowercase(Locale.ROOT),
                numPeers = alert.numPeers(),
            )
            is DhtErrorAlert -> AlertSnapshot(alert.type(), message = alert.message())
            is PeerConnectAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    detail = "socket=${alert.socketType()}, direction=${alert.direction()}",
                )
            }
            is PeerDisconnectedAlert -> {
                val handle = alert.handle()
                // 不保存 alert.message()（含 Peer IP）；只同步提取断开原因类别、
                // 连接类型与错误类别，足够区分超时/重置/协议/加密等问题。
                val error = runCatching { alert.error() }.getOrNull()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    detail = "reason=${alert.reason()}, " +
                        "socket=${org.libtorrent4j.alerts.SocketType.fromSwig(alert.socketType())}, operation=${alert.operation()}, " +
                        "error=${error?.getMessage().orEmpty()}",
                )
            }
            is MetadataReceivedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(alert.type(), infoHash = handleHash(handle))
            }
            is TorrentFinishedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(alert.type(), infoHash = handleHash(handle))
            }
            is TorrentErrorAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    message = alert.message(),
                )
            }
            is FileErrorAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    message = alert.message(),
                )
            }
            is MetadataFailedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    message = alert.message(),
                )
            }
            is AddTorrentAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    // error 只记类别文本，不记 magnet/tracker URL。
                    detail = "error=" + runCatching {
                        alert.error()?.getMessage().orEmpty()
                    }.getOrDefault(""),
                )
            }
            is TorrentRemovedAlert -> AlertSnapshot(
                alert.type(),
                // handle 已失效，removed alert 自带 info-hash。
                infoHash = runCatching {
                    alert.infoHashes.best.toHex().lowercase(Locale.ROOT)
                }.getOrDefault(""),
            )
            is TrackerErrorAlert -> {
                val handle = alert.handle()
                val trackerUrl = runCatching { alert.trackerUrl() }.getOrDefault("")
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    // 只记 scheme/来源/错误类别/连续失败次数，不记完整 URL。
                    detail = MagnetCenterPolicy.trackerErrorCategory(
                        trackerUrl = trackerUrl,
                        errorMessage = runCatching { alert.errorMessage() }
                            .getOrDefault(""),
                        isPublicTracker = trackerUrl in
                            MagnetCenterPolicy.publicTrackers,
                    ) + ", timesInRow=" + runCatching { alert.timesInRow() }
                        .getOrDefault(-1),
                )
            }
            is TrackerReplyAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    numPeers = runCatching { alert.numPeers() }.getOrDefault(0),
                    detail = "tracker returned peers=" +
                        runCatching { alert.numPeers() }.getOrDefault(0),
                )
            }
            is TorrentPausedAlert, is TorrentResumedAlert -> {
                val handle = (alert as TorrentAlert<*>).handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                )
            }
            is SaveResumeDataAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    resumeData = runCatching {
                        LibreTorrentCore.writeResumeData(alert.params().swig())
                    }.getOrNull(),
                )
            }
            is SaveResumeDataFailedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(alert.type(), infoHash = handleHash(handle))
            }
            is StateChangedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(alert.type(), infoHash = handleHash(handle))
            }
            is PieceFinishedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(alert.type(), infoHash = handleHash(handle))
            }
            is FastresumeRejectedAlert -> {
                val handle = alert.handle()
                AlertSnapshot(
                    alert.type(),
                    infoHash = handleHash(handle),
                    message = runCatching { alert.message() }.getOrDefault(""),
                )
            }
            else -> AlertSnapshot(
                alert.type(),
                message = runCatching { alert.message() }.getOrDefault(""),
            )
        }
    }

    private fun handleAlert(snapshot: AlertSnapshot, generation: Long) {
        fun lookupHandle(): TorrentHandle? {
            if (snapshot.infoHash.isBlank()) return null
            val manager = synchronized(lock) { sessionManager } ?: return null
            return runCatching {
                manager.find(Sha1Hash.parseHex(snapshot.infoHash))
            }.getOrNull()?.takeIf { it.isValid() }
        }
        try {
            when (snapshot.type) {
                AlertType.DHT_BOOTSTRAP -> AppLog.putDebug(
                    "[磁力网络诊断] DHT 引导完成：${snapshot.message}"
                )
                AlertType.DHT_OUTGOING_GET_PEERS -> logTaskNetworkDiagnostic(
                    infoHash = snapshot.infoHash,
                    kind = "DHT 查询",
                    detail = "已向 DHT 节点发出 get_peers 请求",
                )
                AlertType.DHT_GET_PEERS_REPLY -> logTaskNetworkDiagnostic(
                    infoHash = snapshot.infoHash,
                    kind = "DHT 回复",
                    detail = "收到候选 Peer=${snapshot.numPeers}",
                )
                AlertType.DHT_ERROR -> AppLog.putDebug(
                    "[磁力网络诊断] DHT 错误/警告：${snapshot.message}"
                )
                AlertType.PEER_CONNECT -> logTaskNetworkDiagnostic(
                    infoHash = snapshot.infoHash,
                    kind = "Peer 连接",
                    detail = "成功建立 Peer 连接 ${snapshot.detail}",
                )
                AlertType.PEER_DISCONNECTED -> logTaskNetworkDiagnostic(
                    infoHash = snapshot.infoHash,
                    kind = "Peer 断开",
                    detail = "Peer 连接已断开 ${snapshot.detail}",
                )
                AlertType.ADD_TORRENT -> {
                    // async_add_torrent 后 handle 才真正存在；parse_magnet_uri
                    // 默认 flags 含 auto_managed|paused，必须在此按两层暂停
                    // 校正（清 AUTO_MANAGED，活跃则清 PAUSED/UPLOAD_MODE），
                    // 否则等待元数据任务会停在默认 paused 或被队列接管。
                    sessionAdds.complete(listOf(snapshot.infoHash))
                    if (generation == sessionGeneration) {
                        val handle = lookupHandle()
                        if (handle != null) {
                            var orphan = false
                            synchronized(lock) {
                                if (generation == sessionGeneration) {
                                    val task = findTaskByHandleLocked(handle)
                                    if (task != null) {
                                        task.handle = handle
                                        applyFilePrioritiesLocked(task, handle)
                                        applyPauseStateLocked(task, handle)
                                        applyTorrentPrivacyLocked(task, handle)
                                        applyPublicTrackerPolicyLocked(task, handle)
                                        requestResumeDataLocked(task, force = true)
                                    } else {
                                        // 用户可能在 async_add_torrent 完成前删除了资源。
                                        // ADD_TORRENT 是最后一个可靠的 handle 到达点，
                                        // 未登记的 handle 必须立即移除，不能留成 orphan。
                                        orphan = true
                                    }
                                }
                            }
                            if (orphan) {
                                runCatching { sessionManager?.remove(handle) }
                                AppLog.putDebug(
                                    "[磁力网络诊断] async_add 完成时任务已删除，已清理 orphan：" +
                                        snapshot.infoHash.take(12)
                                )
                            }
                        }
                    }
                    logTorrentPaused(snapshot, generation)
                }
                AlertType.TORRENT_REMOVED,
                AlertType.TORRENT_PAUSED -> logTorrentPaused(snapshot, generation)
                AlertType.TORRENT_RESUMED,
                AlertType.TRACKER_ERROR,
                AlertType.TRACKER_REPLY -> AppLog.putDebug(
                    "[磁力网络诊断] torrent 生命周期：task=" +
                        "${snapshot.infoHash.take(12)}, type=${snapshot.type}, " +
                        "generation=$generation, ${snapshot.detail}"
                )
                AlertType.METADATA_RECEIVED ->
                    lookupHandle()?.let { publishMetadata(it, generation) }
                AlertType.TORRENT_FINISHED ->
                    lookupHandle()?.let { markCompleted(it, generation) }
                AlertType.TORRENT_ERROR, AlertType.FILE_ERROR ->
                    lookupHandle()?.let {
                        markFailed(it, generation, snapshot.message, recoverable = false)
                    }
                AlertType.METADATA_FAILED ->
                    lookupHandle()?.let {
                        markFailed(it, generation, snapshot.message, recoverable = true)
                    }
                AlertType.SAVE_RESUME_DATA -> {
                    val data = snapshot.resumeData
                    if (data != null) {
                        var event: Event.ResumeDataReady? = null
                        synchronized(lock) {
                            val task = findTaskLocked(snapshot.infoHash)
                            if (task != null && generation == sessionGeneration) {
                                task.resumeData = data
                                task.resumeSaveInFlight = false
                                event = Event.ResumeDataReady(
                                    task.taskKey, task.magnetUri, data,
                                )
                            }
                        }
                        event?.let { _events.tryEmit(it) }
                    }
                }
                AlertType.SAVE_RESUME_DATA_FAILED -> synchronized(lock) {
                    findTaskLocked(snapshot.infoHash)?.resumeSaveInFlight = false
                }
                AlertType.PIECE_FINISHED -> synchronized(lock) {
                    findTaskLocked(snapshot.infoHash)?.let {
                        requestResumeDataLocked(it, force = false)
                    }
                }
                AlertType.FASTRESUME_REJECTED -> synchronized(lock) {
                    findTaskLocked(snapshot.infoHash)?.let { task ->
                        task.resumeData = null
                        task.resumeSaveInFlight = false
                        AppLog.putDebug(
                            "[磁力网络诊断] resume data 被拒绝，回退磁力恢复：" +
                                "task=${task.taskKey.take(12)}"
                        )
                    }
                }
                AlertType.STATE_CHANGED -> Unit
                else -> Unit
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            AppLog.put(
                "处理磁力引擎事件失败: ${error.localizedMessage}",
                error,
                true,
            )
        }
    }

    /**
     * TORRENT_PAUSED 应只来自应用层两层暂停；若 autoManaged=true 说明有遗留/默认 flags 未校正。
     * 记录暂停发生时的意图与 native flags，避免只看到 PAUSED 却无法定位来源。
     */
    private fun logTorrentPaused(snapshot: AlertSnapshot, generation: Long) {
        val detail = synchronized(lock) {
            val task = findTaskLocked(snapshot.infoHash)
            val handle = task?.handle?.takeIf {
                runCatching { it.isValid() }.getOrDefault(false)
            }
            fun flag(flag: torrent_flags_t): Boolean =
                handle?.let {
                    runCatching { it.getFlags().and_(flag).non_zero() }.getOrDefault(false)
                } ?: false
            val status = handle?.let { runCatching { it.status() }.getOrNull() }
            "task=${snapshot.infoHash.take(12)}, generation=$generation, " +
                "desiredPaused=${task?.desiredPaused}, " +
                "hostSuspended=$backgroundHostSuspended, " +
                "taskSuspended=${task?.backgroundSuspended}, " +
                "hasMetadata=${task?.metadata != null}, " +
                "wanted=${task?.wantedFiles?.size ?: 0}, " +
                "activeWanted=${task?.wantedFiles?.values?.count { !it.desiredPaused && !it.completed } ?: 0}, " +
                "autoManaged=${flag(TorrentFlags.AUTO_MANAGED)}, " +
                "uploadMode=${flag(TorrentFlags.UPLOAD_MODE)}, " +
                "nativePaused=${flag(TorrentFlags.PAUSED)}, " +
                "peers=${status?.let { runCatching { it.numPeers() }.getOrDefault(-1) } ?: -1}, " +
                "connections=${status?.let { runCatching { it.numConnections() }.getOrDefault(-1) } ?: -1}"
        }
        AppLog.putDebug("[磁力网络诊断] torrent 暂停状态快照：$detail")
    }

    /**
     * 前台/宿主周期同步时恢复等待元数据的任务，并节流重新 announce。
     *
     * 只清该任务的后台挂起与宿主级标记，不批量唤醒其他任务；用户暂停、
     * 终态失败或已完成文件任务不被擅自恢复。native 已有元数据但事件丢失时
     * 直接补发布。无 Tracker 时只走 DHT/LSD/PEX，不注入公共 tracker。
     */
    /** 用户开关公共 Tracker：立即增删 tracker 并重新 announce。 */
    override fun setPublicTrackers(taskKey: String, enabled: Boolean) = nativeCall { setPublicTrackersNative(taskKey, enabled) }

    private fun setPublicTrackersNative(taskKey: String, enabled: Boolean) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            task.publicTrackerEnabled = enabled
            val handle = recoverHandleLocked(task) ?: return
            // 元数据未到达时不 announce；private 属性确认后再决定。
            applyTorrentPrivacyLocked(task, handle)
            applyPublicTrackerPolicyLocked(task, handle)
        }
    }

    private fun applyTorrentPrivacyLocked(task: TaskState, handle: TorrentHandle) {
        val flags = listOf(
            TorrentFlags.DISABLE_DHT,
            TorrentFlags.DISABLE_PEX,
            TorrentFlags.DISABLE_LSD,
        )
        flags.forEach { flag ->
            runCatching {
                if (task.isPrivate == true) {
                    if (!handle.getFlags().and_(flag).non_zero()) handle.setFlags(flag)
                } else if (task.isPrivate == false &&
                    handle.getFlags().and_(flag).non_zero()
                ) {
                    handle.unsetFlags(flag)
                }
            }
        }
    }

    private fun applyPublicTrackerPolicyLocked(task: TaskState, handle: TorrentHandle) {
        val isPrivate = task.isPrivate ?: return
        val announcePublic = MagnetCenterPolicy.shouldAnnouncePublicTrackers(
            isPrivate = task.isPrivate,
            enabled = task.publicTrackerEnabled,
        )
        val current = runCatching { handle.trackers().map { it.url() } }.getOrNull() ?: return
        val merged = MagnetCenterPolicy.mergeTrackers(
            existing = current,
            publicTrackerEnabled = announcePublic,
            isPrivate = isPrivate,
        )
        if (merged != current) {
            runCatching {
                handle.replaceTrackers(merged.map { AnnounceEntry(it) })
                if (announcePublic) handle.forceReannounce()
            }.onFailure { error ->
                AppLog.put(
                    "[磁力网络诊断] 应用 Tracker 隐私策略失败：task=${task.taskKey}",
                    error,
                    true,
                )
            }
        }
    }

    override fun resumeAndNudgeMetadata(taskKey: String) = nativeCall { resumeAndNudgeMetadataNative(taskKey) }

    private fun resumeAndNudgeMetadataNative(taskKey: String) {
        val handleToPublish: TorrentHandle?
        val generation: Long
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            // 这是协调器的周期性维护入口，不代表用户显式恢复。
            // 宿主/任务挂起必须由 resumeFromSuspend 或用户操作清除，
            // 周期同步不能借由元数据 nudge 擅自唤醒后台任务。
            if (task.nativeMetadataReady || task.desiredPaused ||
                task.failedMessage != null || backgroundHostSuspended ||
                task.backgroundSuspended
            ) {
                return
            }
            val allWantedPausedOrCompleted = task.wantedFiles.isNotEmpty() &&
                task.wantedFiles.values.all { it.desiredPaused || it.completed }
            if (allWantedPausedOrCompleted) return
            val handle = recoverHandleLocked(task) ?: return
            // 非显式周期恢复必须经过 shouldResumeMetadata 的 10 秒节流。
            // applyPauseStateLocked 仅在真正执行 resume 时才 queuePositionTop。
            applyPauseStateLocked(task, handle)
            val now = SystemClock.elapsedRealtime()
            val millisSinceLast = if (task.lastMetadataNudgeAtMs == 0L) {
                Long.MAX_VALUE
            } else {
                now - task.lastMetadataNudgeAtMs
            }
            if (!MagnetCenterPolicy.shouldNudgeMetadata(
                    hasMetadata = false,
                    desiredPaused = task.desiredPaused,
                    terminalFailed = task.failedMessage != null,
                    backgroundSuspended = task.backgroundSuspended,
                    millisSinceLastNudge = millisSinceLast,
                )
            ) {
                return
            }
            task.lastMetadataNudgeAtMs = now
            generation = sessionGeneration
            val status = runCatching { handle.status() }.getOrNull()
            val nativeHasMetadata = status
                ?.let { runCatching { it.hasMetadata() }.getOrDefault(false) } == true
            handleToPublish = if (nativeHasMetadata) handle else null
            if (!nativeHasMetadata) {
                runCatching { handle.forceDHTAnnounce() }
                runCatching { handle.forceLSDAnnounce() }
                if (task.parsed.trackers.isNotEmpty()) {
                    runCatching { handle.forceReannounce() }
                }
                val peers = status?.let { runCatching { it.numPeers() }.getOrDefault(0) } ?: 0
                val knownPeers =
                    status?.let { runCatching { it.listPeers() }.getOrDefault(0) } ?: 0
                fun flag(flag: torrent_flags_t): Boolean = status?.let {
                    runCatching { it.flags().and_(flag).non_zero() }
                        .getOrDefault(false)
                } ?: false
                AppLog.putDebug(
                    "[磁力网络诊断] 元数据等待重新 announce：task=${task.taskKey}, " +
                        "state=${status?.let { runCatching { it.state() }.getOrNull() }}, " +
                        "peers=$peers, knownPeers=$knownPeers, " +
                        "trackers=${task.parsed.trackers.size}, " +
                        "paused=${flag(TorrentFlags.PAUSED)}, " +
                        "uploadMode=${flag(TorrentFlags.UPLOAD_MODE)}, " +
                        "autoManaged=${flag(TorrentFlags.AUTO_MANAGED)}, " +
                        "hasMetadata=$nativeHasMetadata, " +
                        "connections=${status?.let { runCatching { it.numConnections() }.getOrDefault(0) } ?: 0}, " +
                        "seeds=${status?.let { runCatching { it.numSeeds() }.getOrDefault(0) } ?: 0}, " +
                        "knownSeeds=${status?.let { runCatching { it.listSeeds() }.getOrDefault(0) } ?: 0}, " +
                        "queue=${status?.let { runCatching { it.queuePosition() }.getOrDefault(-1) } ?: -1}, " +
                        "generation=$generation, tasks=${tasksByKey.size}, " +
                        "handle=${System.identityHashCode(handle)}"
                )
            }
        }
        handleToPublish?.let { publishMetadata(it, generation) }
    }

    /**
     * alert 回调线程预节流，避免诊断 alert 淹没单线程处理队列。
     * 只记录能通过 info-hash 精确关联到任务的网络事件；不记录 Peer IP。
     */
    private fun shouldLogTaskDiagnostic(
        infoHash: String,
        kind: String,
        intervalMs: Long = 3_000L,
    ): Boolean {
        if (infoHash.isBlank()) return false
        return synchronized(lock) {
            val key = aliasToTaskKey[infoHash]
                ?: tasksByKey[infoHash]?.taskKey
                ?: tasksByKey.values.firstOrNull { infoHash in it.parsed.aliases }?.taskKey
                ?: return@synchronized false
            val logKey = "$key:$kind"
            val now = SystemClock.elapsedRealtime()
            // 节流表防增长：任务删除后旧 key 不再被访问，长期运行会
            // 无界累积。超过阈值时先清 60 秒前的过期项，仍超限则
            // 按时间清掉最旧的一半（只影响诊断日志频率，不影响状态）。
            if (diagnosticLogTimes.size > 256) {
                diagnosticLogTimes.entries.removeAll { now - it.value > 60_000L }
                if (diagnosticLogTimes.size > 512) {
                    diagnosticLogTimes.entries
                        .sortedBy { it.value }
                        .take(diagnosticLogTimes.size / 2)
                        .forEach { diagnosticLogTimes.remove(it.key) }
                }
            }
            val last = diagnosticLogTimes[logKey] ?: 0L
            if (!MagnetCenterPolicy.shouldLogDiagnostic(last, now, intervalMs)) {
                false
            } else {
                diagnosticLogTimes[logKey] = now
                true
            }
        }
    }

    /** DHT bootstrap/error 是 session 级 alert，没有 info-hash，按事件类型节流。 */
    private fun shouldLogSessionDiagnostic(
        kind: String,
        intervalMs: Long = 30_000L,
    ): Boolean = synchronized(lock) {
        val key = "session:$kind"
        val now = SystemClock.elapsedRealtime()
        if (diagnosticLogTimes.size > 256) {
            diagnosticLogTimes.entries.removeAll { now - it.value > 60_000L }
        }
        val last = diagnosticLogTimes[key] ?: 0L
        if (!MagnetCenterPolicy.shouldLogDiagnostic(last, now, intervalMs)) {
            false
        } else {
            diagnosticLogTimes[key] = now
            true
        }
    }

    private fun logTaskNetworkDiagnostic(
        infoHash: String,
        kind: String,
        detail: String,
    ) {
        if (infoHash.isBlank()) return
        val taskKey = synchronized(lock) {
            aliasToTaskKey[infoHash]
                ?: tasksByKey[infoHash]?.taskKey
                ?: tasksByKey.values.firstOrNull { infoHash in it.parsed.aliases }?.taskKey
                ?: return
        }
        AppLog.putDebug("[磁力网络诊断] $kind：task=$taskKey，$detail")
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

        val isPrivate = runCatching { info.isPrivate() }.getOrDefault(false)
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
                task.isPrivate = isPrivate
                // private 标记在元数据确认后立即应用到 torrent 级发现开关。
                applyTorrentPrivacyLocked(task, handle)
                applyPublicTrackerPolicyLocked(task, handle)
                validateWantedLocked(task, files)
                val metadata = Event.MetadataReady(
                    taskKey = task.taskKey,
                    magnetUri = task.magnetUri,
                    name = info.name(),
                    files = files,
                    selectedFileIndex = task.selectedFile?.fileIndex,
                )
                task.metadata = metadata
                task.nativeMetadataReady = true
                task.failedMessage = null
                task.lastHandleRecoveryError = null
                // 重复元数据事件按当前选择重新应用优先级，绝不把已选文件重置为 IGNORE。
                applyFilePrioritiesLocked(task, handle)
                applyPauseStateLocked(task, handle)
                requestResumeDataLocked(task, force = true)
                event = metadata
            }
        }
        if (removeUnknownHandle) {
            AppLog.putDebug(
                "[磁力网络诊断] 迟到元数据移除未知 torrent：task=${bestHash.take(12)}"
            )
            runCatching { managerForRemoval?.remove(handle) }
        }
        event?.let { _events.tryEmit(it) }
    }

    private fun validateWantedLocked(task: TaskState, files: List<TorrentFile>) {
        val filesByIndex = files.associateBy { it.index }
        val invalidIndexes = task.wantedFiles.values
            .filter { wanted ->
                val file = filesByIndex[wanted.selection.fileIndex]
                file == null || file.path != wanted.selection.path ||
                    file.sizeBytes != wanted.selection.sizeBytes
            }
            .map { it.selection.fileIndex }
        if (invalidIndexes.isEmpty()) return
        if (MagnetCenterPolicy.shouldKeepExistingWanted(
                incomingCount = task.wantedFiles.size,
                validatedCount = task.wantedFiles.size - invalidIndexes.size,
                existingCount = task.wantedFiles.size,
            )
        ) {
            // 元数据 publish 时全部 wanted 都与新文件表不一致：不清空
            // 下载意图（可能是元数据版本/路径规范化差异），保留并记录，
            // 协调器收到 MetadataReady 后按 path/size 重新对齐。
            AppLog.putDebug(
                "[磁力网络诊断] 元数据校验 wanted 全不匹配，保留已有下载意图：" +
                    "task=${task.taskKey}, wanted=${task.wantedFiles.size}"
            )
            return
        }
        invalidIndexes.forEach { task.wantedFiles.remove(it) }
        if (task.playbackFileIndex in invalidIndexes) task.playbackFileIndex = null
        // bump 时间戳，Job 周期同步不能把持久化中的无效选择反复写回；
        // 协调器收到元数据后会按 path/size 校验并更新下载任务状态。
        task.wantedUpdatedAtMs = maxOf(task.wantedUpdatedAtMs, System.currentTimeMillis())
    }

    private fun markCompleted(handle: TorrentHandle, generation: Long) {
        var event: Event.Completed? = null
        synchronized(lock) {
            if (generation != sessionGeneration) return
            val task = findTaskByHandleLocked(handle) ?: return
            task.handle = handle
            // 未选文件或全部暂停时全部 IGNORE 也可能触发 finished，不能误标完成。
            val activeWanted = task.wantedFiles.values.filter {
                !it.desiredPaused && !it.completed
            }
            if (activeWanted.isEmpty()) return
            activeWanted.forEach { it.completed = true }
            task.failedMessage = null
            task.lastHandleRecoveryError = null
            // 只有全部 wanted 文件完成才暂停整个 torrent；还有暂停文件时保留任务，
            // 用户恢复该文件后继续下载。全部完成时停止做种，本地文件仍可播放。
            applyPauseStateLocked(task, handle)
            requestResumeDataLocked(task, force = true)
            event = Event.Completed(
                task.taskKey,
                task.magnetUri,
                activeWanted.map { it.selection.fileIndex },
            )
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
     * 选择要播放的文件并确保它进入 wanted set。其他 wanted 下载不被取消；
     * 播放文件获得最高文件优先级和 piece deadline。用户主动播放时默认恢复
     * 该文件；已完成文件保持完成状态，只读本地文件。
     */
    fun selectFile(
        taskKey: String,
        fileIndex: Int,
        resumeTask: Boolean = true,
    ): MagnetFileSelection = nativeCall { selectFileNative(taskKey, fileIndex, resumeTask) }

    private fun selectFileNative(
        taskKey: String,
        fileIndex: Int,
        resumeTask: Boolean = true,
    ): MagnetFileSelection {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val now = System.currentTimeMillis()
            if (resumeTask) {
                // 旧播放链路在 resumeTask() 中会调用 resumeFromSuspend()，
                // 同时清除宿主级挂起标记。磁力中心改为直接协调后，若只清
                // 当前 task.backgroundSuspended 而保留全局标记，后续任务同步
                // 仍会把任务重新标记为后台挂起。显式播放时恢复宿主级标记，
                // 但不批量清除其他任务各自的挂起状态。
                if (MagnetSuspendPolicy.shouldClearHostSuspendForPlayback(
                        taskExists = tasksByKey[task.taskKey] === task,
                        explicitResume = true,
                    )
                ) {
                    backgroundHostSuspended = false
                }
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
                task.desiredPaused = false
                task.desiredPausedUpdatedAtMs = now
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
            val existing = task.wantedFiles[fileIndex]
            val sameFile = selection.isSameFile(existing?.selection)
            task.wantedFiles[fileIndex] = WantedState(
                selection = selection,
                desiredPaused = if (resumeTask) false else existing?.desiredPaused ?: false,
                completed = sameFile && existing?.completed == true,
                playbackIntent = true,
            )
            task.playbackFileIndex = fileIndex
            task.wantedUpdatedAtMs = now
            if (resumeTask) task.failedMessage = null
            // 每次重新进入播放都先清除旧播放会话遗留的 native deadline，
            // 避免上一个文件/位置继续抢占 Piece picker 的请求优先级。
            clearPlaybackDeadlinesLocked(task, handle)
            // handle 刚恢复但 torrentFile 暂时为空时这里会安全跳过；
            // 元数据再次到达的 publishMetadata 会按已保存选择重新应用。
            handle?.let { validHandle ->
                applyFilePrioritiesLocked(task, validHandle)
                applyPauseStateLocked(task, validHandle, explicitResume = resumeTask)
                if (resumeTask) kickActiveDownloadLocked(task, validHandle, "selectFile")
            }
            task.metadata = task.metadata?.copy(selectedFileIndex = fileIndex)
            return selection
        }
    }

    /** 直接下载/恢复单个文件，不打开播放器，也不改变当前播放文件。 */
    fun setWantedFile(
        taskKey: String,
        wanted: WantedFile,
        explicitResume: Boolean = true,
    ) = nativeCall { setWantedFileNative(taskKey, wanted, explicitResume) }

    private fun setWantedFileNative(
        taskKey: String,
        wanted: WantedFile,
        explicitResume: Boolean = true,
    ) {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val now = System.currentTimeMillis()
            if (explicitResume && !wanted.desiredPaused && !wanted.completed) {
                task.failedMessage = null
                backgroundHostSuspended = false
                task.backgroundSuspended = false
                task.desiredPaused = false
                task.desiredPausedUpdatedAtMs = now
            }
            task.wantedFiles[wanted.selection.fileIndex] = WantedState(
                selection = wanted.selection,
                desiredPaused = wanted.desiredPaused,
                completed = wanted.completed,
                playbackIntent = wanted.playbackIntent ||
                    task.wantedFiles[wanted.selection.fileIndex]?.playbackIntent == true,
            )
            if (wanted.playbackIntent) task.playbackFileIndex = wanted.selection.fileIndex
            task.wantedUpdatedAtMs = now
            val handle = recoverHandleLocked(
                task,
                explicitResume = explicitResume,
                forceAttempt = explicitResume,
            )
            handle?.let { validHandle ->
                applyFilePrioritiesLocked(task, validHandle)
                applyPauseStateLocked(task, validHandle, explicitResume = explicitResume)
                if (explicitResume) kickActiveDownloadLocked(task, validHandle, "setWantedFile")
            }
        }
    }

    /** 删除下载任务时移出 wanted set；不删本地字节，也不影响同种子其他文件。 */
    fun removeWantedFile(taskKey: String, fileIndex: Int) = nativeCall { removeWantedFileNative(taskKey, fileIndex) }

    private fun removeWantedFileNative(taskKey: String, fileIndex: Int) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            task.wantedFiles.remove(fileIndex)
            if (task.playbackFileIndex == fileIndex) {
                task.playbackFileIndex = null
                clearPlaybackDeadlinesLocked(task, task.handle)
            }
            task.wantedUpdatedAtMs = System.currentTimeMillis()
            task.handle?.takeIf { it.isValid() }?.let { handle ->
                applyFilePrioritiesLocked(task, handle)
                applyPauseStateLocked(task, handle)
            }
            task.metadata = task.metadata?.copy(
                selectedFileIndex = task.selectedFile?.fileIndex,
            )
        }
    }

    /** 单文件暂停/继续。暂停靠 IGNORE 实现，其他文件继续下载。 */
    fun setFilePaused(taskKey: String, fileIndex: Int, paused: Boolean) = nativeCall { setFilePausedNative(taskKey, fileIndex, paused) }

    private fun setFilePausedNative(taskKey: String, fileIndex: Int, paused: Boolean) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            val wanted = task.wantedFiles[fileIndex] ?: return
            val now = System.currentTimeMillis()
            wanted.desiredPaused = paused
            task.wantedUpdatedAtMs = now
            if (!paused) {
                task.failedMessage = null
                backgroundHostSuspended = false
                task.backgroundSuspended = false
                task.desiredPaused = false
                task.desiredPausedUpdatedAtMs = now
                recoverHandleLocked(task, explicitResume = true, forceAttempt = true)
                    ?.let { handle ->
                        applyFilePrioritiesLocked(task, handle)
                        applyPauseStateLocked(task, handle, explicitResume = true)
                    }
            } else {
                task.handle?.takeIf { it.isValid() }?.let { handle ->
                    applyFilePrioritiesLocked(task, handle)
                    applyPauseStateLocked(task, handle)
                }
            }
        }
    }

    fun clearSelection(taskKey: String) = nativeCall { clearSelectionNative(taskKey) }

    private fun clearSelectionNative(taskKey: String) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            // 只清当前播放标记，不取消下载意图；删除下载走 removeWantedFile。
            task.playbackFileIndex = null
            clearPlaybackDeadlinesLocked(task, task.handle)
            task.wantedUpdatedAtMs = System.currentTimeMillis()
            task.handle?.takeIf { it.isValid() }?.let { handle ->
                applyFilePrioritiesLocked(task, handle)
                applyPauseStateLocked(task, handle)
            }
            task.metadata = task.metadata?.copy(
                selectedFileIndex = task.selectedFile?.fileIndex,
            )
        }
    }

    /**
     * 用户显式播放/下载后的强制启动：清 auto/upload、resume、重新
     * announce，并打快照日志。真机曾出现元数据已到、播放器已开但
     * wanted/nativePaused 状态不明、peer 反复 reset 无 piece 的情况；
     * 显式操作不能只依赖周期同步的 flag 校正。
     */
    private fun kickActiveDownloadLocked(task: TaskState, handle: TorrentHandle, reason: String) {
        val active = task.wantedFiles.values.any { !it.desiredPaused && !it.completed }
        if (!active || task.desiredPaused || task.failedMessage != null) return
        task.backgroundSuspended = false
        backgroundHostSuspended = false
        runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
        runCatching { handle.unsetFlags(TorrentFlags.UPLOAD_MODE) }
        runCatching { handle.resume() }
        runCatching { handle.forceReannounce() }
        runCatching { handle.forceDHTAnnounce() }
        val status = runCatching { handle.status() }.getOrNull()
        fun flag(f: torrent_flags_t): Boolean = status?.let {
            runCatching { it.flags().and_(f).non_zero() }.getOrDefault(false)
        } ?: false
        AppLog.putDebug(
            "[磁力播放诊断] 显式启动下载 kick：reason=$reason, " +
                "wanted=${task.wantedFiles.size}, " +
                "activeWanted=${task.wantedFiles.values.count { !it.desiredPaused && !it.completed }}, " +
                "playback=${task.playbackFileIndex}, " +
                "hasMetadata=${task.nativeMetadataReady}, " +
                "nativeMetadata=${task.nativeMetadataReady}, " +
                "nativePaused=${flag(TorrentFlags.PAUSED)}, " +
                "autoManaged=${flag(TorrentFlags.AUTO_MANAGED)}, " +
                "uploadMode=${flag(TorrentFlags.UPLOAD_MODE)}, " +
                "peers=${status?.let { runCatching { it.numPeers() }.getOrDefault(-1) } ?: -1}, " +
                "seeds=${status?.let { runCatching { it.numSeeds() }.getOrDefault(-1) } ?: -1}"
        )
    }

    private fun applyFilePrioritiesLocked(task: TaskState, handle: TorrentHandle) {
        // 这两个值此前只有常量定义，没有真正下发到 TorrentHandle。
        // 通过 libtorrent4j 2.1.0-38 的 SWIG handle API 设置真实 per-torrent 上限。
        // 同一个 native handle 只设置一次，避免周期同步反复产生 JNI 调用。
        if (task.limitsConfiguredHandle !== handle) {
            val applied = runCatching {
                handle.swig().set_max_connections(
                    LibreTorrentCore.Settings.CONNECTIONS_PER_TORRENT
                )
                handle.swig().set_max_uploads(LibreTorrentCore.Settings.UPLOADS_PER_TORRENT)
                true
            }.getOrElse { error ->
                AppLog.putDebug(
                    "[磁力连接预算] 应用单任务连接/上传槽上限失败: ${error.localizedMessage}"
                )
                false
            }
            if (applied) task.limitsConfiguredHandle = handle
        }
        val info = handle.torrentFile() ?: return
        val storage = info.files()
        val priorities = Priority.array(Priority.IGNORE, storage.numFiles())
        val policyPriorities = MagnetCenterPolicy.priorities(
            wantedFiles = task.wantedFiles.values.map { wanted ->
                MagnetCenterPolicy.WantedFileState(
                    fileIndex = wanted.selection.fileIndex,
                    desiredPaused = wanted.desiredPaused,
                    completed = wanted.completed,
                )
            },
            playbackFileIndex = task.playbackFileIndex,
        )
        policyPriorities.forEach { (fileIndex, priority) ->
            if (fileIndex in 0 until storage.numFiles() && !storage.padFileAt(fileIndex)) {
                priorities[fileIndex] = when (priority) {
                    MagnetCenterPolicy.FilePriority.IGNORE -> Priority.IGNORE
                    MagnetCenterPolicy.FilePriority.DEFAULT -> Priority.DEFAULT
                    MagnetCenterPolicy.FilePriority.TOP -> Priority.TOP_PRIORITY
                }
            }
        }
        handle.prioritizeFiles(priorities)

        val playbackIndex = task.playbackFileIndex
        val playbackWanted = playbackIndex?.let { task.wantedFiles[it] }
        if (playbackIndex != null && playbackWanted != null &&
            !playbackWanted.desiredPaused && !playbackWanted.completed &&
            playbackIndex in 0 until storage.numFiles()
        ) {
            val firstPiece = storage.pieceIndexAtFile(playbackIndex)
            val lastPiece = lastPieceOfFile(handle, playbackIndex)
            if (firstPiece in 0 until info.numPieces() && lastPiece >= firstPiece) {
                runCatching { handle.setSequentialRange(firstPiece, lastPiece) }
                // 头部正文与尾部容器元数据同时保留优先级。
                prioritizeRangeLocked(
                    task = task,
                    handle = handle,
                    fileIndex = playbackIndex,
                    start = 0L,
                    length = minOf(storage.fileSize(playbackIndex), 64L * 1024L),
                )
            }
        }
    }

    /**
     * 返回所选视频在 BT 保存目录中的真实文件路径。
     */
    fun streamFile(taskKey: String, fileIndex: Int): File = nativeCall { streamFileNative(taskKey, fileIndex) }

    private fun streamFileNative(taskKey: String, fileIndex: Int): File {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val selection = task.wantedFiles[fileIndex]?.selection
            require(selection != null) { "请先选择视频文件" }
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
     * 释放某次播放会话的 Piece deadline。只在播放文件切换、播放标记清除
     * 或播放文件从 wanted set 移除时调用；不会改变普通下载文件优先级。
     */
    private fun clearPlaybackDeadlinesLocked(task: TaskState, handle: TorrentHandle?) {
        task.deadlineRequests = emptyList()
        task.lastDeadlineMap = emptyMap()
        task.lastDeadlineAppliedAtMs = 0L
        handle?.takeIf { it.isValid() }?.let { validHandle ->
            runCatching { validHandle.clearPieceDeadlines() }
                .onFailure { error ->
                    AppLog.putDebug(
                        "[磁力播放调度] 清除旧 Piece deadline 失败: ${error.localizedMessage}"
                    )
                }
        }
    }

    /**
     * 为播放器请求的字节范围设置 piece deadline。
     * 保留头/尾/当前位置三类请求并向前预取窗口，避免并发 Range 互相清优先级。
     */
    fun prioritizeRange(taskKey: String, fileIndex: Int, start: Long, length: Long) = nativeCall { prioritizeRangeNative(taskKey, fileIndex, start, length) }

    private fun prioritizeRangeNative(taskKey: String, fileIndex: Int, start: Long, length: Long) {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            require(fileIndex in task.wantedFiles) {
                "请求的不是已加入下载的视频文件"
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
    ): Boolean = nativeCall { isRangeDownloadedNative(taskKey, fileIndex, start, length) }

    private fun isRangeDownloadedNative(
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
                val wanted = task.wantedFiles[fileIndex] ?: return false
                val selection = wanted.selection
                if (!wanted.completed || start < 0L || length <= 0L ||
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

    fun fileSize(taskKey: String, fileIndex: Int): Long = nativeCall { fileSizeNative(taskKey, fileIndex) }

    private fun fileSizeNative(taskKey: String, fileIndex: Int): Long {
        synchronized(lock) {
            val task = requireTaskLocked(taskKey)
            val handle = recoverHandleLocked(task)
            val storage = handle?.torrentFile()?.files()
            if (storage != null) {
                require(fileIndex in 0 until storage.numFiles()) { "文件索引无效" }
                return storage.fileSize(fileIndex)
            }
            return cachedFileLocked(task, fileIndex)?.sizeBytes
                ?: task.wantedFiles[fileIndex]?.selection?.sizeBytes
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
                        desiredPaused = task?.desiredPaused == true ||
                            task?.wantedFiles?.get(fileIndex)?.desiredPaused == true,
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
                            applyPauseStateLocked(activeTask, handle, explicitResume = true)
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
                val currentWanted = currentTask.wantedFiles[fileIndex]
                if (currentWanted?.completed == true) {
                    // 已完成但本地 piece 缺失（缓存被外部删除等）：只清该文件完成状态
                    // 重新下载，而不是永久报错只能删任务；其他文件完成状态不受影响。
                    currentWanted.completed = false
                    currentTask.wantedUpdatedAtMs = System.currentTimeMillis()
                    recoverHandleLocked(currentTask)?.let { handle ->
                        applyFilePrioritiesLocked(currentTask, handle)
                        applyPauseStateLocked(currentTask, handle, explicitResume = true)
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
    ) = nativeCall { prioritizePlaybackPositionNative(taskKey, fileIndex, positionMs, durationMs) }

    private fun prioritizePlaybackPositionNative(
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

    fun setTaskPaused(taskKey: String, paused: Boolean) = nativeCall { setTaskPausedNative(taskKey, paused) }

    private fun setTaskPausedNative(taskKey: String, paused: Boolean) {
        synchronized(lock) {
            val task = findTaskLocked(taskKey) ?: return
            task.desiredPaused = paused
            task.desiredPausedUpdatedAtMs = System.currentTimeMillis()
            task.wantedFiles.values.forEach { it.desiredPaused = paused }
            task.wantedUpdatedAtMs = task.desiredPausedUpdatedAtMs
            if (!paused) {
                task.failedMessage = null
                backgroundHostSuspended = false
                // 只清该任务的后台挂起；调度失败时前台播放仍可继续，
                // 其他任务不因单任务恢复而被擅自唤醒。
                task.backgroundSuspended = false
                // 用户显式恢复时立即尝试找回失效 handle，不等 Job 周期同步。
                recoverHandleLocked(task, explicitResume = true, forceAttempt = true)
                    ?.let { handle ->
                        applyFilePrioritiesLocked(task, handle)
                        applyPauseStateLocked(task, handle, explicitResume = true)
                    }
            } else {
                task.handle?.takeIf { it.isValid() }?.let { handle ->
                    applyFilePrioritiesLocked(task, handle)
                    applyPauseStateLocked(task, handle)
                }
            }
        }
    }

    fun pause(taskKey: String) = setTaskPaused(taskKey, true)

    fun resume(taskKey: String) = setTaskPaused(taskKey, false)

    /** 宿主 onDestroy 在主线程调用：只入队，不同步等待 native。 */
    fun suspendAllAsync(reason: String) {
        nativeExecutor.execute { suspendAll(reason) }
    }

    fun pauseAllAsync() {
        nativeExecutor.execute { pauseAll() }
    }

    /** 暂停全部已知任务的期望状态；新任务按自己的记录状态加入，不被全局开关卡住。 */
    fun pauseAll() = nativeCall { pauseAllNative() }

    private fun pauseAllNative() {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            tasksByKey.values.forEach { task ->
                task.desiredPaused = true
                task.desiredPausedUpdatedAtMs = now
                task.wantedFiles.values.forEach { it.desiredPaused = true }
                task.wantedUpdatedAtMs = now
                task.handle?.takeIf { it.isValid() }?.let { handle ->
                    applyFilePrioritiesLocked(task, handle)
                    applyPauseStateLocked(task, handle)
                }
            }
        }
    }

    /** 恢复全部任务；已完成任务仍保持暂停以停止做种。 */
    fun resumeAll() = nativeCall { resumeAllNative() }

    private fun resumeAllNative() {
        synchronized(lock) {
            backgroundHostSuspended = false
            val now = System.currentTimeMillis()
            tasksByKey.values.forEach { task ->
                task.backgroundSuspended = false
                task.desiredPaused = false
                task.desiredPausedUpdatedAtMs = now
                task.wantedFiles.values.forEach { it.desiredPaused = false }
                task.wantedUpdatedAtMs = now
                task.failedMessage = null
                recoverHandleLocked(task, explicitResume = true, forceAttempt = true)
                    ?.let { handle ->
                        applyFilePrioritiesLocked(task, handle)
                        applyPauseStateLocked(task, handle, explicitResume = true)
                    }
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
    fun suspendAll(reason: String = "background_host_stopped") = nativeCall { suspendAllNative(reason) }

    private fun suspendAllNative(reason: String = "background_host_stopped") {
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

    /** 后台宿主重新启动后清逐任务挂起；重复周期调用不能反复绕过元数据恢复节流。 */
    override fun resumeFromSuspend() = nativeCall { resumeFromSuspendNative() }

    private fun resumeFromSuspendNative() {
        synchronized(lock) {
            val hostWasSuspended = backgroundHostSuspended
            backgroundHostSuspended = false
            tasksByKey.values.forEach { task ->
                val taskWasSuspended = hostWasSuspended || task.backgroundSuspended
                task.backgroundSuspended = false
                task.handle?.takeIf { it.isValid() }
                    ?.let { handle ->
                        // 只有从真实挂起状态恢复的首轮调用属于显式宿主恢复；
                        // Job 每 2 秒重复同步时必须走普通 10 秒元数据恢复节流。
                        applyPauseStateLocked(
                            task,
                            handle,
                            explicitResume = taskWasSuspended,
                        )
                    }
            }
        }
    }

    /**
     * 本地流租约释放后的收尾。后台宿主仍停止时重新挂起播放任务，
     * 避免播放豁免变成无宿主的无限后台下载；任务已删除时不复活。
     */
    fun onPlaybackStreamStopped(identity: MagnetStreamIdentity) = nativeCall { onPlaybackStreamStoppedNative(identity) }

    private fun onPlaybackStreamStoppedNative(identity: MagnetStreamIdentity) {
        synchronized(lock) {
            val task = findTaskLocked(identity.taskKey)
            // stop 回调可能来自旧播放器会话；仅当该文件不再是当前活跃流时
            // 才清理旧 deadline，避免同文件快速重开时误删新会话的优先请求。
            if (task != null && task.playbackFileIndex == identity.fileIndex &&
                !isActiveStreamLocked(task, identity.fileIndex)
            ) {
                clearPlaybackDeadlinesLocked(task, task.handle)
            }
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
        fileIndex: Int? = null,
    ): Boolean {
        val identity = TorrentStreamServer.activeIdentity() ?: return false
        val sameTask = identity.taskKey == task.taskKey ||
            identity.taskKey in task.parsed.identityAliases
        return sameTask && (fileIndex == null || identity.fileIndex == fileIndex)
    }

    /**
     * 把两层暂停意图（手动 desiredPaused + 系统挂起 backgroundSuspended，
     * 及完成/失败/空闲）落到 native flags，LibreTorrent 机制：
     * torrent 永不 auto-managed。活跃与暂停都先清 AUTO_MANAGED；
     * 活跃时清 UPLOAD_MODE 并 resume（清 PAUSED），暂停时 pause。
     * parse_magnet_uri 默认 flags 含 auto_managed|paused，因此每次
     * 同步/ADD_TORRENT/元数据到达都按当前 flags 校正，只在不一致时
     * 调 native，避免周期同步反复 pause/resume。
     */
    private fun applyPauseStateLocked(
        task: TaskState,
        handle: TorrentHandle,
        explicitResume: Boolean = false,
    ) {
        // 已完成任务重启后仍需先拿回元数据才能展示/播放本地文件；元数据到达后再暂停做种。
        // 全部 wanted 文件完成/暂停时才暂停整个 torrent；单文件完成只靠 IGNORE 停该文件。
        val decision = MagnetCenterPolicy.torrentMode(
            hasMetadata = task.nativeMetadataReady,
            desiredPaused = task.desiredPaused,
            allWantedPausedOrCompleted = task.wantedFiles.isNotEmpty() &&
                task.wantedFiles.values.all { it.desiredPaused || it.completed },
            completed = task.completed,
            terminalFailed = task.failedMessage != null,
            backgroundSuspended = task.backgroundSuspended,
            activeStream = isActiveStreamLocked(task),
            hasActiveWanted = task.wantedFiles.values.any {
                !it.desiredPaused && !it.completed
            },
            explicitResume = explicitResume,
        )
        task.lastAppliedPauseState = decision.shouldPause
        task.lastPauseHandle = handle
        // LibreTorrent per-torrent 默认：连接 40、上传槽 4。无限连接
        // 会让 churn peer 挤占请求队列，上传槽过多摊薄上传导致被 choke。
        runCatching {
            handle.swig().set_max_connections(40)
            handle.swig().set_max_uploads(4)
        }
        fun hasFlag(flag: torrent_flags_t): Boolean =
            runCatching { handle.getFlags().and_(flag).non_zero() }
                .getOrDefault(false)
        // 永不 auto-managed：无论活跃还是暂停都清，队列无权自动
        // pause 等待元数据任务或自动 resume 用户暂停任务。
        if (decision.clearAutoManaged && hasFlag(TorrentFlags.AUTO_MANAGED)) {
            runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
        }
        if (decision.shouldPause) {
            // 上游 doPause：清 AUTO_MANAGED 后 pause，再清
            // STOP_WHEN_READY 并保存 resume。
            if (!hasFlag(TorrentFlags.PAUSED)) {
                runCatching { handle.pause() }
                requestResumeDataLocked(task, force = true)
            }
            if (hasFlag(TorrentFlags.STOP_WHEN_READY)) {
                runCatching { handle.unsetFlags(TorrentFlags.STOP_WHEN_READY) }
            }
        } else {
            // upload mode 不发 piece/metadata 请求，连接会被主动断开
            // （NOT_INTERESTED_UPLOAD_ONLY），元数据永不到达；等待元数据
            // 与活跃下载时必须明确退出，且永不主动设置该 flag。
            // 等待元数据也必须保持普通 peer 请求模式；STOP_WHEN_READY /
            // UPLOAD_MODE 只适用于独立的临时元数据抓取，不适用于常驻任务。
            if (hasFlag(TorrentFlags.STOP_WHEN_READY)) {
                runCatching { handle.unsetFlags(TorrentFlags.STOP_WHEN_READY) }
            }
            if (decision.clearUploadMode &&
                hasFlag(TorrentFlags.UPLOAD_MODE)
            ) {
                runCatching { handle.unsetFlags(TorrentFlags.UPLOAD_MODE) }
                AppLog.putDebug(
                    "[磁力网络诊断] 已退出 upload mode：task=${task.taskKey}, " +
                        "hasMetadata=${task.nativeMetadataReady}"
                )
            }
            if (hasFlag(TorrentFlags.PAUSED) && decision.resumePaused) {
                val now = SystemClock.elapsedRealtime()
                val millisSinceLastResume = if (task.lastMetadataResumeAtMs == 0L) {
                    Long.MAX_VALUE
                } else {
                    now - task.lastMetadataResumeAtMs
                }
                // 已有元数据直接 resume；等待元数据走节流判定，
                // 显式恢复（用户/宿主恢复）不受节流限制。
                if (task.nativeMetadataReady ||
                    MagnetCenterPolicy.shouldResumeMetadata(
                        hasMetadata = false,
                        shouldPause = decision.shouldPause,
                        explicitResume = explicitResume,
                        millisSinceLastResume = millisSinceLastResume,
                    )
                ) {
                    val resumeResult = runCatching { handle.resume() }
                    if (resumeResult.isSuccess) {
                        requestResumeDataLocked(task, force = true)
                    }
                    if (!task.nativeMetadataReady) {
                        // 记录最近一次恢复尝试时间，失败也要节流，避免每 2 秒重复调用 native；
                        // 但只有 native 调用成功才报告已恢复。非 auto-managed
                        // 后无需 queuePositionTop（队列不再管理本 torrent）。
                        task.lastMetadataResumeAtMs = now
                        if (resumeResult.isSuccess) {
                            AppLog.putDebug(
                                "[磁力网络诊断] 等待元数据任务已清 PAUSED 恢复：" +
                                    "task=${task.taskKey}, explicit=${explicitResume}"
                            )
                        } else {
                            AppLog.putDebug(
                                "[磁力网络诊断] 等待元数据恢复调用失败：" +
                                    "task=${task.taskKey}, " +
                                    "error=${resumeResult.exceptionOrNull()?.localizedMessage}"
                            )
                        }
                    }
                }
            }
        }
    }

    /** 当前任务代次水位；协调器同步快照后新添加的任务不被本轮清理。 */
    override fun taskGenerationSnapshot(): Long = synchronized(lock) { nextTaskGeneration }

    /**
     * 清理 Room 中已不存在的引擎孤儿任务。
     *
     * 删除与周期同步竞态时，旧同步快照可能在 deleteResource 之后把资源
     * 重新 add 进 session；若不 prune，孤儿 torrent 会永久占连接与
     * active 槽位。只清理快照水位之前的任务，活跃流任务保留。
     */
    override fun retainTasks(allowedAliases: Set<String>, generationCutoff: Long): Int = nativeCall { retainTasksNative(allowedAliases, generationCutoff) }

    private fun retainTasksNative(allowedAliases: Set<String>, generationCutoff: Long): Int {
        var manager: SessionManager? = null
        val handles = synchronized(lock) {
            manager = sessionManager
            val orphans = tasksByKey.values.filter { task ->
                MagnetCenterPolicy.shouldPruneOrphan(
                    taskGeneration = task.generation,
                    generationCutoff = generationCutoff,
                    allowed = task.parsed.identityAliases.any { it in allowedAliases },
                    activeStream = isActiveStreamLocked(task),
                )
            }
            orphans.forEach { task ->
                AppLog.putDebug(
                    "[磁力网络诊断] 清理引擎孤儿任务：task=${task.taskKey.take(12)}, " +
                        "generation=${task.generation}, cutoff=$generationCutoff"
                )
                removeTaskLocked(task)
            }
            orphans.mapNotNull { it.handle }
        }
        handles.filter { it.isValid() }.forEach { handle ->
            runCatching { manager?.remove(handle) }
        }
        return handles.size
    }

    /** 按磁力链接或 taskKey 移除任务；迟到元数据会被未知任务检查拦截。 */
    override fun removeMagnet(magnetUriOrTaskKey: String, reason: String) = nativeCall { removeMagnetNative(magnetUriOrTaskKey, reason) }

    private fun removeMagnetNative(magnetUriOrTaskKey: String, reason: String) {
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
        if (handleToRemove != null) {
            AppLog.putDebug(
                "[磁力网络诊断] 移除 torrent：reason=$reason, " +
                    "handle=${System.identityHashCode(handleToRemove)}"
            )
        }
        handleToRemove?.takeIf { it.isValid() }?.let { handle ->
            runCatching { manager?.remove(handle) }
        }
    }

    fun remove(taskKey: String) = removeMagnet(taskKey, reason = "explicit")

    /** 移除当前会话中的全部任务，但保留会话本身。 */
    fun removeAll() = nativeCall { removeAllNative() }

    private fun removeAllNative() {
        var manager: SessionManager? = null
        val handles = synchronized(lock) {
            val current = tasksByKey.values.mapNotNull { it.handle }
            manager = sessionManager
            tasksByKey.clear()
            aliasToTaskKey.clear()
            // pending add 保留到 ADD_TORRENT alert 到达，由未知任务分支移除 orphan。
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
        // 不在删除时 abort 尚未完成的 async_add_torrent：保留 alias 去重锁，
        // 直到 ADD_TORRENT alert 到达后清理/接管，避免立即重加造成重复 native add。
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
    override suspend fun shutdown(): Unit = withContext(Dispatchers.IO) {
        // 上游 requestStop 语义：先请求全部 final resume save，等
        // SAVE_RESUME_DATA alert 落 Room 后再停 session（上限 5 秒，
        // 不无限阻塞宿主销毁）。
        nativeCall {
            synchronized(lock) {
                tasksByKey.values.forEach { requestResumeDataLocked(it, force = true) }
            }
        }
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val pending = synchronized(lock) {
                tasksByKey.values.any { it.resumeSaveInFlight }
            }
            if (!pending) break
            Thread.sleep(50L)
        }
        val manager = nativeCall {
            synchronized(lock) {
                val current = sessionManager
                alertListener?.let { current?.removeListener(it) }
                sessionManager = null
                alertListener = null
                sessionGeneration += 1L
                backgroundHostSuspended = false
                tasksByKey.clear()
                aliasToTaskKey.clear()
                sessionAdds.clear()
                current
            }
        }
        if (manager != null) nativeCall { manager.stop() }
    }
}
