package io.legado.app.ui.video.player

import android.content.Context
import android.util.AttributeSet
import android.view.Surface
import android.view.SurfaceView
import android.widget.ImageView
import androidx.core.view.isInvisible
import androidx.core.view.isNotEmpty
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer
import io.legado.app.R
import io.legado.app.model.VideoPlay
import java.io.File

class FloatingPlayer : StandardGSYVideoPlayer {
    constructor(context: Context, fullFlag: Boolean) : super(context, fullFlag)
    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet) : super(context, attrs)

    lateinit var fullscreenB: ImageView

    /** 与主播放器一致的错误自动重试：最多 3 次，prepared/完成/释放时取消并清零 */
    private var autoRetryCount = 0
    private var autoRetryRunnable: Runnable? = null

    private fun cancelAutoRetry(resetCount: Boolean = false) {
        autoRetryRunnable?.let(::removeCallbacks)
        autoRetryRunnable = null
        if (resetCount) autoRetryCount = 0
    }

    override fun init(context: Context?) {
        // 悬浮窗常以 Service/Application 上下文创建，activityContext 可能为空，
        // 一律回退到 View 自身的 context，绝不用 !! 硬取（悬浮窗崩溃防御）
        this.mContext = activityContext ?: context ?: getContext()
        initInflate(mContext)
        mTextureViewContainer = findViewById(R.id.surface_container)
        mStartButton = findViewById(R.id.start)
        mTopContainer = findViewById(R.id.layout_top)
        mBackButton = findViewById(R.id.back)
        mBottomProgressBar = findViewById(R.id.bottom_progressbar)
        findViewById<ImageView>(R.id.fullscreenB)?.let { fullscreenB = it }
        if (isInEditMode) return
        val displayMetrics = (activityContext ?: getContext()).resources.displayMetrics
        mScreenWidth = displayMetrics.widthPixels
        mScreenHeight = displayMetrics.heightPixels
        mStartButton?.setOnClickListener { clickStartIcon() }
    }

    override fun getLayoutId(): Int = R.layout.video_layout_floating

    override fun setUp(url: String?, cacheWithPlay: Boolean, cachePath: File?, title: String?): Boolean {
        val result = super.setUp(url, cacheWithPlay, cachePath, title)
        // 应用静音播放设置，悬浮窗播放器也需要支持静音功能
        gsyVideoManager.setNeedMute(VideoPlay.mutePlay)
        return result
    }

    override fun onPrepared() {
        super.onPrepared()
        // 直接在悬浮窗起播时也要清掉 pending/isLoading 并重置重试计数，
        // 以前只有主播放器有此回调，悬浮窗起播后状态一直挂着
        cancelAutoRetry(resetCount = true)
        VideoPlay.onVideoPrepared()
        gsyVideoManager.setNeedMute(VideoPlay.mutePlay)
    }

    override fun onAutoCompletion() { // 自动播放完成
        cancelAutoRetry(resetCount = true)
        setStateAndUi(CURRENT_STATE_AUTO_COMPLETE)
        mSaveChangeViewTIme = 0
        mTextureViewContainer?.let { container ->
            if (container.isNotEmpty()) container.removeAllViews()
        }
        if (!mIfCurrentIsFullscreen) gsyVideoManager.setLastListener(null)
        releaseNetWorkState()
        if (mVideoAllCallBack != null && isCurrentMediaListener) {
            mVideoAllCallBack.onAutoComplete(mOriginUrl, mTitle, this)
        }
    }

    override fun onCompletion() {
        cancelAutoRetry()
        setStateAndUi(CURRENT_STATE_NORMAL)
        mSaveChangeViewTIme = 0
        mTextureViewContainer?.let { container ->
            if (container.isNotEmpty()) container.removeAllViews()
        }
        if (!mIfCurrentIsFullscreen) {
            gsyVideoManager.setListener(null)
            gsyVideoManager.setLastListener(null)
        }
        gsyVideoManager.currentVideoHeight = 0
        gsyVideoManager.currentVideoWidth = 0
        releaseNetWorkState()
    }

    override fun getActivityContext(): Context? = context

    override fun isShowNetConfirm(): Boolean = false

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun setProgressAndTime(
        progress: Long,
        secProgress: Long,
        currentTime: Long,
        totalTime: Long,
        forceChange: Boolean,
    ) {
        if (mHadSeekTouch) {
            return
        }
        if (mBottomProgressBar != null) {
            if (progress != 0L || forceChange) {
                mBottomProgressBar.progress = progress.coerceIn(0L, 100L).toInt()
            }
        }
    }

    fun showControlUi() {
        if (mStartButton?.isInvisible != false) {
            resolveUIState(mCurrentState)
        } else {
            hideAllWidget()
        }
    }

    override fun getFullWindowPlayer(): GSYVideoPlayer? = null
    override fun getSmallWindowPlayer(): GSYVideoPlayer? = null

    override fun onError(what: Int, extra: Int) {
        super.onError(what, extra)
        // 与主播放器一致：先清 pending/isLoading，再按设置自动重试，
        // 以前悬浮窗出错后既不重试、状态也一直挂在加载中
        VideoPlay.onVideoPlaybackError()
        VideoPlay.saveRead()
        mSeekOnStart = VideoPlay.durChapterPos.toLong().coerceAtLeast(0L)
        if (!VideoPlay.autoRetryEnabled || autoRetryCount >= 3) return
        cancelAutoRetry()
        autoRetryCount += 1
        val attempt = autoRetryCount
        val position = mSeekOnStart
        autoRetryRunnable = Runnable {
            // 等待期间被关闭/摘除或已手动切集时不再把播放拉起来
            if (VideoPlay.autoRetryEnabled && autoRetryCount == attempt && isAttachedToWindow) {
                VideoPlay.startPlay(this, position, forcePlay = true)
            }
        }.also { postDelayed(it, attempt * 2000L) }
    }

    override fun release() {
        // 只取消待执行的重试、不清零计数：与主播放器一致，避免释放路径
        // 若被 setUp 内部触发时把重试上限重置成无限重试；prepared 时会清零
        cancelAutoRetry()
        super.release()
    }

    override fun onDetachedFromWindow() {
        // 悬浮窗被移除后重试 Runnable 不能再持有并重启这个播放器
        cancelAutoRetry()
        super.onDetachedFromWindow()
    }
    override fun getCurrentPlayer(): FloatingPlayer = this

    /**********以下重载GSYVideoPlayer的GSYVideoViewBridge相关实现***********/
    override fun getGSYVideoManager(): ExoVideoManager =
        VideoPlay.videoManager.apply { initContext(context.applicationContext ?: context) }
    override fun releaseVideos() {
        VideoPlay.releaseAllVideos()
    }
    override fun getFullId(): Int = ExoVideoManager.FULLSCREEN_ID

    override fun getSmallId(): Int = ExoVideoManager.SMALL_ID
    override fun setDisplay(surface: Surface?) {
        // 悬浮窗转移/销毁时 mTextureView 可能尚未挂载、Surface 可能已被释放，
        // 这里抛异常会直接崩掉悬浮窗；失败最多黑屏，交给后续 checkoutState 恢复
        runCatching {
            val showView = mTextureView?.getShowView()
            if (surface != null && showView is SurfaceView) {
                gsyVideoManager.setDisplayNew(showView)
            } else if (surface != null) {
                gsyVideoManager.setDisplay(surface)
            } else {
                gsyVideoManager.setDisplayNew(null)
            }
        }
    }
    fun nextUI() {
        resetProgressAndTime()
    }

    // 播放器转移
    fun setSurfaceToPlay() {
        // 容器未初始化（布局未完成就转移）时 addTextureView 会空指针，先守卫
        if (mTextureViewContainer == null) return
        runCatching {
            addTextureView()
            gsyVideoManager.setListener(this)
            checkoutState()
        }
    }

    var needDestroy: Boolean = true

    override fun onSurfaceDestroyed(surface: Surface?): Boolean {
        // Surface 已被系统回收时释放路径可能抛异常，销毁回调里绝不能崩
        return runCatching {
            if (needDestroy) {
                super.onSurfaceDestroyed(surface)
            } else {
                releaseSurface(surface)
                needDestroy = true
                true
            }
        }.getOrDefault(true)
    }

    fun saveState(): FloatingPlayer = this

    fun cloneState(switchVideo: StandardGSYVideoPlayer) {
        cloneParams(switchVideo, this)
    }
}
