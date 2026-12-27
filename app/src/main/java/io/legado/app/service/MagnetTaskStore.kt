package io.legado.app.service

import android.content.Context
import io.legado.app.torrent.MagnetFileSelection
import io.legado.app.torrent.MagnetLink
import io.legado.app.torrent.ParsedMagnet
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

/** 一个磁力任务的持久化记录。任务身份是 info-hash，不是完整 URI 字符串。 */
data class MagnetTaskRecord(
    val parsed: ParsedMagnet,
    val selectedFile: MagnetFileSelection? = null,
    val selectionUpdatedAtMs: Long = 0L,
    val paused: Boolean = false,
    val completed: Boolean = false,
    val updatedAtMs: Long = 0L,
) {
    val taskKey: String get() = parsed.taskKey
    val magnetUri: String get() = parsed.toMagnetUri()

    /**
     * 合并同一 torrent 的新链接信息。
     * 选择状态按 selectionUpdatedAtMs 取新者，避免旧的异步恢复覆盖用户后来的改选/取消。
     */
    fun mergeIncoming(incoming: ParsedMagnet, nowMs: Long): MagnetTaskRecord {
        val mergedParsed = parsed.merge(incoming)
        return copy(parsed = mergedParsed, updatedAtMs = nowMs)
    }
}

/**
 * 磁力任务持久化索引，供前台服务和 UIDT Job 共用。
 *
 * 旧版本只保存 URI 集合和一个全局暂停标记；首次读取时迁移为按 info-hash 去重的记录，
 * 旧的全局暂停会落到每个已有任务上，之后暂停状态按任务保存。
 */
internal object MagnetTaskStore {

    private const val PREFERENCES = "magnet_download_service"
    private const val KEY_LEGACY_MAGNETS = "magnet_uris"
    private const val KEY_LEGACY_PAUSED = "magnet_paused"
    private const val KEY_RECORDS = "magnet_task_records_v2"
    private const val KEY_INVALID_LEGACY = "magnet_invalid_legacy_uris"

    /**
     * 清理/删除后递增的进程内代次。已排队的异步添加在真正执行前核对代次与记录存在性，
     * 避免清理后旧任务被迟到的协程复活。
     */
    private val runtimeGeneration = AtomicLong(0L)

    fun currentGeneration(): Long = runtimeGeneration.get()

    @Synchronized
    fun add(
        context: Context,
        magnetUri: String,
        resumeTask: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): MagnetTaskRecord {
        val incoming = MagnetLink.parseOrThrow(magnetUri)
        val records = loadRecords(context).toMutableList()
        val index = records.indexOfFirst { it.parsed.overlaps(incoming) }
        val record = if (index >= 0) {
            records[index].mergeIncoming(incoming, nowMs).let {
                if (resumeTask) it.copy(paused = false) else it
            }.also { records[index] = it }
        } else {
            MagnetTaskRecord(
                parsed = incoming,
                paused = false,
                updatedAtMs = nowMs,
            ).also { records += it }
        }
        saveRecords(context, records)
        return record
    }

    @Synchronized
    fun getAllRecords(context: Context): List<MagnetTaskRecord> = loadRecords(context)

    @Synchronized
    fun getAll(context: Context): List<String> = loadRecords(context).map { it.magnetUri }

    @Synchronized
    fun find(context: Context, magnetUriOrTaskKey: String): MagnetTaskRecord? {
        val parsed = MagnetLink.parse(magnetUriOrTaskKey)
        val aliases = MagnetLink.aliasesForTaskKey(magnetUriOrTaskKey)
        return loadRecords(context).firstOrNull { record ->
            (parsed != null && record.parsed.overlaps(parsed)) ||
                record.parsed.identityAliases.any { it in aliases }
        }
    }

    @Synchronized
    fun remove(context: Context, magnetUriOrTaskKey: String): MagnetTaskRecord? {
        val records = loadRecords(context).toMutableList()
        val parsed = MagnetLink.parse(magnetUriOrTaskKey)
        val aliases = MagnetLink.aliasesForTaskKey(magnetUriOrTaskKey)
        val index = records.indexOfFirst { record ->
            (parsed != null && record.parsed.overlaps(parsed)) ||
                record.parsed.identityAliases.any { it in aliases }
        }
        if (index < 0) return null
        val removed = records.removeAt(index)
        runtimeGeneration.incrementAndGet()
        saveRecords(context, records)
        return removed
    }

    @Synchronized
    fun setSelectedFile(
        context: Context,
        taskKey: String,
        selection: MagnetFileSelection?,
        nowMs: Long = System.currentTimeMillis(),
    ): MagnetTaskRecord? = updateRecord(context, taskKey) { record ->
        // 只接受不早于现有选择状态的更新；迟到的旧异步回调不能覆盖改选/取消。
        if (nowMs < record.selectionUpdatedAtMs) {
            record
        } else {
            record.copy(
                selectedFile = selection,
                selectionUpdatedAtMs = nowMs,
                // 重选同一已完成文件不能把完成状态打回下载中；改选/取消才清除。
                completed = selection?.isSameFile(record.selectedFile) == true && record.completed,
                updatedAtMs = nowMs,
            )
        }
    }

    @Synchronized
    fun setTaskPaused(
        context: Context,
        taskKey: String,
        paused: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): MagnetTaskRecord? = updateRecord(context, taskKey) {
        it.copy(paused = paused, updatedAtMs = nowMs)
    }

    @Synchronized
    fun setTaskCompleted(
        context: Context,
        taskKey: String,
        completed: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): MagnetTaskRecord? = updateRecord(context, taskKey) {
        it.copy(completed = completed, updatedAtMs = nowMs)
    }

    /** 暂停全部是把每个任务的暂停状态落盘，而不是一个会卡住新任务的全局开关。 */
    @Synchronized
    fun setAllPaused(
        context: Context,
        paused: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): List<MagnetTaskRecord> {
        val current = loadRecords(context)
        if (current.isNotEmpty() && current.all { it.paused == paused }) return current
        val records = current.map {
            it.copy(paused = paused, updatedAtMs = nowMs)
        }
        saveRecords(context, records)
        return records
    }

    @Synchronized
    fun clear(context: Context) {
        runtimeGeneration.incrementAndGet()
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECORDS)
            .remove(KEY_LEGACY_MAGNETS)
            .remove(KEY_INVALID_LEGACY)
            .putBoolean(KEY_LEGACY_PAUSED, false)
            .commit()
    }

    // 兼容旧调用点的全局语义：现在等价于“全部任务暂停/恢复”。
    @Synchronized
    fun setPaused(context: Context, paused: Boolean) {
        setAllPaused(context, paused)
    }

    @Synchronized
    fun isPaused(context: Context): Boolean {
        val records = loadRecords(context)
        return records.isNotEmpty() && records.all { it.paused }
    }

    private fun updateRecord(
        context: Context,
        taskKey: String,
        transform: (MagnetTaskRecord) -> MagnetTaskRecord,
    ): MagnetTaskRecord? {
        val records = loadRecords(context).toMutableList()
        val aliases = MagnetLink.aliasesForTaskKey(taskKey)
        val index = records.indexOfFirst { record ->
            record.taskKey == taskKey || record.parsed.identityAliases.any { it in aliases }
        }
        if (index < 0) return null
        val updated = transform(records[index])
        if (updated == records[index]) return updated
        records[index] = updated
        saveRecords(context, records)
        return updated
    }

    private fun loadRecords(context: Context): List<MagnetTaskRecord> {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val encoded = preferences.getString(KEY_RECORDS, null)
        if (encoded != null) {
            return MagnetTaskRecordCodec.decode(encoded)
        }

        // 旧数据迁移：按 info-hash 合并重复 URI；无法解析的旧链接单独保留但不再调度，
        // 避免一条坏任务毒化整个 Job 循环。
        val legacyPaused = preferences.getBoolean(KEY_LEGACY_PAUSED, false)
        val legacyUris = preferences.getStringSet(KEY_LEGACY_MAGNETS, emptySet()).orEmpty()
        val migrated = mutableListOf<MagnetTaskRecord>()
        val invalid = mutableListOf<String>()
        legacyUris.forEach { uri ->
            val parsed = MagnetLink.parse(uri)
            if (parsed == null) {
                invalid += uri
                return@forEach
            }
            val index = migrated.indexOfFirst { it.parsed.overlaps(parsed) }
            if (index >= 0) {
                migrated[index] = migrated[index].mergeIncoming(parsed, System.currentTimeMillis())
            } else {
                migrated += MagnetTaskRecord(
                    parsed = parsed,
                    paused = legacyPaused,
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
        }
        preferences.edit()
            .putString(KEY_RECORDS, MagnetTaskRecordCodec.encode(migrated))
            .putStringSet(KEY_INVALID_LEGACY, invalid.toSet())
            .remove(KEY_LEGACY_MAGNETS)
            .putBoolean(KEY_LEGACY_PAUSED, false)
            .commit()
        return migrated
    }

    private fun saveRecords(context: Context, records: List<MagnetTaskRecord>) {
        // 任务数量小且选择/暂停状态需要抗进程被杀，使用同步 commit。
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, MagnetTaskRecordCodec.encode(records))
            .commit()
    }
}

/** 记录的纯文本编解码，便于单元测试；字段统一 URL 编码后以制表符分隔。 */
internal object MagnetTaskRecordCodec {

    private const val VERSION = "2"

    fun encode(records: List<MagnetTaskRecord>): String =
        records.joinToString("\n") { record ->
            val selection = record.selectedFile
            listOf(
                VERSION,
                record.parsed.v1Hash.orEmpty(),
                record.parsed.v2Hash.orEmpty(),
                encodeField(record.parsed.displayName.orEmpty()),
                record.parsed.trackers.joinToString(",") { encodeField(it) },
                selection?.fileIndex?.toString().orEmpty(),
                encodeField(selection?.path.orEmpty()),
                selection?.sizeBytes?.toString().orEmpty(),
                selection?.updatedAtMs?.toString().orEmpty(),
                record.selectionUpdatedAtMs.toString(),
                if (record.paused) "1" else "0",
                if (record.completed) "1" else "0",
                record.updatedAtMs.toString(),
                record.parsed.extraParams.joinToString(",") { (key, value) ->
                    "${encodeField(key)}=${encodeField(value)}"
                },
            ).joinToString("\t")
        }

    fun decode(encoded: String): List<MagnetTaskRecord> {
        if (encoded.isBlank()) return emptyList()
        val records = mutableListOf<MagnetTaskRecord>()
        encoded.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val fields = line.split('\t')
            if (fields.size < 13 || fields[0] != VERSION) return@forEach
            val v1Hash = fields[1].lowercase().takeIf {
                it.matches(Regex("[0-9a-f]{40}"))
            }
            val v2Hash = fields[2].lowercase().takeIf {
                it.matches(Regex("[0-9a-f]{64}"))
            }
            if (v1Hash == null && v2Hash == null) return@forEach
            val parsed = ParsedMagnet(
                v1Hash = v1Hash,
                v2Hash = v2Hash,
                displayName = decodeField(fields[3]).takeIf { it.isNotBlank() },
                trackers = fields[4].split(',')
                    .filter { it.isNotBlank() }
                    .map { decodeField(it) }
                    .filter { it.isNotBlank() },
                extraParams = fields.getOrNull(13).orEmpty().split(',')
                    .filter { it.contains('=') }
                    .map {
                        decodeField(it.substringBefore('=')) to
                            decodeField(it.substringAfter('='))
                    }
                    .filter { it.first.isNotBlank() && it.second.isNotBlank() },
            )
            val selection = fields[5].toIntOrNull()
                ?.takeIf { it >= 0 }
                ?.let { fileIndex ->
                    val path = decodeField(fields[6])
                    val sizeBytes = fields[7].toLongOrNull() ?: 0L
                    if (path.isBlank() || sizeBytes <= 0L) {
                        null
                    } else {
                        MagnetFileSelection(
                            fileIndex = fileIndex,
                            path = path,
                            sizeBytes = sizeBytes,
                            updatedAtMs = (fields[8].toLongOrNull() ?: 0L)
                                .coerceAtLeast(0L),
                        )
                    }
                }
            val record = MagnetTaskRecord(
                parsed = parsed,
                selectedFile = selection,
                selectionUpdatedAtMs = (fields[9].toLongOrNull() ?: 0L)
                    .coerceAtLeast(0L),
                paused = fields[10] == "1",
                completed = fields[11] == "1" && selection != null,
                updatedAtMs = (fields[12].toLongOrNull() ?: 0L).coerceAtLeast(0L),
            )
            val existingIndex = records.indexOfFirst { it.parsed.overlaps(parsed) }
            if (existingIndex >= 0) {
                val existing = records[existingIndex]
                val newerSelection = when {
                    record.selectionUpdatedAtMs > existing.selectionUpdatedAtMs -> record
                    else -> existing
                }
                records[existingIndex] = existing.copy(
                    parsed = existing.parsed.merge(parsed),
                    selectedFile = newerSelection.selectedFile,
                    selectionUpdatedAtMs = newerSelection.selectionUpdatedAtMs,
                    paused = if (record.updatedAtMs > existing.updatedAtMs) {
                        record.paused
                    } else {
                        existing.paused
                    },
                    completed = newerSelection.completed &&
                        newerSelection.selectedFile != null,
                    updatedAtMs = maxOf(existing.updatedAtMs, record.updatedAtMs),
                )
            } else {
                records += record
            }
        }
        return records
    }

    private fun encodeField(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun decodeField(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }
            .getOrDefault(value)
}
