package io.legado.app.ui.video.player

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.appcompat.widget.SwitchCompat
import com.shuyu.gsyvideoplayer.listener.LockClickListener
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer
import io.legado.app.R
import io.legado.app.lib.theme.accentColor
import io.legado.app.model.VideoPlay
import io.legado.app.ui.video.config.SettingsDialog
import io.legado.app.ui.video.VideoPlayerActivity
import io.legado.app.utils.showDialogFragment
import master.flame.danmaku.controller.DrawHandler
import master.flame.danmaku.danmaku.loader.android.DanmakuLoaderFactory
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.IDisplayer
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.model.android.SpannedCacheStuffer
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.ui.widget.DanmakuView
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class VideoPlayer : StandardGSYVideoPlayer {
    constructor(context: Context?, fullFlag: Boolean?) : super(context, fullFlag) // 必须的,全屏时依靠这个构建知道获取全屏布局
    constructor(context: Context?) : super(context)
    constructor(context: Context?, attrs: AttributeSet?) : super(context, attrs)

    companion object {
        /** 画面比例：跟随视频原始比例 */
        const val ASPECT_AUTO = 0

        /** 画面比例：强制 16:9 */
        const val ASPECT_16_9 = 1

        /** 画面比例：强制 4:3 */
        const val ASPECT_4_3 = 2

        /** 画面比例：铺满容器（裁剪超出的部分） */
        const val ASPECT_FILL = 3

        private const val MIN_VIDEO_SCALE = 0.5f
        private const val MAX_VIDEO_SCALE = 3f

        /** 双击画面中间多大范围算"中央"，其余区域保持快退/快进 */
        private const val DOUBLE_TAP_CENTER_RATIO = 1f / 3f
    }

    private var episodeList: TextView? = null
    private var playbackSpeed: ImageView? = null
    private var playSpeed: Float = 1.0f

    /** 当前常规播放倍速，供详情区显示。 */
    fun currentSpeedLabel(): String = if (playSpeed == 1.0f) "1.0X" else "${playSpeed}X"
    private var btnNext: ImageView? = null
    private var btnPrev: ImageView? = null
    private var btnSettings: ImageView? = null
    private var tipView: TextView? = null
    private var centerPlayButton: ImageView? = null
    private var isChanging = false
    private var isLongPressSpeed = false
    private var autoRetryCount = 0
    private var autoRetryRunnable: Runnable? = null
    // 重试计时不能挂在 View 上：View 脱离窗口（全屏/悬浮窗迁移）时 postDelayed 会被
    // 压到重新挂载才执行，旧重试可能在很久之后突然触发。用主线程 Handler 计时，
    // release 时统一取消。
    private val autoRetryHandler by lazy { Handler(Looper.getMainLooper()) }
    // 本次 setUp 是否由自动重试发起；手动切集/切清晰度的 setUp 应取消待执行的旧重试并重置计数，
    // 重试自己的 setUp 不能重置，否则重试次数永远清零、无限重试。
    private var autoRetrySetupExpected = false
    private var tipHideRunnable: Runnable? = null

    private fun cancelAutoRetry(resetCount: Boolean) {
        autoRetryRunnable?.let { autoRetryHandler.removeCallbacks(it) }
        autoRetryRunnable = null
        if (resetCount) autoRetryCount = 0
    }

    // 快捷设置面板
    private var settingsPanel: View? = null
    private var rowDanmaku: View? = null
    private var switchDanmaku: SwitchCompat? = null
    private var seekVideoScale: SeekBar? = null
    private var tvVideoScale: TextView? = null
    private var ratioViews: List<Pair<Int, TextView>> = emptyList()
    private var btnResetScreen: View? = null

    // 全屏状态栏（时间/电量）
    private var tvClock: TextView? = null
    private var batteryView: VideoBatteryView? = null
    private val statusHandler by lazy { Handler(Looper.getMainLooper()) }
    private val clockFormat by lazy { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    private val statusRunnable = object : Runnable {
        override fun run() {
            updateStatusInfo()
            statusHandler.postDelayed(this, 15_000L)
        }
    }

    // 双指捏合缩放
    private var isPinching = false
    private var transformListenerView: View? = null
    private val scaleGestureDetector by lazy {
        ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                setVideoScale(VideoPlay.videoScale * detector.scaleFactor, fromPinch = true)
                return true
            }
        })
    }

    private var mParser: BaseDanmakuParser? = null // 解析器对象
    private var mDanmakuView: DanmakuView? = null // 弹幕view
    private var mDanmakuContext: DanmakuContext? = null
    var mToggleDanmaku: TextView? = null // 弹幕开关
    private var mDanmakuStartSeekPosition: Long = -1

    // 音量/亮度手势：所有数值都以 ACTION_DOWN 时的基准计算，避免重复累加。
    private val mAudioManager: AudioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var gestureStartBrightness = 0.5f
    private var floatingBrightness = 0.5f
    var onFloatingBrightnessChanged: ((Float) -> Unit)? = null
    private var lastGestureTipPercent = -1
    private var lastAppliedGestureVolume = -1
    /** 播放画面中央区域上下滑动切换目录/列表视频。 */
    var onPlaylistSwipe: ((Int, VideoPlayer) -> Unit)? = null
    private var playlistSwipeCandidate = false
    private var playlistSwipeActive = false
    private var playlistSwipeDirection = 0
    private var segmentedSeekDrawable: SegmentedCacheProgressDrawable? = null
    private var segmentedBottomDrawable: SegmentedCacheProgressDrawable? = null
    private var usingHlsProgressDrawable = false

    // 普通播放与全屏共用同一套 View 树。
    override fun getLayoutId(): Int = R.layout.video_layout_controller_full

    // Activity 生命周期内始终只有一个播放器实例。
    override fun getFullWindowPlayer(): VideoPlayer? = this.takeIf { mIfCurrentIsFullscreen }
    override fun getSmallWindowPlayer(): VideoPlayer? = null
    override fun getCurrentPlayer(): VideoPlayer = this

    fun getLockCurScreen() = mLockCurScreen

    public override fun lockTouchLogic() = super.lockTouchLogic()

    /**
     * 设置静音状态
     * 同时更新小屏和全屏播放器，确保静音立即生效
     */
    fun setMute(needMute: Boolean) {
        gsyVideoManager.setNeedMute(needMute)
    }

    override fun init(context: Context) {
        super.init(context)
        initView()
        post {
            gestureDetector = GestureDetector(
                getContext().applicationContext,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        // 全屏画面中央双击：暂停/播放；两侧仍保持快退/快进
                        val screenWidth = width.toFloat()
                        if (e.x > screenWidth * DOUBLE_TAP_CENTER_RATIO &&
                            e.x < screenWidth * (1 - DOUBLE_TAP_CENTER_RATIO)
                        ) {
                            togglePlayPauseByDoubleTap()
                            return true
                        }
                        // 双击快退/快进功能
                        val seekSeconds = VideoPlay.doubleTapSeekSeconds
                        if (VideoPlay.doubleTapSeekEnabled && mHadPlay &&
                            mCurrentState == CURRENT_STATE_PLAYING && seekSeconds > 0
                        ) {
                            val currentPosition = getCurrentPositionWhenPlaying().coerceAtLeast(0L)
                            if (e.x < screenWidth / 2) {
                                // 左侧双击，快退
                                val newPosition = (currentPosition - seekSeconds * 1000L).coerceAtLeast(0L)
                                seekTo(newPosition)
                                showOverlayTip("快退${seekSeconds}秒", 1000)
                            } else {
                                // 右侧双击，快进；直播/时长未知时 duration<=0，
                                // coerceAtMost(负数) 会 seek 到负位置，直接不跳转。
                                val duration = getDuration()
                                if (duration > 0) {
                                    val newPosition = (currentPosition + seekSeconds * 1000L)
                                        .coerceAtMost(duration)
                                    seekTo(newPosition)
                                    showOverlayTip("快进${seekSeconds}秒", 1000)
                                }
                            }
                        } else {
                            touchDoubleUp(e)
                        }
                        return super.onDoubleTap(e)
                    }

                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                        if (!mChangePosition && !mChangeVolume && !mBrightness && mCurrentState != CURRENT_STATE_ERROR
                        ) {
                            onClickUiToggle(e)
                        }
                        return super.onSingleTapConfirmed(e)
                    }

                    override fun onLongPress(e: MotionEvent) {
                        if (mCurrentState == CURRENT_STATE_PLAYING) {
                            val speed = VideoPlay.longPressSpeed / 10.0f
                            setVideoSpeed(speed)
                            showOverlayTip("${speed}倍速播放中")
                            isLongPressSpeed = true
                        }
                        super.onLongPress(e)
                    }
                },
            )
            mLockClickListener = LockClickListener { view, lock ->
                VideoPlay.lockCurScreen = lock
            }
        }
    }
    protected override fun touchSurfaceDown(x: Float, y: Float) {
        super.touchSurfaceDown(x, y)
        val centerStart = width * 0.32f
        val centerEnd = width * 0.68f
        playlistSwipeCandidate = onPlaylistSwipe != null && x in centerStart..centerEnd
        playlistSwipeActive = false
        playlistSwipeDirection = 0
        gestureStartBrightness = readWindowBrightness()
        lastGestureTipPercent = -1
        lastAppliedGestureVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun readWindowBrightness(): Float {
        val activity = CommonUtil.scanForActivity(context) ?: return 0.5f
        val windowBrightness = activity.window.attributes.screenBrightness
        if (windowBrightness >= 0f) return windowBrightness.coerceIn(0.01f, 1f)
        if (onFloatingBrightnessChanged != null) return floatingBrightness
        val systemBrightness = runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                128,
            ) / 255f
        }.getOrDefault(0.5f)
        return systemBrightness.coerceIn(0.01f, 1f)
    }

    override fun touchSurfaceUp() {
        val switchDirection = if (playlistSwipeActive) playlistSwipeDirection else 0
        playlistSwipeCandidate = false
        playlistSwipeActive = false
        playlistSwipeDirection = 0
        if (isLongPressSpeed) {
            isLongPressSpeed = false
            setVideoSpeed(playSpeed)
            showOverlayTip()
            val time = getCurrentPositionWhenPlaying()
            resolveDanmakuStart(time)
        }
        // 滑动结束后隐藏统一提示；父类只负责收尾，不再重复执行亮度/音量调节。
        if (mBrightness || mChangeVolume) {
            showOverlayTip()
        }
        lastGestureTipPercent = -1
        lastAppliedGestureVolume = -1
        super.touchSurfaceUp()
        // 切换提示只在手势期间显示；无论是否触发切换，松手后都立即清理。
        showOverlayTip()
        if (switchDirection != 0) onPlaylistSwipe?.invoke(switchDirection, this)
    }

    /**
     * 重写全屏滑动逻辑，根据配置控制亮度/音量调节
     * 左侧滑动调节亮度（需leftSlideBrightnessEnabled为true）
     * 右侧滑动调节音量（需rightSlideVolumeEnabled为true）
     */
    override fun touchSurfaceMoveFullLogic(absDeltaX: Float, absDeltaY: Float) {
        // 长按倍速期间锁定所有滑动手势。
        if (isLongPressSpeed) return
        // 中央区域的明显纵向滑动保留给列表/目录切换；左右两侧仍执行亮度/音量手势。
        if (playlistSwipeActive) return
        if (playlistSwipeCandidate &&
            absDeltaY > mThreshold &&
            absDeltaY > absDeltaX * 1.2f
        ) {
            playlistSwipeActive = true
            mChangePosition = false
            mChangeVolume = false
            mBrightness = false
            mShowVKey = false
            cancelProgressTimer()
            return
        }
        val hostActivity = CommonUtil.scanForActivity(context) as? Activity
        val isLandscape = hostActivity?.let { CommonUtil.getCurrentScreenLand(it) }
            ?: (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        val curWidth = if (isLandscape) mScreenHeight else mScreenWidth

        // 灵敏度只影响横向手势门槛；纵向音量/亮度仍使用原始阈值。
        val horizontalThreshold =
            (mThreshold * VideoPlay.seekGestureSensitivity / 100f).roundToInt().coerceAtLeast(1)

        if (absDeltaX > horizontalThreshold || absDeltaY > mThreshold) {
            cancelProgressTimer()
            if (absDeltaX >= horizontalThreshold) {
                // 横向滑动：调节进度
                val screenWidth = CommonUtil.getScreenWidth(context)
                if (Math.abs(screenWidth - mDownX) > mSeekEndOffset) {
                    // 本方法每次 MOVE 都会调用，起点位置只能在手势开始时记录一次；
                    // 每帧重置 mDownPosition 会让 seek 目标随播放进度一起漂移。
                    // 已进入亮度/音量手势时也不中途切换成进度手势。
                    if (!mChangePosition && !mChangeVolume && !mBrightness) {
                        mChangePosition = true
                        mDownPosition = getCurrentPositionWhenPlaying()
                    }
                } else {
                    mShowVKey = true
                }
            } else {
                // 纵向滑动：调节亮度或音量
                val screenHeight = CommonUtil.getScreenHeight(context)
                val noEnd = Math.abs(screenHeight - mDownY) > mSeekEndOffset

                if (mFirstTouch) {
                    val isLeftSide = mDownX < curWidth * 0.5f

                    if (isLeftSide) {
                        // 左侧滑动：仅当leftSlideBrightnessEnabled=true时调节亮度
                        if (VideoPlay.leftSlideBrightnessEnabled && noEnd) {
                            mBrightness = true
                        }
                    } else {
                        // 右侧滑动：仅当rightSlideVolumeEnabled=true时调节音量
                        if (VideoPlay.rightSlideVolumeEnabled && noEnd) {
                            mChangeVolume = true
                            mGestureDownVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            lastAppliedGestureVolume = mGestureDownVolume
                        }
                    }
                    mFirstTouch = false
                }
                mShowVKey = !noEnd
            }
        }
    }

    /**
     * 重写滑动进度显示，添加亮度/音量提示
     */
    override fun touchSurfaceMove(deltaX: Float, deltaY: Float, y: Float) {
        // 长按倍速期间不识别列表切换手势。
        if (isLongPressSpeed) return
        // 中央区域上下滑动只在松手时触发一次切换，避免移动过程中重复加载视频。
        if (playlistSwipeActive) {
            // 手指回到起点附近时取消候选方向；再次越过阈值可重新选择方向。
            val direction = when {
                deltaY < -mThreshold -> 1
                deltaY > mThreshold -> -1
                else -> 0
            }
            if (direction != playlistSwipeDirection) {
                playlistSwipeDirection = direction
                showOverlayTip(
                    when (direction) {
                        1 -> "松手切换下一个视频"
                        -1 -> "松手切换上一个视频"
                        else -> "松手取消切换视频"
                    }
                )
            }
            return
        }
        if (playlistSwipeCandidate &&
            abs(deltaY) > mThreshold &&
            abs(deltaY) > abs(deltaX) * 1.2f
        ) {
            playlistSwipeActive = true
            playlistSwipeDirection = if (deltaY < 0f) 1 else -1
            mChangePosition = false
            mChangeVolume = false
            mBrightness = false
            mShowVKey = false
            cancelProgressTimer()
            showOverlayTip(
                if (playlistSwipeDirection > 0) {
                    "松手切换下一个视频"
                } else {
                    "松手切换上一个视频"
                }
            )
            return
        }
        // 纵向手势完全由子类处理，不能再调用父类的 setStreamVolume/onBrightnessSlide
        // 和默认弹窗；横向进度拖动继续沿用 GSY 原逻辑。
        if (!mBrightness && !mChangeVolume) {
            // 幅度只缩放横向 seek 时间，不改变横向手势触发门槛。
            setSeekRatio(100f / VideoPlay.seekGestureAmplitude.toFloat().coerceIn(1f, 100f))
            super.touchSurfaceMove(deltaX, deltaY, y)
            return
        }
        val percent = if (mBrightness) {
            getBrightnessPercent(deltaY).also { value ->
                if (value != lastGestureTipPercent) showOverlayTip("亮度 $value%")
            }
        } else {
            getVolumePercent(deltaY).also { value ->
                if (value != lastGestureTipPercent) showOverlayTip("音量 $value%")
            }
        }
        lastGestureTipPercent = percent
    }

    /** 根据手势起点亮度和总位移计算，避免每帧累加产生亮度漂移。 */
    private fun getBrightnessPercent(deltaY: Float): Int {
        val screenHeight = CommonUtil.getScreenHeight(context).coerceAtLeast(1)
        val brightness = (gestureStartBrightness - deltaY / screenHeight * 0.5f)
            .coerceIn(0.01f, 1f)
        val activity = CommonUtil.scanForActivity(context)
        if (activity != null) {
            val attributes = activity.window.attributes
            if (kotlin.math.abs(attributes.screenBrightness - brightness) >= 0.002f) {
                attributes.screenBrightness = brightness
                activity.window.attributes = attributes
            }
        } else {
            floatingBrightness = brightness
            onFloatingBrightnessChanged?.invoke(brightness)
        }
        return (brightness * 100).toInt()
    }

    /** 以手势起点音量计算；系统档位不变时不重复调用 setStreamVolume。 */
    private fun getVolumePercent(deltaY: Float): Int {
        val maxVolume = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (maxVolume <= 0) return 0
        val screenHeight = CommonUtil.getScreenHeight(context).coerceAtLeast(1)
        val slideRatio = -deltaY / screenHeight
        // 使用四舍五入而不是 toInt() 向零截断，避免正反方向在档位边界出现一格偏差。
        val volumeDelta = (slideRatio * maxVolume * 0.5f).roundToInt()
        val requestedVolume = (mGestureDownVolume + volumeDelta).coerceIn(0, maxVolume)
        if (requestedVolume != lastAppliedGestureVolume) {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, requestedVolume, 0)
            // 以系统实际接受的档位为准，避免提示值与系统音量不同步后产生一格跳变。
            lastAppliedGestureVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        val appliedVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return appliedVolume * 100 / maxVolume
    }

    private fun setVideoSpeed(speed: Float) {
        // 倍速来自设置项/长按配置，异常值（0、负数、NaN）传给 ExoPlayer 会抛异常或静默失效。
        if (!speed.isFinite()) return
        val safeSpeed = speed.coerceIn(0.25f, 5f)
        setSpeed(safeSpeed, true)
        val danmakuView = mDanmakuView
        if (danmakuView != null && !danmakuView.isPaused) {
            mDanmakuContext?.setScrollSpeedFactor(
                (VideoPlay.danmakuSpeed - (safeSpeed - 1f) / 6f).coerceAtLeast(0.1f)
            )
            danmakuView.invalidate()
        }
    }

    /** 跳过片尾已触发标志，防止重复触发 */
    private var skipOutroTriggered = false

    override fun onPrepared() {
        super.onPrepared()
        VideoPlay.onVideoPrepared()
        (CommonUtil.scanForActivity(context) as? VideoPlayerActivity)?.refreshVideoQualityInfo()
        cancelAutoRetry(resetCount = true)
        autoRetrySetupExpected = false
        // 新媒体准备完成时恢复用户选定的常规倍速：底层播放器实例可能已重建，
        // 不重设会出现界面显示 2X、实际 1X；同时清掉可能残留的长按倍速状态。
        isLongPressSpeed = false
        if (playSpeed != 1.0f) setVideoSpeed(playSpeed)
        // 确保切换章节后静音状态仍然生效
        // onPrepared 是播放器完全准备好之后的回调，此时 ExoPlayer 已存在，可直接设置音量
        setMute(VideoPlay.mutePlay)
        // 重置跳过片尾标志
        skipOutroTriggered = false
        // 跳过片头：仅在非续播（seekOnStart 为 0）且开启跳过片头时生效
        if (VideoPlay.skipIntroOutroEnabled &&
            VideoPlay.skipIntroSeconds > 0 &&
            seekOnStart <= 0
        ) {
            val skipMs = VideoPlay.skipIntroSeconds * 1000L
            val duration = getDuration()
            // 确保片头秒数不超过视频总时长
            if (duration > 0 && skipMs < duration) {
                seekTo(skipMs)
            }
        }
        onPrepareDanmaku(this)
        // 每次新章节准备完成后刷新全屏标题与选集名称
        updateFullscreenMetadata()
        // 渲染视图此时才测量完成，画面比例/缩放要在这之后再应用
        post {
            attachTransformLayoutListener()
            applyVideoTransform()
        }
    }

    /** 横竖屏切换/窗口尺寸变化后渲染视图大小会变，"铺满"需要重新计算倍率 */
    private fun attachTransformLayoutListener() {
        val renderView = mTextureView?.getShowView() ?: return
        // 渲染视图会在悬浮窗/全屏迁移后换新实例，按实例判断而不是一次性布尔标记，
        // 否则新视图没有监听、尺寸变化后"铺满"倍率不重算。
        if (transformListenerView === renderView) return
        transformListenerView = renderView
        renderView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyVideoTransform()
        }
    }
    private fun onPrepareDanmaku(gsyVideoPlayer: VideoPlayer) {
        val view = gsyVideoPlayer.mDanmakuView
        val par = gsyVideoPlayer.mParser
        val con = gsyVideoPlayer.mDanmakuContext
        if (view != null && !view.isPrepared && par != null) {
            view.prepare(par, con)
        }
    }

    override fun onVideoPause() {
        super.onVideoPause()
        danmakuOnPause()
        showCenterPlayButton(true)
    }
    fun danmakuOnPause() {
        if (mDanmakuView != null && mDanmakuView!!.isPrepared) {
            mDanmakuView!!.pause()
        }
    }

    override fun onVideoResume(isResume: Boolean) {
        super.onVideoResume(isResume)
        danmakuOnResume()
        showCenterPlayButton(false)
    }
    fun danmakuOnResume() {
        if (mDanmakuView != null && mDanmakuView!!.isPrepared && mDanmakuView!!.isPaused) {
            mDanmakuView!!.resume()
        }
    }

    override fun clickStartIcon() {
        super.clickStartIcon()
        if (mCurrentState == CURRENT_STATE_PLAYING) {
            danmakuOnResume()
        } else if (mCurrentState == CURRENT_STATE_PAUSE) {
            danmakuOnPause()
        }
    }

    override fun setProgressAndTime(
        progress: Long,
        secondProgress: Long,
        currentTime: Long,
        totalTime: Long,
        forceChange: Boolean,
    ) {
        super.setProgressAndTime(progress, secondProgress, currentTime, totalTime, forceChange)

        val videoManager = getGSYVideoManager()
        val exoManager = videoManager.curPlayerManager as? ExoPlayerManager
        if (exoManager?.isCurrentMediaHls() == true) {
            // HLS 使用磁盘缓存的真实分片时间区间绘制，不再把非连续缓存压成一个前缀百分比。
            updateHlsProgressDrawables(exoManager.getHlsCachedRanges(), totalTime, progress)
        } else {
            // MP4 完全保留原来的 secondaryProgress 逻辑和 Drawable。
            restoreDefaultProgressDrawables()
            // bufferedPercentage 只是播放器内存缓冲；下载器写磁盘的进度
            // （自动下载整集/手动缓存）要按磁盘连续缓存字节算，取两者较大。
            val bufferedPercent = if (videoManager.isCacheFile()) {
                100
            } else {
                maxOf(
                    videoManager.getBufferedPercentage().coerceIn(0, 100),
                    exoManager?.getDiskCachedPercentage() ?: 0,
                )
            }
            mProgressBar?.secondaryProgress = bufferedPercent
            mBottomProgressBar?.secondaryProgress = bufferedPercent
        }

        // 跳过片尾：当剩余时间小于设定秒数时，自动跳到下一集
        // setProgressAndTime 由进度定时器每秒调用，是检测播放位置的可靠回调
        if (VideoPlay.skipIntroOutroEnabled &&
            VideoPlay.skipOutroSeconds > 0 &&
            totalTime > 0 &&
            !skipOutroTriggered
        ) {
            val remainingMs = totalTime - currentTime
            val skipMs = VideoPlay.skipOutroSeconds * 1000L
            // 短视频总时长不超过片尾秒数时不能一开播就跳过整集。
            if (currentTime > 0 && totalTime > skipMs && remainingMs <= skipMs) {
                skipOutroTriggered = true
                onAutoCompletion()
            }
        }
    }

    override fun onAutoCompletion() { // 播放完成
        cancelAutoRetry(resetCount = true)
        autoRetrySetupExpected = false
        super.onAutoCompletion()
        val completionHandler = VideoPlay.onVideoCompleted
        if (completionHandler != null) {
            completionHandler.invoke(this)
        } else {
            VideoPlay.upDurIndex(1, this)
        }
    }

    override fun onCompletion() {
        super.onCompletion()
        releaseDanmaku(this)
    }
    fun releaseDanmaku(gsyVideoPlayer: VideoPlayer) {
        gsyVideoPlayer.mDanmakuView?.release()
    }

    override fun onSeekComplete() {
        super.onSeekComplete()
        // 不能用进度条百分比反推位置：进度条可能为空（NPE），且定时刷新未到时是旧位置，
        // 弹幕会 seek 到错误时间。直接用播放器当前实际位置。
        val time = getCurrentPositionWhenPlaying().coerceAtLeast(0L)
        // 如果已经初始化过的，直接seek到对于位置
        if (mHadPlay && mDanmakuView != null && mDanmakuView!!.isPrepared) {
            resolveDanmakuSeek(time)
        } else if (mHadPlay && mDanmakuView != null && !mDanmakuView!!.isPrepared) {
            // 如果没有初始化过的，记录位置等待
            mDanmakuStartSeekPosition = time
        }
    }

    fun showOverlayTip(message: String? = null, delay: Long = 0) {
        val tip = tipView ?: return
        // 先取消上一次的延迟隐藏，否则旧计时器会把刚显示的新提示提前藏掉。
        tipHideRunnable?.let { tip.removeCallbacks(it) }
        tipHideRunnable = null
        if (message == null) {
            tip.visibility = INVISIBLE
            tip.alpha = 0f
            return
        }
        tip.text = message
        tip.visibility = VISIBLE
        tip.alpha = 1f
        if (delay > 0) {
            tipHideRunnable = Runnable {
                tip.visibility = INVISIBLE
                tip.alpha = 0f
                tipHideRunnable = null
            }.also { tip.postDelayed(it, delay) }
        }
    }

    private fun updateHlsProgressDrawables(
        ranges: List<Pair<Long, Long>>,
        durationMs: Long,
        playedPercent: Long,
    ) {
        // 全屏切换会把 mBottomProgressBar 置空再恢复，恢复后的进度条仍是默认 Drawable；
        // 按实际挂载的 Drawable 判断是否需要安装，不能只看 usingHlsProgressDrawable 标记。
        val needInstall = !usingHlsProgressDrawable ||
            (mProgressBar != null && mProgressBar.progressDrawable !== segmentedSeekDrawable) ||
            (mBottomProgressBar != null &&
                mBottomProgressBar.progressDrawable !== segmentedBottomDrawable)
        if (needInstall) {
            if (segmentedSeekDrawable == null) {
                segmentedSeekDrawable = SegmentedCacheProgressDrawable(
                    context, 3f, Color.GRAY, 0xFF29B6F6.toInt(),
                    context.accentColor,
                )
            }
            if (segmentedBottomDrawable == null) {
                segmentedBottomDrawable = SegmentedCacheProgressDrawable(
                    context, 1.5f, Color.GRAY, 0xFF29B6F6.toInt(),
                    context.accentColor,
                )
            }
            val seekProgress = mProgressBar?.progress ?: 0
            val bottomProgress = mBottomProgressBar?.progress ?: 0
            mProgressBar?.progressDrawable = segmentedSeekDrawable
            mBottomProgressBar?.progressDrawable = segmentedBottomDrawable
            mProgressBar?.progress = seekProgress
            mBottomProgressBar?.progress = bottomProgress
            usingHlsProgressDrawable = true
        }
        // 使用同一次播放器回调的真实播放百分比，避免 Drawable level 与时间文本不同步。
        segmentedSeekDrawable?.setPlayedProgress(playedPercent)
        segmentedBottomDrawable?.setPlayedProgress(playedPercent)
        segmentedSeekDrawable?.setCachedRanges(ranges, durationMs)
        segmentedBottomDrawable?.setCachedRanges(ranges, durationMs)
        mProgressBar?.invalidate()
        mBottomProgressBar?.invalidate()
    }

    private fun restoreDefaultProgressDrawables() {
        // 同理：底部进度条可能在 HLS 期间被置空、切回 MP4 后才恢复，
        // 只要任一进度条还挂着分段 Drawable 就要还原。
        val seekIsSegmented = mProgressBar?.progressDrawable != null &&
            mProgressBar.progressDrawable === segmentedSeekDrawable
        val bottomIsSegmented = mBottomProgressBar?.progressDrawable != null &&
            mBottomProgressBar.progressDrawable === segmentedBottomDrawable
        if (!usingHlsProgressDrawable && !seekIsSegmented && !bottomIsSegmented) return
        val seekProgress = mProgressBar?.progress ?: 0
        val bottomProgress = mBottomProgressBar?.progress ?: 0
        mProgressBar?.progressDrawable =
            androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.video_seek_progress)
        mBottomProgressBar?.progressDrawable =
            androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.video_progress)
        mProgressBar?.progress = seekProgress
        mBottomProgressBar?.progress = bottomProgress
        usingHlsProgressDrawable = false
    }

    private fun initView() {
        isNeedLockFull = false // 右侧只保留列表按钮，不使用锁屏按钮
        playbackSpeed = null // 倍速入口已移入设置面板
        playbackSpeed?.setOnClickListener {
            if (mHadPlay && !isChanging) {
                showSpeedDialog()
            }
        }
        btnSettings = findViewById(R.id.iv_settings)
        btnSettings?.setOnClickListener {
            toggleSettingsPanel()
        }
        tipView = findViewById(R.id.tip_view)
        centerPlayButton = findViewById<ImageView>(R.id.center_play_button)?.apply {
            setOnClickListener {
                if (mCurrentState == CURRENT_STATE_PAUSE) {
                    clickStartIcon()
                    showCenterPlayButton(false)
                }
            }
        }
        // GSY 会在控制栏状态切换时重新显示内置 start 按钮；这里统一强制隐藏，
        // 播放/暂停只由画面中央的独立按钮承担。
        val bottomStartButton = findViewById<View>(R.id.start)
        bottomStartButton?.visibility = GONE
        findViewById<View>(R.id.layout_bottom)?.viewTreeObserver?.addOnGlobalLayoutListener {
            if (bottomStartButton?.visibility != GONE) bottomStartButton?.visibility = GONE
        }
        if (mIfCurrentIsFullscreen && !VideoPlay.fullBottomProgressBar) {
            mBottomProgressBar = null
        }
        // 初始化全屏快捷跳转按钮
        initQuickJumpButtons()
        // initView 是在父类构造期间调用的，此时子类自己的字段还没初始化，
        // 用到这些字段的装配（设置面板、全屏控件、画面变换）必须延后到视图挂载后
        post {
            // initView 在父类构造期间执行，其中给 tipView/centerPlayButton 等字段的赋值
            // 会被子类字段初始化器（= null）在父类构造返回后覆盖，导致提示层与中央播放
            // 按钮之后永远是 null。这里在构造完成后重新绑定这些字段（监听器已在 initView 设置）。
            tipView = findViewById(R.id.tip_view)
            centerPlayButton = findViewById(R.id.center_play_button)
            episodeList = findViewById(R.id.episode_list)
            btnNext = findViewById(R.id.next)
            btnPrev = findViewById(R.id.prev)
            btnSettings = findViewById(R.id.iv_settings)
            initSettingsPanel()
            initResetScreenButton()
            // 全屏专属控件：旋转屏幕、时间电量
            initFullscreenExtras()
            if (mIfCurrentIsFullscreen) {
                applyFullscreenBottomBarLayout()
            } else {
                applyNormalProgressTimeLayout()
            }
            applyVideoTransform()
        }
        // 切换选集
        episodeList = findViewById(R.id.episode_list)
        btnNext = findViewById(R.id.next)
        btnPrev = findViewById(R.id.prev)
        val hasEpisodes = !VideoPlay.episodes.isNullOrEmpty()
        episodeList?.apply {
            text = "目录"
            visibility = if (hasEpisodes) VISIBLE else GONE
        }
        btnNext?.visibility = if (hasEpisodes) VISIBLE else GONE
        btnPrev?.visibility = GONE
        findViewById<View>(R.id.float_window)?.apply {
            visibility = VISIBLE
            setOnClickListener {
                (CommonUtil.scanForActivity(context) as? VideoPlayerActivity)?.showVideoPlaylistDialog()
            }
        }
        findViewById<View>(R.id.episode_list_right)?.apply {
            visibility = if (hasEpisodes) VISIBLE else GONE
            setOnClickListener {
                if (mHadPlay && !isChanging) {
                    showEpisodeDialog()
                }
            }
        }

        // 右侧倍速/列表图标跟随 GSY 内置锁屏按钮的显隐状态，
        // 避免播放器自动收起控制层后，自定义图标仍悬浮在画面上。
        findViewById<View>(R.id.layout_bottom)?.let { bottomView ->
            // 全局布局回调触发很频繁，缓存目标 View 且只在状态变化时赋值，
            // 避免每次布局都 findViewById 并触发新的布局请求。
            val railView = findViewById<View>(R.id.right_control_column)
            val syncRailVisibility = {
                val target = if (mIfCurrentIsFullscreen) bottomView.visibility else GONE
                if (railView != null && railView.visibility != target) {
                    railView.visibility = target
                }
            }
            syncRailVisibility()
            bottomView.viewTreeObserver.addOnGlobalLayoutListener {
                syncRailVisibility()
            }
        }
        btnPrev?.setOnClickListener {
            VideoPlay.upDurIndex(-1, this)
        }
        episodeList?.setOnClickListener {
            if (mHadPlay && !isChanging) {
                showEpisodeDialog()
            }
        }
        btnNext?.setOnClickListener {
            VideoPlay.upDurIndex(1, this)
        }
    }

    /**
     * 更新全屏快捷跳转按钮状态（供外部在配置变更时调用）
     */
    fun updateQuickJumpButtons() {
        initQuickJumpButtons()
    }

    /**
     * 初始化全屏快捷跳转按钮
     */
    private fun initQuickJumpButtons() {
        if (!mIfCurrentIsFullscreen) return

        val quickJumpContainer = findViewById<LinearLayout>(R.id.quick_jump_container)
        val quickJumpBackA = findViewById<TextView>(R.id.quick_jump_back_a)
        val quickJumpBackB = findViewById<TextView>(R.id.quick_jump_back_b)
        val quickJumpForwardB = findViewById<TextView>(R.id.quick_jump_forward_b)
        val quickJumpForwardA = findViewById<TextView>(R.id.quick_jump_forward_a)

        if (!VideoPlay.quickJumpButtonsEnabled) {
            quickJumpContainer?.visibility = GONE
            return
        }

        val minutesA = VideoPlay.quickJumpMinutesA
        val minutesB = VideoPlay.quickJumpMinutesB

        quickJumpContainer?.visibility = VISIBLE
        quickJumpBackA?.apply {
            text = "-${minutesA}分"
            setOnClickListener { performQuickJump(-minutesA) }
        }
        quickJumpBackB?.apply {
            text = "-${minutesB}分"
            setOnClickListener { performQuickJump(-minutesB) }
        }
        quickJumpForwardB?.apply {
            text = "+${minutesB}分"
            setOnClickListener { performQuickJump(minutesB) }
        }
        quickJumpForwardA?.apply {
            text = "+${minutesA}分"
            setOnClickListener { performQuickJump(minutesA) }
        }
    }

    /**
     * 执行快捷跳转（分钟）
     */
    private fun performQuickJump(minutes: Int) {
        if (!mHadPlay) return
        val duration = getDuration()
        // 直播/时长未知时 duration 为 0 或负数，coerceIn 的区间非法会抛异常，直接不跳转
        if (duration <= 0) return
        val currentPosition = getCurrentPositionWhenPlaying()
        val jumpMs = minutes * 60 * 1000L
        val newPosition = (currentPosition + jumpMs).coerceIn(0L, duration)
        seekTo(newPosition)
        showOverlayTip("${if (minutes > 0) "+" else ""}${minutes}分", 1000)
    }

    /* ---------------- 快捷设置面板 ---------------- */

    private fun initSettingsPanel() {
        settingsPanel = findViewById(R.id.settings_panel)
        rowDanmaku = findViewById(R.id.row_danmaku)
        switchDanmaku = findViewById<SwitchCompat>(R.id.switch_danmaku)?.also { switch ->
            switch.setOnCheckedChangeListener { _, isChecked ->
                VideoPlay.danmakuShow = isChecked
                resolveDanmakuShow()
            }
        }
        tvVideoScale = findViewById(R.id.tv_scale_value)
        seekVideoScale = findViewById<SeekBar>(R.id.seek_scale)?.also { seekBar ->
            seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) setVideoScale(progress / 100f)
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}

                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        val ratioDefault = findViewById<TextView>(R.id.ratio_default)
        val ratio16v9 = findViewById<TextView>(R.id.ratio_16_9)
        val ratio4v3 = findViewById<TextView>(R.id.ratio_4_3)
        val ratioFill = findViewById<TextView>(R.id.ratio_fill)
        ratioViews = listOfNotNull(
            ratioDefault?.let { ASPECT_AUTO to it },
            ratio16v9?.let { ASPECT_16_9 to it },
            ratio4v3?.let { ASPECT_4_3 to it },
            ratioFill?.let { ASPECT_FILL to it },
        )
        ratioViews.forEach { (aspect, view) ->
            view.setOnClickListener { setVideoAspect(aspect) }
        }
        findViewById<View>(R.id.tv_more_settings)?.setOnClickListener {
            hideSettingsPanel()
            showSettingsDialog()
        }
        upSettingsPanel()
    }

    private fun toggleSettingsPanel() {
        if (settingsPanel?.visibility == VISIBLE) {
            hideSettingsPanel()
        } else {
            showSettingsPanel()
        }
    }

    private fun showSettingsPanel() {
        upSettingsPanel()
        settingsPanel?.visibility = VISIBLE
        // 面板会盖住还原按钮，先收起来
        updateResetScreenButton()
        // 面板打开期间别让控制栏自动收起，否则会出现"面板还在、底栏没了"
        cancelDismissControlViewTimer()
    }

    private fun hideSettingsPanel() {
        if (settingsPanel?.visibility != VISIBLE) return
        settingsPanel?.visibility = GONE
        updateResetScreenButton()
        startDismissControlViewTimer()
    }

    /** 刷新面板上与播放器状态相关的显示 */
    private fun upSettingsPanel() {
        val hasDanmaku = !(VideoPlay.danmakuFile == null && VideoPlay.danmakuStr.isNullOrBlank())
        rowDanmaku?.visibility = if (hasDanmaku) VISIBLE else GONE
        switchDanmaku?.isChecked = VideoPlay.danmakuShow
        updateScaleViews()
        val accent = context.accentColor
        ratioViews.forEach { (aspect, view) ->
            val selected = aspect == VideoPlay.videoAspect
            view.setTextColor(if (selected) accent else Color.WHITE)
            if (selected) {
                view.setBackgroundResource(R.drawable.video_ratio_bg)
            } else {
                view.background = null
            }
        }
    }

    private fun updateScaleViews() {
        val percent = (VideoPlay.videoScale * 100).toInt()
        seekVideoScale?.progress = percent.coerceIn(0, seekVideoScale?.max ?: 300)
        tvVideoScale?.text = "$percent%"
    }

    private fun setVideoAspect(aspect: Int) {
        VideoPlay.videoAspect = aspect
        applyVideoTransform()
        upSettingsPanel()
        updateResetScreenButton()
    }

    /* ---------------- 画面还原 ---------------- */

    private fun initResetScreenButton() {
        btnResetScreen = findViewById<View>(R.id.btn_reset_screen)?.also { view ->
            view.setOnClickListener { resetVideoTransform() }
        }
        updateResetScreenButton()
    }

    /** 画面被缩放或改成非自适应比例后才显示"还原屏幕" */
    private fun updateResetScreenButton() {
        val modified = abs(VideoPlay.videoScale - 1f) > 0.001f ||
            VideoPlay.videoAspect != ASPECT_AUTO
        btnResetScreen?.visibility = if (modified && settingsPanel?.visibility != VISIBLE) {
            VISIBLE
        } else {
            GONE
        }
    }

    private fun resetVideoTransform() {
        VideoPlay.videoScale = 1f
        VideoPlay.videoAspect = ASPECT_AUTO
        applyVideoTransform()
        upSettingsPanel()
        updateResetScreenButton()
        showOverlayTip()
    }

    /**
     * 调整画面大小。[fromPinch] 为 true 表示来自双指捏合，需要同步回面板滑杆。
     */
    private fun setVideoScale(scale: Float, fromPinch: Boolean = false) {
        VideoPlay.videoScale = scale.coerceIn(MIN_VIDEO_SCALE, MAX_VIDEO_SCALE)
        applyVideoTransform()
        val percent = (VideoPlay.videoScale * 100).toInt()
        // 滑杆拖动时文本必须立刻跟着变；捏合时再把倍率回写到滑杆
        tvVideoScale?.text = "$percent%"
        if (fromPinch) {
            seekVideoScale?.progress = percent.coerceIn(0, seekVideoScale?.max ?: 300)
            showOverlayTip("$percent%", 800)
        }
        updateResetScreenButton()
    }

    /**
     * 把画面比例与缩放倍率作用到渲染视图上。
     * 注意只能用 View 的 scale，TextureView 的 setTransform 只在视图内部缩放，铺不满容器。
     */
    private fun applyVideoTransform() {
        // 还原按钮的显隐跟着倍率/比例走，渲染视图还没就绪也要更新
        updateResetScreenButton()
        val renderView = mTextureView?.getShowView() ?: return
        val parentView = renderView.parent as? View ?: return
        val parentWidth = parentView.width.toFloat()
        val parentHeight = parentView.height.toFloat()
        val viewWidth = renderView.width.toFloat()
        val viewHeight = renderView.height.toFloat()
        if (parentWidth <= 0f || parentHeight <= 0f || viewWidth <= 0f || viewHeight <= 0f) return
        var scaleX = 1f
        var scaleY = 1f
        val viewAspect = viewWidth / viewHeight
        when (VideoPlay.videoAspect) {
            ASPECT_16_9 -> scaleY = viewAspect / (16f / 9f)
            ASPECT_4_3 -> scaleY = viewAspect / (4f / 3f)
            ASPECT_FILL -> {
                val fillScale = maxOf(parentWidth / viewWidth, parentHeight / viewHeight)
                scaleX = fillScale
                scaleY = fillScale
            }
        }
        val userScale = VideoPlay.videoScale.coerceIn(MIN_VIDEO_SCALE, MAX_VIDEO_SCALE)
        renderView.scaleX = scaleX * userScale
        renderView.scaleY = scaleY * userScale
    }

    /* ---------------- 双指捏合缩放 ---------------- */

    override fun onTouch(v: View?, event: MotionEvent?): Boolean {
        if (event == null) return super.onTouch(v, event)
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                playlistSwipeCandidate = false
                playlistSwipeActive = false
                playlistSwipeDirection = 0
                if (event.pointerCount >= 2) {
                    isPinching = true
                    // 单指手势还停在进行中（如拖动进度），先收尾再交给缩放
                    if (isLongPressSpeed || mChangePosition || mChangeVolume || mBrightness) {
                        // 双指缩放接管前先结束长按倍速，避免临时倍速状态残留。
                        touchSurfaceUp()
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                playlistSwipeCandidate = false
                playlistSwipeActive = false
                playlistSwipeDirection = 0
                isPinching = false
                // ACTION_CANCEL 不一定会经过 touchSurfaceUp：长按倍速必须在这里恢复，
                // 否则临时倍速残留且 isLongPressSpeed 一直锁住后续滑动手势。
                if (isLongPressSpeed) {
                    isLongPressSpeed = false
                    setVideoSpeed(playSpeed)
                }
                // 必须在这里兜底清理提示。
                showOverlayTip()
            }
            MotionEvent.ACTION_UP -> {
                if (isPinching) {
                    isPinching = false
                    showOverlayTip()
                }
            }
        }
        if (isPinching) {
            scaleGestureDetector.onTouchEvent(event)
            return true
        }
        return super.onTouch(v, event)
    }

    /* ---------------- 全屏专属控件 ---------------- */

    private fun updateFullscreenMetadata() {
        if (!mIfCurrentIsFullscreen) return
        findViewById<TextView>(R.id.video_title)?.text =
            VideoPlay.book?.name ?: VideoPlay.videoTitle.orEmpty()
        findViewById<TextView>(R.id.video_subtitle)?.apply {
            text = VideoPlay.episodes?.getOrNull(VideoPlay.chapterInVolumeIndex)?.title.orEmpty()
            visibility = if (text.isBlank()) GONE else VISIBLE
        }
    }

    /**
     * 横屏全屏顶栏与屏幕顶部留出独立安全间距；竖屏全屏隐藏顶栏和标题信息，
     * 并将快捷跳转按钮放到进度条正上方。
     */
    private fun applyFullscreenOrientationLayout() {
        val isPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        // 竖屏时仍保留顶部旋转按钮所在容器，否则隐藏整个顶栏后无法切回横屏。
        findViewById<View>(R.id.layout_top)?.visibility = VISIBLE
        findViewById<View>(R.id.top_divider)?.visibility = if (isPortrait) GONE else VISIBLE
        findViewById<View>(R.id.back)?.visibility = if (isPortrait) GONE else VISIBLE
        findViewById<TextView>(R.id.title)?.visibility = if (isPortrait) GONE else VISIBLE
        findViewById<View>(R.id.status_container)?.visibility = if (isPortrait) GONE else VISIBLE
        findViewById<TextView>(R.id.video_title)?.visibility = if (isPortrait) GONE else VISIBLE
        findViewById<TextView>(R.id.video_subtitle)?.visibility = if (isPortrait) GONE else VISIBLE

        val quickJump = findViewById<LinearLayout>(R.id.quick_jump_container)
        val current = findViewById<TextView>(R.id.current)
        val separator = findViewById<TextView>(R.id.sprit)
        val total = findViewById<TextView>(R.id.total)
        val progress = findViewById<SeekBar>(R.id.progress)
        if (quickJump != null && current != null && separator != null && total != null && progress != null) {
            val quickParams = quickJump.layoutParams as? ConstraintLayout.LayoutParams
            val currentParams = current.layoutParams as? ConstraintLayout.LayoutParams
            val separatorParams = separator.layoutParams as? ConstraintLayout.LayoutParams
            val totalParams = total.layoutParams as? ConstraintLayout.LayoutParams
            val progressParams = progress.layoutParams as? ConstraintLayout.LayoutParams
            if (quickParams != null && currentParams != null && separatorParams != null && totalParams != null && progressParams != null) {
                if (isPortrait) {
                    // 竖屏顺序调整为：快捷跳转 → 当前/总时长 → 进度条，拉开垂直间距。
                    quickParams.topToBottom = R.id.video_subtitle
                    quickParams.bottomToTop = R.id.current
                    quickParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                    quickParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                    quickParams.topToTop = ConstraintLayout.LayoutParams.UNSET
                    quickParams.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
                    currentParams.topToBottom = R.id.quick_jump_container
                } else {
                    quickParams.topToBottom = R.id.episode_list
                    quickParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                    quickParams.topToTop = ConstraintLayout.LayoutParams.UNSET
                    quickParams.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                    currentParams.topToBottom = R.id.video_subtitle
                }
                separatorParams.topToTop = R.id.current
                separatorParams.topToBottom = ConstraintLayout.LayoutParams.UNSET
                separatorParams.baselineToBaseline = ConstraintLayout.LayoutParams.UNSET
                totalParams.topToTop = R.id.current
                totalParams.topToBottom = ConstraintLayout.LayoutParams.UNSET
                totalParams.baselineToBaseline = ConstraintLayout.LayoutParams.UNSET
                progressParams.topToBottom = R.id.current
                progressParams.topToTop = ConstraintLayout.LayoutParams.UNSET
                quickJump.layoutParams = quickParams
                current.layoutParams = currentParams
                separator.layoutParams = separatorParams
                total.layoutParams = totalParams
                progress.layoutParams = progressParams
            }
        }
    }

    /** 普通竖屏底栏：第一行进度与时间，第二行五个等宽操作按钮。 */
    /**
     * 普通播放模式：恢复单行底栏。
     * 顺序固定为：播放/暂停、进度条、当前/总时长、全屏。
     * 竖版全屏的控件由全屏模式单独管理，不在这里显示。
     */
    /** 播放进度独立占据底部一行；倍速和列表由根布局右侧悬浮列承载。 */
    // 横屏右侧控件顺序由 XML 的 lock_screen 锚点与 right_control_column 统一管理。
    private fun applyNormalProgressTimeLayout() {
        val bottom = findViewById<ConstraintLayout>(R.id.layout_bottom) ?: return
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val parent = ConstraintLayout.LayoutParams.PARENT_ID
        val unset = ConstraintLayout.LayoutParams.UNSET
        (bottom.layoutParams as? RelativeLayout.LayoutParams)?.let {
            it.height = dp(58)
            bottom.layoutParams = it
        }
        bottom.setPadding(bottom.paddingLeft, 0, bottom.paddingRight, 0)

        val start = findViewById<ImageView>(R.id.start)
        val progress = findViewById<SeekBar>(R.id.progress)
        val current = findViewById<TextView>(R.id.current)
        val separator = findViewById<TextView>(R.id.sprit)
        val total = findViewById<TextView>(R.id.total)
        val fullscreen = findViewById<ImageView>(R.id.fullscreen)

        // 底栏只保留时间轴：左侧当前进度，中央可拖动进度条，右侧总时长。
        // 播放/暂停和全屏操作不再占用进度条区域。
        start?.visibility = GONE
        fullscreen?.visibility = VISIBLE
        separator?.visibility = GONE
        (fullscreen?.layoutParams as? ConstraintLayout.LayoutParams)?.let {
            it.width = dp(40)
            it.height = dp(40)
            it.startToEnd = R.id.total; it.endToEnd = parent
            it.startToStart = unset; it.endToStart = unset
            it.topToTop = parent; it.bottomToBottom = parent
            it.topToBottom = unset; it.bottomToTop = unset
            it.marginEnd = dp(4)
            fullscreen.layoutParams = it
        }

        (current?.layoutParams as? ConstraintLayout.LayoutParams)?.let {
            it.startToStart = parent; it.endToStart = R.id.progress
            it.startToEnd = unset; it.endToEnd = unset
            it.topToTop = parent; it.bottomToBottom = parent
            it.topToBottom = unset; it.bottomToTop = unset
            it.marginStart = dp(12)
            current.layoutParams = it
        }
        (progress?.layoutParams as? ConstraintLayout.LayoutParams)?.let {
            it.width = 0
            it.height = ViewGroup.LayoutParams.WRAP_CONTENT
            it.startToEnd = R.id.current; it.endToStart = R.id.total
            it.startToStart = unset; it.endToEnd = unset
            it.topToTop = parent; it.bottomToBottom = parent
            it.topToBottom = unset; it.bottomToTop = unset
            it.marginStart = dp(10); it.marginEnd = dp(10)
            progress.layoutParams = it
        }
        (total?.layoutParams as? ConstraintLayout.LayoutParams)?.let {
            it.startToEnd = R.id.progress; it.endToStart = R.id.fullscreen
            it.startToStart = unset; it.endToEnd = unset
            it.topToTop = parent; it.bottomToBottom = parent
            it.topToBottom = unset; it.bottomToTop = unset
            it.marginEnd = dp(2)
            total.layoutParams = it
        }

        listOf(R.id.prev, R.id.next, R.id.episode_list, R.id.toggle_danmaku,
            R.id.quick_jump_container).forEach { id -> findViewById<View>(id)?.visibility = GONE }
        current?.textSize = 12f
        total?.textSize = 12f

        // 倍速与列表入口仅属于全屏控制组，不在普通播放模式显示。
        val showFullscreenRail = mIfCurrentIsFullscreen
        findViewById<View>(R.id.float_window)?.visibility =
            if (showFullscreenRail) VISIBLE else GONE
        findViewById<View>(R.id.right_control_column)?.visibility =
            if (showFullscreenRail) VISIBLE else GONE
        findViewById<View>(R.id.lock_screen)?.visibility = GONE
        findViewById<View>(R.id.iv_settings)?.visibility = VISIBLE
    }

    /** 全屏模式恢复原有的多行控制栏；全屏按钮留在控制栏右侧。 */
    /** 三种播放模式统一使用同一条底栏。 */
    private fun applyFullscreenBottomBarLayout() {
        applyNormalProgressTimeLayout()
    }

    /** 供 Activity 在横竖屏配置变化后刷新全屏控件位置。 */
    fun updateFullscreenOrientationLayout() {
        if (!mIfCurrentIsFullscreen) return
        applyNormalProgressTimeLayout()
        applyFullscreenVideoBounds()
    }

    /** 退出全屏时恢复弹幕时间轴和同一个播放器的普通显示状态。 */
    fun exitFullscreenDisplayMode() {
        if (mDanmakuView != null && mDanmakuView!!.isPrepared) {
            resolveDanmakuSeek(getCurrentPositionWhenPlaying())
            resolveDanmakuShow()
        }
        setFullscreenDisplayMode(false)
    }

    /** 全屏只切换同一个播放器 View 的显示状态，不拆卸 TextureView。 */
    fun setFullscreenDisplayMode(fullscreen: Boolean) {
        mIfCurrentIsFullscreen = fullscreen
        findViewById<View>(R.id.layout_top)?.visibility = VISIBLE
        findViewById<View>(R.id.video_title)?.visibility = GONE
        findViewById<View>(R.id.video_subtitle)?.visibility = GONE
        findViewById<View>(R.id.back)?.visibility = GONE
        findViewById<View>(R.id.status_container)?.visibility = GONE
        findViewById<View>(R.id.top_divider)?.visibility = GONE

        // 目前三个播放模式统一只显示：播放/暂停、进度、时间、全屏。
        listOf(
            R.id.prev,
            R.id.next,
            R.id.episode_list,
            R.id.toggle_danmaku,
            R.id.quick_jump_container,
            R.id.tv_clock,
            R.id.battery_indicator,
        ).forEach { id ->
            findViewById<View>(id)?.visibility = GONE
        }
        findViewById<View>(R.id.fullscreen)?.apply {
            visibility = VISIBLE
            isClickable = true
            isFocusable = true
        }

        mBottomProgressBar =
            if (fullscreen && !VideoPlay.fullBottomProgressBar) null
            else findViewById(R.id.bottom_progressbar)

        if (fullscreen) {
            initFullscreenExtras()
        } else {
            stopStatusTimer()
        }
        applyNormalProgressTimeLayout()
        applyVideoTransform()
        applyFullscreenVideoBounds()
    }

    /**
     * 渲染容器始终覆盖播放器完整区域。
     * GSY 的 TextureView/MeasureHelper 在容器内部按视频原始比例测量显示，
     * 多余区域自然形成黑边；黑边仍属于 surface_container，GSY 原生手势也能收到事件。
     * 不拆卸 TextureView，不重置 ExoPlayer。
     */
    fun applyFullscreenVideoBounds() {
        post {
            val container = findViewById<View>(R.id.surface_container) ?: return@post
            val params = container.layoutParams as? RelativeLayout.LayoutParams ?: return@post
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            params.removeRule(RelativeLayout.CENTER_IN_PARENT)
            container.layoutParams = params
            container.requestLayout()
        }
    }

    private fun initFullscreenExtras() {
        if (!mIfCurrentIsFullscreen) return
        updateFullscreenMetadata()
        applyFullscreenOrientationLayout()
        tvClock = findViewById(R.id.tv_clock)
        batteryView = findViewById(R.id.battery_indicator)
        startStatusTimer()
    }

    private fun startStatusTimer() {
        statusHandler.removeCallbacks(statusRunnable)
        statusRunnable.run()
    }

    private fun updateStatusInfo() {
        tvClock?.text = clockFormat.format(Date())
        batteryView?.percent = batteryPercent()
    }

    @Suppress("DEPRECATION")
    private fun batteryPercent(): Int {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.let {
            if (it in 0..100) return it
        }
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) level * 100 / scale else -1
    }

    private fun stopStatusTimer() {
        statusHandler.removeCallbacks(statusRunnable)
    }

    private fun showCenterPlayButton(show: Boolean) {
        // 不在异步回调中再次读取 mCurrentState：GSY 的状态字段更新与回调时序
        // 并非完全同步，二次判断会导致暂停图标未显示或播放后残留。
        post {
            centerPlayButton?.visibility = if (show) VISIBLE else GONE
        }
    }

    /* ---------------- 双击中央暂停/播放 ---------------- */

    private fun togglePlayPauseByDoubleTap() {
        if (!mHadPlay) return
        // 缓冲/准备/错误状态下 clickStartIcon 可能重新走起播逻辑，双击中央只做播放/暂停切换。
        if (mCurrentState != CURRENT_STATE_PLAYING && mCurrentState != CURRENT_STATE_PAUSE) return
        clickStartIcon()
        showCenterPlayButton(mCurrentState == CURRENT_STATE_PAUSE)
    }

    /** 单击：面板开着时先收面板，否则走原生控制栏显隐 */
    public override fun onClickUiToggle(e: MotionEvent?) {
        if (settingsPanel?.visibility == VISIBLE) {
            hideSettingsPanel()
            return
        }
        super.onClickUiToggle(e)
    }

    override fun setUp(url: String?, cacheWithPlay: Boolean, cachePath: File?, title: String?): Boolean {
        // 手动切集/切清晰度/重新播放时，上一集待执行的自动重试必须取消，
        // 否则它会在几秒后把新集重启到旧位置；重试自己发起的 setUp 除外。
        if (autoRetrySetupExpected) {
            autoRetrySetupExpected = false
        } else {
            cancelAutoRetry(resetCount = true)
        }
        initDanmaku()
        val result = super.setUp(url, cacheWithPlay, cachePath, title)
        // 应用静音播放设置，根据用户配置决定是否静音
        gsyVideoManager.setNeedMute(VideoPlay.mutePlay)
        return result
    }

    private fun initDanmaku() {
        val danmakuFile = VideoPlay.danmakuFile
        val danmakuStr = VideoPlay.danmakuStr
        if (danmakuFile == null && danmakuStr.isNullOrBlank()) {
            // 新集没有弹幕时必须停掉上一集的弹幕，否则旧弹幕会继续飘在新视频上。
            releaseDanmaku(this)
            mParser = null
            mDanmakuStartSeekPosition = -1L
            mDanmakuView?.visibility = GONE
            mToggleDanmaku?.visibility = GONE
            return
        }
        // 同一个 DanmakuView 换新弹幕前先释放旧的绘制线程/解析器，避免叠加与泄漏。
        releaseDanmaku(this)
        mParser = null
        mDanmakuView = findViewById<DanmakuView>(R.id.danmaku_view)?.also {
            it.visibility = VISIBLE
        }
        // 弹幕开关
        mToggleDanmaku = findViewById<TextView>(R.id.toggle_danmaku)?.also {
            it.visibility = VISIBLE
            it.setOnClickListener {
                // 按钮事件
                VideoPlay.danmakuShow = !VideoPlay.danmakuShow
                resolveDanmakuShow()
            }
        }
        if (mDanmakuView != null) {
            // 设置最大显示行数
            val maxLinesPair = HashMap<Int?, Int?>()
            maxLinesPair[BaseDanmaku.TYPE_SCROLL_RL] = 5 // 滚动弹幕最大显示5行
            // 设置是否禁止重叠
            val overlappingEnablePair = HashMap<Int?, Boolean?>()
            overlappingEnablePair[BaseDanmaku.TYPE_SCROLL_RL] = true
            overlappingEnablePair[BaseDanmaku.TYPE_FIX_TOP] = true
            val danmakuAdapter = DanmakuAdapter(mDanmakuView)
            mDanmakuContext = DanmakuContext.create() // 初始化上下文
            mDanmakuContext!!.setDanmakuStyle(IDisplayer.DANMAKU_STYLE_STROKEN, 3f) // 设置弹幕类型
                .setDuplicateMergingEnabled(false) // 设置是否合并重复弹幕
                .setScrollSpeedFactor(VideoPlay.danmakuSpeed) // 设置弹幕滚动速度
                .setScaleTextSize(1.0f) // 设置弹幕字体大小
                .setCacheStuffer(SpannedCacheStuffer(), danmakuAdapter) // 设置缓存绘制填充器 图文混排使用SpannedCacheStuffer
                .setMaximumLines(maxLinesPair) // 设置最大行数
                .preventOverlapping(overlappingEnablePair) // 设置是否禁止重叠
            if (danmakuFile == null && danmakuStr != null &&
                danmakuStr.startsWith("http", true)
            ) {
                // 远程弹幕是同步网络加载，setUp 在主线程调用会阻塞甚至抛
                // NetworkOnMainThreadException；放到后台加载，回来再 prepare。
                val requestedStr = danmakuStr
                Thread({
                    val parser = createParser(null, requestedStr)
                    post {
                        // 加载期间已切集则丢弃，避免把旧集弹幕装到新集上。
                        if (parser != null && VideoPlay.danmakuStr == requestedStr &&
                            mDanmakuView != null
                        ) {
                            mParser = parser
                            onPrepareDanmaku(this)
                        }
                    }
                }, "DanmakuLoad").start()
            } else {
                mParser = createParser(danmakuFile, danmakuStr) // 加载弹幕资源文件
            }
            mDanmakuView!!.setCallback(object : DrawHandler.Callback {
                override fun updateTimer(timer: DanmakuTimer?) {}
                override fun drawingFinished() {}
                override fun danmakuShown(danmaku: BaseDanmaku?) {}
                override fun prepared() {
                    if (mDanmakuView != null) {
                        mDanmakuView!!.start()
                        if (mDanmakuStartSeekPosition != -1L) {
                            resolveDanmakuSeek(mDanmakuStartSeekPosition)
                            mDanmakuStartSeekPosition = -1L
                        }
                        resolveDanmakuShow()
                    }
                }
            })
            mDanmakuView!!.enableDanmakuDrawingCache(true)
        }
    }

    /**
     * 弹幕偏移
     */
    private fun resolveDanmakuSeek(time: Long) {
        if (mHadPlay && mDanmakuView != null && mDanmakuView!!.isPrepared) {
            mDanmakuView!!.seekTo(time)
        }
    }

    private fun resolveDanmakuStart(time: Long) {
        if (mHadPlay && mDanmakuView != null && mDanmakuView!!.isPrepared) {
            mDanmakuView!!.seekTo(time)
        }
    }

    private fun resolveDanmakuShow() {
        post {
            val show = VideoPlay.danmakuShow
            mDanmakuView?.let { view ->
                if (show) {
                    if (!view.isShown) view.show()
                } else {
                    if (view.isShown) view.hide()
                }
            }
            mToggleDanmaku?.text = if (show) "关弹幕" else "开弹幕"
            // 面板里的弹幕开关与播放器状态保持一致
            switchDanmaku?.isChecked = show
        }
    }

    /**
     * 创建解析器对象，解析输入流
     *
     * @param stream
     * @return
     */
    private fun createParser(danmakuFile: File?, danmakuStr: String?): BaseDanmakuParser? {
        val loader = DanmakuLoaderFactory.create(DanmakuLoaderFactory.TAG_BILI)
        try {
            if (danmakuFile != null) {
                // loader.load 同步读完输入流，必须关闭，否则每次切集泄漏一个文件句柄。
                FileInputStream(danmakuFile).use { loader.load(it) }
            } else if (danmakuStr != null) {
                if (danmakuStr.startsWith("http", true)) {
                    loader.load(danmakuStr)
                } else {
                    danmakuStr.byteInputStream().use { loader.load(it) }
                }
            } else {
                return null
            }
        } catch (e: Exception) {
            // 文件损坏/网络失败/格式异常都不能让播放器崩溃，无弹幕继续播放即可。
            e.printStackTrace()
            return null
        }
        val dataSource = loader.dataSource ?: return null
        val parser: BaseDanmakuParser = BiliDanmukuParser()
        parser.load(dataSource)
        return parser
    }

    private fun showEpisodeDialog() {
        val episodes = VideoPlay.episodes
        if (!mHadPlay || episodes.isNullOrEmpty()) {
            return
        }
        isChanging = true
        val choiceEpisodeDialog = ChoiceEpisodeDialog(mContext)
        choiceEpisodeDialog.initList(
            episodes,
            object :
                ChoiceEpisodeDialog.OnListItemClickListener {
                override fun onItemClick(position: Int) {
                    // 弹窗打开期间目录可能已切换，越界位置不能写入当前集下标。
                    if (position !in episodes.indices) return
                    VideoPlay.chapterInVolumeIndex = position
                    VideoPlay.saveRead(0)
                    VideoPlay.startPlay(this@VideoPlayer, forcePlay = true)
                }

                override fun finishDialog() {
                    isChanging = false
                }
            },
            VideoPlay.chapterInVolumeIndex,
        )
        // Activity 已销毁等情况下 show 会抛 BadTokenException，不能崩溃也不能把
        // isChanging 永久留在 true（之后选集/倍速入口全被挡住）。
        runCatching { choiceEpisodeDialog.show() }
            .onFailure { isChanging = false }
    }

    private fun showSettingsDialog() {
        val activity = CommonUtil.scanForActivity(context)
        if (activity is AppCompatActivity) {
            activity.showDialogFragment(SettingsDialog(activity))
        }
    }

    fun showSpeedDialog(onSpeedChanged: (() -> Unit)? = null) {
        if (!mHadPlay) {
            return
        }
        isChanging = true
        val choiceSpeedDialog = ChoiceSpeedDialog(mContext)
        choiceSpeedDialog.initList(
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f).reversed(),
            object :
                ChoiceSpeedDialog.OnListItemClickListener {
                @SuppressLint("SetTextI18n")
                override fun onItemClick(value: Float) {
                    playSpeed = value
                    setSpeed(playSpeed, true)
                    onSpeedChanged?.invoke()
                    if (playSpeed != 1.0f) {
                        showOverlayTip("${playSpeed}倍播放中", 2000)
                    }
                }

                override fun finishDialog() {
                    isChanging = false
                }
            },
        )
        runCatching { choiceSpeedDialog.show() }
            .onFailure { isChanging = false }
    }

    override fun updateStartImage() {
        if (mIfCurrentIsFullscreen) {
            if (mStartButton is ImageView) {
                val imageView = mStartButton as ImageView
                when (mCurrentState) {
                    CURRENT_STATE_PLAYING -> {
                        imageView.setImageResource(R.drawable.ic_pause_24dp)
                    }
                    CURRENT_STATE_ERROR -> {
                        imageView.setImageResource(R.drawable.ic_pause_outline_24dp)
                    }
                    else -> {
                        imageView.setImageResource(R.drawable.ic_play_24dp)
                    }
                }
            }
        } else if (mStartButton is ImageView) {
            val imageView = mStartButton as ImageView
            imageView.setImageResource(
                if (mCurrentState == CURRENT_STATE_PLAYING) R.drawable.ic_pause_24dp
                else R.drawable.ic_play_24dp
            )
        }
        // 状态图标刷新是 GSY 播放状态变化的统一回调点：播放时隐藏中央按钮，
        // 暂停时显示中央播放按钮，同时确保底部 start 永不重新出现。
        findViewById<View>(R.id.start)?.visibility = GONE
        centerPlayButton?.visibility =
            if (mCurrentState == CURRENT_STATE_PAUSE) VISIBLE else GONE
    }

    override fun onError(what: Int, extra: Int) {
        super.onError(what, extra)
        VideoPlay.onVideoPlaybackError()
        (CommonUtil.scanForActivity(context) as? VideoPlayerActivity)?.refreshVideoQualityInfo()
        VideoPlay.saveRead()
        mSeekOnStart = VideoPlay.durChapterPos.toLong()
        if (!VideoPlay.autoRetryEnabled || autoRetryCount >= 3) return
        cancelAutoRetry(resetCount = false)
        autoRetryCount += 1
        val attempt = autoRetryCount
        val position = mSeekOnStart.coerceAtLeast(0L)
        autoRetryRunnable = Runnable {
            autoRetryRunnable = null
            if (VideoPlay.autoRetryEnabled && autoRetryCount == attempt) {
                showOverlayTip("播放失败，正在重试（$attempt/3）", 1800)
                // 标记下一次 setUp 来自重试，避免 setUp 把重试计数清零。
                autoRetrySetupExpected = true
                // 全屏实例可能在重试等待期间被销毁，重试入口必须回到 Activity 持有的根播放器。
                val activity = CommonUtil.scanForActivity(context) as? VideoPlayerActivity
                if (activity != null) {
                    activity.retryPlayback(position)
                } else {
                    VideoPlay.stopLoading()
                    VideoPlay.startPlay(this, position, forcePlay = true)
                }
            }
        }.also {
            // 缓存先播旧地址失效且后台新地址已就绪：不等退避，立即切新地址续播。
            val delayMs = if (VideoPlay.cacheFirstFreshReady()) 300L else attempt * 2000L
            autoRetryHandler.postDelayed(it, delayMs)
        }
    }

    /**
     * 处理播放器在全屏切换时，弹幕显示的逻辑
     * 需要格外注意的是，因为全屏和小屏，是切换了播放器，所以需要同步之间的弹幕状态
     */
    override fun startWindowFullscreen(
        context: Context?,
        actionBar: Boolean,
        statusBar: Boolean,
    ): VideoPlayer? {
        mDanmakuStartSeekPosition = getCurrentPositionWhenPlaying()
        onPrepareDanmaku(this)
        setFullscreenDisplayMode(true)
        gsyVideoManager.setNeedMute(VideoPlay.mutePlay)
        return this
    }

    /**
     * 处理播放器在退出全屏时，弹幕显示的逻辑
     * 需要格外注意的是，因为全屏和小屏，是切换了播放器，所以需要同步之间的弹幕状态
     */
    override fun resolveNormalVideoShow(
        oldF: View?,
        vp: ViewGroup?,
        gsyVideoPlayer: GSYVideoPlayer?,
    ) {
        exitFullscreenDisplayMode()
    }

    override fun release() {
        cancelAutoRetry(resetCount = true)
        autoRetrySetupExpected = false
        stopStatusTimer()
        tipHideRunnable?.let { tipView?.removeCallbacks(it) }
        tipHideRunnable = null
        // 释放后同一实例可能被复用，手势/弹窗状态不能残留：
        // isLongPressSpeed 残留会锁住滑动，isChanging 残留会挡住选集/倍速入口。
        if (isLongPressSpeed) {
            isLongPressSpeed = false
            setVideoSpeed(playSpeed)
        }
        isPinching = false
        isChanging = false
        playlistSwipeCandidate = false
        playlistSwipeActive = false
        playlistSwipeDirection = 0
        super.release()
        releaseDanmaku(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 全屏/悬浮窗迁移会 detach 再 attach，状态栏时钟/电量定时器要恢复，
        // 否则 detach 时停掉后全屏状态栏永远不再刷新。
        if (mIfCurrentIsFullscreen) startStatusTimer()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // 状态栏的定时刷新必须随视图销毁停掉，否则 Handler 会一直持有这个播放器
        stopStatusTimer()
    }

    /**********以下重载GSYVideoPlayer的GSYVideoViewBridge相关实现***********/
    override fun getGSYVideoManager(): ExoVideoManager = VideoPlay.videoManager.apply { initContext(context.applicationContext) }
    public override fun backFromFull(context: Context?): Boolean {
        val activity = CommonUtil.scanForActivity(context) as? VideoPlayerActivity
            ?: return false
        activity.requestExitFullscreen()
        return true
    }
    override fun releaseVideos() {
        VideoPlay.releaseAllVideos()
    }

    override fun getFullId(): Int = ExoVideoManager.FULLSCREEN_ID

    override fun getSmallId(): Int = ExoVideoManager.SMALL_ID
    override fun setDisplay(surface: Surface?) {
        // GSY 回调传入的已经是 Surface；不能把 SurfaceView 本身交给管理器再强转为 Surface。
        if (surface != null) {
            gsyVideoManager.setDisplay(surface)
        } else {
            gsyVideoManager.setDisplayNew(null)
        }
    }
    fun nextUI() {
        resetProgressAndTime()
    }

    // 后台音频接管：只切换 GSY 回调监听，不创建或挂载视频渲染视图。
    fun setAudioOnlyToPlay() {
        gsyVideoManager.setListener(this)
        checkoutState()
    }

    // 前台/悬浮窗口接管：调用前必须确保 surface_container 已完成布局初始化。
    fun setSurfaceToPlay() {
        check(mTextureViewContainer != null) { "VideoPlayer surface_container is not initialized" }
        addTextureView()
        gsyVideoManager.setListener(this)
        checkoutState()
    }

    /** 悬浮窗口只通过顶部独立拖动把手切换控制层，画面区域完整交给播放器手势识别。 */
    fun toggleFloatingControls() {
        onClickUiToggle(null)
    }

    var needDestroy: Boolean = true
    override fun onSurfaceDestroyed(surface: Surface?): Boolean {
        if (needDestroy) {
            return super.onSurfaceDestroyed(surface)
        } else {
            releaseSurface(surface)
            needDestroy = true
            return true
        }
    }

    fun saveState(): VideoPlayer = this

    fun cloneState(switchVideo: StandardGSYVideoPlayer) {
        cloneParams(switchVideo, this)
    }
}
