/*
 * Copyright (C) 2016-2026 Yaroslav Pronin <proninyaroslav@mail.ru>
 *
 * Adapted from LibreTorrent (commit 223f12a) core session/download/settings/
 * resume/preview mechanisms for Legado_Max. LibreTorrent is free software:
 * you can redistribute it and/or modify it under the terms of the GNU General
 * Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 */
package io.legado.app.torrent

import org.libtorrent4j.SessionManager
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.swig.add_torrent_params
import org.libtorrent4j.swig.bdecode_node
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.int_vector
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.string_vector
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * LibreTorrent 核心适配层。
 *
 * 上游 TorrentSessionImpl/TorrentDownloadImpl 的关键约束在这里统一落地：
 * 1. 所有 native session/handle 调用只在单线程执行器上串行执行，alert
 *    回调只提取不可变快照后入队，绝不把 Alert/TorrentHandle 留到其他
 *    线程并发使用（真机 crash_native status=11 的主要风险面）。
 * 2. 添加 torrent 走 async_add_torrent，添加前在 add_torrent_params 上
 *    清 AUTO_MANAGED、按意图设 PAUSED/UPLOAD_MODE/STOP_WHEN_READY，
 *    不再同步 download 后靠周期同步校正默认 flags。
 * 3. SessionAdds 语义：同一 info-hash 在 pending add 期间不重复添加，
 *    ADD_TORRENT 到达才完成登记。
 * 4. resume data 用 read_resume_data/write_resume_data 原始 bencode，
 *    与上游 FastResume 一致。
 */
internal object LibreTorrentCore {

    /** 上游 SessionSettings 默认值（移动端）。 */
    object Settings {
        const val ACTIVE_DOWNLOADS = 4
        const val ACTIVE_SEEDS = 4
        const val ACTIVE_LIMIT = 6
        const val CONNECTIONS_LIMIT = 200
        const val CONNECTIONS_PER_TORRENT = 40
        const val UPLOADS_PER_TORRENT = 4
        // libtorrent 原生指数退避默认值；显式固定，避免上游默认变化导致 Tracker 重试风暴。
        const val TRACKER_BACKOFF = 250
        // 500 follows libtorrent's mobile tuning guidance; 200 was too close to
        // the 40-connection per-torrent cap and could evict useful discovery candidates.
        const val MAX_PEER_LIST_SIZE = 500
        // Paused torrents retain fewer candidates to bound idle memory.
        const val MAX_PAUSED_PEER_LIST_SIZE = 200
        // libtorrent's 500 ms default gives more responsive bandwidth scheduling than 1 s.
        const val TICK_INTERVAL_MS = 500
        const val INACTIVITY_TIMEOUT_S = 60
        const val ALERT_QUEUE_SIZE = 5_000
        const val PORT_RANGE_FIRST = 37_000
        const val PORT_RANGE_SECOND = 57_010
        const val SAVE_RESUME_INTERVAL_MS = 10_000L
        // 纯 IPv4 引导节点：避免 hostname DNS 查询阻塞 DHT bootstrap；
        // 这些地址同时作为 hostname 解析失败时的独立兜底。
        const val DHT_BOOTSTRAP_IP_NODES =
            "67.215.246.10:6881,87.98.162.88:6881,82.221.103.244:6881"
    }

    fun buildSettingsPack(listenPort: Int): SettingsPack = SettingsPack().apply {
        setEnableDht(true)
        setEnableLsd(true)
        setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), true)
        setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), true)
        setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), true)
        setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), true)
        setBoolean(settings_pack.bool_types.enable_incoming_tcp.swigValue(), true)
        setBoolean(settings_pack.bool_types.enable_outgoing_tcp.swigValue(), true)
        // 上游与 libtorrent 默认均为 true；false 时同 tier 只 announce 一个。
        setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
        setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
        alertQueueSize(Settings.ALERT_QUEUE_SIZE)
        activeDownloads(Settings.ACTIVE_DOWNLOADS)
        activeSeeds(Settings.ACTIVE_SEEDS)
        activeLimit(Settings.ACTIVE_LIMIT)
        connectionsLimit(Settings.CONNECTIONS_LIMIT)
        maxPeerlistSize(Settings.MAX_PEER_LIST_SIZE)
        swig().set_int(
            settings_pack.int_types.max_paused_peerlist_size.swigValue(),
            Settings.MAX_PAUSED_PEER_LIST_SIZE,
        )
        swig().set_int(
            settings_pack.int_types.tracker_backoff.swigValue(),
            Settings.TRACKER_BACKOFF,
        )
        inactivityTimeout(Settings.INACTIVITY_TIMEOUT_S)
        tickInterval(Settings.TICK_INTERVAL_MS)
        listenInterfaces("0.0.0.0:$listenPort,[::]:$listenPort")
        swig().set_int(
            settings_pack.int_types.max_retry_port_bind.swigValue(),
            Settings.PORT_RANGE_SECOND - Settings.PORT_RANGE_FIRST,
        )
        swig().set_str(
            settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
            Settings.DHT_BOOTSTRAP_IP_NODES,
        )
        // 上游默认校验 HTTPS tracker；公共 tracker 以 UDP 为主，不再为
        // 少数 HTTPS 公共节点放宽全局校验。
        swig().set_bool(
            settings_pack.bool_types.validate_https_trackers.swigValue(),
            true,
        )
        swig().set_bool(
            settings_pack.bool_types.enable_ip_notifier.swigValue(),
            false,
        )
        // 加密模式 ENABLED（上游默认）：入站/出站均允许明文与 RC4，
        // 不强制、不禁用，避免 peer 因握手策略被 reset。
        swig().set_int(
            settings_pack.int_types.out_enc_policy.swigValue(),
            settings_pack.enc_policy.pe_enabled.swigValue(),
        )
        swig().set_int(
            settings_pack.int_types.in_enc_policy.swigValue(),
            settings_pack.enc_policy.pe_enabled.swigValue(),
        )
    }

    /**
     * 有界单线程 native 执行器。关键任务（API 调用、metadata/resume/
     * finished/error alert）与诊断任务分开排队：诊断队列满直接丢弃，
     * 关键任务不被 Peer/Tracker 洪水饿死；API 调用同步等待结果，
     * 调用方必须在 IO/流线程，不得在主线程。
     */
    class NativeExecutor {
        // 与 libtorrent alert_queue_size 对齐，避免应用侧小队列先于 native 队列丢关键状态。
        private val criticalQueue = ArrayBlockingQueue<Runnable>(5_000)
        private val diagnosticQueue = ArrayBlockingQueue<Runnable>(128)
        @Volatile private var running = true
        private val thread = Thread({
            while (running) {
                val task = criticalQueue.poll(50, TimeUnit.MILLISECONDS)
                    ?: diagnosticQueue.poll(50, TimeUnit.MILLISECONDS)
                    ?: continue
                runCatching { task.run() }
            }
        }, "magnet-native").apply {
            isDaemon = true
            start()
        }

        fun isNativeThread(): Boolean = Thread.currentThread() === thread

        /**
         * 关键状态事件采用有界背压，不因诊断队列或瞬时队列满而静默丢弃。
         * Alert 回调只提交不可变快照；队列满时等待消费者腾出空间。
         */
        fun postCritical(task: () -> Unit): Boolean {
            val queued = Runnable { task() }
            while (running) {
                try {
                    if (criticalQueue.offer(queued, 100, TimeUnit.MILLISECONDS)) return true
                    // 关键事件优先；持续拥堵时丢弃一条尚未处理的诊断事件。
                    diagnosticQueue.poll()
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
            return false
        }

        fun postDiagnostic(task: () -> Unit): Boolean =
            diagnosticQueue.offer(Runnable { task() })

        fun <T> call(block: () -> T): T = call(30_000L, block)

        /**
         * 超时后移除尚未执行的 Future，避免调用方已放弃的 JNI 操作稍后才执行。
         * 若任务已经进入 native 调用，cancel(false) 不会中断 JNI；执行器仍保持
         * 单线程串行，调用结果被丢弃，后续操作不会并发进入 native。
         */
        fun <T> call(timeoutMs: Long, block: () -> T): T {
            require(timeoutMs > 0L) { "Native 调用超时时间必须大于 0" }
            if (isNativeThread()) return block()
            val future = FutureTask(Callable { block() })
            check(criticalQueue.offer(future)) { "磁力引擎队列已满，请稍后重试" }
            try {
                return future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (timeout: TimeoutException) {
                criticalQueue.remove(future)
                future.cancel(false)
                throw timeout
            } catch (interrupted: InterruptedException) {
                criticalQueue.remove(future)
                future.cancel(false)
                Thread.currentThread().interrupt()
                throw interrupted
            }
        }

        fun execute(block: () -> Unit) {
            if (isNativeThread()) {
                block()
            } else {
                check(criticalQueue.offer(Runnable { block() })) {
                    "磁力引擎队列已满，请稍后重试"
                }
            }
        }
    }

    /**
     * 上游 SessionAdds 的精简版：pending add 去重。
     * 同一 hash 已在 async_add_torrent 在途时，周期同步不得重复添加。
     */
    class SessionAdds {
        private val pending = mutableMapOf<String, MutableSet<String>>()

        @Synchronized
        fun tryBegin(taskKey: String, aliases: Collection<String>): Boolean {
            val keys = aliases + taskKey
            if (pending.values.any { existing -> existing.any { it in keys } }) {
                return false
            }
            pending[taskKey] = keys.toMutableSet()
            return true
        }

        @Synchronized
        fun isPending(taskKey: String): Boolean = pending.containsKey(taskKey)

        @Synchronized
        fun isPending(aliases: Collection<String>): Boolean =
            pending.values.any { existing -> existing.any { it in aliases } }

        @Synchronized
        fun complete(aliases: Collection<String>) {
            val keys = pending.entries
                .filter { (_, existing) -> existing.any { it in aliases } }
                .map { it.key }
            keys.forEach { pending.remove(it) }
        }

        @Synchronized
        fun abort(taskKey: String) {
            pending.remove(taskKey)
        }

        @Synchronized
        fun clear() = pending.clear()
    }

    enum class AddMode {
        /** 等待元数据/文件列表：保持正常 peer 握手并请求 ut_metadata，不启用 upload-only。 */
        METADATA,

        /** 有活跃 wanted：正常下载。 */
        DOWNLOAD,

        /** 用户/宿主暂停或已完成：添加后保持暂停。 */
        PAUSED,
    }

    /**
     * 构造 async_add_torrent 参数。优先 resume data（上游 restoreDownload），
     * 失败回退 magnet parse；flags 在添加前一次设对。
     */
    fun buildAddParams(
        magnetUri: String,
        saveDirectory: File,
        trackers: List<String>,
        mode: AddMode,
        resumeData: ByteArray?,
    ): add_torrent_params {
        val params = resumeData?.takeIf { it.isNotEmpty() }?.let { data ->
            runCatching { readResumeData(data) }.getOrNull()
        } ?: parseMagnet(magnetUri)
        params.setSave_path(saveDirectory.absolutePath)
        // Resume Data 可能含旧版本缓存的公共 Tracker；每次恢复都用当前
        // 已通过隐私策略过滤的 tracker 集合覆盖，空集合也必须明确清空。
        val trackerVector = string_vector()
        trackers.distinct().forEach { trackerVector.add(it) }
        params.setTrackers(trackerVector)
        // Resume Data 的旧 tiers 可能仍对应已过滤的公共 Tracker，清空后让
        // libtorrent 将当前 Tracker 列表按默认 tier 重新处理。
        params.setTracker_tiers(int_vector())
        var flags = params.getFlags()
        flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv())
        flags = flags.or_(TorrentFlags.NEED_SAVE_RESUME)
        flags = when (mode) {
            // 元数据不是 upload-only preview。UPLOAD_MODE 会让客户端发送
            // NOT_INTERESTED_UPLOAD_ONLY，Peer 随即断开，ut_metadata 永远拿不到。
            // 收到元数据后由引擎按 wanted 状态决定暂停或开始下载。
            AddMode.METADATA -> flags
                .and_(TorrentFlags.UPLOAD_MODE.inv())
                .and_(TorrentFlags.STOP_WHEN_READY.inv())
                .and_(TorrentFlags.PAUSED.inv())
            AddMode.DOWNLOAD -> flags
                .and_(TorrentFlags.UPLOAD_MODE.inv())
                .and_(TorrentFlags.STOP_WHEN_READY.inv())
                .and_(TorrentFlags.PAUSED.inv())
            AddMode.PAUSED -> flags
                .and_(TorrentFlags.UPLOAD_MODE.inv())
                .and_(TorrentFlags.STOP_WHEN_READY.inv())
                .or_(TorrentFlags.PAUSED)
        }
        params.setFlags(flags)
        return params
    }

    fun parseMagnet(magnetUri: String): add_torrent_params {
        val error = error_code()
        val params = libtorrent.parse_magnet_uri(magnetUri, error)
        check(error.value() == 0) { "磁力链接解析失败：${error.message()}" }
        return params
    }

    fun readResumeData(data: ByteArray): add_torrent_params {
        val buffer = org.libtorrent4j.Vectors.bytes2byte_vector(data)
        val node = bdecode_node()
        val error = error_code()
        val ret = bdecode_node.bdecode(buffer, node, error)
        check(ret == 0) { "resume data 解码失败：${error.message()}" }
        error.clear()
        val params = libtorrent.read_resume_data(node, error)
        check(error.value() == 0) { "resume data 读取失败：${error.message()}" }
        return params
    }

    /** 上游 serializeResumeData：STOP_WHEN_READY 快照转 PAUSED 再写。 */
    fun writeResumeData(params: add_torrent_params): ByteArray {
        val flags = params.getFlags()
        val data = if (flags.and_(TorrentFlags.STOP_WHEN_READY).non_zero()) {
            params.setFlags(
                flags.and_(TorrentFlags.STOP_WHEN_READY.inv())
                    .or_(TorrentFlags.PAUSED),
            )
            try {
                libtorrent.write_resume_data(params).bencode()
            } finally {
                params.setFlags(flags)
            }
        } else {
            libtorrent.write_resume_data(params).bencode()
        }
        return org.libtorrent4j.Vectors.byte_vector2bytes(data)
    }

    fun asyncAdd(manager: SessionManager, params: add_torrent_params) {
        manager.swig().async_add_torrent(params)
    }
}
