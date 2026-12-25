package io.legado.app.help.glide

import com.bumptech.glide.load.Key
import com.bumptech.glide.load.Option
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.ModelLoader
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

object OkHttpModelLoader : ModelLoader<GlideUrl?, InputStream?> {

    val loadOnlyWifiOption = Option.memory("loadOnlyWifi", false)
    val sourceOriginOption = Option.memory<String>("sourceOrigin")
    val mangaOption = Option.memory<Boolean>("manga", false)

    override fun buildLoadData(
        model: GlideUrl,
        width: Int,
        height: Int,
        options: Options,
    ): ModelLoader.LoadData<InputStream?> {
        val sourceOrigin = options.get(sourceOriginOption)
        val manga = options.get(mangaOption) == true
        // GlideUrl 的默认磁盘数据键不包含请求头；相同 URL 在同一来源下也可能使用
        // 不同鉴权/请求头。只把请求头的 SHA-256 摘要放入缓存键，绝不保存 Cookie 明文。
        val headerFingerprint = headersFingerprint(model)
        val sourceKey = SourceAwareGlideKey(model.cacheKey, sourceOrigin, manga, headerFingerprint)
        return ModelLoader.LoadData(sourceKey, OkHttpStreamFetcher(model, options))
    }

    override fun handles(model: GlideUrl): Boolean {
        return true
    }

    private fun headersFingerprint(model: GlideUrl): String {
        val digest = MessageDigest.getInstance("SHA-256")
        model.headers.headers.toSortedMap().forEach { (name, value) ->
            updateString(digest, name)
            updateString(digest, value)
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun updateString(messageDigest: MessageDigest, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        messageDigest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
        messageDigest.update(bytes)
    }

    private data class SourceAwareGlideKey(
        private val url: String,
        private val sourceOrigin: String?,
        private val manga: Boolean,
        private val headerFingerprint: String,
    ) : Key {
        override fun updateDiskCacheKey(messageDigest: MessageDigest) {
            OkHttpModelLoader.updateString(messageDigest, url)
            OkHttpModelLoader.updateString(messageDigest, sourceOrigin.orEmpty())
            OkHttpModelLoader.updateString(messageDigest, headerFingerprint)
            messageDigest.update((if (manga) 1 else 0).toByte())
        }
    }
}
