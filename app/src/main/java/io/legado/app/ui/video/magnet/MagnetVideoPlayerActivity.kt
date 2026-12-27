package io.legado.app.ui.video.magnet

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import io.legado.app.constant.AppLog
import io.legado.app.torrent.TorrentStreamServer
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * 磁力专用播放器。
 *
 * 不引用 VideoPlay、GSYVideoPlayer 或普通播放器 Activity 的全局状态。
 * Activity 销毁只释放本播放器的 VLC 对象，不停止 BT 下载服务和 TorrentStreamServer。
 */
class MagnetVideoPlayerActivity : AppCompatActivity(), MediaPlayer.EventListener {

    companion object {
        const val EXTRA_URL = "magnet_video_url"
        const val EXTRA_TITLE = "magnet_video_title"
        const val EXTRA_INFO_HASH = "magnet_video_info_hash"
        const val EXTRA_FILE_INDEX = "magnet_video_file_index"
        const val EXTRA_FILE_SIZE = "magnet_video_file_size"
        private const val REQUEST_SUBTITLE = 7301

        fun intent(context: Context, url: String, title: String, infoHash: String, fileIndex: Int, fileSize: Long) =
            Intent(context, MagnetVideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_INFO_HASH, infoHash)
                putExtra(EXTRA_FILE_INDEX, fileIndex)
                putExtra(EXTRA_FILE_SIZE, fileSize)
            }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private lateinit var videoLayout: VLCVideoLayout
    private lateinit var controls: FrameLayout
    private lateinit var centerPlayButton: TextView
    private lateinit var titleView: TextView
    private lateinit var playButton: TextView
    private lateinit var timeView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var statusView: TextView
    private var controlsVisible = true
    private var userSeeking = false
    private var selectedRate = 1.0f
    private var fitMode = 0
    private var wasPlayingBeforePause = false
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private var gestureStartTime = 0L
    private var gestureStartVolume = 0
    private var gestureStartBrightness = 0.5f
    private var gestureMode = 0
    private var longPressBoost = false
    private var controlsLocked = false
    private var lastTapAt = 0L

    private val progressRunnable = object : Runnable {
        override fun run() {
            val player = mediaPlayer
            if (player != null && !player.isReleased) {
                val duration = player.length.coerceAtLeast(0L)
                val position = player.time.coerceAtLeast(0L)
                if (!userSeeking && duration > 0L) {
                    seekBar.max = duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    seekBar.progress = position.coerceAtMost(seekBar.max.toLong()).toInt()
                }
                timeView.text = "${formatTime(position)} / ${formatTime(duration)}"
                playButton.text = if (player.isPlaying) "暂停" else "播放"
            }
            handler.postDelayed(this, 500L)
        }
    }

    private val hideControlsRunnable = Runnable { if (!controlsLocked) setControlsVisible(false) }
    private val singleTapRunnable = Runnable {
        lastTapAt = 0L
        if (controlsLocked) {
            controlsLocked = false
            showControlsTemporarily()
            showMessage("已解除锁定")
        } else if (controlsVisible) {
            setControlsVisible(false)
        } else {
            showControlsTemporarily()
        }
    }
    private val longPressRunnable = Runnable {
        longPressBoost = true
        mediaPlayer?.rate = 2.0f
        showMessage("长按临时 2.0×")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        if (!url.startsWith("http://127.0.0.1:")) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        AppLog.put("[磁力播放器] Activity 创建，准备初始化 LibVLC；已收到本地流地址")
        buildPlayerUi(intent.getStringExtra(EXTRA_TITLE).orEmpty())
        startPlayback(url)
    }

    private fun buildPlayerUi(title: String) {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        videoLayout = VLCVideoLayout(this)
        root.addView(videoLayout, FrameLayout.LayoutParams(-1, -1))

        controls = FrameLayout(this)
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0x99000000.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val back = actionText("‹") { finish() }
        titleView = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        top.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))
        top.addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(actionText("音轨") { showAudioTracks() })
        top.addView(actionText("字幕") { showSubtitleTracks() })
        top.addView(actionText("倍速") { showSpeedMenu() })
        top.addView(actionText("画面") { cycleFitMode() })
        top.addView(actionText("锁定") { toggleLock() })
        controls.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0x99000000.toInt())
            setPadding(dp(14), dp(8), dp(14), dp(10))
        }
        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        timeView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            text = "00:00 / 00:00"
        }
        seekBar = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = Unit
                override fun onStartTrackingTouch(bar: SeekBar?) { userSeeking = true }
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    val duration = mediaPlayer?.length ?: 0L
                    if (duration > 0L) mediaPlayer?.time = (duration * (bar?.progress ?: 0) / max(1, bar?.max ?: 1))
                    userSeeking = false
                    showControlsTemporarily()
                }
            })
        }
        progressRow.addView(timeView)
        progressRow.addView(seekBar, LinearLayout.LayoutParams(0, dp(34), 1f))
        bottom.addView(progressRow)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actionRow.addView(actionText("−10秒") { seekBy(-10_000L) })
        playButton = actionText("播放") { togglePlayback() }
        actionRow.addView(playButton, LinearLayout.LayoutParams(dp(76), dp(42)))
        actionRow.addView(actionText("+10秒") { seekBy(10_000L) })
        actionRow.addView(actionText("旋转") { toggleOrientation() })
        bottom.addView(actionRow)
        controls.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.addView(controls, FrameLayout.LayoutParams(-1, -1))

        centerPlayButton = actionText("▶") { togglePlayback() }.apply {
            textSize = 30f
            setBackgroundColor(0x66000000)
        }
        root.addView(centerPlayButton, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER))

        statusView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0x88000000.toInt())
            text = "正在连接磁力数据…"
            visibility = View.VISIBLE
        }
        root.addView(statusView, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setContentView(root)
        root.setOnTouchListener { _, event -> handleGesture(event) }
        showControlsTemporarily()
    }

    private fun startPlayback(url: String) {
        try {
            val vlc = LibVLC(applicationContext, arrayListOf("--network-caching=2500", "--file-caching=1500"))
            val player = MediaPlayer(vlc)
            libVlc = vlc
            mediaPlayer = player
            player.attachViews(videoLayout, null, false, false)
            player.setEventListener(this)
            val media = Media(vlc, Uri.parse(url))
            media.setHWDecoderEnabled(true, false)
            media.addOption(":network-caching=2500")
            media.addOption(":file-caching=1500")
            media.addOption(":http-reconnect")
            player.media = media
            media.release()
            player.play()
            AppLog.put("[磁力播放器] LibVLC 已接收本地流播放请求")
            statusView.text = "正在缓冲…"
        } catch (error: Throwable) {
            AppLog.put("[磁力播放器] LibVLC 初始化失败", error)
            statusView.text = "播放器启动失败：${error.localizedMessage ?: error.javaClass.simpleName}"
        }
        handler.post(progressRunnable)
    }

    override fun onEvent(event: MediaPlayer.Event?) {
        if (event == null) return
        runOnUiThread {
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    AppLog.put("[磁力播放器] VLC 状态：Playing")
                    centerPlayButton.visibility = View.GONE
                    statusView.visibility = View.GONE
                    playButton.text = "暂停"
                    showControlsTemporarily()
                }
                MediaPlayer.Event.Buffering -> {
                    statusView.text = "正在缓冲…"
                    statusView.visibility = View.VISIBLE
                }
                MediaPlayer.Event.Paused -> {
                    centerPlayButton.visibility = View.VISIBLE
                    playButton.text = "播放"
                }
                MediaPlayer.Event.EncounteredError -> {
                    AppLog.put("[磁力播放器] VLC 播放错误；BT 下载任务未主动停止")
                    statusView.text = "播放遇到错误，BT 任务仍会保留"
                    statusView.visibility = View.VISIBLE
                }
                MediaPlayer.Event.EndReached -> {
                    centerPlayButton.visibility = View.VISIBLE
                    statusView.text = "播放完成"
                    statusView.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun togglePlayback() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) player.pause() else player.play()
        showControlsTemporarily()
    }

    private fun seekBy(delta: Long) {
        val player = mediaPlayer ?: return
        val duration = player.length
        if (duration > 0L) player.time = (player.time + delta).coerceIn(0L, duration)
        showControlsTemporarily()
    }

    private fun showAudioTracks() {
        val tracks = mediaPlayer?.audioTracks.orEmpty()
        if (tracks.isEmpty()) {
            showMessage("当前文件没有可切换的音轨")
            return
        }
        val selected = mediaPlayer?.audioTrack ?: -1
        AlertDialog.Builder(this)
            .setTitle("选择音轨")
            .setSingleChoiceItems(tracks.map { it.name }.toTypedArray(), tracks.indexOfFirst { it.id == selected }) { dialog, which ->
                mediaPlayer?.setAudioTrack(tracks[which].id)
                dialog.dismiss()
            }
            .setNeutralButton("音频延迟") { _, _ -> showDelayPicker(audio = true) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showSubtitleTracks() {
        val tracks = mediaPlayer?.spuTracks.orEmpty()
        val labels = listOf("关闭字幕") + tracks.map { it.name }
        val selectedId = mediaPlayer?.spuTrack ?: -1
        val selectedIndex = if (selectedId < 0) 0 else (tracks.indexOfFirst { it.id == selectedId } + 1).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("字幕")
            .setSingleChoiceItems(labels.toTypedArray(), selectedIndex) { dialog, which ->
                if (which == 0) mediaPlayer?.setSpuTrack(-1)
                else tracks.getOrNull(which - 1)?.let { mediaPlayer?.setSpuTrack(it.id) }
                dialog.dismiss()
            }
            .setPositiveButton("加载外部字幕") { _, _ -> openSubtitlePicker() }
            .setNeutralButton("字幕延迟") { _, _ -> showDelayPicker(audio = false) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showDelayPicker(audio: Boolean) {
        val player = mediaPlayer ?: return
        val current = if (audio) player.audioDelay else player.spuDelay
        val deltas = longArrayOf(-500_000L, -100_000L, 0L, 100_000L, 500_000L)
        val labels = arrayOf("-500 ms", "-100 ms", "恢复默认", "+100 ms", "+500 ms")
        AlertDialog.Builder(this)
            .setTitle(if (audio) "音频延迟" else "字幕延迟")
            .setItems(labels) { _, which ->
                val value = if (which == 2) 0L else current + deltas[which]
                if (audio) player.setAudioDelay(value) else player.setSpuDelay(value)
                showMessage(if (audio) "已调整音频延迟" else "已调整字幕延迟")
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun openSubtitlePicker() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(picker, REQUEST_SUBTITLE)
    }

    @Deprecated("Use Activity Result API when this screen is refactored")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SUBTITLE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val added = mediaPlayer?.addSlave(IMedia.Slave.Type.Subtitle, uri, true) ?: false
            showMessage(if (added) "已添加外部字幕" else "外部字幕加载失败")
        }
    }

    private fun showSpeedMenu() {
        val rates = arrayOf("0.5×", "0.75×", "1.0×", "1.25×", "1.5×", "1.75×", "2.0×", "3.0×")
        val values = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)
        val selected = values.indexOfFirst { it == selectedRate }.coerceAtLeast(2)
        AlertDialog.Builder(this)
            .setTitle("播放速度")
            .setSingleChoiceItems(rates, selected) { dialog, which ->
                selectedRate = values[which]
                mediaPlayer?.rate = selectedRate
                dialog.dismiss()
                showControlsTemporarily()
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun cycleFitMode() {
        fitMode = (fitMode + 1) % 6
        val modes = listOf(
            MediaPlayer.ScaleType.SURFACE_BEST_FIT,
            MediaPlayer.ScaleType.SURFACE_FIT_SCREEN,
            MediaPlayer.ScaleType.SURFACE_FILL,
            MediaPlayer.ScaleType.SURFACE_16_9,
            MediaPlayer.ScaleType.SURFACE_4_3,
            MediaPlayer.ScaleType.SURFACE_ORIGINAL,
        )
        val labels = listOf("适应画面", "裁切铺满", "拉伸画面", "16:9", "4:3", "原始尺寸")
        mediaPlayer?.setVideoScale(modes[fitMode])
        showMessage(labels[fitMode])
    }

    private fun toggleLock() {
        controlsLocked = !controlsLocked
        if (controlsLocked) {
            setControlsVisible(false)
            showMessage("操作已锁定，点击屏幕解锁")
        } else {
            showControlsTemporarily()
            showMessage("已解除锁定")
        }
    }

    private fun toggleOrientation() {
        requestedOrientation = if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    private fun handleGesture(event: MotionEvent): Boolean {
        if (controlsLocked && event.actionMasked == MotionEvent.ACTION_MOVE) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (SystemClock.uptimeMillis() - lastTapAt < 280L) handler.removeCallbacks(singleTapRunnable)
                gestureStartX = event.x
                gestureStartY = event.y
                gestureStartTime = mediaPlayer?.time ?: 0L
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                gestureStartVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                gestureStartBrightness = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                gestureMode = 0
                longPressBoost = false
                handler.removeCallbacks(longPressRunnable)
                if (!controlsLocked) handler.postDelayed(longPressRunnable, 550L)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - gestureStartX
                val dy = event.y - gestureStartY
                if (gestureMode == 0 && (abs(dx) > dp(12) || abs(dy) > dp(12))) {
                    handler.removeCallbacks(longPressRunnable)
                    gestureMode = if (abs(dx) > abs(dy)) 1 else if (gestureStartX > videoLayout.width / 2f) 2 else 3
                }
                when (gestureMode) {
                    1 -> {
                        val duration = mediaPlayer?.length ?: 0L
                        if (duration > 0L) {
                            val target = (gestureStartTime + dx / max(1f, videoLayout.width.toFloat()) * duration).toLong().coerceIn(0L, duration)
                            statusView.text = "定位：${formatTime(target)}"
                            statusView.visibility = View.VISIBLE
                        }
                    }
                    2 -> {
                        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val value = (gestureStartVolume - dy / max(1f, videoLayout.height.toFloat()) * maxVolume).toInt().coerceIn(0, maxVolume)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                        statusView.text = "音量 ${value * 100 / max(1, maxVolume)}%"
                        statusView.visibility = View.VISIBLE
                    }
                    3 -> {
                        val value = (gestureStartBrightness - dy / max(1f, videoLayout.height.toFloat())).coerceIn(0.05f, 1f)
                        window.attributes = window.attributes.apply { screenBrightness = value }
                        statusView.text = "亮度 ${(value * 100).toInt()}%"
                        statusView.visibility = View.VISIBLE
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (gestureMode == 1) {
                    val duration = mediaPlayer?.length ?: 0L
                    if (duration > 0L) mediaPlayer?.time = (gestureStartTime + (event.x - gestureStartX) / max(1f, videoLayout.width.toFloat()) * duration).toLong().coerceIn(0L, duration)
                } else if (gestureMode == 0 && !longPressBoost) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastTapAt <= 280L) {
                        handler.removeCallbacks(singleTapRunnable)
                        lastTapAt = 0L
                        when {
                            event.x < videoLayout.width * 0.35f -> seekBy(-10_000L)
                            event.x > videoLayout.width * 0.65f -> seekBy(10_000L)
                            else -> togglePlayback()
                        }
                    } else {
                        lastTapAt = now
                        handler.postDelayed(singleTapRunnable, 280L)
                    }
                }
                if (longPressBoost) {
                    longPressBoost = false
                    mediaPlayer?.rate = selectedRate
                }
                if (gestureMode != 0) showControlsTemporarily()
                gestureMode = 0
                return true
            }
        }
        return true
    }

    private fun setControlsVisible(visible: Boolean) {
        controlsVisible = visible && !controlsLocked
        controls.visibility = if (controlsVisible) View.VISIBLE else View.GONE
    }

    private fun showControlsTemporarily() {
        setControlsVisible(true)
        handler.removeCallbacks(hideControlsRunnable)
        handler.postDelayed(hideControlsRunnable, 4_000L)
    }

    private fun showMessage(message: String) {
        statusView.text = message
        statusView.visibility = View.VISIBLE
        handler.removeCallbacks(hideControlsRunnable)
        handler.postDelayed({
            statusView.visibility = View.GONE
            if (controlsVisible) handler.postDelayed(hideControlsRunnable, 4_000L)
        }, 1_800L)
    }

    private fun actionText(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
        isClickable = true
        setOnClickListener { action() }
    }

    private fun formatTime(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0L) / 1000L)
        return if (seconds >= 3600L) {
            "%d:%02d:%02d".format(seconds / 3600L, (seconds / 60L) % 60L, seconds % 60L)
        } else {
            "%02d:%02d".format(seconds / 60L, seconds % 60L)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onPause() {
        wasPlayingBeforePause = mediaPlayer?.isPlaying == true
        mediaPlayer?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (wasPlayingBeforePause) mediaPlayer?.play()
        wasPlayingBeforePause = false
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { TorrentStreamServer.stop() }
            .onFailure { AppLog.put("[磁力播放器] 停止本地流服务失败", it) }
        val player = mediaPlayer
        val vlc = libVlc
        mediaPlayer = null
        libVlc = null
        if (player != null) {
            AppLog.put("[磁力播放器] Activity 销毁，释放 VLC 和本地流服务；保留 BT 后台任务")
            player.setEventListener(null)
            runCatching { player.detachViews() }
            Thread {
                runCatching { player.stop() }
                runCatching { player.release() }
                runCatching { vlc?.release() }
            }.start()
        } else {
            runCatching { vlc?.release() }
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

}
