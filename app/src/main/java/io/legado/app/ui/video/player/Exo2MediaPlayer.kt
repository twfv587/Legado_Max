package io.legado.app.ui.video.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultRenderersFactory.ExtensionRendererMode
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import io.legado.app.help.exoplayer.ExoPlayerHelper
import io.legado.app.help.exoplayer.mediaMimeTypeOfUrl
import io.legado.app.model.VideoPlay
import io.legado.app.torrent.MagnetStreamIdentityParser
import java.net.URI
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer
import tv.danmaku.ijk.media.exo2.demo.EventLogger

data class VideoQualityOption(
    val label: String,
    val trackGroup: TrackGroup? = null,
    val trackIndex: Int = -1,
    val isAuto: Boolean = false,
    val selected: Boolean = false,
    val externalUrl: String? = null,
    val externalHeaders: Map<String, String> = emptyMap(),
)

class Exo2MediaPlayer(context: Context) : IjkExo2MediaPlayer(context) {
    companion object {
        private const val TAG = "GSYExo2MediaPlayer"
        private const val MAX_POSITION_FOR_SEEK_TO_PREVIOUS: Long = 3000
    }
    private val window = Timeline.Window()
    private var storedLeftVolume = 1f
    private var storedRightVolume = 1f
    private var currentVideoCacheDir: java.io.File? = null
    private var currentVideoCacheIdentity: String? = null
    private var currentMediaIsHls = false
    @Volatile private var mediaSourceGeneration = 0L
    private val cachedHlsSegments = java.util.TreeMap<Long, Long>()
    @Volatile private var hlsCacheScanStarted = false
    @Volatile private var hlsCacheScanGeneration = 0

    fun isCurrentMediaHls(): Boolean = currentMediaIsHls

    /** 返回已确认完整落盘的 HLS 时间区间（毫秒）。 */
    fun getHlsCachedRanges(): List<Pair<Long, Long>> {
        if (!currentMediaIsHls) return emptyList()
        val entries = synchronized(cachedHlsSegments) { cachedHlsSegments.toList() }
        if (entries.isEmpty()) return emptyList()
        val result = mutableListOf<Pair<Long, Long>>()
        var start = entries.first().first
        var end = entries.first().second
        for ((nextStart, nextEnd) in entries.drop(1)) {
            if (nextStart <= end + 250L) {
                end = maxOf(end, nextEnd)
            } else {
                result += start to end
                start = nextStart
                end = nextEnd
            }
        }
        result += start to end
        return result
    }

    /**
     * 从 Media3 当前 HLS 媒体清单恢复磁盘缓存区间。
     * 只扫描完整媒体分片；初始化分片、密钥和未完成的 LL-HLS part 不映射到时间轴。
     */
    @OptIn(UnstableApi::class)
    private fun restoreHlsCacheRangesFromManifest() {
        if (!currentMediaIsHls || hlsCacheScanStarted) return
        val playlist = (mInternalPlayer?.currentManifest as? HlsManifest)?.mediaPlaylist ?: return
        val segments = playlist.segments.mapNotNull { segment ->
            if (segment.hasGapTag || segment.durationUs <= 0L || segment.relativeStartTimeUs < 0L) {
                return@mapNotNull null
            }
            // 开放式 byte-range 无法仅凭清单确认完整长度，不作完整缓存标记。
            if (segment.byteRangeLength == C.LENGTH_UNSET.toLong() && segment.byteRangeOffset > 0L) {
                return@mapNotNull null
            }
            val resolvedUrl = runCatching {
                URI(playlist.baseUri).resolve(segment.url).toString()
            }.getOrNull() ?: return@mapNotNull null
            Triple(
                resolvedUrl,
                segment.relativeStartTimeUs / 1000L to
                    (segment.relativeStartTimeUs + segment.durationUs) / 1000L,
                (segment.byteRangeOffset.coerceAtLeast(0L)) to segment.byteRangeLength,
            )
        }
        if (segments.isEmpty()) return
        hlsCacheScanStarted = true
        val generation = hlsCacheScanGeneration
        val cacheDir = currentVideoCacheDir
        val cacheIdentity = currentVideoCacheIdentity
        Thread({
            val restored = segments.mapNotNull { (url, timeRange, byteRange) ->
                if (ExoPlayerHelper.isVideoSegmentFullyCached(
                        cacheDir,
                        cacheIdentity,
                        url,
                        byteRange.first,
                        byteRange.second,
                    )
                ) timeRange else null
            }
            Handler(Looper.getMainLooper()).post {
                if (generation != hlsCacheScanGeneration || !currentMediaIsHls) return@post
                synchronized(cachedHlsSegments) {
                    restored.forEach { (startMs, endMs) ->
                        cachedHlsSegments[startMs] = maxOf(cachedHlsSegments[startMs] ?: 0L, endMs)
                    }
                }
            }
        }, "HlsCacheRangeRestore").start()
    }

    /**
     * 自己构建 MediaSource：库默认用 DefaultDataSource，不会读 ExoPlayer 缓存，
     * 这里改为读 setUp 传入的缓存目录（视频书是书级缓存目录），
     * 已离线缓存的章节即可直接本地播放，未缓存的章节边播边缓存
     *
     * 目前播放都走 cacheWithPlay=false + 本重写，GCacheManager 分支不会被触发；
     * 本地文件（FileDescriptor）用库默认数据源即可，无需缓存
     */
    override fun setDataSource(context: Context?, uri: Uri?) {
        val dataSource = uri?.toString() ?: return
        mDataSource = dataSource
        mediaSourceGeneration++
        currentVideoCacheDir = mCacheDir
        currentVideoCacheIdentity = VideoPlay.currentVideoCacheIdentity
        currentMediaIsHls =
            ExoPlayerHelper.mimeTypeOfExtension(overrideExtension) == MimeTypes.APPLICATION_M3U8 ||
                mediaMimeTypeOfUrl(dataSource) == MimeTypes.APPLICATION_M3U8
        hlsCacheScanGeneration++
        hlsCacheScanStarted = false
        synchronized(cachedHlsSegments) {
            cachedHlsSegments.clear()
        }
        mMediaSource = ExoPlayerHelper.createVideoMediaSource(
            context ?: mAppContext,
            dataSource,
            mHeaders ?: emptyMap(),
            mCacheDir,
            ExoPlayerHelper.mimeTypeOfExtension(overrideExtension),
            // 普通播放写入书级媒体缓存；BT 本地流已有落盘文件，禁止二次缓存。
            writable = !MagnetStreamIdentityParser.isLocalMagnetStream(dataSource),
            cacheIdentity = VideoPlay.currentVideoCacheIdentity,
        )
    }

    override fun setDataSource(context: Context?, uri: Uri?, headers: MutableMap<String, String>?) {
        // 每次切换媒体都完整替换请求头；没有传入请求头时也必须清空上一集的 Referer/Cookie。
        mHeaders.clear()
        headers?.let(mHeaders::putAll)
        setDataSource(context, uri)
    }

    override fun setDataSource(dataSource: String?) {
        val url = dataSource ?: return
        setDataSource(mAppContext, url.toUri())
    }

    override fun setVolume(left: Float, right: Float) {
        storedLeftVolume = left
        storedRightVolume = right
        super.setVolume(left, right)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        super.onPlaybackStateChanged(playbackState)
        if (playbackState == Player.STATE_READY) {
            mInternalPlayer?.setVolume((storedLeftVolume + storedRightVolume) / 2f)
            restoreHlsCacheRangesFromManifest()
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        restoreHlsCacheRangesFromManifest()
    }

    /**
     * HLS 每个分片加载完成后，利用 MediaLoadData 的时间范围关联缓存状态。
     * 只有 Cache 中覆盖了本次分片完整读取范围，才把该时间段计入已缓存进度。
     */
    @OptIn(UnstableApi::class)
    override fun onLoadCompleted(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
    ) {
        if (!currentMediaIsHls || mediaLoadData.dataType != C.DATA_TYPE_MEDIA) return
        val startMs = mediaLoadData.mediaStartTimeMs
        val endMs = mediaLoadData.mediaEndTimeMs
        if (startMs == C.TIME_UNSET || endMs == C.TIME_UNSET || endMs <= startMs) return

        val dataSpec = loadEventInfo.dataSpec
        val loadedBytes = loadEventInfo.bytesLoaded
        if (loadedBytes <= 0L) return
        if (dataSpec.length > 0L && loadedBytes < dataSpec.length) return
        val segmentUrl = dataSpec.key ?: dataSpec.uri.toString()
        val confirmedLength = dataSpec.length.takeIf { it > 0L } ?: loadedBytes
        val fullyCached = ExoPlayerHelper.isVideoSegmentFullyCached(
            currentVideoCacheDir,
            currentVideoCacheIdentity,
            segmentUrl,
            dataSpec.position,
            confirmedLength,
        )
        if (fullyCached) {
            synchronized(cachedHlsSegments) {
                val previousEnd = cachedHlsSegments[startMs] ?: 0L
                cachedHlsSegments[startMs] = maxOf(previousEnd, endMs)
            }
        }
    }

    /** 获取当前视频实际提供的视频清晰度轨道。 */
    fun getVideoQualityOptions(): List<VideoQualityOption> {
        val player = mInternalPlayer ?: return emptyList()
        val options = mutableListOf(VideoQualityOption("自动", isAuto = true))
        val seen = mutableSetOf<String>()
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .forEach { group ->
                for (index in 0 until group.length) {
                    val format = group.getTrackFormat(index)
                    if (format.height <= 0) continue
                    val label = if (format.height >= 2160) "4K" else "${format.height}P"
                    val unique = "$label-${format.bitrate}"
                    if (seen.add(unique)) {
                        options.add(
                            VideoQualityOption(
                                label = label,
                                trackGroup = group.mediaTrackGroup,
                                trackIndex = index,
                                selected = group.isTrackSelected(index),
                            )
                        )
                    }
                }
            }
        return options.distinctBy { it.label }.sortedWith(
            compareBy<VideoQualityOption> { if (it.isAuto) Int.MAX_VALUE else it.trackGroup?.let { _ -> it.label.removeSuffix("P").toIntOrNull() ?: if (it.label == "4K") 2160 else 0 } ?: 0 }.reversed()
        ).let { list ->
            // 自动始终放在第一项，具体清晰度从高到低排列。
            list.filter { it.isAuto } + list.filterNot { it.isAuto }
        }
    }

    /** 切换清晰度；自动模式清除手动轨道覆盖，交还给 ExoPlayer 自适应选择。 */
    fun selectVideoQuality(option: VideoQualityOption) {
        val selector = mTrackSelector as? DefaultTrackSelector ?: return
        val builder = selector.parameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (!option.isAuto && option.trackGroup != null && option.trackIndex >= 0) {
            builder.addOverride(TrackSelectionOverride(option.trackGroup, listOf(option.trackIndex)))
        }
        selector.setParameters(builder)
    }

    /**
     * 上一集
     */
    fun previous() {
        if (mInternalPlayer == null) {
            return
        }
        val timeline: Timeline = mInternalPlayer.currentTimeline
        if (timeline.isEmpty) {
            return
        }
        val windowIndex: Int = mInternalPlayer.currentMediaItemIndex
        timeline.getWindow(windowIndex, window)
        val previousWindowIndex: Int = mInternalPlayer.previousMediaItemIndex
        if (previousWindowIndex != C.INDEX_UNSET
            && (mInternalPlayer.currentPosition <= MAX_POSITION_FOR_SEEK_TO_PREVIOUS
                    || (window.isDynamic && !window.isSeekable))
        ) {
            mInternalPlayer.seekTo(previousWindowIndex, C.TIME_UNSET)
        } else {
            mInternalPlayer.seekTo(0)
        }
    }

    @OptIn(UnstableApi::class)
    override fun prepareAsyncInternal() {
        val generation = mediaSourceGeneration
        Handler(Looper.myLooper()!!).post {
            // setDataSource 可能已切到下一条媒体；丢弃排队中的旧 prepare。
            if (generation != mediaSourceGeneration) return@post
            if (mTrackSelector == null) {
                mTrackSelector = DefaultTrackSelector(mAppContext)
            }
            mEventLogger = EventLogger(mTrackSelector)
            val preferExtensionDecoders = true
            val useExtensionRenderers = true //是否开启扩展
            val extensionRendererMode: @ExtensionRendererMode Int =
                if (useExtensionRenderers) (if (preferExtensionDecoders) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON) else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
            if (mRendererFactory == null) {
                mRendererFactory = DefaultRenderersFactory(mAppContext)
                mRendererFactory.setExtensionRendererMode(extensionRendererMode)
            }
            // 普通模式最多向前缓冲 300 秒；激进模式取消该时间上限，由播放器持续向前读取。
            mLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    60_000,
                    if (VideoPlay.aggressiveBufferEnabled) Int.MAX_VALUE else 300_000,
                    3_000,
                    10_000,
                )
                // 保留 ExoPlayer 字节阈值，限制内存占用；激进模式只取消 300 秒时间上限。
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
            val newPlayer =
                ExoPlayer.Builder(mAppContext, mRendererFactory).setLooper(Looper.myLooper()!!)
                    .setTrackSelector(mTrackSelector).setLoadControl(mLoadControl)
                    .setMediaSourceFactory(
                        DefaultMediaSourceFactory(
                            ResolvingDataSource.Factory(ExoPlayerHelper.cacheDataSourceFactory){ it }
                        )
                            .setLiveTargetOffsetMs(5000) //直播时延5秒
                    )
                    .build()
            if (generation != mediaSourceGeneration) {
                newPlayer.release()
                return@post
            }
            mInternalPlayer = newPlayer
            mInternalPlayer.addListener(this@Exo2MediaPlayer)
            mInternalPlayer.setVolume((storedLeftVolume + storedRightVolume) / 2f)
            mInternalPlayer.addAnalyticsListener(this@Exo2MediaPlayer)
            mInternalPlayer.addListener(mEventLogger)
            if (mSpeedPlaybackParameters != null) {
                mInternalPlayer.playbackParameters = mSpeedPlaybackParameters
            }
            if (isLooping) {
                mInternalPlayer.repeatMode = Player.REPEAT_MODE_ALL
            }
            if (mSurface != null) mInternalPlayer.setVideoSurface(mSurface)
            mInternalPlayer.setMediaSource(mMediaSource)
            mInternalPlayer.prepare()
            mInternalPlayer.playWhenReady = false
        }
    }

    /**
     * 下一集
     */
    fun next() {
        if (mInternalPlayer == null) {
            return
        }
        val timeline: Timeline = mInternalPlayer.currentTimeline
        if (timeline.isEmpty) {
            return
        }
        val windowIndex: Int = mInternalPlayer.currentMediaItemIndex
        val nextWindowIndex: Int = mInternalPlayer.nextMediaItemIndex
        if (nextWindowIndex != C.INDEX_UNSET) {
            mInternalPlayer.seekTo(nextWindowIndex, C.TIME_UNSET)
        } else if (timeline.getWindow(windowIndex, window).isDynamic) {
            mInternalPlayer.seekTo(windowIndex, C.TIME_UNSET)
        }
    }

    val currentWindowIndex: Int
        get() {
            if (mInternalPlayer == null) {
                return 0
            }
            return mInternalPlayer.currentMediaItemIndex
        }


}
