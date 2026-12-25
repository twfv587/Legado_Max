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
        // GlideUrl 默认只按 URL 建立数据缓存身份；同一 URL 在不同书源中可能使用
        // 不同请求头或解密规则。将来源和内容类型纳入磁盘数据缓存键，避免跨上下文复用。
        val sourceKey = SourceAwareGlideKey(model.cacheKey, sourceOrigin, manga)
        return ModelLoader.LoadData(sourceKey, OkHttpStreamFetcher(model, options))
    }

    override fun handles(model: GlideUrl): Boolean {
        return true
    }

    private data class SourceAwareGlideKey(
        private val url: String,
        private val sourceOrigin: String?,
        private val manga: Boolean,
    ) : Key {
        override fun updateDiskCacheKey(messageDigest: MessageDigest) {
            updateString(messageDigest, url)
            updateString(messageDigest, sourceOrigin.orEmpty())
            messageDigest.update((if (manga) 1 else 0).toByte())
        }

        private fun updateString(messageDigest: MessageDigest, value: String) {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            messageDigest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
            messageDigest.update(bytes)
        }
    }
}
