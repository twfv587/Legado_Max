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
    @Volatile private var hlsCacheScanInFlight = false
    @Volatile private var hlsCacheLastScanMs = 0L
    @Volatile private var hlsCacheScanGeneration = 0

    fun isCurrentMediaHls(): Boolean = currentMediaIsHls

    /** MP4 等直链的磁盘缓存百分比（从头连续缓存字节/总长），供进度条与内存缓冲取大。 */
    fun getDiskCachedPercentage(): Int {
        val url = mDataSource ?: return 0
        if (currentMediaIsHls) return 0
        return ExoPlayerHelper.diskCachedPercent(
            currentVideoCacheDir, currentVideoCacheIdentity, url,
        )
    }

    /** 返回已确认完整落盘的 HLS 时间区间（毫秒）。 */
    fun getHlsCachedRanges(): List<Pair<Long, Long>> {
        if (!currentMediaIsHls) return emptyList()
        // 自动/手动下载器写进磁盘的分片不会走播放器 onLoadCompleted，
        // 只在起播扫一次会让进度条停在起播时的缓存量（下了一半也只显示
        // 播放器缓冲那一小段）。进度回调每秒调用这里，节流重扫磁盘合并。
        restoreHlsCacheRangesFromManifest()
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
        if (!currentMediaIsHls || hlsCacheScanInFlight) return
        val now = System.currentTimeMillis()
        if (now - hlsCacheLastScanMs < 4_000L) return
        val playlist = (mInternalPlayer?.currentManifest as? HlsManifest)?.mediaPlaylist ?: return
        hlsCacheScanInFlight = true
        hlsCacheLastScanMs = now
        val generation = hlsCacheScanGeneration
        val cacheDir = currentVideoCacheDir
        val cacheIdentity = currentVideoCacheIdentity
        Thread({
            // 长视频清单可达上千分片，URL 解析与缓存查询都放后台，不堵主线程。
            val segments = playlist.segments.mapNotNull { segment ->
                if (generation != hlsCacheScanGeneration) return@mapNotNull null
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
            val restored = segments.mapNotNull { (url, timeRange, byteRange) ->
                // 已切到下一条媒体就停止扫描旧清单，不再白做磁盘查询。
                if (generation != hlsCacheScanGeneration) return@mapNotNull null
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
                hlsCacheScanInFlight = false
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
        setDataSourceInternal(context, uri, mHeaders ?: emptyMap())
    }

    override fun setDataSource(context: Context?, uri: Uri?, headers: MutableMap<String, String>?) {
        // 每次切换媒体都完整替换请求头；没有传入请求头时也必须清空上一集的 Referer/Cookie。
        // mHeaders 可能尚未初始化，不能直接 clear() 空指针；本次请求头直接传给内部实现，
        // 不依赖 mHeaders 字段是否已建好，避免 Referer/Cookie 被静默丢掉。
        val requestHeaders: Map<String, String> = headers?.toMap() ?: emptyMap()
        mHeaders?.let {
            it.clear()
            it.putAll(requestHeaders)
        }
        setDataSourceInternal(context, uri, requestHeaders)
    }

    private fun setDataSourceInternal(
        context: Context?,
        uri: Uri?,
        headers: Map<String, String>,
    ) {
        mediaSourceGeneration++
        hlsCacheScanGeneration++
        hlsCacheScanInFlight = false
        hlsCacheLastScanMs = 0L
        synchronized(cachedHlsSegments) {
            cachedHlsSegments.clear()
        }
        val dataSource = uri?.toString()
        if (dataSource.isNullOrBlank()) {
            // 传空地址必须清掉旧媒体源，否则后续 prepare 会把上一集又播出来；
            // 同时递增 generation 让排队中的旧 prepare 失效。
            mDataSource = null
            mMediaSource = null
            currentMediaIsHls = false
            currentVideoCacheDir = null
            currentVideoCacheIdentity = null
            return
        }
        mDataSource = dataSource
        currentVideoCacheDir = mCacheDir
        currentVideoCacheIdentity = VideoPlay.currentVideoCacheIdentity
        currentMediaIsHls =
            ExoPlayerHelper.mimeTypeOfExtension(overrideExtension) == MimeTypes.APPLICATION_M3U8 ||
                mediaMimeTypeOfUrl(dataSource) == MimeTypes.APPLICATION_M3U8
        mMediaSource = ExoPlayerHelper.createVideoMediaSource(
            context ?: mAppContext,
            dataSource,
            headers,
            mCacheDir,
            ExoPlayerHelper.mimeTypeOfExtension(overrideExtension),
            // 普通直链播放写入媒体缓存，复用已缓存分片。
            writable = true,
            cacheIdentity = VideoPlay.currentVideoCacheIdentity,
        )
    }

    override fun setDataSource(dataSource: String?) {
        // 空地址同样走内部清理逻辑，不保留上一条媒体源。
        setDataSource(mAppContext, dataSource?.toUri())
    }

    override fun setVolume(left: Float, right: Float) {
        // NaN/越界音量传给 ExoPlayer 行为未定义，先夹到合法范围再保存与下发。
        storedLeftVolume = if (left.isFinite()) left.coerceIn(0f, 1f) else 1f
        storedRightVolume = if (right.isFinite()) right.coerceIn(0f, 1f) else 1f
        super.setVolume(storedLeftVolume, storedRightVolume)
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
        // 同一清晰度可能有多条不同码率轨道，只保留码率最高的一条；
        // 先 distinctBy 会留下先遇到的低码率轨道，手动选清晰度反而降画质。
        val bestByLabel = mutableMapOf<String, Pair<Int, VideoQualityOption>>()
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .forEach { group ->
                for (index in 0 until group.length) {
                    val format = group.getTrackFormat(index)
                    if (format.height <= 0) continue
                    val label = if (format.height >= 2160) "4K" else "${format.height}P"
                    val existing = bestByLabel[label]
                    if (existing == null || format.bitrate > existing.first) {
                        bestByLabel[label] = format.bitrate to VideoQualityOption(
                            label = label,
                            trackGroup = group.mediaTrackGroup,
                            trackIndex = index,
                            selected = group.isTrackSelected(index),
                        )
                    }
                }
            }
        options.addAll(bestByLabel.values.map { it.second })
        return options.sortedWith(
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
        if (!option.isAuto && option.trackGroup != null &&
            option.trackIndex in 0 until option.trackGroup.length
        ) {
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
        // 调用线程不一定有 Looper，Looper.myLooper()!! 会直接空指针；
        // 播放器回调要回主线程更新 UI，统一在主线程构建。
        Handler(Looper.getMainLooper()).post {
            // setDataSource 可能已切到下一条媒体；丢弃排队中的旧 prepare。
            if (generation != mediaSourceGeneration) return@post
            // 未 setDataSource（或已传空地址清掉）时没有可播的媒体源，不能硬 prepare。
            val mediaSource = mMediaSource ?: return@post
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
            // 播放器内存缓冲恒为普通上限（300 秒 + 默认字节阈值）：缓冲样本驻留
            // 内存，靠它下整集长视频必爆内存。「播放自动下载整集」改走离线
            // 下载器写磁盘（见 VideoPlay.maybeStartAutoDownload），不经这里。
            // minBuffer 30 秒：无条件加载下限，高码率下 60 秒强制驻留约
            // 150MB（20Mbps），30 秒减半且不影响起播/重缓冲阈值。
            mLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 300_000, 1_500, 5_000)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
            val newPlayer =
                ExoPlayer.Builder(mAppContext, mRendererFactory).setLooper(Looper.getMainLooper())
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
            // 重复 prepare（重试/切集未走 release）时旧 ExoPlayer 必须先释放，
            // 否则旧实例继续出声且监听/解码器泄漏，出现双路音频。
            mInternalPlayer?.let { oldPlayer ->
                if (oldPlayer !== newPlayer) {
                    oldPlayer.removeListener(this@Exo2MediaPlayer)
                    oldPlayer.removeAnalyticsListener(this@Exo2MediaPlayer)
                    oldPlayer.release()
                }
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
            mInternalPlayer.setMediaSource(mediaSource)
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

    override fun release() {
        // 让排队中的 prepare 与 HLS 缓存扫描失效，避免 release 后又建出一个播放器实例泄漏。
        mediaSourceGeneration++
        hlsCacheScanGeneration++
        super.release()
    }

    override fun reset() {
        mediaSourceGeneration++
        hlsCacheScanGeneration++
        currentMediaIsHls = false
        synchronized(cachedHlsSegments) {
            cachedHlsSegments.clear()
        }
        super.reset()
    }

    val currentWindowIndex: Int
        get() {
            if (mInternalPlayer == null) {
                return 0
            }
            return mInternalPlayer.currentMediaItemIndex
        }


}
