package io.legado.app.help.glide

import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.HttpException
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.util.ContentLengthInputStream
import com.script.rhino.runScriptWithContext
import io.legado.app.data.entities.BaseSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.http.addHeaders
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.okHttpClientManga
import io.legado.app.help.source.SourceHelp
import io.legado.app.model.ReadManga
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.utils.ImageUtils
import io.legado.app.utils.isWifiConnect
import io.legado.app.utils.printOnDebug
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.SupervisorJob
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import splitties.init.appCtx
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream


class OkHttpStreamFetcher(
    private val url: GlideUrl,
    private val options: Options,
) :
    DataFetcher<InputStream>, okhttp3.Callback {
    private var stream: InputStream? = null
    private var responseBody: ResponseBody? = null
    @Volatile
    private var callback: DataFetcher.DataCallback<in InputStream>? = null
    private var source: BaseSource? = null
    private val manga = options.get(OkHttpModelLoader.mangaOption) == true
    private val coroutineContext = SupervisorJob()
    private val coroutineScope = CoroutineScope(coroutineContext)
    private lateinit var analyzedUrl: GlideUrl

    @Volatile
    private var call: Call? = null
    @Volatile
    private var isCancelled = false

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        if (isCancelled) return
        val loadOnlyWifi = options.get(OkHttpModelLoader.loadOnlyWifiOption) ?: false
        if (loadOnlyWifi && !appCtx.isWifiConnect) {
            callback.onLoadFailed(NoStackTraceException("只在wifi加载图片"))
            return
        }

        options.get(OkHttpModelLoader.sourceOriginOption)?.let { sourceUrl ->
            source = SourceHelp.getSource(sourceUrl)
        }

        analyzedUrl = AnalyzeUrl(
            url.toString(),
            source = source,
            coroutineContext = coroutineContext
        ).getGlideUrl()

        val requestBuilder = Request.Builder().url(analyzedUrl.toStringUrl())
        requestBuilder.addHeaders(analyzedUrl.headers)
        val request: Request = requestBuilder.build()
        val newCall = if (manga) {
            okHttpClientManga.newCall(request)
        } else {
            okHttpClient.newCall(request)
        }
        synchronized(this) {
            if (isCancelled) {
                newCall.cancel()
                return
            }
            this.callback = callback
            call = newCall
        }
        newCall.enqueue(this)
    }

    override fun cleanup() {
        synchronized(this) {
            isCancelled = true
            callback = null
        }
        kotlin.runCatching {
            stream?.close()
        }
        responseBody?.close()
        coroutineContext.cancel()
    }

    override fun cancel() {
        // Glide 取消请求后不应再收到异步解密协程的迟到回调。
        val currentCall = synchronized(this) {
            isCancelled = true
            callback = null
            call
        }
        currentCall?.cancel()
        coroutineContext.cancel()
    }

    override fun getDataClass(): Class<InputStream> {
        return InputStream::class.java
    }

    override fun getDataSource(): DataSource {
        return DataSource.REMOTE
    }

    override fun onFailure(call: Call, e: IOException) {
        synchronized(this) {
            callback?.onLoadFailed(e)
        }
    }

    override fun onResponse(call: Call, response: Response) {
        responseBody = response.body
        if (!response.isSuccessful) {
            responseBody?.close()
            synchronized(this) {
                callback?.onLoadFailed(HttpException(response.message, response.code))
            }
            return
        }
        if (ImageUtils.skipDecode(source, !manga)) {
            onStreamReady(responseBody!!.byteStream())
            return
        }
        Coroutine.async(coroutineScope, executeContext = IO) {
            // 读流/解密必须保证回调 Glide：协程块里抛出的异常会被 Coroutine 记录后吞掉，
            // 不回调的话 Glide 的请求会永远停在 pending（表现为封面上一直显示占位图，
            // 而同一张图在新发起的请求里是正常的）
            val decodeResult = runCatching {
                runScriptWithContext(coroutineContext) {
                    if (manga) {
                        ImageUtils.decode(
                            url.toString(),
                            responseBody!!.bytes(),
                            isCover = false,
                            source,
                            ReadManga.book
                        )?.inputStream()
                    } else {
                        ImageUtils.decode(
                            analyzedUrl.toStringUrl(), responseBody!!.byteStream(),
                            isCover = true, source
                        )
                    }
                }
            }.onFailure {
                it.printOnDebug()
            }.getOrNull()
            onStreamReady(decodeResult)
        }
    }

    private fun onStreamReady(inputStream: InputStream?) {
        synchronized(this) {
            val currentCallback = callback
            if (currentCallback == null) {
                // 请求已取消；关闭迟到的解密结果，不再回调 Glide。
                inputStream?.close()
                return
            }
            if (inputStream == null) {
                currentCallback.onLoadFailed(NoStackTraceException("封面二次解密失败"))
            } else {
                val contentLength: Long =
                    if (inputStream is ByteArrayInputStream) inputStream.available().toLong()
                    else responseBody!!.contentLength()
                stream = ContentLengthInputStream.obtain(inputStream, contentLength)
                currentCallback.onDataReady(stream)
            }
        }
    }

}
