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
import io.legado.app.torrent.MagnetTorrentEngine
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.service.MagnetDownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MagnetPlaybackActivity : BaseActivity<ActivityMagnetPlaybackBinding>(
    fullScreen = false,
    imageBg = false,
) {

    override val binding: ActivityMagnetPlaybackBinding by lazy {
        ActivityMagnetPlaybackBinding.inflate(layoutInflater)
    }

    private lateinit var fileAdapter: TorrentFileAdapter
    private var activeInfoHash: String? = null
    private var activeMagnetUri: String? = null
    private var metadataTimeoutJob: Job? = null

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        binding.titleBar.title = getString(R.string.magnet_playback)
        fileAdapter = TorrentFileAdapter(::playFile)
        binding.rvFiles.layoutManager = LinearLayoutManager(this)
        binding.rvFiles.adapter = fileAdapter

        binding.btnFetch.setOnClickListener { fetchMagnet() }
        binding.btnPauseAll.setOnClickListener {
            MagnetDownloadService.pauseAll(this)
            binding.tvStatus.text = "磁力任务已暂停"
            AppLog.put("[磁力任务] 用户暂停全部任务")
        }
        binding.btnResumeAll.setOnClickListener {
            MagnetDownloadService.resumeAll(this)
            binding.tvStatus.text = "磁力任务已恢复"
            AppLog.put("[磁力任务] 用户恢复全部任务")
        }
        binding.btnDeleteTask.setOnClickListener { confirmDeleteCurrentTask() }
        binding.btnClearCache.setOnClickListener { confirmClearAllCache() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                MagnetTorrentEngine.events.collect(::handleEvent)
            }
        }

        consumeIntent(intent)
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

        val magnetUri = text.substring(magnetStart).trim().takeWhile { !it.isWhitespace() }
        binding.etMagnet.setText(magnetUri)
        binding.etMagnet.post { fetchMagnet(magnetUri) }
    }

    private fun fetchMagnet(value: String? = null) {
        val magnetUri = (value ?: binding.etMagnet.text?.toString().orEmpty()).trim()
        if (!magnetUri.startsWith("magnet:?", ignoreCase = true)) {
            binding.tvStatus.text = getString(R.string.magnet_invalid_link)
            return
        }

        activeMagnetUri = magnetUri
        activeInfoHash = null
        metadataTimeoutJob?.cancel()
        fileAdapter.submitList(emptyList())
        binding.btnFetch.isEnabled = false
        binding.progressBar.isVisible = true
        binding.tvStatus.text = getString(R.string.magnet_connecting)

        lifecycleScope.launch {
            try {
                MagnetDownloadService.start(this@MagnetPlaybackActivity, magnetUri)
                binding.tvStatus.text = getString(R.string.magnet_waiting_metadata)
                metadataTimeoutJob = lifecycleScope.launch {
                    delay(120_000L)
                    if (activeInfoHash == null) {
                        binding.progressBar.isVisible = false
                        binding.btnFetch.isEnabled = true
                        binding.tvStatus.text = getString(R.string.magnet_metadata_timeout)
                    }
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                binding.progressBar.isVisible = false
                binding.btnFetch.isEnabled = true
                binding.tvStatus.text = getString(
                    R.string.magnet_error,
                    error.localizedMessage ?: error.javaClass.simpleName,
                )
            }
        }
    }

    private fun handleEvent(event: MagnetTorrentEngine.Event) {
        when (event) {
            is MagnetTorrentEngine.Event.MetadataReady -> {
                activeInfoHash = event.infoHash
                metadataTimeoutJob?.cancel()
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

            is MagnetTorrentEngine.Event.Failed -> {
                metadataTimeoutJob?.cancel()
                binding.progressBar.isVisible = false
                binding.btnFetch.isEnabled = true
                binding.tvStatus.text = getString(R.string.magnet_error, event.message)
            }
        }
    }

    private fun confirmDeleteCurrentTask() {
        val magnetUri = activeMagnetUri
        if (magnetUri.isNullOrBlank()) {
            binding.tvStatus.text = getString(R.string.magnet_no_active_task)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.magnet_confirm_delete_title)
            .setMessage(R.string.magnet_confirm_delete_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                MagnetDownloadService.deleteTask(this, magnetUri)
                if (activeInfoHash != null) TorrentStreamServer.stop()
                activeMagnetUri = null
                activeInfoHash = null
                fileAdapter.submitList(emptyList())
                binding.tvStatus.text = getString(R.string.magnet_task_deleted)
            }
            .show()
    }

    private fun confirmClearAllCache() {
        AlertDialog.Builder(this)
            .setTitle(R.string.magnet_confirm_clear_title)
            .setMessage(R.string.magnet_confirm_clear_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                binding.progressBar.isVisible = true
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            MagnetDownloadService.clearAllAndCache(this@MagnetPlaybackActivity)
                        }
                        activeMagnetUri = null
                        activeInfoHash = null
                        fileAdapter.submitList(emptyList())
                        binding.tvStatus.text = getString(R.string.magnet_cache_cleared)
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        binding.tvStatus.text = getString(
                            R.string.magnet_error,
                            error.localizedMessage ?: error.javaClass.simpleName,
                        )
                    } finally {
                        binding.progressBar.isVisible = false
                    }
                }
            }
            .show()
    }
    private fun playFile(file: MagnetTorrentEngine.TorrentFile) {
        if (!file.isVideo) return
        val infoHash = activeInfoHash ?: return
        AppLog.put("[磁力播放诊断] 用户选择文件：name=${file.name}, index=${file.index}, size=${file.sizeBytes}, hashReady=true")
        binding.progressBar.isVisible = true
        binding.tvStatus.text = getString(R.string.magnet_preparing_stream)

        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MagnetTorrentEngine.selectFile(infoHash, file.index)
                }
                AppLog.putDebug("[磁力播放诊断] 文件优先级设置完成：index=${file.index}")
                val streamUrl = withContext(Dispatchers.IO) {
                    TorrentStreamServer.start(
                        infoHash = infoHash,
                        fileIndex = file.index,
                        fileSize = file.sizeBytes,
                        fileName = file.name,
                    )
                }
                AppLog.putDebug("[磁力播放诊断] 本地流服务已启动：urlReady=${streamUrl.startsWith("http://127.0.0.1:")}")
                binding.progressBar.isVisible = false
                startActivity(
                    MagnetVideoPlayerActivity.intent(
                        context = this@MagnetPlaybackActivity,
                        url = streamUrl,
                        title = file.name,
                        infoHash = infoHash,
                        fileIndex = file.index,
                        fileSize = file.sizeBytes,
                    )
                )
                AppLog.putDebug("[磁力播放诊断] 已请求启动独立 LibVLC 播放器")
            } catch (error: Throwable) {
                AppLog.putDebug("[磁力播放诊断] 启动播放流程失败", error)
                if (error is CancellationException) throw error
                binding.progressBar.isVisible = false
                binding.tvStatus.text = getString(
                    R.string.magnet_error,
                    error.localizedMessage ?: error.javaClass.simpleName,
                )
            }
        }
    }
}
