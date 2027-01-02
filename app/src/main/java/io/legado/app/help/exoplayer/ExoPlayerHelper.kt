package io.legado.app.help.exoplayer

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import com.google.gson.reflect.TypeToken
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isVideo
import io.legado.app.help.http.okHttpClient
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.webBook.WebBook
import io.legado.app.utils.GSON
import io.legado.app.constant.AppLog
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.externalCache
import io.legado.app.utils.fromJsonArray
import io.legado.app.utils.isJsonArray
import okhttp3.CacheControl
import org.json.JSONObject
import splitties.init.appCtx
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * 地址里是否出现该流类型标记：`.m3u8` 这类扩展名写法一律算命中（保持原有行为），
 * 另外 `/m3u8/`、`=m3u8` 这种没有扩展名的独立标记也算；黏在别的单词里的（`/prism/`）不算
 */
private fun String.containsMediaTypeToken(token: String): Boolean {
    if (contains(".$token")) return true
    var index = indexOf(token)
    while (index >= 0) {
        val charBefore = if (index > 0) this[index - 1] else null
        val afterIndex = index + token.length
        val charAfter = if (afterIndex < length) this[afterIndex] else null
        if ((charBefore == null || !charBefore.isLetterOrDigit()) &&
            (charAfter == null || !charAfter.isLetterOrDigit())
        ) {
            return true
        }
        index = indexOf(token, index + 1)
    }
    return false
}

/**
 * 媒体地址对应的自适应流 MIME（m3u8 / mpd / ism），普通文件（mp4 等）返回 null
 *
 * 这是"下载用什么下载器 / 缓存算不算完整 / 播放按哪种流播"共用的唯一口径（播放侧见 [mediaExtensionOfUrl]）。
 * 只按路径扩展名判断会漏掉 `/api/m3u8/?url=<真实地址>` 这类代理地址——路径结尾不是 `.m3u8`：
 * 下载侧会把它当普通文件下（只下到一个播放列表、还落了完成标记），播放侧却按 HLS 读同一份缓存，
 * 切片从来没下过，表现为"显示已缓存、点使用缓存也看不了"。
 */
internal fun mediaMimeTypeOfUrl(url: String): String? {
    val lower = url.lowercase()
    return when {
        lower.containsMediaTypeToken("m3u8") -> MimeTypes.APPLICATION_M3U8
        lower.containsMediaTypeToken("mpd") -> MimeTypes.APPLICATION_MPD
        lower.containsMediaTypeToken("ism") -> MimeTypes.APPLICATION_SS
        else -> null
    }
}

/**
 * [mediaMimeTypeOfUrl] 对应的播放器 overrideExtension（m3u8 / mpd / ism），非自适应流返回 null
 *
 * ExoSourceManager 会从 URL 的扩展名推断流类型，代理式地址推断不出来，才需要显式指定。
 */
internal fun mediaExtensionOfUrl(url: String): String? = when (mediaMimeTypeOfUrl(url)) {
    MimeTypes.APPLICATION_M3U8 -> "m3u8"
    MimeTypes.APPLICATION_MPD -> "mpd"
    MimeTypes.APPLICATION_SS -> "ism"
    else -> null
}

/**
 * 动态 HLS 地址的稳定身份：去掉 jmpres 路径令牌及已知临时鉴权参数。
 * 仅用于缓存身份/完成标记；实际网络请求始终保留原始 URL。
 */
internal fun stableMediaCacheIdentity(url: String): String = normalizeMediaCacheUrl(url)

/**
 * 常见 CDN 的临时鉴权/签名参数。
 *
 * 只移除明确用于签名或有效期校验的参数；视频 ID、清晰度、分段选择等业务参数继续保留。
 * 不把泛化的 token/key/id 参数列入此表，避免把真实媒体身份误删造成不同视频串缓存。
 */
private val dynamicMediaAuthParameters = setOf(
    "hdnea",
    // Pornhub 旧格式签名 h/e/f 与常见 token/sign：重试重解析后签名轮换，
    // 不剥离则同一分片 key 变化、已下部分全部 miss 像重新下载。
    "h",
    "e",
    "f",
    "token",
    "sign",
    "auth",
    "validfrom",
    "validto",
    "ipa",
    "hdl",
    "hash",
    "hmac",
    "signature",
    "signaturev2",
    "sig",
    "expires",
    "expire",
    "expiry",
    "auth_key",
    "authkey",
    "access_token",
    "auth_token",
    "policy",
    "key-pair-id",
    "key_pair_id",
    "awsaccesskeyid",
    "googleaccessid",
    "x-amz-algorithm",
    "x-amz-credential",
    "x-amz-date",
    "x-amz-expires",
    "x-amz-signedheaders",
    "x-amz-signature",
    "x-goog-algorithm",
    "x-goog-credential",
    "x-goog-date",
    "x-goog-expires",
    "x-goog-signedheaders",
    "x-goog-signature",
)

private fun isDynamicMediaAuthParameter(name: String): Boolean {
    val normalizedName = name.lowercase()
    return normalizedName in dynamicMediaAuthParameters ||
        normalizedName.startsWith("x-amz-") ||
        normalizedName.startsWith("x-goog-")
}

private fun normalizeMediaCacheUrl(url: String, normalizeHost: Boolean = false): String = runCatching {
    val uri = Uri.parse(url)
    val path = uri.encodedPath.orEmpty()
    val isPornhubHls = path.contains("/jmpres/") && path.contains("/hls/")

    // Pornhub 动态线路可能让同一媒体在不同镜像域名间切换。
    // 缓存身份统一域名，但网络请求仍使用原始 URL；视频 ID、画质和媒体路径保持不变。
    val normalizedPath = if (isPornhubHls) {
        path.replace(
            Regex("(/jmpres/\\d+),[^/]+(/hls/)"),
            "\u00241\u00242",
        )
    } else {
        path
    }

    // HLS/DASH 清单及分片可能在 query 中携带短时签名。
    // 统一剔除明确的鉴权字段，让同一媒体的分片在签名轮换后仍能命中缓存。
    // 其余 query 参数原样保留，避免不同视频/画质/变体错误共用缓存。
    val authParameters = uri.queryParameterNames.filter(::isDynamicMediaAuthParameter)
    val isHttpMedia = normalizeHost && (uri.scheme.equals("http", true) || uri.scheme.equals("https", true))
    // fragment 不会发给服务器，同一资源带不同 fragment 必须共用同一缓存身份
    val hasFragment = !uri.fragment.isNullOrEmpty()
    if (!isPornhubHls && !isHttpMedia && normalizedPath == path && authParameters.isEmpty() && !hasFragment && uri.queryParameterNames.size <= 1) {
        return@runCatching url
    }

    val builder = uri.buildUpon()
        .encodedPath(normalizedPath)
        .fragment(null)
        // 缓存身份不绑定 CDN authority：同一章节的同一路径媒体跨镜像域名时仍可命中。
        // 实际网络请求仍使用原始 URL；书源/书籍/章节 scope 负责隔离不同章节。
        .apply {
            if (isPornhubHls || isHttpMedia) {
                scheme("https")
                encodedAuthority("chapter-media-cache.invalid")
            }
        }
        .clearQuery()
    // query 参数排序：同一媒体参数顺序不同也命中同一缓存。
    uri.queryParameterNames.sorted().forEach { name ->
        if (!isDynamicMediaAuthParameter(name)) {
            uri.getQueryParameters(name).sorted().forEach { value ->
                builder.appendQueryParameter(name, value)
            }
        }
    }
    builder.build().toString()
}.getOrDefault(url)

private fun mediaCacheKey(url: String, normalizeHost: Boolean = false): String = normalizeMediaCacheUrl(url, normalizeHost)

/**
 * 章节视频缓存只允许命中当前章节的 scoped key。
 * 不扫描 URL key 或其他章节的 scoped key；独立播放没有章节身份时仍使用 URL key。
 */
private fun mediaCacheKeyForIdentity(normalizedKey: String, cacheIdentity: String?): String =
    cacheIdentity?.takeIf { it.isNotBlank() }?.let { "$it::$normalizedKey" } ?: normalizedKey

/** HLS 资源目录前缀，用于删除一章时连同其媒体分片一起清理。 */
private fun mediaCacheGroupPrefix(url: String, normalizeHost: Boolean = false): String? = runCatching {
    if (mediaMimeTypeOfUrl(url) == null) return@runCatching null
    val uri = Uri.parse(normalizeMediaCacheUrl(url, normalizeHost))
    val path = uri.encodedPath.orEmpty()
    val hlsIndex = path.indexOf("/hls/")
    val mediaFileEnd = if (hlsIndex >= 0) path.indexOf(".mp4", hlsIndex) else -1
    // Pornhub 类路径以 .mp4 资源目录为组；MissAV 等路径以播放列表所在目录为组。
    val groupPath = if (mediaFileEnd >= 0) {
        path.substring(0, mediaFileEnd + 4)
    } else {
        path.substringBeforeLast('/', path) + "/"
    }
    uri.buildUpon().encodedPath(groupPath).clearQuery().build().toString()
}.getOrNull()

private val mediaCacheKeyFactory = CacheKeyFactory { dataSpec ->
    mediaCacheKey(dataSpec.key ?: dataSpec.uri.toString())
}

@Suppress("unused")
@SuppressLint("UnsafeOptInUsageError")
object ExoPlayerHelper {

    private const val SPLIT_TAG = "\uD83D\uDEA7"

    /** 播放缓存（非离线）上限，沿用历史行为 */
    private const val PLAYBACK_CACHE_MAX_BYTES = 100L * 1024 * 1024

    /** 单本书视频离线缓存上限，超出后按 LRU 淘汰 */
    private const val VIDEO_CACHE_MAX_BYTES = 4L * 1024 * 1024 * 1024

    /** 单本书音频离线缓存上限，超出后按 LRU 淘汰 */
    private const val AUDIO_CACHE_MAX_BYTES = 2L * 1024 * 1024 * 1024

    /** 每本书的视频离线缓存目录，放在书缓存目录内，随书缓存一起删除 */
    private const val VIDEO_BOOK_CACHE_DIR = "video_media"

    /** 每本书的音频离线缓存目录，同上 */
    private const val AUDIO_BOOK_CACHE_DIR = "audio_media"

    /** 下载完成后落一个标记，用于判定自适应流（m3u8/mpd）是否已完整缓存 */
    private const val VIDEO_COMPLETE_SUFFIX = "_complete"

    /** 完成标记里表示"按普通文件（渐进式）下载"的内容 */
    private const val MEDIA_MARK_PROGRESSIVE = "progressive"

    /** 确认假缓存时最多读多少字节的播放列表（切片的第一个地址都在很前面） */
    private const val PLAYLIST_SNIFF_BYTES = 16 * 1024

    private val mapType by lazy {
        object : TypeToken<Map<String, String>>() {}.type
    }

    fun createMediaItem(url: String, headers: Map<String, String>): MediaItem {
        val formatUrl = url + SPLIT_TAG + GSON.toJson(headers, mapType)
        val mediaItemBuilder = MediaItem.Builder().setUri(formatUrl)
        return mediaItemBuilder.build()
    }

    /**
     * 普通（渐进式）媒体源工厂——播放器自带的工厂与"按地址临时建源"共用同一份配置
     *
     * **必须显式开启恒定码率 seek**：`.aac`(ADTS)、CBR `.mp3` 这类不带索引的文件，ExoPlayer 只能按
     * "输入长度 ÷ 平均码率"估算时长与 seek 点；开关关掉时 `duration` 返回 `C.TIME_UNSET`，
     * 进度条 max 落到 1，表现为"不显示进度、一拖就回到开头"。
     * 音频/视频都走 `setMediaSource` 传入这里新建的工厂——单独建源时若另配一份工厂，
     * 等于把播放器那份配置整个绕过（2026-10-01 音频改走 setMediaSource 后就是这样漏的）。
     */
    private fun progressiveMediaSourceFactory(
        context: Context,
        dataSourceFactory: DataSource.Factory,
    ): DefaultMediaSourceFactory = DefaultMediaSourceFactory(
        context,
        DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
    ).setDataSourceFactory(dataSourceFactory).setLiveTargetOffsetMs(5000)

    fun createHttpExoPlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context).setLoadControl(
        DefaultLoadControl.Builder().setBufferDurationsMs(
            DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
            DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS / 10,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS / 10,
        ).build(),
    ).setMediaSourceFactory(progressiveMediaSourceFactory(context, createResolvingDataSource())).build()

    /**
     * 清洗书源给的请求头，避免整段播放被一个坏头打挂、或把上一集的头带到别的域名：
     * - 丢掉空名、含空白/冒号的名字，以及含 CR/LF 的值（OkHttp 建请求时会直接抛异常）；
     * - 丢掉 Range/If-Range：分段范围由播放器按 DataSpec 自己发，书源写死的 Range
     *   会在播放器不发 Range 时截断 MP4/分片；
     * - 丢掉 Host/Content-Length：清单与分片/密钥常不在同一域名，写死 Host 会让
     *   分片请求被 CDN 拒绝（403），Content-Length 对 GET 无意义且可能与实际不符。
     * Cookie/Referer/User-Agent 等其余头原样保留，HLS 清单、分片与 EXT-X-KEY
     * 密钥请求共用同一工厂，才能带上同一套鉴权头解密播放。
     */
    private fun sanitizeHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        headers.forEach { (rawKey, rawValue) ->
            // Gson 反序列化出的 Map 运行时可能含 null，与声明的非空类型不符
            val key: String? = rawKey
            val value: String? = rawValue
            val name = key?.trim().orEmpty()
            if (name.isEmpty() || value.isNullOrEmpty()) return@forEach
            if (name.any { it <= ' ' || it == ':' }) return@forEach
            if (value.any { it == '\r' || it == '\n' }) return@forEach
            when (name.lowercase()) {
                "range", "if-range", "host", "content-length" -> return@forEach
            }
            result[name] = value
        }
        return result
    }

    /**
     * 每个播放器一份独立的解析数据源：请求头存在各自的 OkHttp 工厂里。
     * 以前是全局单例工厂，两个播放器（主播放/悬浮/音频）并发时会互相覆盖
     * Cookie/Referer，轻则 403，重则把上一源的 Cookie 发到别的域名。
     * 缓存仍共用同一 SimpleCache 实例（同目录只允许一个）。
     */
    private fun createResolvingDataSource(): ResolvingDataSource.Factory {
        val upstreamFactory = okhttpDataFactory(emptyMap())
        val playbackCache = simpleCache(legacyCacheDir, PLAYBACK_CACHE_MAX_BYTES)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(playbackCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheReadDataSourceFactory(FileDataSource.Factory())
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(playbackCache)
                    .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE),
            )
        return ResolvingDataSource.Factory(cacheFactory) {
            var res = it
            val uriString = it.uri.toString()
            if (uriString.contains(SPLIT_TAG)) {
                // limit=2：请求头 JSON 里万一出现分隔符也不能把 JSON 截断
                val urls = uriString.split(SPLIT_TAG, limit = 2)
                res = res.withUri(Uri.parse(urls[0]))
                val headers = runCatching {
                    val parsed: Map<String, String>? = GSON.fromJson(urls.getOrNull(1), mapType)
                    sanitizeHeaders(parsed.orEmpty())
                }.getOrDefault(emptyMap())
                // 解析失败也必须清空：保留上一集的 Cookie/Referer 发给新地址是串源
                upstreamFactory.setDefaultRequestProperties(headers)
            }
            res
        }
    }

    /**
     * 支持缓存的DataSource.Factory（全局播放缓存）
     */
    val cacheDataSourceFactory by lazy {
        val playbackCache = simpleCache(legacyCacheDir, PLAYBACK_CACHE_MAX_BYTES)
        // 使用自定义的CacheDataSource以支持设置UA
        CacheDataSource.Factory()
            .setCache(playbackCache)
            .setUpstreamDataSourceFactory(okhttpDataFactory)
            .setCacheReadDataSourceFactory(FileDataSource.Factory())
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(playbackCache)
                    .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE),
            )
    }

    /**
     * Okhttp DataSource.Factory
     */
    private val okhttpDataFactory by lazy {
        val client = okHttpClient.newBuilder()
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
        OkHttpDataSource.Factory(client)
            .setCacheControl(CacheControl.Builder().maxAge(1, TimeUnit.DAYS).build())
    }

    private fun okhttpDataFactory(
        headers: Map<String, String>,
    ): OkHttpDataSource.Factory {
        val clientBuilder = okHttpClient.newBuilder()
            .callTimeout(0, TimeUnit.SECONDS)
        return OkHttpDataSource.Factory(clientBuilder.build())
            .setCacheControl(CacheControl.Builder().maxAge(1, TimeUnit.DAYS).build())
            .setDefaultRequestProperties(sanitizeHeaders(headers))
    }

    private val databaseProvider: StandaloneDatabaseProvider by lazy {
        StandaloneDatabaseProvider(appCtx)
    }

    /** media3 同一目录只允许一个 SimpleCache 实例，这里按目录复用 */
    private val cacheMap = ConcurrentHashMap<String, Cache>()
    private val cacheLock = Any()

    private fun simpleCache(dir: File, maxBytes: Long): Cache {
        val path = dir.absolutePath
        cacheMap[path]?.let { return it }
        return synchronized(cacheLock) {
            cacheMap[path] ?: SimpleCache(
                dir.apply { mkdirs() },
                LeastRecentlyUsedCacheEvictor(maxBytes),
                databaseProvider,
            ).also { cacheMap[path] = it }
        }
    }

    private val legacyCacheDir: File
        get() = File(appCtx.externalCache, "exoplayer")

    /**
     * 每本书的视频离线缓存目录（book_cache/<书>/video_media）
     */
    fun videoBookCacheDir(book: Book): File = File(BookHelp.getCacheDir(book), VIDEO_BOOK_CACHE_DIR)

    /** 预热书级 SimpleCache（IO 线程调用），与正文解析并行，省 setUp 时建缓存等待。 */
    fun warmUpVideoCache(book: Book) {
        runCatching {
            val dir = videoBookCacheDir(book)
            simpleCache(dir, cacheMaxBytes(dir))
        }
    }

    /**
     * 整书换源且 bookUrl 未变化时，旧来源与新来源会共用物理目录。
     * 清除旧视频缓存，避免旧来源的历史 scoped key 被新来源误认并复用。
     */
    fun clearVideoBookCache(book: Book) {
        val cacheDir = videoBookCacheDir(book)
        releaseCache(cacheDir)
        cacheDir.deleteRecursively()
        File(cacheDir.parentFile, cacheDir.name + VIDEO_COMPLETE_SUFFIX).deleteRecursively()
    }

    /**
     * 每本书的音频离线缓存目录（book_cache/<书>/audio_media）
     */
    fun audioBookCacheDir(book: Book): File = File(BookHelp.getCacheDir(book), AUDIO_BOOK_CACHE_DIR)

    /**
     * 该书媒体缓存目录，音频与视频只在目录（与容量上限）上不同
     * @param useVideoCache true 取视频目录，false 取音频目录
     */
    fun mediaBookCacheDir(book: Book, useVideoCache: Boolean): File = if (useVideoCache) videoBookCacheDir(book) else audioBookCacheDir(book)

    /**
     * 释放指定缓存目录的实例，删除缓存目录前必须调用，否则 media3 会持有目录锁
     */
    private fun releaseCache(cacheDir: File) {
        synchronized(cacheLock) {
            cacheMap.remove(cacheDir.absolutePath)?.release()
        }
    }

    fun releaseBookCaches(book: Book) {
        releaseCache(videoBookCacheDir(book))
        releaseCache(audioBookCacheDir(book))
    }

    /**
     * 按书籍缓存目录释放媒体缓存实例（删除/移动目录前调用）
     * @param bookCacheDir book_cache/<书籍文件夹名>
     */
    fun releaseBookMediaCacheOf(bookCacheDir: File) {
        releaseCache(File(bookCacheDir, VIDEO_BOOK_CACHE_DIR))
        releaseCache(File(bookCacheDir, AUDIO_BOOK_CACHE_DIR))
    }

    fun releaseAllBookCaches() {
        synchronized(cacheLock) {
            val iterator = cacheMap.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                // 带分隔符比较，避免把 exoplayer2 这类同前缀的书缓存目录误当全局缓存跳过
                if (entry.key != legacyCacheDir.absolutePath &&
                    !entry.key.startsWith(legacyCacheDir.absolutePath + File.separator)
                ) {
                    entry.value.release()
                    iterator.remove()
                }
            }
        }
    }

    /**
     * 视频章节内容 -> 可下载的媒体地址与请求头
     * 视频书源的正文规则返回的就是媒体地址，这里与播放链路保持一致的解析方式
     */
    suspend fun resolveMediaRequest(
        bookSource: BookSource,
        book: Book,
        chapter: BookChapter,
    ): MediaRequest {
        val content = WebBook.getContentAwait(bookSource, book, chapter).trim()
        if (content.isEmpty()) {
            throw NoStackTraceException("正文为空，无法缓存")
        }
        if (content.startsWith("<")) {
            // 正文返回 mpd 文本的场景，播放时会落临时文件，离线缓存暂不支持
            throw NoStackTraceException("该视频为 mpd 文本，暂不支持离线缓存")
        }
        // 画质协议源（Pornhub 等）正文返回多清晰度 JSON：此前整串交给 AnalyzeUrl，
        // 地址被截断成第一档且每档自带的 Referer/UA 全部丢失，下载分片被 CDN
        // 以 404/403 拒绝（播放走 parseExternalVideoQualities 带请求头所以正常）。
        // 这里与播放同口径解析，取第一档地址+其请求头，源 Cookie 兜底合并。
        if (content.startsWith("LEGADO_VIDEO_QUALITY_V1:")) {
            val sources = runCatching {
                JSONObject(content.removePrefix("LEGADO_VIDEO_QUALITY_V1:"))
                    .optJSONArray("sources")
            }.getOrNull()
            if (sources != null) {
                for (index in 0 until sources.length()) {
                    val item = sources.optJSONObject(index) ?: continue
                    val url = item.optString("url").trim()
                    if (!url.startsWith("http", true)) continue
                    val headers = linkedMapOf<String, String>()
                    AnalyzeUrl(
                        url, source = bookSource, ruleData = book, chapter = chapter,
                    ).getHeaderMapWithCookie().forEach { (key, value) -> headers[key] = value }
                    val headersJson = item.optJSONObject("headers")
                    if (headersJson != null) {
                        val keys = headersJson.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val value = headersJson.optString(key)
                            if (value.isNotEmpty()) headers[key] = value
                        }
                    }
                    return MediaRequest(url, headers)
                }
            }
            throw NoStackTraceException("清晰度数据为空，无法缓存")
        }
        val analyzeUrl = AnalyzeUrl(content, source = bookSource, ruleData = book, chapter = chapter)
        return MediaRequest(analyzeUrl.url, analyzeUrl.getHeaderMapWithCookie())
    }

    /**
     * 磁盘已缓存比例（0~100）：HLS 按清单分片落盘数占比（master 递归 variant 一层），
     * 直链按连续缓存字节占比。供下载续下时给进度播种，避免重试百分比从头计数。
     */
    private fun diskMediaPercent(cacheDir: File, cacheIdentity: String?, url: String, depth: Int = 0): Float {
        if (depth > 1 || !cacheDir.isDirectory) return 0f
        return runCatching {
            if (mediaMimeTypeOfUrl(url) != MimeTypes.APPLICATION_M3U8) {
                return@runCatching diskCachedPercent(cacheDir, cacheIdentity, url).toFloat()
            }
            val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
            val normalizeHost = !cacheIdentity.isNullOrBlank()
            val normalizedKey = mediaCacheKey(url, normalizeHost)
            val resolved = resolveCacheIdentity(cache, cacheDir, cacheIdentity, normalizedKey)
            val playlist = readCachedText(
                cache, url, resolved, normalizeHost, maxBytes = 8 * 1024 * 1024,
            ) ?: return@runCatching 0f
            if (!playlist.trimStart().startsWith("#EXTM3U")) return@runCatching 0f
            var total = 0
            var cachedCount = 0
            for (rawLine in playlist.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val absolute = runCatching { URI(url).resolve(line).toString() }.getOrNull() ?: continue
                if (mediaMimeTypeOfUrl(absolute) == MimeTypes.APPLICATION_M3U8) {
                    return@runCatching diskMediaPercent(cacheDir, resolved, absolute, depth + 1)
                }
                total++
                val segmentKey = mediaCacheKeyForIdentity(
                    mediaCacheKey(absolute, normalizeHost), resolved,
                )
                val bytes = runCatching {
                    cache.getCachedBytes(segmentKey, 0, Long.MAX_VALUE)
                }.getOrDefault(0L)
                if (bytes > 0L) cachedCount++
            }
            if (total == 0) 0f else cachedCount * 100f / total
        }.getOrDefault(0f)
    }

    /**
     * 把一章的媒体文件完整下载进缓存目录
     * @param useVideoCache true 缓存进视频目录，false 缓存进音频目录
     * @return 本次实际下载到的字节数
     */
    fun cacheMedia(
        request: MediaRequest,
        useVideoCache: Boolean = true,
        book: Book,
        cacheIdentity: String? = null,
        progress: ((bytesCached: Long, percentDownloaded: Float) -> Unit)? = null,
        shouldCancel: (() -> Boolean)? = null,
    ): Long {
        require(!useVideoCache || !cacheIdentity.isNullOrBlank()) {
            "视频离线缓存缺少章节身份，已阻止写入无身份缓存"
        }
        val urls = getMediaUrls(request.url)
        require(urls.isNotEmpty()) { "媒体地址为空" }
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        var totalCached = 0L
        urls.forEachIndexed { urlIndex, url ->
            require(isDownloadableMediaUrl(url)) { "不支持下载的媒体地址: $url" }
            if (shouldCancel?.invoke() == true) {
                throw kotlinx.coroutines.CancellationException("媒体缓存已取消")
            }
            var cached = 0L
            // 重试/续下前先刷新清单：缓存里的旧清单含过期分片签名，下载器直接读它
            // 会让未下分片全部 403、已下分片也对不上新签名 key，像无视本地部分重新开始。
            // 刷新失败保留旧清单，下载器照常走缓存。
            refreshPlaylistCache(
                url, request.headers, cacheDir, cacheIdentity,
                deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(15),
            )
            // 进度以磁盘已缓存比例播种且只增不减：下载器 percentDownloaded 从本次
            // 任务重新计数，重试时会把已下过半的进度打回 1%。
            var bestPercent = diskMediaPercent(cacheDir, cacheIdentity, url)
            if (bestPercent > 0f) {
                val seedOverall = (urlIndex + bestPercent / 100f) / urls.size * 100f
                progress?.invoke(0L, seedOverall)
            }
            // DownloadRequest 的 id 只是下载索引里的主键（本项目不写索引）；缓存 key 仍是地址本身，
            // 所以判定/删除/找回都能直接拿地址当 key 用
            val downloadId = if (cacheIdentity.isNullOrBlank()) MD5Utils.md5Encode(url) else MD5Utils.md5Encode("$cacheIdentity\n$url")
            val downloader = DefaultDownloaderFactory(
                mediaCacheDataSourceFactory(
                    request.headers,
                    cacheDir,
                    writable = true,
                    cacheIdentity = cacheIdentity,
                ),
                Executor { it.run() },
            ).createDownloader(
                DownloadRequest.Builder(downloadId, url.toUri())
                    .setMimeType(mediaMimeTypeOfUrl(url))
                    .build(),
            )
            downloader.download { _, bytesCached, percentDownloaded ->
                if (shouldCancel?.invoke() == true) {
                    downloader.cancel()
                    throw kotlinx.coroutines.CancellationException("媒体缓存已取消")
                }
                cached = bytesCached
                // 多地址时按地址个数均分总进度；percentDownloaded 未知时为负数，原样透传。
                // 与磁盘播种比例取大值：续下时下载器从本次计数，百分比不得倒退。
                if (percentDownloaded > bestPercent) bestPercent = percentDownloaded
                val overallPercent = if (bestPercent >= 0f) {
                    (urlIndex + bestPercent / 100f) / urls.size * 100f
                } else {
                    percentDownloaded
                }
                progress?.invoke(bytesCached, overallPercent)
            }
            val resolvedIdentity = if (useVideoCache) {
                resolveCacheIdentity(
                    simpleCache(cacheDir, cacheMaxBytes(cacheDir)), cacheDir,
                    cacheIdentity, mediaCacheKey(url, normalizeHost = true),
                )
            } else cacheIdentity
            markMediaComplete(url, cacheDir, resolvedIdentity)
            totalCached += cached
        }
        return totalCached
    }

    /**
     * 视频播放用的 MediaSource
     *
     * 读取 cacheDir 指向的书级缓存目录：已离线缓存的章节直接走本地文件，
     * 未缓存的章节边播边写入同一个目录
     * @param cacheDir 为空时使用全局播放缓存目录
     */
    /**
     * 判断 HLS 分片在当前视频缓存身份下是否已完整落入磁盘缓存。
     * 与播放 CacheKeyFactory 保持同一套旧 Key 兼容及身份隔离规则。
     */
    fun isVideoSegmentFullyCached(
        cacheDir: File?,
        cacheIdentity: String?,
        segmentUrl: String,
        position: Long,
        length: Long,
    ): Boolean {
        // 未指定 byte-range 长度时，只能从缓存元数据读取完整资源长度；
        // 开放式范围从非零偏移开始时无法确认完整性，直接不标记。
        if (length == 0L || (length < 0L && position > 0L)) return false
        val targetCacheDir = cacheDir ?: legacyCacheDir
        if (!targetCacheDir.isDirectory) return false
        return runCatching {
            val cache = simpleCache(targetCacheDir, cacheMaxBytes(targetCacheDir))
            val normalizeHost = !cacheIdentity.isNullOrBlank()
            val normalizedKey = mediaCacheKey(segmentUrl, normalizeHost)
            val resolved = resolveCacheIdentity(cache, targetCacheDir, cacheIdentity, normalizedKey)
            val cacheKey = mediaCacheKeyForIdentity(normalizedKey, resolved)
            val verifiedLength = if (length > 0L) {
                length
            } else if (position == 0L) {
                ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
            } else {
                -1L
            }
            verifiedLength > 0L && cache.isCached(cacheKey, position, verifiedLength)
        }.getOrDefault(false)
    }

    /**
     * 直链媒体（MP4 等）磁盘缓存百分比：从 0 开始连续缓存的字节占总长比例。
     * 播放器 bufferedPercentage 只是内存缓冲（普通模式最多向前约 300 秒），
     * 自动/手动下载器下到一半时进度条若只看它会明显少显示，故取磁盘口径。
     * 总长未知（元数据没落）时返回 0，不猜。
     */
    fun diskCachedPercent(cacheDir: File?, cacheIdentity: String?, url: String): Int {
        val targetCacheDir = cacheDir ?: legacyCacheDir
        if (!targetCacheDir.isDirectory) return 0
        return runCatching {
            val cache = simpleCache(targetCacheDir, cacheMaxBytes(targetCacheDir))
            val normalizeHost = !cacheIdentity.isNullOrBlank()
            val normalizedKey = mediaCacheKey(url, normalizeHost)
            val resolved = resolveCacheIdentity(cache, targetCacheDir, cacheIdentity, normalizedKey)
            val cacheKey = mediaCacheKeyForIdentity(normalizedKey, resolved)
            val total = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
            if (total <= 0L) return@runCatching 0
            var contiguous = 0L
            for (span in cache.getCachedSpans(cacheKey).filter { it.isCached }.sortedBy { it.position }) {
                if (span.position > contiguous) break
                contiguous = maxOf(contiguous, span.position + span.length)
            }
            (contiguous.coerceAtMost(total) * 100L / total).toInt().coerceIn(0, 100)
        }.getOrDefault(0)
    }

    fun createVideoMediaSource(
        context: Context,
        url: String,
        headers: Map<String, String>,
        cacheDir: File? = null,
        mimeType: String? = null,
        writable: Boolean = true,
        cacheIdentity: String? = null,
    ): MediaSource = progressiveMediaSourceFactory(
        context,
        mediaPlaybackDataSourceFactory(
            url = url,
            headers = headers,
            cacheDir = cacheDir,
            writable = writable,
            cacheIdentity = cacheIdentity,
        ),
    ).createMediaSource(
            MediaItem.Builder()
                .setUri(url)
                .setMimeType(mimeType ?: mediaMimeTypeOfUrl(url))
                .build(),
        )

    /**
     * 播放器扩展名 -> MIME，地址本身看不出流类型时（如 m3u8 只出现在 query 里）使用
     */
    fun mimeTypeOfExtension(extension: String?): String? = when (extension?.lowercase()) {
        "m3u8" -> MimeTypes.APPLICATION_M3U8
        "mpd" -> MimeTypes.APPLICATION_MPD
        "ism" -> MimeTypes.APPLICATION_SS
        else -> null
    }

    /**
     * 判定该章节的视频媒体文件是否已经完整缓存
     */
    fun isVideoCached(url: String?, book: Book, cacheIdentity: String): Boolean =
        isMediaCached(url, book, useVideoCache = true, cacheIdentity = cacheIdentity)

    /**
     * 该地址是否有任意可用本地分片（不限比例）：部分缓存先播判定。
     * HLS 要求清单已缓存且至少一个媒体分片落盘（只有清单不算，旧签名分片
     * 拉不到时起播只会立刻失败）；普通文件要求起始字节已缓存。
     */
    fun hasPartialMediaCache(url: String?, book: Book, cacheIdentity: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        val useVideoCache = book.isVideo
        if (!useVideoCache && !book.isAudio) return false
        if (useVideoCache && cacheIdentity.isNullOrBlank()) return false
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        if (!cacheDir.exists()) return false
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        return getMediaUrls(url).any { mediaUrl ->
            isDownloadableMediaUrl(mediaUrl) &&
                hasPartialMediaUrlCache(cache, mediaUrl, cacheDir, useVideoCache, cacheIdentity)
        }
    }


    /**
     * 候选地址全部对不上时，按章节身份前缀从缓存 key 反查可播地址。
     *
     * 判定此前只认章节 resourceUrl / 清单记录 / 缓存正文三个候选：任一环节
     * 地址没落库、被新签名覆盖或正文是画质协议串，候选就全对不上，
     * 分片明明在磁盘上也判定 cached=false partial=false、转去跑正文规则。
     * scoped key 本身就记着归一化媒体地址，按身份前缀扫 key 即可找回；
     * 身份也变了（换线路/stableId 变化）时，单章书允许扫其他旧前缀，
     * 多章书不扫，避免把别的章节缓存误认成本章。
     */
    fun recoverVideoCachedUrl(
        book: Book,
        cacheIdentity: String,
        allowOtherIdentity: Boolean,
    ): String? {
        if (!book.isVideo || cacheIdentity.isBlank()) return null
        val cacheDir = videoBookCacheDir(book)
        if (!cacheDir.exists()) return null
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        val keys = runCatching { cache.keys }.getOrNull().orEmpty()
        if (keys.isEmpty()) return null
        val prefixes = buildList {
            add(cacheIdentity)
            if (allowOtherIdentity) {
                keys.asSequence()
                    .filter { it.startsWith("video-") && it.contains("::") }
                    .map { it.substringBefore("::") }
                    .distinct()
                    .filter { it != cacheIdentity }
                    .forEach { add(it) }
            }
        }
        for (prefix in prefixes) {
            val candidates = keys.asSequence()
                .filter { it.startsWith("$prefix::") }
                .map { it.removePrefix("$prefix::") }
                .filter { it.startsWith("http") }
                .filter {
                    runCatching {
                        cache.getCachedBytes("$prefix::$it", 0, Long.MAX_VALUE) > 0L
                    }.getOrDefault(false)
                }
                .toList()
            if (candidates.isEmpty()) continue
            // HLS 清单优先：内容确为播放列表才算可播入口，分片 key 不当入口
            val playlist = candidates
                .filter { mediaMimeTypeOfUrl(it) == MimeTypes.APPLICATION_M3U8 }
                .firstOrNull { url ->
                    readCachedText(cache, url, prefix, normalizeHost = true)
                        ?.trimStart()?.startsWith("#EXTM3U") == true
                }
            if (playlist != null) {
                AppLog.putDebug("[视频缓存] 按身份前缀找回清单 prefix=$prefix")
                return restoreMediaAuthority(playlist, book)
            }
            // 普通文件：排除分片类扩展名，剩下的完整/部分文件可作入口
            val file = candidates.firstOrNull { url ->
                mediaMimeTypeOfUrl(url) == null &&
                    !url.substringBefore('?').lowercase().let { path ->
                        path.endsWith(".ts") || path.endsWith(".m4s") ||
                            path.endsWith(".aac") || path.endsWith(".key")
                    }
            }
            if (file != null) {
                AppLog.putDebug("[视频缓存] 按身份前缀找回媒体文件 prefix=$prefix")
                return restoreMediaAuthority(file, book)
            }
        }
        return null
    }

    /** 归一化 key 的域名是占位域名，找回地址时换回源域名供未缓存部分回源。 */
    private fun restoreMediaAuthority(url: String, book: Book): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        if (uri.host != "chapter-media-cache.invalid") return url
        val origin = runCatching { Uri.parse(book.origin) }.getOrNull()
        val authority = origin?.encodedAuthority?.takeIf { it.isNotBlank() } ?: return url
        return uri.buildUpon()
            .scheme(origin.scheme?.takeIf { it.isNotBlank() } ?: "https")
            .encodedAuthority(authority)
            .build().toString()
    }

    /**
     * 缓存判定失败诊断：只记目录/key 数量与候选命中情况，
     * 不记完整地址与签名参数，方便真机日志定位卡在哪一环。
     */
    fun videoCacheDiagnostic(
        book: Book,
        cacheIdentity: String,
        candidates: List<String?>,
    ): String {
        val cacheDir = videoBookCacheDir(book)
        if (!cacheDir.exists()) return "cacheDir不存在 folder=${cacheDir.parentFile?.name}"
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        val keys = runCatching { cache.keys }.getOrNull().orEmpty()
        val identityKeys = keys.filter { it.startsWith("$cacheIdentity::") }
        val identityBytes = identityKeys.sumOf {
            runCatching { cache.getCachedBytes(it, 0, Long.MAX_VALUE) }.getOrDefault(0L)
        }
        val prefixes = keys.asSequence()
            .filter { it.startsWith("video-") && it.contains("::") }
            .map { it.substringBefore("::") }.distinct().count()
        val candidateInfo = candidates.map { candidate ->
            if (candidate.isNullOrBlank()) return@map "空"
            val normalized = mediaCacheKey(candidate, normalizeHost = true)
            val suffixHit = keys.any { it.endsWith("::$normalized") }
            val ext = candidate.substringBefore('?').substringAfterLast('.', "")
                .take(8).ifBlank { "无扩展名" }
            "$ext/suffixHit=$suffixHit"
        }
        return "folder=${cacheDir.parentFile?.name} keys=${keys.size} " +
            "identityKeys=${identityKeys.size} identityBytes=$identityBytes " +
            "prefixes=$prefixes candidates=$candidateInfo"
    }

    private fun hasPartialMediaUrlCache(
        cache: Cache,
        url: String,
        cacheDir: File,
        normalizeHost: Boolean,
        cacheIdentity: String?,
        depth: Int = 0,
    ): Boolean {
        if (depth > 1) return false
        val normalizedKey = mediaCacheKey(url, normalizeHost)
        val resolved = resolveCacheIdentity(cache, cacheDir, cacheIdentity, normalizedKey)
        val cacheKey = mediaCacheKeyForIdentity(normalizedKey, resolved)
        if (runCatching { cache.getCachedBytes(cacheKey, 0, Long.MAX_VALUE) }
                .getOrDefault(0L) <= 0L
        ) return false
        return when (mediaMimeTypeOfUrl(url)) {
            MimeTypes.APPLICATION_M3U8 -> {
                val playlist = readCachedText(
                    cache, url, resolved, normalizeHost, maxBytes = 8 * 1024 * 1024,
                ) ?: return false
                if (!playlist.trimStart().startsWith("#EXTM3U")) return false
                playlist.lineSequence().any { rawLine ->
                    val line = rawLine.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@any false
                    val absolute = runCatching { URI(url).resolve(line).toString() }
                        .getOrNull() ?: return@any false
                    if (mediaMimeTypeOfUrl(absolute) == MimeTypes.APPLICATION_M3U8) {
                        hasPartialMediaUrlCache(
                            cache, absolute, cacheDir, normalizeHost, resolved, depth + 1,
                        )
                    } else {
                        val segmentKey = mediaCacheKeyForIdentity(
                            mediaCacheKey(absolute, normalizeHost), resolved,
                        )
                        runCatching { cache.isCached(segmentKey, 0, 1) }.getOrDefault(false)
                    }
                }
            }
            null -> runCatching { cache.isCached(cacheKey, 0, 1) }.getOrDefault(false)
            else -> {
                // DASH/SmoothStreaming：清单之外还有分片数据才算可用；
                // 视频按章节身份前缀隔离，不会误认其他章节的分片。
                val prefix = resolved?.takeIf { it.isNotBlank() }?.let { "$it::" }
                    ?: return false
                runCatching {
                    cache.keys.any { key ->
                        key.startsWith(prefix) && key != cacheKey &&
                            cache.getCachedBytes(key, 0, Long.MAX_VALUE) > 0L
                    }
                }.getOrDefault(false)
            }
        }
    }

    /**
     * 该书是否有下载器写入的媒体缓存（完成标记目录非空）
     *
     * 只是目录检查，给"找回老缓存"做前置判断：整个书架里绝大多数书都没有媒体缓存，
     * 不该为了它们再去查章节表与缓存内容
     */
    fun hasDownloadedMedia(book: Book): Boolean {
        val cacheDir = mediaBookCacheDir(book, book.isVideo)
        val markerDir = completeMarkerDir(cacheDir)
        return markerDir.isDirectory && !markerDir.listFiles().isNullOrEmpty()
    }

    /**
     * 该书媒体缓存里已经存在的内容：(缓存 key -> 媒体地址)
     *
     * 缓存 key 就是媒体地址本身：下载器（ProgressiveDownloader / HlsDownloader，media3 1.8.0）
     * 与边播边写都按 DataSpec 的地址做 key；DownloadRequest 的 id（url 的 md5）只是下载索引里的
     * 主键，不参与缓存 key——本项目也从没往下载索引里写过记录。所以 key 直接当地址用，
     * [downloadUriById] 只是索引里万一有记录时的兜底。供"章节表里的地址变了"时回查缓存。
     */
    fun cachedMediaEntries(book: Book): List<Pair<String, String>> {
        val useVideoCache = book.isVideo
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        if (!cacheDir.exists()) return emptyList()
        val maxBytes = if (useVideoCache) VIDEO_CACHE_MAX_BYTES else AUDIO_CACHE_MAX_BYTES
        val keys = runCatching { simpleCache(cacheDir, maxBytes).keys }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: return emptyList()
        val downloadUris = downloadUriById()
        return keys.mapNotNull { key ->
            val url = downloadUris[key] ?: key.takeIf { it.startsWith("http") }
            url?.let { key to it }
        }
    }

    /**
     * 从该书已缓存的一组地址里挑出能当"章节播放地址"用的那个
     *
     * HLS 下载会留下播放列表 + 大量切片两类 key：切片地址不能当章节地址（播放与再缓存都要从列表
     * 开始），所以多个都完整时优先挑内容是播放列表（`#EXTM3U`）的；普通文件一章通常就一个 key。
     * 都完整却挑不出播放列表（如一章多段 mp4）时宁可返回 null，也别拿半截地址当作章节地址。
     * 供"整份缓存都属于某一章"的反推场景用（见 CacheManifestHelper.recoverLegacyMediaUrl）。
     */
    fun pickPlayableCachedUrl(urls: Collection<String>, book: Book): String? {
        val useVideoCache = book.isVideo
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        if (!cacheDir.exists()) return null
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        val playable = urls.filter { isMediaUrlCached(cache, it, cacheDir) }
        if (playable.size <= 1) return playable.firstOrNull()
        return playable.firstOrNull { url ->
            readCachedText(cache, url)?.trimStart()?.startsWith("#EXTM3U") == true
        }
    }

    /**
     * 下载索引里的记录：(请求 id -> 媒体地址)
     *
     * DownloadRequest 的 id 是 url 的 md5，但 media3 的下载器并不拿它当缓存 key（key 还是地址），
     * 本项目也没写过下载索引，这个映射通常为空——留着只是兜底，索引里万一有历史记录时能还原出地址
     */
    private fun downloadUriById(): Map<String, String> = runCatching {
        val index = DefaultDownloadIndex(databaseProvider)
        val result = hashMapOf<String, String>()
        val cursor = index.getDownloads()
        try {
            while (cursor.moveToNext()) {
                val request = cursor.download.request
                result[request.id] = request.uri.toString()
            }
        } finally {
            cursor.close()
        }
        result
    }.getOrDefault(emptyMap())

    /**
     * 判定该章节的音频媒体文件是否已经完整缓存
     */
    fun isMediaCached(url: String?, book: Book): Boolean = isMediaCached(url, book, useVideoCache = false)

    private fun isMediaCached(
        url: String?,
        book: Book,
        useVideoCache: Boolean,
        cacheIdentity: String? = null,
    ): Boolean {
        if (url.isNullOrBlank()) return false
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        if (!cacheDir.exists()) return false
        val urls = getMediaUrls(url)
        if (urls.isEmpty()) return false
        if (urls.any { !isDownloadableMediaUrl(it) }) return false
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        if (useVideoCache && cacheIdentity.isNullOrBlank()) return false
        // 画质协议展开的是同一视频的多个清晰度（任一完整即可播），
        // JSON 数组展开的是多段媒体（须全部完整），两种口径不能混。
        val isQualityProtocol = url.trim().startsWith("LEGADO_VIDEO_QUALITY_V1:")
        return if (isQualityProtocol) {
            urls.any {
                isMediaUrlCached(cache, it, cacheDir, normalizeHost = useVideoCache, cacheIdentity = cacheIdentity)
            }
        } else {
            urls.all {
                isMediaUrlCached(cache, it, cacheDir, normalizeHost = useVideoCache, cacheIdentity = cacheIdentity)
            }
        }
    }

    /** 身份别名记忆：cacheDir + 当前身份 -> 实际存缓存的旧身份前缀 */
    private val identityAlias = ConcurrentHashMap<String, String>()
    private val identityAliasLock = Any()
    private val identityAliasLoadedDirs = mutableSetOf<String>()

    private fun identityAliasFile(cacheDir: File): File =
        File(cacheDir.parentFile ?: cacheDir, "video_identity_alias.properties")

    /** 别名落盘：只存内存时进程重启后重新解析，若期间已有资源写进新前缀，
     *  清单走新前缀、分片走旧前缀，同一章缓存被分裂成两套、像重新缓存。 */
    private fun loadIdentityAliases(cacheDir: File) {
        val dirKey = cacheDir.absolutePath
        synchronized(identityAliasLock) {
            if (!identityAliasLoadedDirs.add(dirKey)) return
            runCatching {
                val file = identityAliasFile(cacheDir)
                if (file.isFile) {
                    file.readLines().forEach { line ->
                        val parts = line.split('\t')
                        if (parts.size == 2 && parts[0].startsWith("video-") &&
                            parts[1].startsWith("video-") && parts[0] != parts[1]
                        ) {
                            identityAlias[dirKey + "\n" + parts[0]] = parts[1]
                        }
                    }
                }
            }
        }
    }

    private fun persistIdentityAlias(cacheDir: File, identity: String, oldPrefix: String) {
        runCatching {
            val file = identityAliasFile(cacheDir)
            file.parentFile?.mkdirs()
            val existing = if (file.isFile) file.readLines() else emptyList()
            val kept = existing.filterNot { it.substringBefore('\t') == identity }
            file.writeText((kept + "$identity\t$oldPrefix").joinToString("\n") + "\n")
        }
    }

    /**
     * 解析实际存缓存的身份前缀。
     *
     * 换线路/身份公式变更后，当前身份算出的 scoped key 前缀与缓存时不同，
     * 分片明明在磁盘上却判定不到。按 key 后缀（`::<归一化媒体地址>`）找候选前缀，
     * 以该前缀下缓存总字节最多者为准（分片 bulk 在哪套前缀就统一写哪套），
     * 即使当前前缀已有清单等少量数据也不抢跑，避免清单/分片分裂两套 key。
     * 别名持久化，重启后仍走同一旧前缀，新分片继续写旧前缀不重新缓存。
     */
    private fun resolveCacheIdentity(
        cache: Cache,
        cacheDir: File,
        cacheIdentity: String?,
        normalizedKey: String,
    ): String? {
        val identity = cacheIdentity?.takeIf { it.isNotBlank() } ?: return cacheIdentity
        loadIdentityAliases(cacheDir)
        val aliasKey = cacheDir.absolutePath + "\n" + identity
        identityAlias[aliasKey]?.let { return it }
        synchronized(identityAliasLock) {
            identityAlias[aliasKey]?.let { return it }
            val suffix = "::$normalizedKey"
            val winner = runCatching {
                val keys = cache.keys
                val candidates = keys.asSequence()
                    .filter { it.endsWith(suffix) }
                    .map { it.removeSuffix(suffix) }
                    .filter { it.startsWith("video-") }
                    .distinct()
                    .filter { prefix ->
                        cache.getCachedBytes("$prefix$suffix", 0, Long.MAX_VALUE) > 0L
                    }
                    .toList()
                if (candidates.isEmpty()) return@runCatching null
                if (candidates.size == 1) return@runCatching candidates.first()
                // 多套前缀并存（已分裂）：选总字节最多的一套统一后续读写
                candidates.maxByOrNull { prefix ->
                    keys.asSequence()
                        .filter { it.startsWith("$prefix::") }
                        .sumOf { cache.getCachedBytes(it, 0, Long.MAX_VALUE) }
                }
            }.getOrNull()
            if (winner == null || winner == identity) {
                // 本进程内记住结论，避免逐分片扫 key；不落盘自别名，
                // 下次启动仍可发现旧前缀 bulk 并改走别名。
                identityAlias[aliasKey] = identity
                return identity
            }
            identityAlias[aliasKey] = winner
            persistIdentityAlias(cacheDir, identity, winner)
            AppLog.putDebug("[视频缓存] 身份别名 $identity -> $winner")
            return winner
        }
    }

    /**
     * 缓存被 LRU 淘汰后完成标记可能残留，所以判定时都要求缓存里确实还有数据
     */
    private fun isMediaUrlCached(
        cache: Cache,
        url: String,
        cacheDir: File,
        normalizeHost: Boolean = false,
        cacheIdentity: String? = null,
    ): Boolean {
        val normalizedKey = mediaCacheKey(url, normalizeHost)
        val cacheIdentity = resolveCacheIdentity(cache, cacheDir, cacheIdentity, normalizedKey)
        val cacheKey = mediaCacheKeyForIdentity(normalizedKey, cacheIdentity)
        val cachedBytes = cache.getCachedBytes(cacheKey, 0, Long.MAX_VALUE)
        if (cachedBytes <= 0) return false
        val mediaMimeType = mediaMimeTypeOfUrl(url)
        if (mediaMimeType != null) {
            // 自适应流的切片按切片地址单独缓存，只能靠完成标记判定；
            // 标记里必须写着同一个自适应流类型，才算真的按自适应流下过（见 [markMediaComplete]）
            val mark = readCompleteMarker(url, cacheDir, cacheIdentity)
            if (mark == mediaMimeType) return true
            // 边播边缓存播完整集不会落完成标记（只有离线下载才落）：按缓存清单
            // 核对分片/密钥/初始化段是否全部落盘，全在才算完整并补标记，
            // 否则已缓存完的视频离线时会被判定无缓存、去跑正文规则失败。
            if (mark == null) {
                if (mediaMimeType == MimeTypes.APPLICATION_M3U8 &&
                    hlsCacheComplete(cache, url, normalizeHost, cacheIdentity)
                ) {
                    markMediaComplete(url, cacheDir, cacheIdentity)
                    return true
                }
                return false
            }
            // 旧版本的标记没记类型，按内容确认一次：
            // 确认是"只下到播放列表"的假缓存才清掉；读不准的一律当真缓存，绝不误删用户下好的内容
            if (adaptiveCacheLooksFake(cache, url, normalizeHost, cacheIdentity)) {
                clearFakeAdaptiveCache(cache, url, cacheDir, normalizeHost, cacheIdentity)
                return false
            }
            // 确认过就补齐标记，之后判定不用再读内容
            markMediaComplete(url, cacheDir, cacheIdentity)
            return true
        }
        val contentLength = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
        return if (contentLength > 0) {
            cache.isCached(cacheKey, 0, contentLength)
        } else {
            completeMarker(url, cacheDir, cacheIdentity).isFile
        }
    }

    /**
     * 删除该章节已缓存的媒体文件（删单章缓存时用）
     * @param useVideoCache true 操作视频缓存目录，false 操作音频缓存目录
     */
    fun removeMediaCache(
        url: String?,
        book: Book,
        useVideoCache: Boolean = true,
        cacheIdentity: String? = null,
    ) {
        if (url.isNullOrBlank()) return
        if (useVideoCache && cacheIdentity.isNullOrBlank()) {
            AppLog.put("VideoCacheRemove skipped: missing chapter identity")
            return
        }
        val cacheDir = mediaBookCacheDir(book, useVideoCache)
        if (!cacheDir.exists()) return
        val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        getMediaUrls(url).forEach { mediaUrl ->
            val normalizedUrl = normalizeMediaCacheUrl(mediaUrl, useVideoCache)
            val cacheIdentity = if (useVideoCache) {
                resolveCacheIdentity(cache, cacheDir, cacheIdentity, normalizedUrl)
            } else cacheIdentity
            val groupPrefix = mediaCacheGroupPrefix(mediaUrl, normalizeHost = useVideoCache)
            cache.keys
                .filter { key ->
                    if (useVideoCache) {
                        key == mediaCacheKeyForIdentity(normalizedUrl, cacheIdentity) ||
                            (groupPrefix != null && key.startsWith("$cacheIdentity::$groupPrefix"))
                    } else {
                        val resourceKey = key.substringAfter("::", key)
                        normalizeMediaCacheUrl(resourceKey, false) == normalizedUrl ||
                            (groupPrefix != null && normalizeMediaCacheUrl(resourceKey, false).startsWith(groupPrefix))
                    }
                }
                .forEach(cache::removeResource)
            completeMarker(mediaUrl, cacheDir, cacheIdentity).delete()
            if (!useVideoCache) legacyCompleteMarker(mediaUrl, cacheDir).delete()
        }
    }

    /**
     * 媒体播放数据源：始终优先读缓存目录（离线缓存的章节才能离线播放），
     * [writable] 为 false 时不写缓存，此时若缓存目录都还不存在就直接走网络，
     * 避免"只是播放"也在书籍缓存目录里凭空建出空目录
     */
    private fun mediaPlaybackDataSourceFactory(
        url: String,
        headers: Map<String, String>,
        cacheDir: File? = null,
        writable: Boolean = true,
        cacheIdentity: String? = null,
    ): DataSource.Factory {
        val targetCacheDir = cacheDir ?: legacyCacheDir
        // 不写缓存、缓存目录还不存在（也没缓存可读）且是网络地址时直接走网络，
        // 避免"只是播放"在书籍缓存目录里凭空建出空目录；
        // 本地文件/内容 URI 不短路，仍走下面的缓存数据源（读侧 FileDataSource、未命中由上游的数据源按 scheme 读）
        if (!writable && !targetCacheDir.exists() && isHttpUrl(url)) {
            val upstream = okhttpDataFactory(headers)
            return upstream
        }
        return mediaCacheDataSourceFactory(
            headers,
            targetCacheDir,
            writable,
            ignoreCacheError = true,
            cacheIdentity = cacheIdentity,
        )
    }

    /**
     * 走缓存目录的数据源，[writable] 为 false 时是只读缓存
     *
     * 上游用按 scheme 分发的 [DefaultDataSource]：媒体地址不都是网络地址——书源正文直接返回 mpd 文本时，
     * 播放的是刚落盘的本地临时文件（file://），OkHttp 只认 http/https，读 file:// 会抛
     * `HttpDataSourceException: Malformed URL` 导致整段播放失败（DASH 清单读不到就 Source error）。
     * 默认数据源对 file://、content:// 等本地地址会交给对应的本地数据源，http/https 仍走同一个 OkHttp 工厂。
     *
     * @param ignoreCacheError 播放可以容忍缓存读写出错（缓存只是加速器，出错后退回网络）；
     * 下载不允许，出错要暴露出来以便重试
     */
    private fun mediaCacheDataSourceFactory(
        headers: Map<String, String>,
        cacheDir: File,
        writable: Boolean,
        ignoreCacheError: Boolean = false,
        cacheIdentity: String? = null,
    ): CacheDataSource.Factory {
        val dataCache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
        // 清单与分片都使用稳定 scoped Key：打开先读本地缓存立即播放，
        // 最新清单由播放开始后的后台刷新更新（见 refreshPlaylistCache）。
        val cacheKeyFactory = if (cacheIdentity.isNullOrBlank()) {
            mediaCacheKeyFactory
        } else {
            CacheKeyFactory { dataSpec ->
                val sourceKey = dataSpec.key ?: dataSpec.uri.toString()
                val normalizedKey = mediaCacheKey(sourceKey, normalizeHost = true)
                // 换线路/身份变更后旧缓存挂在旧前缀下，别名解析找回（清单先请求先解析，
                // 分片随后命中别名记忆，不逐片扫 key）
                val resolved = resolveCacheIdentity(dataCache, cacheDir, cacheIdentity, normalizedKey)
                mediaCacheKeyForIdentity(normalizedKey, resolved)
            }
        }
        val upstreamFactory = DefaultDataSource.Factory(appCtx, okhttpDataFactory(headers))
        return CacheDataSource.Factory()
            .setCache(dataCache)
            .setCacheKeyFactory(cacheKeyFactory)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheReadDataSourceFactory(FileDataSource.Factory())
            .apply {
                if (ignoreCacheError) {
                    setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                }
                if (writable) {
                    setCacheWriteDataSinkFactory(
                        CacheDataSink.Factory()
                            .setCache(dataCache)
                            .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE),
                    )
                } else {
                    // CacheDataSource.Factory 默认自带写 sink，不显式传 null
                    // 所谓"只读缓存"仍会边播边写，必须关掉才真的只读
                    setCacheWriteDataSinkFactory(null)
                }
            }
    }

    /**
     * 后台刷新 HLS/DASH 清单缓存：先完整下载新清单，成功后才替换缓存里的旧清单，
     * 失败保留旧清单不影响离线播放。应在 IO 线程调用。
     */
    fun refreshPlaylistCache(
        url: String,
        headers: Map<String, String>,
        cacheDir: File,
        cacheIdentity: String?,
        depth: Int = 0,
        deadlineNanos: Long = System.nanoTime() + TimeUnit.SECONDS.toNanos(3),
    ) {
        val mimeType = mediaMimeTypeOfUrl(url) ?: return
        // 本地文件清单不需要、也不能用 OkHttp 刷新
        if (!isHttpUrl(url)) return
        val normalizeHost = !cacheIdentity.isNullOrBlank()
        val normalizedRefreshKey = mediaCacheKey(url, normalizeHost)
        val resolvedIdentity = if (normalizeHost) {
            resolveCacheIdentity(
                simpleCache(cacheDir, cacheMaxBytes(cacheDir)), cacheDir,
                cacheIdentity, normalizedRefreshKey,
            )
        } else cacheIdentity
        val cacheKey = mediaCacheKeyForIdentity(normalizedRefreshKey, resolvedIdentity)
        // 同一清单的刷新只跑一份：重试播放会反复触发刷新，并发删旧缓存/写新缓存
        // 互相踩踏，写入器关闭提交时文件已被另一份刷新移除而空指针。
        synchronized(playlistRefreshLock) {
            if (!playlistRefreshInFlight.add(cacheKey)) return
        }
        var stage = "构建 HTTP 请求"
        try {
            runCatching {
                val requestBuilder = okhttp3.Request.Builder().url(url)
                // 清洗后再发：写死的 Range 会只拿到清单的一部分、Accept-Encoding
                // 会让 OkHttp 不做透明解压，拿到 gzip 字节写进缓存就把好清单冲坏了
                sanitizeHeaders(headers).forEach { (key, value) ->
                    if (!key.equals("Accept-Encoding", ignoreCase = true)) {
                        requestBuilder.header(key, value)
                    }
                }
                stage = "请求播放列表"
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
                if (remainingMs <= 50) return@runCatching
                val call = okHttpClient.newBuilder().callTimeout(remainingMs, TimeUnit.MILLISECONDS).build()
                    .newCall(requestBuilder.build())
                val bytes = call.execute().use { response ->
                    if (!response.isSuccessful) return@runCatching
                    stage = "读取播放列表响应"
                    val body = response.body ?: return@runCatching
                    // 清单再大也有限；地址被误判成清单时实际可能是媒体文件，
                    // 无上限读进内存会 OOM，超限直接放弃刷新、保留旧清单
                    val maxBytes = 16 * 1024 * 1024
                    if (body.contentLength() > maxBytes) return@runCatching
                    body.byteStream().use { input ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(chunk)
                            if (read < 0) break
                            if (buffer.size() + read > maxBytes) return@runCatching
                            buffer.write(chunk, 0, read)
                        }
                        buffer.toByteArray()
                    }
                }
                if (bytes.isEmpty()) return@runCatching
                // 200 也可能是登录页/错误页 HTML，校验像清单才替换，保住旧的好清单
                val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8)
                    .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                val looksLikePlaylist = when (mimeType) {
                    MimeTypes.APPLICATION_M3U8 -> head.startsWith("#EXTM3U")
                    MimeTypes.APPLICATION_MPD -> head.contains("<MPD")
                    else -> head.contains("<SmoothStreamingMedia") || head.startsWith("<?xml")
                }
                if (!looksLikePlaylist) return@runCatching
                // master 清单里的 variant 清单同样刷新：分片签名在 variant 里，
                // 只刷顶层救不了 variant 过期。相对地址按当前清单 URL 解析。
                if (depth == 0 && mimeType == MimeTypes.APPLICATION_M3U8) {
                    val text = String(bytes, Charsets.UTF_8)
                    val variants = text.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .filter { mediaMimeTypeOfUrl(it.substringBefore('?')) == MimeTypes.APPLICATION_M3U8 || it.contains(".m3u8") }
                        .distinct()
                        .take(4)
                        .toList()
                    variants.forEach { variant ->
                        val absolute = runCatching {
                            java.net.URI(url).resolve(variant).toString()
                        }.getOrNull()
                        if (!absolute.isNullOrBlank() && absolute != url) {
                            refreshPlaylistCache(absolute, headers, cacheDir, resolvedIdentity, 1, deadlineNanos)
                        }
                    }
                }
                stage = "获取缓存实例"
                val cache = simpleCache(cacheDir, cacheMaxBytes(cacheDir))
                // 内容没变不重写：无谓删/写只会与播放器并发抢同一清单 span。
                val newText = String(bytes, Charsets.UTF_8)
                val cachedText = readCachedText(
                    cache, url, resolvedIdentity, normalizeHost,
                    maxBytes = bytes.size + 1,
                )
                if (cachedText == newText) return@runCatching
                // 缓存写入串行执行，避免不同清单的删/写互相干扰。
                synchronized(playlistRefreshLock) {
                    // 播放器正在加载同一清单时 span 被其写入器锁定，此时删旧清单
                    // 再开写入器会空指针、且旧清单已被删掉。先探锁，被锁就跳过：
                    // 播放器自己正在写入的就是最新清单，刷新没有必要。
                    stage = "探测播放列表缓存锁"
                    // 播放器加载清单只短暂锁 span，探不到先短重试几次再跳过：
                    // 下载前刷新被直接跳过时下载器会读旧清单，过期分片签名 404。
                    var probe = runCatching {
                        cache.startReadWriteNonBlocking(cacheKey, 0, bytes.size.toLong())
                    }.getOrNull()
                    var probeRetry = 0
                    while (probe == null && probeRetry < 4) {
                        probeRetry++
                        Thread.sleep(250)
                        probe = runCatching {
                            cache.startReadWriteNonBlocking(cacheKey, 0, bytes.size.toLong())
                        }.getOrNull()
                    }
                    if (probe == null) {
                        AppLog.putDebug("[视频缓存] 清单刷新跳过（播放器占用中）")
                        return@synchronized
                    }
                    runCatching { if (!probe.isCached) cache.releaseHoleSpan(probe) }
                    stage = "删除旧播放列表缓存"
                    cache.removeResource(cacheKey)
                    stage = "创建缓存写入器"
                    val sink = CacheDataSink.Factory()
                        .setCache(cache)
                        .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE)
                        .createDataSink()
                    var opened = false
                    try {
                        stage = "打开缓存写入器"
                        sink.open(
                            DataSpec.Builder().setUri(url).setKey(cacheKey)
                                .setLength(bytes.size.toLong()).build()
                        )
                        opened = true
                        stage = "写入播放列表缓存"
                        sink.write(bytes, 0, bytes.size)
                        stage = "关闭缓存写入器"
                        sink.close()
                        opened = false
                    } finally {
                        // 打开/写入失败时静默关闭清理，不让关闭异常盖掉原始失败阶段。
                        if (opened) runCatching { sink.close() }
                    }
                }
            }.onFailure { error ->
                // 探锁与开写入器之间播放器仍可能抢先锁定 span，CacheDataSink
                // 拿到空 span 空指针。这不是刷新失败，播放器在写最新清单，
                // 只记调试日志，不报错误打扰用户。
                if (error is NullPointerException && stage == "打开缓存写入器") {
                    AppLog.putDebug("[视频缓存] 清单刷新跳过（播放器占用中）")
                } else {
                    // 后台刷新失败只记日志，不弹 Toast 打扰播放。
                    AppLog.put("后台刷新播放列表缓存失败（阶段：$stage）", error)
                }
            }
        } finally {
            synchronized(playlistRefreshLock) { playlistRefreshInFlight.remove(cacheKey) }
        }
    }

    /** 播放列表缓存刷新去重与写入串行锁 */
    private val playlistRefreshLock = Any()
    private val playlistRefreshInFlight = mutableSetOf<String>()

    /**
     * 缓存目录对应的容量上限：旧全局播放缓存沿用历史的 100MB，视频 4GB，音频 2GB
     */
    private fun cacheMaxBytes(cacheDir: File): Long = when (cacheDir.name) {
        VIDEO_BOOK_CACHE_DIR -> VIDEO_CACHE_MAX_BYTES
        AUDIO_BOOK_CACHE_DIR -> AUDIO_CACHE_MAX_BYTES
        else -> PLAYBACK_CACHE_MAX_BYTES
    }

    /**
     * 落完成标记，内容记下这份缓存是按哪种流下载的
     *
     * 自适应流"已完整缓存"只能靠标记判定，记清类型才能把"代理地址被当普通文件下、只下到播放列表"
     * 的假缓存与真正的自适应流缓存区分开（见 [isMediaUrlCached]）
     */
    private fun markMediaComplete(url: String, cacheDir: File, cacheIdentity: String? = null) {
        val mark = mediaMimeTypeOfUrl(url) ?: MEDIA_MARK_PROGRESSIVE
        runCatching {
            completeMarkerDir(cacheDir).mkdirs()
            completeMarker(url, cacheDir, cacheIdentity).writeText(mark)
        }
    }

    private fun readCompleteMarker(url: String, cacheDir: File, cacheIdentity: String? = null): String? {
        val marker = if (cacheIdentity.isNullOrBlank()) {
            completeMarker(url, cacheDir).takeIf { it.isFile }
                ?: legacyCompleteMarker(url, cacheDir).takeIf { it.isFile }
        } else {
            // 新标记按 host 归一化身份落盘（与 scoped 缓存 key 口径一致，换 CDN
            // 域名仍命中）；旧标记按原域名落盘，两个都认。
            completeMarker(url, cacheDir, cacheIdentity).takeIf { it.isFile }
                ?: legacyScopedCompleteMarker(url, cacheDir, cacheIdentity).takeIf { it.isFile }
        } ?: return null
        return runCatching { marker.readText().trim() }.getOrNull()
    }

    /** 旧版完成标记：身份未做 host 归一化 */
    private fun legacyScopedCompleteMarker(url: String, cacheDir: File, cacheIdentity: String): File =
        File(
            completeMarkerDir(cacheDir),
            MD5Utils.md5Encode("$cacheIdentity\n${stableMediaCacheIdentity(url)}"),
        )

    /**
     * 边播边缓存的 HLS 是否已全部落盘：读缓存清单（不联网），
     * variant 清单递归一层，分片/密钥/初始化段逐个核对缓存完整性。
     * 任一缺失或清单读不到都返回 false，不误判完整。
     */
    private fun hlsCacheComplete(
        cache: Cache,
        url: String,
        normalizeHost: Boolean,
        cacheIdentity: String?,
        depth: Int = 0,
    ): Boolean {
        if (depth > 1) return false
        val playlist = readCachedText(cache, url, cacheIdentity, normalizeHost, maxBytes = 8 * 1024 * 1024)
            ?: return false
        if (!playlist.trimStart().startsWith("#EXTM3U")) return false
        var sawSegment = false
        for (rawLine in playlist.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val uriRef = when {
                line.startsWith("#EXT-X-KEY:") || line.startsWith("#EXT-X-MAP:") ||
                    line.startsWith("#EXT-X-MEDIA:") ->
                    Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                line.startsWith("#") -> null
                else -> line
            } ?: continue
            val absolute = runCatching { URI(url).resolve(uriRef).toString() }.getOrNull()
                ?: return false
            if (mediaMimeTypeOfUrl(absolute) == MimeTypes.APPLICATION_M3U8) {
                // variant 清单：递归核对它引用的分片
                if (!hlsCacheComplete(cache, absolute, normalizeHost, cacheIdentity, depth + 1)) {
                    return false
                }
                sawSegment = true
            } else {
                sawSegment = true
                val key = mediaCacheKeyForIdentity(
                    mediaCacheKey(absolute, normalizeHost),
                    cacheIdentity,
                )
                val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
                val complete = if (length > 0) {
                    cache.isCached(key, 0, length)
                } else {
                    cache.getCachedBytes(key, 0, Long.MAX_VALUE) > 0
                }
                if (!complete) return false
            }
        }
        return sawSegment
    }

    /**
     * 缓存里的这份内容是不是"只下到播放列表"的假缓存
     *
     * 播放列表本身很小，把播放列表当普通文件下就只有一个列表、不带任何切片；
     * 真下过的缓存里，列表引用的切片按各自地址单独缓存着。
     * 只有内容确实是一份播放列表（`#EXTM3U` 开头）**并且**它引用的第一个切片不在缓存里才判定为假：
     * 读不到内容、或内容不像列表（byte-range 这类会把媒体写在同一个 key 上）时一律返回 false，
     * 宁可当作真缓存，也不能误删用户已经下好的内容。
     */
    private fun adaptiveCacheLooksFake(
        cache: Cache,
        url: String,
        normalizeHost: Boolean = false,
        cacheIdentity: String? = null,
    ): Boolean {
        val playlist = readCachedText(cache, url, cacheIdentity, normalizeHost) ?: return false
        if (!playlist.trimStart().startsWith("#EXTM3U")) return false
        val firstUri = playlist.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: return false
        val segmentUrl = runCatching { URI(url).resolve(firstUri).toString() }.getOrNull() ?: return false
        val segmentKey = mediaCacheKeyForIdentity(mediaCacheKey(segmentUrl, normalizeHost), cacheIdentity)
        return cache.getCachedBytes(segmentKey, 0, Long.MAX_VALUE) <= 0
    }

    /** 读缓存里某个地址的内容（只读缓存，不联网；没缓存时返回 null） */
    private fun readCachedText(
        cache: Cache,
        url: String,
        cacheIdentity: String? = null,
        normalizeHost: Boolean = false,
        maxBytes: Int = PLAYLIST_SNIFF_BYTES,
    ): String? {
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(
                CacheKeyFactory { dataSpec ->
                    mediaCacheKeyForIdentity(
                        mediaCacheKey(dataSpec.key ?: dataSpec.uri.toString(), normalizeHost),
                        cacheIdentity,
                    )
                },
            )
            .setCacheReadDataSourceFactory(FileDataSource.Factory())
            // 只读嗅探：关掉默认写 sink，且不设上游，未命中直接失败、绝不联网
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        return runCatching {
            dataSource.open(DataSpec(url.toUri()))
            val buffer = ByteArray(maxBytes)
            // 单次 read 不保证读满，第一个分片地址可能落在首个小块之外，循环读满为止
            var total = 0
            while (total < buffer.size) {
                val read = dataSource.read(buffer, total, buffer.size - total)
                if (read <= 0) break
                total += read
            }
            // 读满上限仍有数据说明清单被截断，完整性核对不能拿半份清单判定
            if (maxBytes > PLAYLIST_SNIFF_BYTES && total == buffer.size &&
                dataSource.read(ByteArray(1), 0, 1) > 0) {
                return@runCatching null
            }
            if (total <= 0) null else String(buffer, 0, total, Charsets.UTF_8)
        }.also {
            runCatching { dataSource.close() }
        }.getOrNull()
    }

    /**
     * 清掉"把自适应流当普通文件下"留下的假缓存
     *
     * 这种缓存里只有一个播放列表（切片从没下过），而播放走缓存时命中已缓存的列表后就不会再去网络取，
     * 列表里的切片地址通常带签名、早已失效——留着它连在线播放都可能读到一个拼接坏的列表，
     * 重新缓存也会按这份过期列表去下失效的切片。清掉这一条即可：切片按各自地址单独缓存，
     * 真正下过的切片不受影响，重新缓存时还能直接复用。
     */
    private fun clearFakeAdaptiveCache(
        cache: Cache,
        url: String,
        cacheDir: File,
        normalizeHost: Boolean = false,
        cacheIdentity: String? = null,
    ) {
        runCatching {
            cache.removeResource(mediaCacheKeyForIdentity(mediaCacheKey(url, normalizeHost), cacheIdentity))
            completeMarker(url, cacheDir, cacheIdentity).delete()
            if (cacheIdentity.isNullOrBlank()) legacyCompleteMarker(url, cacheDir).delete()
        }
    }

    private fun legacyCompleteMarker(url: String, cacheDir: File): File =
        File(completeMarkerDir(cacheDir), MD5Utils.md5Encode(url))

    private fun completeMarker(url: String, cacheDir: File, cacheIdentity: String? = null): File {
        // 视频 scoped 缓存 key 已做 host 归一化，完成标记身份同步归一化，
        // 否则换 CDN 域名后分片明明命中、标记却对不上，完整判定假阴性。
        val stableIdentity = if (cacheIdentity.isNullOrBlank()) {
            stableMediaCacheIdentity(url)
        } else {
            normalizeMediaCacheUrl(url, normalizeHost = true)
        }
        val markerIdentity = cacheIdentity?.takeIf { it.isNotBlank() }
            ?.let { "$it\n$stableIdentity" }
            ?: stableIdentity
        return File(completeMarkerDir(cacheDir), MD5Utils.md5Encode(markerIdentity))
    }

    /** 完成标记所在目录，与缓存目录同级（video_media -> video_media_complete） */
    private fun completeMarkerDir(cacheDir: File): File = File(cacheDir.parentFile, cacheDir.name + VIDEO_COMPLETE_SUFFIX)

    /**
     * 章节内容/媒体地址文本 -> 候选媒体地址列表
     *
     * 供"从缓存正文里找回媒体地址"用（音视频章节的缓存正文就是缓存当时的媒体地址），
     * 地址可能是 JSON 数组、单个地址或多行文本，这里都拆开，由调用方逐个去缓存里核对。
     */
    fun mediaUrlsOf(content: String?): List<String> {
        if (content.isNullOrBlank()) return emptyList()
        return getMediaUrls(content.trim())
            .flatMap { it.lineSequence().toList() }
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    private fun getMediaUrls(url: String): List<String> {
        val trimmed = url.trim()
        // 画质协议串（缓存正文常存整段协议）：抽出各清晰度地址，
        // 否则整串被当单个地址判定，scheme 都对不上、缓存永远认不出。
        if (trimmed.startsWith("LEGADO_VIDEO_QUALITY_V1:")) {
            return Regex(""""url"\s*:\s*"([^"]+)"""")
                .findAll(trimmed)
                .map { it.groupValues[1].replace("\\/", "/") }
                .map { stripMediaHeadersSuffix(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
        }
        if (trimmed.isJsonArray()) {
            GSON.fromJsonArray<String>(trimmed).getOrNull()
                ?.map { stripMediaHeadersSuffix(it.trim()) }
                ?.filter { it.isNotBlank() }?.let {
                    return it
                }
        }
        return listOf(stripMediaHeadersSuffix(trimmed))
    }

    /** 地址带 `,{请求头}` 后缀时剥掉：缓存 key 按纯地址存，带后缀永远对不上。 */
    private fun stripMediaHeadersSuffix(url: String): String =
        url.replace(Regex(""",\{.*\}$""", RegexOption.DOT_MATCHES_ALL), "").trim()

    private fun isDownloadableMediaUrl(url: String): Boolean {
        val scheme = url.toUri().scheme ?: return false
        return isHttpUrl(url) ||
            (scheme.equals("file", true) && isAdaptiveMediaUrl(url))
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = url.toUri().scheme ?: return false
        return scheme.equals("http", true) || scheme.equals("https", true)
    }

    private fun isAdaptiveMediaUrl(url: String): Boolean = mediaMimeTypeOfUrl(url) != null

    data class MediaRequest(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    )

    /**
     * 音频播放用的媒体源：优先读该书的音频离线缓存目录（已缓存的章节离线可播），
     * [writable] 为 true 时未缓存的章节边播边缓存
     *
     * 兼容书源返回 JSON 数组（多段媒体拼接播放）与单个地址两种形态
     * @param book 为空时使用全局播放缓存目录
     */
    fun getMediaSource(
        context: Context,
        url: String,
        book: Book? = null,
        headers: Map<String, String> = emptyMap(),
        writable: Boolean = true,
    ): MediaSource {
        val cacheDir = book?.let(::audioBookCacheDir)
        val uris = if (url.isJsonArray()) {
            GSON.fromJsonArray<String>(url).getOrNull()?.filter { it.isNotBlank() }.orEmpty()
        } else {
            listOf(url)
        }
        // 工厂的"是否网络地址"判断要用真实媒体地址，JSON 数组文本不是地址
        val dataSourceFactory = mediaPlaybackDataSourceFactory(
            uris.firstOrNull() ?: url, headers, cacheDir, writable,
        )
        if (uris.size <= 1) {
            val singleUrl = uris.firstOrNull() ?: url
            return progressiveMediaSourceFactory(context, dataSourceFactory).createMediaSource(
                MediaItem.Builder()
                    .setUri(singleUrl)
                    .setMimeType(mediaMimeTypeOfUrl(singleUrl))
                    .build(),
            )
        }
        // 多段拼接与单段共用同一工厂：恒定码率 seek 不丢，
        // 且每段按自身类型建源——数组里混有 m3u8/mpd 时以前一律按渐进式文件播，必然失败
        val mediaSourceFactory = progressiveMediaSourceFactory(context, dataSourceFactory)
        val mediaSourceBuilder = ConcatenatingMediaSource2.Builder()
        for (uri in uris) {
            mediaSourceBuilder.add(
                mediaSourceFactory.createMediaSource(
                    MediaItem.Builder()
                        .setUri(uri)
                        .setMimeType(mediaMimeTypeOfUrl(uri))
                        .build(),
                ),
                3000,
            )
        }
        return mediaSourceBuilder.build()
    }
}
