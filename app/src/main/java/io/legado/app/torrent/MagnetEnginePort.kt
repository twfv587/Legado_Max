package io.legado.app.torrent

import java.io.File
import kotlinx.coroutines.flow.SharedFlow

/**
 * 磁力引擎端口（LibreTorrent 机制移植第一阶段）。
 *
 * 协调器此前直接依赖 [MagnetTorrentEngine] 单例的全部表面，引擎内部
 * 机制（auto-managed、session 设置、resume data）无法替换或单测。
 * 本接口先收拢协调器同步路径真正需要的最小表面：会话启停、任务
 * 同步（addMagnet）、元数据 nudge、缓存元数据、孤儿回收与运行时
 * 快照。播放选文件、Range 分块、暂停/删除等其余调用点暂仍直连
 * 引擎，后续阶段逐步迁移到本端口（见规划文档“LibreTorrent 机制
 * 移植”一节），避免一次性大改带来的编译与行为风险。
 *
 * 类型仍复用引擎的 Event/WantedFile/RuntimeSnapshot 数据类；待
 * resume data 与 preview 落地时再评估是否把 DTO 一并抽离。
 */
interface MagnetEnginePort {

    val events: SharedFlow<MagnetTorrentEngine.Event>

    fun isStarted(): Boolean

    fun isSupportedDevice(): Boolean

    suspend fun start()

    suspend fun shutdown()

    fun addMagnet(
        magnetUri: String,
        saveDirectory: File,
        selectedFile: MagnetFileSelection? = null,
        selectionUpdatedAtMs: Long = selectedFile?.updatedAtMs ?: 0L,
        paused: Boolean = false,
        completed: Boolean = false,
        stateUpdatedAtMs: Long = 0L,
        wantedFiles: List<MagnetTorrentEngine.WantedFile>? = null,
        playbackFileIndex: Int? = null,
        resumeData: ByteArray? = null,
    ): String

    fun resumeAndNudgeMetadata(taskKey: String)

    fun resumeFromSuspend()

    fun cachedMetadata(magnetUriOrTaskKey: String): MagnetTorrentEngine.Event.MetadataReady?

    fun restoreCachedMetadata(
        taskKey: String,
        name: String?,
        files: List<MagnetTorrentEngine.TorrentFile>,
    ): Boolean

    fun hasNativeMetadata(taskKey: String): Boolean

    fun taskGenerationSnapshot(): Long

    fun retainTasks(allowedAliases: Set<String>, generationCutoff: Long): Int

    fun runtimeSnapshots(): List<MagnetTorrentEngine.RuntimeSnapshot>

    fun setPublicTrackers(taskKey: String, enabled: Boolean)

    fun requestResumeData(taskKey: String, force: Boolean = false)

    fun removeMagnet(magnetUriOrTaskKey: String, reason: String = "explicit")
}
