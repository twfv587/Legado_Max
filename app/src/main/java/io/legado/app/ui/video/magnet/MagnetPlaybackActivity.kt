package io.legado.app.ui.video.magnet

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import io.legado.app.R
import io.legado.app.base.BaseActivity
import io.legado.app.constant.AppLog
import io.legado.app.databinding.ActivityMagnetPlaybackBinding
import io.legado.app.service.MagnetDownloadService
import io.legado.app.torrent.MagnetFileSelection
import io.legado.app.torrent.MagnetLink
import io.legado.app.torrent.ParsedMagnet
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.VideoPlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MagnetPlaybackActivity : BaseActivity<ActivityMagnetPlaybackBinding>(
    fullScreen = false,
    imageBg = false,
) {

    override val binding: ActivityMagnetPlaybackBinding by lazy {
        ActivityMagnetPlaybackBinding.inflate(layoutInflater)
    }

    private lateinit var fileAdapter: TorrentFileAdapter
    private var activeTaskKey: String? = null
    private var activeMagnetUri: String? = null
    private var activeParsed: ParsedMagnet? = null
    private var metadataTimeoutJob: Job? = null
    private var metadataDiagnosticsJob: Job? = null
    private var isPreparingPlayback: Boolean = false

    /** 请求代次：切换链接/删除/清理后，旧异步结果不得覆盖当前页面或复活任务。 */
    private var requestGeneration: Long = 0L
    private var isOperationInProgress: Boolean = false

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        binding.titleBar.title = getString(R.string.magnet_playback)
        fileAdapter = TorrentFileAdapter(::playFile)
        binding.rvFiles.layoutManager = LinearLayoutManager(this)
        binding.rvFiles.adapter = fileAdapter

        binding.btnFetch.setOnClickListener { fetchMagnet() }
        binding.btnPauseAll.setOnClickListener {
            if (isOperationInProgress) return@setOnClickListener
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    MagnetDownloadService.pauseAll(this@MagnetPlaybackActivity)
                }
                binding.tvStatus.text = getString(R.string.magnet_tasks_paused)
            }
        }
        binding.btnResumeAll.setOnClickListener {
            if (isOperationInProgress) return@setOnClickListener
            lifecycleScope.launch {
                val scheduled = withContext(Dispatchers.IO) {
                    MagnetDownloadService.resumeAll(this@MagnetPlaybackActivity)
                }
                binding.tvStatus.text = if (scheduled) {
                    getString(R.string.magnet_tasks_resumed)
                } else {
                    getString(R.string.magnet_schedule_failed)
                }
                // 恢复后若当前任务元数据已缓存，立即展示，不等新事件。
                activeTaskKey?.let { taskKey ->
                    MagnetTorrentEngine.cachedMetadata(taskKey)?.let(::showMetadata)
                }
            }
        }
        binding.btnDeleteTask.setOnClickListener { confirmDeleteCurrentTask() }
        binding.btnClearCache.setOnClickListener { confirmClearAllCache() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                MagnetTorrentEngine.events.collect(::handleEvent)
            }
        }

        val restoredMagnet = savedInstanceState?.getString(STATE_ACTIVE_MAGNET)
        if (!restoredMagnet.isNullOrBlank()) {
            binding.etMagnet.setText(restoredMagnet)
            // 旋转/重建只恢复展示，不擅自恢复用户已暂停的任务。
            binding.etMagnet.post { fetchMagnet(restoredMagnet, resumeTask = false) }
        } else {
            consumeIntent(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_ACTIVE_MAGNET, activeMagnetUri)
    }

    override fun onResume() {
        super.onResume()
        // 播放器返回后才允许再次点击播放，防 startActivity 前连点重复启动流服务。
        isPreparingPlayback = false
        // 页面不在 STARTED 时事件会丢失，回来后用缓存元数据/快照补查。
        val taskKey = activeTaskKey ?: return
        MagnetTorrentEngine.cachedMetadata(taskKey)?.let {
            showMetadata(it)
            return
        }
        val snapshot = MagnetTorrentEngine.taskSnapshot(taskKey) ?: return
        when (snapshot.phase) {
            MagnetTorrentEngine.Phase.FAILED -> {
                metadataTimeoutJob?.cancel()
                binding.progressBar.isVisible = false
                binding.btnFetch.isEnabled = true
                binding.tvStatus.text = getString(
                    R.string.magnet_error,
                    snapshot.failedMessage ?: "磁力任务失败",
                )
            }
            MagnetTorrentEngine.Phase.COMPLETED -> {
                binding.tvStatus.text = getString(R.string.magnet_task_completed)
            }
            MagnetTorrentEngine.Phase.PAUSED -> {
                binding.progressBar.isVisible = false
                binding.btnFetch.isEnabled = true
                binding.tvStatus.text = getString(R.string.magnet_tasks_paused)
            }
            else -> Unit
        }
    }

    private fun setOperationInProgress(inProgress: Boolean) {
        isOperationInProgress = inProgress
        binding.btnFetch.isEnabled = !inProgress
        binding.btnPauseAll.isEnabled = !inProgress
        binding.btnResumeAll.isEnabled = !inProgress
        binding.btnDeleteTask.isEnabled = !inProgress
        binding.btnClearCache.isEnabled = !inProgress
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val sharedText = if (intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }
        val text = intent?.dataString ?: sharedText ?: return
        val magnetStart = text.indexOf("magnet:", ignoreCase = true)
        if (magnetStart < 0) return

        val magnetUri = text.substring(magnetStart).trim()
            .takeWhile { !it.isWhitespace() }
            .trimEnd('。', '，', '；', '）', ')', '】', ']', '”', '"', '\'')
        binding.etMagnet.setText(magnetUri)
        binding.etMagnet.post { fetchMagnet(magnetUri) }
    }

    private fun fetchMagnet(value: String? = null, resumeTask: Boolean = true) {
        if (isOperationInProgress) return
        val magnetUri = (value ?: binding.etMagnet.text?.toString().orEmpty()).trim()
        val parsed = MagnetLink.parse(magnetUri)
        if (parsed == null) {
            binding.tvStatus.text = getString(R.string.magnet_invalid_link)
            return
        }
        if (!MagnetTorrentEngine.isSupportedDevice()) {
            binding.tvStatus.text = getString(R.string.magnet_unsupported_device)
            return
        }

        val generation = ++requestGeneration
        activeMagnetUri = parsed.toMagnetUri()
        activeTaskKey = parsed.taskKey
        activeParsed = parsed
        metadataTimeoutJob?.cancel()
        metadataDiagnosticsJob?.cancel()
        fileAdapter.submitList(emptyList())
        binding.btnFetch.isEnabled = false
        binding.progressBar.isVisible = true
        binding.tvStatus.text = getString(R.string.magnet_connecting)

        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    MagnetDownloadService.start(
                        this@MagnetPlaybackActivity,
                        magnetUri,
                        resumeTask = resumeTask,
                    )
                }
                // 异步期间用户可能已切换链接/删除/清理，旧结果不能覆盖当前页面。
                if (generation != requestGeneration) return@launch
                // 采纳 canonical key：纯 v2 输入命中已有 hybrid 时 record key 是 v1。
                activeTaskKey = result.record.taskKey
                activeParsed = result.record.parsed
                activeMagnetUri = result.record.magnetUri

                val cached = MagnetTorrentEngine.cachedMetadata(result.record.taskKey)
                if (cached != null) {
                    showMetadata(cached)
                    return@launch
                }
                if (result.record.paused) {
                    binding.progressBar.isVisible = false
                    binding.btnFetch.isEnabled = true
                    binding.tvStatus.text = getString(R.string.magnet_tasks_paused)
                    return@launch
                }
                if (!result.scheduled) {
                    binding.progressBar.isVisible = false
                    binding.btnFetch.isEnabled = true
                    binding.tvStatus.text = getString(R.string.magnet_schedule_failed)
                    return@launch
                }
                binding.tvStatus.text = getString(R.string.magnet_waiting_metadata)
                val waitingTaskKey = result.record.taskKey
                startMetadataDiagnostics(generation, waitingTaskKey)
                metadataTimeoutJob = lifecycleScope.launch {
                    delay(120_000L)
                    if (generation == requestGeneration &&
                        activeTaskKey == waitingTaskKey &&
                        MagnetTorrentEngine.cachedMetadata(waitingTaskKey) == null
                    ) {
                        metadataDiagnosticsJob?.cancel()
                        binding.progressBar.isVisible = false
                        binding.btnFetch.isEnabled = true
                        binding.tvStatus.text = getString(R.string.magnet_metadata_timeout)
                    }
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (generation != requestGeneration) return@launch
                binding.progressBar.isVisible = false
                binding.btnFetch.isEnabled = true
                binding.tvStatus.text = getString(
                    R.string.magnet_error,
                    error.localizedMessage ?: error.javaClass.simpleName,
                )
            }
        }
    }

    private fun isActiveEvent(event: MagnetTorrentEngine.Event): Boolean {
        if (event.taskKey == activeTaskKey) return true
        val active = activeParsed ?: return false
        val eventParsed = MagnetLink.parse(event.magnetUri) ?: return false
        return active.overlaps(eventParsed)
    }

    private fun handleEvent(event: MagnetTorrentEngine.Event) {
        // 只处理当前任务事件；其他任务的元数据/失败/完成不能覆盖本页。
        if (!isActiveEvent(event)) return
        activeTaskKey = event.taskKey
        when (event) {
            is MagnetTorrentEngine.Event.MetadataReady -> showMetadata(event)
            is MagnetTorrentEngine.Event.Failed -> {
                if (!event.recoverable) {
                    metadataTimeoutJob?.cancel()
                    metadataDiagnosticsJob?.cancel()
                    binding.progressBar.isVisible = false
                    binding.btnFetch.isEnabled = true
                }
                binding.tvStatus.text = getString(R.string.magnet_error, event.message)
            }
            is MagnetTorrentEngine.Event.Completed -> {
                binding.tvStatus.text = getString(R.string.magnet_task_completed)
            }
        }
    }

    private fun showMetadata(event: MagnetTorrentEngine.Event.MetadataReady) {
        if (!isActiveEvent(event)) return
        activeTaskKey = event.taskKey
        activeParsed = MagnetLink.parse(event.magnetUri) ?: activeParsed
        activeMagnetUri = event.magnetUri
        metadataTimeoutJob?.cancel()
        metadataDiagnosticsJob?.cancel()
        binding.progressBar.isVisible = false
        binding.btnFetch.isEnabled = true
        fileAdapter.submitList(event.files)
        val videoCount = event.files.count { it.isVideo }
        binding.tvStatus.text = if (videoCount > 0) {
            getString(R.string.magnet_metadata_ready, event.name, videoCount)
        } else {
            getString(R.string.magnet_no_video_files)
        }
    }

    /**
     * 等待元数据时每 2 秒刷新一次连接诊断，避免页面只剩转圈无法判断卡点。
     * 数值全部来自 libtorrent 当前状态；任务切换/删除后用代次拦截迟到刷新。
     */
    private fun startMetadataDiagnostics(generation: Long, taskKey: String) {
        metadataDiagnosticsJob?.cancel()
        metadataDiagnosticsJob = lifecycleScope.launch {
            while (true) {
                val diagnostics = withContext(Dispatchers.IO) {
                    MagnetTorrentEngine.diagnostics(taskKey)
                }
                if (generation != requestGeneration || activeTaskKey != taskKey) return@launch
                if (MagnetTorrentEngine.cachedMetadata(taskKey) != null) return@launch
                if (diagnostics != null) {
                    val rate = when {
                        diagnostics.downloadRateBytesPerSecond >= 1024 * 1024 ->
                            String.format(
                                Locale.getDefault(),
                                "%.1f MB/s",
                                diagnostics.downloadRateBytesPerSecond / 1024.0 / 1024.0,
                            )
                        diagnostics.downloadRateBytesPerSecond >= 1024 ->
                            String.format(
                                Locale.getDefault(),
                                "%.1f KB/s",
                                diagnostics.downloadRateBytesPerSecond / 1024.0,
                            )
                        else -> "${diagnostics.downloadRateBytesPerSecond} B/s"
                    }
                    val detail = getString(
                        R.string.magnet_waiting_metadata_diagnostics,
                        diagnostics.peers,
                        diagnostics.seeds,
                        diagnostics.knownPeers,
                        diagnostics.dhtNodes,
                        diagnostics.trackerCount,
                        rate,
                    )
                    binding.tvStatus.text = when {
                        !diagnostics.sessionStarted ->
                            getString(R.string.magnet_waiting_metadata_engine_starting, detail)
                        !diagnostics.handleValid ->
                            getString(R.string.magnet_waiting_metadata_recovering, detail)
                        else -> detail
                    }
                }
                delay(2_000L)
            }
        }
    }

    private fun confirmDeleteCurrentTask() {
        if (isOperationInProgress || isPreparingPlayback) return
        val inputParsed = MagnetLink.parse(binding.etMagnet.text?.toString())
        val taskKey = activeTaskKey ?: inputParsed?.taskKey
        val magnetUri = activeMagnetUri ?: inputParsed?.toMagnetUri()
        if (taskKey.isNullOrBlank() && magnetUri.isNullOrBlank()) {
            binding.tvStatus.text = getString(R.string.magnet_no_active_task)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.magnet_confirm_delete_title)
            .setMessage(R.string.magnet_confirm_delete_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                requestGeneration += 1L
                setOperationInProgress(true)
                binding.progressBar.isVisible = true
                lifecycleScope.launch {
                    try {
                        val scheduled = withContext(Dispatchers.IO) {
                            MagnetDownloadService.deleteTask(
                                this@MagnetPlaybackActivity,
                                taskKey ?: magnetUri.orEmpty(),
                            )
                        }
                        activeMagnetUri = null
                        activeTaskKey = null
                        activeParsed = null
                        metadataTimeoutJob?.cancel()
                        metadataDiagnosticsJob?.cancel()
                        fileAdapter.submitList(emptyList())
                        binding.tvStatus.text = if (scheduled) {
                            getString(R.string.magnet_task_deleted)
                        } else {
                            getString(R.string.magnet_schedule_failed)
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        binding.tvStatus.text = getString(
                            R.string.magnet_error,
                            error.localizedMessage ?: error.javaClass.simpleName,
                        )
                    } finally {
                        binding.progressBar.isVisible = false
                        setOperationInProgress(false)
                    }
                }
            }
            .show()
    }

    private fun confirmClearAllCache() {
        if (isOperationInProgress || isPreparingPlayback) return
        AlertDialog.Builder(this)
            .setTitle(R.string.magnet_confirm_clear_title)
            .setMessage(R.string.magnet_confirm_clear_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                requestGeneration += 1L
                setOperationInProgress(true)
                binding.progressBar.isVisible = true
                lifecycleScope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            MagnetDownloadService.clearAllAndCache(this@MagnetPlaybackActivity)
                        }
                        activeMagnetUri = null
                        activeTaskKey = null
                        activeParsed = null
                        metadataTimeoutJob?.cancel()
                        metadataDiagnosticsJob?.cancel()
                        fileAdapter.submitList(emptyList())
                        binding.tvStatus.text = if (result.cacheDeleted) {
                            getString(R.string.magnet_cache_cleared)
                        } else {
                            getString(R.string.magnet_cache_clear_failed)
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        binding.tvStatus.text = getString(
                            R.string.magnet_error,
                            error.localizedMessage ?: error.javaClass.simpleName,
                        )
                    } finally {
                        binding.progressBar.isVisible = false
                        setOperationInProgress(false)
                    }
                }
            }
            .show()
    }

    private fun playFile(file: MagnetTorrentEngine.TorrentFile) {
        if (!file.isVideo || isPreparingPlayback || isOperationInProgress) return
        val taskKey = activeTaskKey ?: return
        val generation = requestGeneration
        isPreparingPlayback = true
        AppLog.putDebug(
            "[磁力播放诊断] 用户选择文件：name=${file.name}, index=${file.index}, size=${file.sizeBytes}"
        )
        binding.progressBar.isVisible = true
        binding.tvStatus.text = getString(R.string.magnet_preparing_stream)

        lifecycleScope.launch {
            var startedPlayback = false
            try {
                val scheduled = withContext(Dispatchers.IO) {
                    // 先持久化选择，进程在播放/下载期间被杀后也能恢复该文件优先级。
                    MagnetDownloadService.persistSelection(
                        this@MagnetPlaybackActivity,
                        taskKey,
                        MagnetFileSelection(
                            fileIndex = file.index,
                            path = file.path,
                            sizeBytes = file.sizeBytes,
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    val hostScheduled = MagnetDownloadService.resumeTask(
                        this@MagnetPlaybackActivity,
                        taskKey,
                    )
                    // 调度失败不等于前台播放失败：进程内 session 仍可下载首块，
                    // 本地流租约活跃期间引擎会豁免后台宿主挂起。
                    val engineReady = MagnetDownloadService.ensurePlaybackEngine(
                        this@MagnetPlaybackActivity,
                        taskKey,
                    )
                    if (!hostScheduled) {
                        AppLog.putDebug(
                            "[磁力播放诊断] 后台调度失败，前台播放使用进程内引擎：" +
                                "engineReady=$engineReady"
                        )
                    }
                    hostScheduled && engineReady
                }
                if (generation != requestGeneration || activeTaskKey != taskKey) {
                    return@launch
                }
                if (!scheduled && MagnetTorrentEngine.cachedMetadata(taskKey) == null) {
                    binding.tvStatus.text = getString(R.string.magnet_schedule_failed)
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    MagnetTorrentEngine.selectFile(taskKey, file.index)
                }
                if (generation != requestGeneration || activeTaskKey != taskKey) {
                    return@launch
                }
                AppLog.putDebug("[磁力播放诊断] 文件优先级设置完成：index=${file.index}")
                val session = withContext(Dispatchers.IO) {
                    TorrentStreamServer.start(
                        infoHash = taskKey,
                        fileIndex = file.index,
                        fileSize = file.sizeBytes,
                        fileName = file.name,
                    )
                }
                AppLog.putDebug("[磁力播放诊断] 本地流服务已启动")
                if (generation != requestGeneration || activeTaskKey != taskKey) {
                    TorrentStreamServer.stopIfMatches(session.identity)
                    return@launch
                }
                binding.progressBar.isVisible = false
                startedPlayback = true
                startActivity(
                    Intent(this@MagnetPlaybackActivity, VideoPlayerActivity::class.java).apply {
                        putExtra("videoUrl", session.url)
                        putExtra("videoTitle", file.name)
                        putExtra(VideoPlayerActivity.EXTRA_MAGNET_STREAM_GENERATION, session.generation)
                    }
                )
                AppLog.putDebug("[磁力播放诊断] 已请求启动 VideoPlayerActivity")
            } catch (error: Throwable) {
                AppLog.putDebug("[磁力播放诊断] 启动播放流程失败", error)
                if (error is CancellationException) throw error
                binding.progressBar.isVisible = false
                binding.tvStatus.text = getString(
                    R.string.magnet_error,
                    error.localizedMessage ?: error.javaClass.simpleName,
                )
            } finally {
                // 成功启动播放器后防重标志在 onResume 复位，避免连点二次启动。
                if (!startedPlayback) isPreparingPlayback = false
                binding.progressBar.isVisible = false
            }
        }
    }

    private companion object {
        const val STATE_ACTIVE_MAGNET = "state_active_magnet"
    }
}
