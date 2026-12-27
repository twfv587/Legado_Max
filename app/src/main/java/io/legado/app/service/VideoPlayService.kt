package io.legado.app.service

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnTouchListener
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.IntentAction
import io.legado.app.constant.NotificationId
import io.legado.app.help.MediaHelp
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.glide.ImageLoader
import io.legado.app.ui.video.player.VideoPlayer
import io.legado.app.model.VideoPlay
import io.legado.app.receiver.MediaButtonReceiver
import io.legado.app.torrent.MagnetStreamIdentityParser
import io.legado.app.torrent.TorrentStreamServer
import io.legado.app.ui.video.VideoPlayerActivity
import io.legado.app.utils.activityPendingIntent
import io.legado.app.utils.broadcastPendingIntent
import io.legado.app.utils.printOnDebug
import io.legado.app.utils.servicePendingIntent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import splitties.init.appCtx
import splitties.systemservices.notificationManager
import java.util.UUID
import kotlin.math.abs

/**
 * 视频悬浮窗服务
 */
class VideoPlayService : BaseService() {
    companion object {
        @JvmStatic
        var pause = true
            private set
        private const val APP_ACTION_STOP = "Stop"
        @Volatile private var activeService: VideoPlayService? = null

        /** 将后台服务持有的播放器状态交还给重新进入前台的播放页。 */
        fun restoreToActivity(target: VideoPlayer, activityOwnerId: String? = null): Boolean {
            val service = activeService?.takeIf { it.backgroundOnly } ?: return false
            // 先从后台播放器保存最新进度与播放状态，再交给 Activity。
            VideoPlay.savePlayState(service.playerView)
            VideoPlay.clonePlayState(target)
            // 本地磁力流租约随播放器一起转回 Activity，服务销毁时不释放。
            if (service.magnetStreamLeaseHeld && !activityOwnerId.isNullOrBlank()) {
                val transferred = TorrentStreamServer.transferLease(
                    service.magnetStreamOwnerId,
                    activityOwnerId,
                    service.magnetStreamGeneration,
                )
                if (transferred) service.magnetStreamLeaseHeld = false
            }
            // 标记所有权已转移，服务销毁时不得释放正在恢复的媒体播放器。
            service.playerStateTransferred = true
            service.backgroundOnly = false
            target.post {
                runCatching {
                    target.setSurfaceToPlay()
                    target.startAfterPrepared()
                }.onFailure { error ->
                    AppLog.put("恢复前台视频画面失败", error, true)
                }
                service.stopSelf()
            }
            return true
        }
    }
    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private val mediaSessionCompat by lazy {
        MediaSessionCompat(this, "videoPlayService")
    }
    private val floatingView by lazy {
        LayoutInflater.from(this).inflate(R.layout.floating_video_player, FrameLayout(this), false)
    }
    private val playerView by lazy { floatingView.findViewById<VideoPlayer>(R.id.floatingPlayerView) }
    private var isNew = true
    @Volatile private var backgroundOnly = false
    @Volatile private var playerStateTransferred = false
    private val magnetStreamOwnerId: String = "service-${UUID.randomUUID()}"
    private var magnetStreamGeneration: Long? = null
    @Volatile private var magnetStreamLeaseHeld: Boolean = false
    private var upNotificationJob: Coroutine<*>? = null
    private var animator: SpringAnimation? = null
    private var cover: Bitmap =
        BitmapFactory.decodeResource(appCtx.resources, R.drawable.icon_read_book)
    private var upPlayProgressJob: Job? = null
    private var broadcastReceiver: BroadcastReceiver? = null
    private val activityLifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is VideoPlayerActivity && !backgroundOnly) {
                // 悬浮窗模式返回播放页时，确保 Activity 创建完成后才停止服务。
                stop()
            }
        }

        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    private fun updateViewPosition() {
        try {
            windowManager.updateViewLayout(floatingView, params)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cancelAnimator() {
        animator?.cancel()
    }

    private val layoutParamsXProperty =
        object : FloatPropertyCompat<WindowManager.LayoutParams>("x") {
            override fun getValue(layoutParams: WindowManager.LayoutParams): Float = layoutParams.x.toFloat()

            override fun setValue(layoutParams: WindowManager.LayoutParams, value: Float) {
                layoutParams.x = value.toInt()
                updateViewPosition()
            }
        }

    private fun startEdgeAnimation() {
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val viewWidth = floatingView.width
        val viewHeight = floatingView.height
        val currentX = params.x
        val endX = if (viewWidth == screenWidth) {
            0
        } else if (currentX + viewWidth / 2 > screenWidth / 2) {
            screenWidth - viewWidth - 30
        } else {
            30
        }
        val currentY = params.y
        var endY = currentY
        if (currentY < 30) {
            endY = 30
        } else if (currentY > screenHeight - viewHeight - 60) {
            endY = screenHeight - viewHeight - 60
        }
        if (endY != currentY) {
            ObjectAnimator.ofInt(currentY, endY).apply {
                duration = 200
                interpolator = DecelerateInterpolator()
                addUpdateListener { animation ->
                    params.y = animation.animatedValue as Int
                    updateViewPosition()
                }
                start()
            }
        }
        animator = SpringAnimation(params, layoutParamsXProperty, endX.toFloat()).apply {
            spring.stiffness = SpringForce.STIFFNESS_LOW // 低刚度更Q弹
            spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY // 中等阻尼
            start()
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        initMediaSession()
        initBroadcastReceiver()
        application.registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
        execute {
            ImageLoader
                .loadBitmap(this@VideoPlayService, VideoPlay.getDisplayCover())
                .submit()
                .get()
        }.onSuccess {
            if (it.width > 16 && it.height > 16) {
                cover = it
                upMediaMetadata()
                upVideoPlayNotification()
            }
        }
    }

    private fun adoptMagnetStreamLease(intent: Intent) {
        val isNewSession = intent.getBooleanExtra("isNew", true)
        val url = intent.getStringExtra("videoUrl")
            ?: VideoPlay.videoUrl.takeIf { !isNewSession }
        if (MagnetStreamIdentityParser.parse(url) == null) {
            // Service 复用播普通视频时释放旧磁力租约，避免流服务永不停止。
            if (magnetStreamLeaseHeld) {
                TorrentStreamServer.releaseLease(magnetStreamOwnerId)
                magnetStreamLeaseHeld = false
                magnetStreamGeneration = null
            }
            return
        }
        magnetStreamGeneration = intent.getLongExtra(
            VideoPlayerActivity.EXTRA_MAGNET_STREAM_GENERATION,
            0L,
        ).takeIf { it > 0L } ?: TorrentStreamServer.currentGeneration()
        val fromOwnerId = intent.getStringExtra(VideoPlayerActivity.EXTRA_MAGNET_STREAM_OWNER)
        magnetStreamLeaseHeld = if (fromOwnerId.isNullOrBlank()) {
            TorrentStreamServer.acquire(magnetStreamOwnerId, magnetStreamGeneration)
        } else {
            TorrentStreamServer.transferLease(
                fromOwnerId,
                magnetStreamOwnerId,
                magnetStreamGeneration,
            )
        }
        playerStateTransferred = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY
        intent.action?.let { action ->
            when (action) {
                IntentAction.pause -> pause()
                IntentAction.resume -> resume()
                IntentAction.prev -> VideoPlay.upDurIndex(-1, playerView)
                IntentAction.next -> VideoPlay.upDurIndex(1, playerView)
                IntentAction.stop -> stop()
            }
            return super.onStartCommand(intent, flags, startId)
        }
        backgroundOnly = intent.getBooleanExtra("backgroundOnly", false)
        adoptMagnetStreamLease(intent)
        if (!backgroundOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(this)) {
                checkFloatPermission()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        isNew = intent.getBooleanExtra("isNew", true)
        // 先完成播放器控件初始化；小窗模式必须先挂载到 WindowManager，再创建 TextureView。
        setupPlayerView()
        if (!backgroundOnly && floatingView.parent == null) {
            createFloatingWindow()
        }
        if (isNew) {
            // 停止上一次的播放并释放媒体，防止旧视频继续播放
            VideoPlay.stopLoading()
            VideoPlay.stopPlayback()
            // 重置可能残留的上一次播放状态，防止旧链接/标题泄漏到新会话
            VideoPlay.singleUrl = false
            VideoPlay.videoUrl = null
            VideoPlay.videoTitle = null
            intent.getStringExtra("videoUrl")?.let {
                VideoPlay.videoUrl = it
                VideoPlay.singleUrl = true
            }
            intent.getStringExtra("videoTitle")?.let {
                VideoPlay.videoTitle = it
            }
            val sourceKey = intent.getStringExtra("sourceKey")
            val sourceType = intent.getIntExtra("sourceType", 0)
            val bookUrl = intent.getStringExtra("bookUrl")
            val record = intent.getStringExtra("record")
            VideoPlay.inBookshelf = intent.getBooleanExtra("inBookshelf", true)
            if (!VideoPlay.initSource(sourceKey, sourceType, bookUrl, record)) {
                stopSelf()
                return START_NOT_STICKY
            }
            if (backgroundOnly) {
                playerView.setAudioOnlyToPlay()
            }
            VideoPlay.startPlay(playerView)
            VideoPlay.saveRead()
        } else {
            VideoPlay.clonePlayState(playerView)
            if (backgroundOnly) {
                // 后台只接管媒体监听与播放状态，不创建 TextureView。
                playerView.setAudioOnlyToPlay()
            } else {
                // 悬浮窗口已挂载，容器有效后才绑定视频渲染。
                playerView.setSurfaceToPlay()
            }
            playerView.startAfterPrepared()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    @SuppressLint("UnspecifiedImmutableFlag")
    private fun initMediaSession() {
        mediaSessionCompat.setFlags(
            MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS,
        )
        mediaSessionCompat.setCallback(object : MediaSessionCompat.Callback() {
            override fun onSeekTo(pos: Long) = playerView.seekTo(pos)
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onCustomAction(action: String?, extras: Bundle?) {
                action ?: return
                when (action) {
                    APP_ACTION_STOP -> stop()
                }
            }
            override fun onSkipToPrevious() {
                super.onSkipToPrevious()
                VideoPlay.upDurIndex(-1, playerView)
            }
            override fun onSkipToNext() {
                super.onSkipToNext()
                VideoPlay.upDurIndex(1, playerView)
            }
        })
        mediaSessionCompat.setMediaButtonReceiver(
            broadcastPendingIntent<MediaButtonReceiver>(Intent.ACTION_MEDIA_BUTTON),
        )
        mediaSessionCompat.isActive = true
    }

    private fun upVideoPlayNotification() {
        upNotificationJob = execute {
            try {
                val notification = createNotification()
                notificationManager.notify(NotificationId.VideoPlayService, notification.build())
            } catch (e: Exception) {
                AppLog.put("创建视频播放通知出错,${e.localizedMessage}", e, true)
            }
        }
    }

    override fun startForegroundNotification() {
        try {
            val notification = createNotification()
            startForeground(NotificationId.VideoPlayService, notification.build())
        } catch (e: Exception) {
            AppLog.put("创建视频播放通知出错,${e.localizedMessage}", e, true)
            // 创建通知出错不结束服务就会崩溃,服务必须绑定通知
            stopSelf()
        }
    }

    /**
     * 断开耳机监听
     */
    private fun initBroadcastReceiver() {
        broadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (AudioManager.ACTION_AUDIO_BECOMING_NOISY == intent.action) {
                    pause()
                }
            }
        }
        val intentFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        registerReceiver(broadcastReceiver, intentFilter)
    }

    /**
     * 暂停播放
     */
    private fun pause(fromCB: Boolean = false) {
        try {
            pause = true
            upPlayProgressJob?.cancel()
            if (!fromCB) {
                playerView.onVideoPause()
            }
            upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PAUSED)
            upVideoPlayNotification()
        } catch (e: Exception) {
            e.printOnDebug()
        }
    }

    /**
     * 恢复播放
     */
    @SuppressLint("WakelockTimeout")
    private fun resume(fromCB: Boolean = false) {
        try {
            pause = false
            if (!fromCB) {
                playerView.onVideoResume()
            }
            upPlayProgress()
            upVideoPlayNotification()
        } catch (e: Exception) {
            e.printOnDebug()
            stop()
        }
    }

    /**
     * 每隔0.5秒发送播放进度
     */
    private fun upPlayProgress() {
        upPlayProgressJob?.cancel()
        upPlayProgressJob = lifecycleScope.launch {
            while (isActive) {
                upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
                pause = false
                delay(500)
            }
        }
    }

    private fun upMediaSessionPlaybackState(state: Int) {
        mediaSessionCompat.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(MediaHelp.MEDIA_SESSION_ACTIONS)
                .setState(state, playerView.getCurrentPositionWhenPlaying(), 1f)
                .addCustomAction(
                    APP_ACTION_STOP,
                    getString(R.string.stop),
                    R.drawable.ic_stop_black_24dp,
                )
                .build(),
        )
    }

    private fun createNotification(): NotificationCompat.Builder {
        val nTitle = getString(R.string.audio_play_t) + ": $VideoPlay.videoTitle"
        val nSubtitle = getString(R.string.audio_play_s)
        val builder = NotificationCompat.Builder(this@VideoPlayService, AppConst.channelIdReadAloud)
            .setSmallIcon(R.drawable.ic_volume_up)
            .setSubText(getString(R.string.video))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(nTitle)
            .setContentText(nSubtitle)
            .setContentIntent(
                activityPendingIntent<VideoPlayerActivity>("activity"),
            )
        builder.setLargeIcon(cover)
        builder.addAction(
            R.drawable.ic_skip_previous,
            getString(R.string.previous),
            servicePendingIntent<VideoPlayService>(IntentAction.prev),
        )
        if (pause) {
            builder.addAction(
                R.drawable.ic_play_24dp,
                getString(R.string.resume),
                servicePendingIntent<VideoPlayService>(IntentAction.resume),
            )
        } else {
            builder.addAction(
                R.drawable.ic_pause_24dp,
                getString(R.string.pause),
                servicePendingIntent<VideoPlayService>(IntentAction.pause),
            )
        }
        builder.addAction(
            R.drawable.ic_skip_next,
            getString(R.string.next),
            servicePendingIntent<VideoPlayService>(IntentAction.next),
        )
        builder.addAction(
            R.drawable.ic_stop_black_24dp,
            getString(R.string.stop),
            servicePendingIntent<VideoPlayService>(IntentAction.stop),
        )
        builder.setStyle(
            androidx.media.app.NotificationCompat.MediaStyle()
                .setShowActionsInCompactView(0, 1, 2)
                .setMediaSession(mediaSessionCompat.sessionToken),
        )
        builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        return builder
    }

    @OptIn(UnstableApi::class)
    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun createFloatingWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val screenWidth = resources.displayMetrics.widthPixels
        val videoWidth = playerView.currentVideoWidth
        val videoHeight = playerView.currentVideoHeight
        val windowWidth = if (videoHeight > videoWidth * 1.2) {
            screenWidth / 2 // 竖屏时为屏幕的1/2
        } else {
            screenWidth * 3 / 4 // 默认为屏幕3/4宽
        }
        val windowHeight = if (videoWidth > 0 && videoHeight > 0) (windowWidth * videoHeight / videoWidth) else (windowWidth * 9 / 16) // 默认16:9比例
        // 设置窗口参数
        params = WindowManager.LayoutParams(
            windowWidth,
            windowHeight,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            x = 30
            y = screenWidth / 10
        }
        // 仅顶部独立拖动把手负责移动窗口，视频画面不再被窗口拖动监听抢占。
        floatingView.findViewById<View>(R.id.floating_drag_handle)
            ?.setOnTouchListener(FloatingTouchListener())
        windowManager.addView(floatingView, params)
    }

    inner class FloatingTouchListener : OnTouchListener {
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var initialX = 0
        private var initialY = 0
        private var isClick = true

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isClick = true
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    cancelAnimator()
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY
                    if (abs(deltaX) > 20 || abs(deltaY) > 20) {
                        isClick = false
                        params.x = (initialX + (event.rawX - initialTouchX)).toInt()
                        params.y = (initialY + (event.rawY - initialTouchY)).toInt()
                        updateViewPosition()
                        cancelAnimator()
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (isClick) {
                        playerView.toggleFloatingControls()
                    } else {
                        startEdgeAnimation()
                    }
                }
            }
            return true
        }
    }

    private fun setupPlayerView() {
        playerView.findViewById<View>(R.id.floating_fullscreen_button)?.setOnClickListener {
            toggleFullScreen()
        }
        playerView.findViewById<View>(R.id.back)?.setOnClickListener { stop() }
        playerView.onFloatingBrightnessChanged = { brightness ->
            if (!backgroundOnly && ::params.isInitialized && ::windowManager.isInitialized) {
                params.screenBrightness = brightness
                updateViewPosition()
            }
        }
        playerView.setIsTouchWiget(true)
        playerView.setIsTouchWigetFull(true)
        playerView.isNeedOrientationUtils = false
        if (playerView.isInPlayingState) {
            upMediaMetadata()
            upPlayProgress()
        }
        playerView.setVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onPrepared(url: String?, vararg objects: Any?) {
                upMediaMetadata()
                upPlayProgress()
                upVideoPlayNotification()
                // 根据实际视频比例再次调整悬浮窗高度,来适配竖屏视频。如果是全屏切换过来的时候不会触发
                if (!backgroundOnly && ::windowManager.isInitialized) {
                    val videoWidth = playerView.currentVideoWidth
                    val videoHeight = playerView.currentVideoHeight
                    val screenWidth = resources.displayMetrics.widthPixels
                    if (videoWidth > 0 && videoHeight > 0) {
                    val parentWidth = if (videoHeight > videoWidth * 1.2) {
                        VideoPlay.isPortraitVideo = true
                        screenWidth / 2 // 竖屏时为屏幕的1/2
                    } else {
                        VideoPlay.isPortraitVideo = false
                        params.width
                    }
                    val aspectRatio = videoHeight.toFloat() / videoWidth.toFloat()
                    val height = (parentWidth * aspectRatio).toInt()
                    params.height = height
                    windowManager.updateViewLayout(floatingView, params)
                    }
                }
            }
            override fun onAutoComplete(url: String?, vararg objects: Any?) {
                if (backgroundOnly) {
                    when (VideoPlay.playMode) {
                        1 -> {
                            VideoPlay.saveRead(0)
                            VideoPlay.startPlay(playerView, startPosition = 0L, forcePlay = true)
                        }
                        2 -> {
                            VideoPlay.saveRead()
                            stop()
                        }
                        else -> if (!VideoPlay.upDurIndex(1, playerView)) stop()
                    }
                } else if (!VideoPlay.upDurIndex(1, playerView)) {
                    stop()
                }
            }
            override fun onClickStartIcon(url: String?, vararg objects: Any?) {
                resume(true)
            }
            override fun onClickResume(url: String?, vararg objects: Any?) {
                resume(true)
            }
            override fun onClickStop(url: String?, vararg objects: Any?) {
                pause(true)
            }
        })
    }

    private fun stop() {
        stopSelf()
        pause = true
    }

    private fun toggleFullScreen() {
        VideoPlay.savePlayState(playerView)
        // 播放器所有权交给新 Activity，服务销毁时只移除窗口，不释放共享媒体。
        playerStateTransferred = true
        val fullscreenIntent = Intent(this, VideoPlayerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("isNew", false)
            putExtra(VideoPlayerActivity.EXTRA_MAGNET_STREAM_OWNER, magnetStreamOwnerId)
            magnetStreamGeneration?.let {
                putExtra(VideoPlayerActivity.EXTRA_MAGNET_STREAM_GENERATION, it)
            }
        }
        try {
            startActivity(fullscreenIntent)
        } catch (error: Throwable) {
            AppLog.put("悬浮窗返回全屏失败", error, true)
            playerStateTransferred = false
            return
        }
        // 租约将在 Activity 创建/onNewIntent 时转交；服务销毁时不得再释放。
        magnetStreamLeaseHeld = false
        playerView.needDestroy = false
    }

    private fun upMediaMetadata() {
        val metadata = MediaMetadataCompat.Builder()
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ART, cover)
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, VideoPlay.videoTitle ?: "null")
            .putText(MediaMetadataCompat.METADATA_KEY_ARTIST, VideoPlay.book?.name ?: "视频播放")
            .putText(MediaMetadataCompat.METADATA_KEY_ALBUM, VideoPlay.book?.author ?: "null")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, playerView.getDuration())
            .build()
        mediaSessionCompat.setMetadata(metadata)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeService === this) activeService = null
        VideoPlay.saveRead()
        try {
            if (::windowManager.isInitialized && floatingView.parent != null) {
                windowManager.removeView(floatingView)
            }
            mediaSessionCompat.release()
            unregisterReceiver(broadcastReceiver)
            upMediaSessionPlaybackState(PlaybackStateCompat.STATE_STOPPED)
            upNotificationJob?.invokeOnCompletion {
                notificationManager.cancel(NotificationId.VideoPlayService)
            }
            application.unregisterActivityLifecycleCallbacks(activityLifecycleCallbacks)
            playerView.onFloatingBrightnessChanged = null
            if (!playerStateTransferred) {
                playerView.release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (magnetStreamLeaseHeld && !playerStateTransferred) {
            TorrentStreamServer.releaseLease(magnetStreamOwnerId)
            magnetStreamLeaseHeld = false
        }
    }
}
