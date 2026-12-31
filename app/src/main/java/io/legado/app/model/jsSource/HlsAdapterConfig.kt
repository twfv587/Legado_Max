package io.legado.app.model.jsSource

import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * 书源可选的 HLS 专用恢复适配器。
 *
 * 适配器只声明 URL 匹配规则和代理 URL 模板；网络请求、有限重试、缓存与生命周期仍由 App 管理。
 */
data class HlsAdapterConfig(
    val adapterId: String,
    val matchUrlRegex: Regex,
    val proxyUrlTemplate: String,
    val videoId: String,
    val maxRetries: Int,
) {
    fun matches(url: String): Boolean = matchUrlRegex.containsMatchIn(url)

    fun buildProxyUrl(originalUrl: String): String? {
        if (!matches(originalUrl)) return null
        val encodedUrl = Base64.encodeToString(
            originalUrl.toByteArray(StandardCharsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val result = proxyUrlTemplate
            .replace("{videoId}", Uri.encode(videoId))
            .replace("{urlBase64Url}", encodedUrl)
        val uri = Uri.parse(result)
        return result.takeIf { uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() }
    }

    companion object {
        const val PROTOCOL = "legado.hls-adapter"
        const val VERSION = 1

        fun parse(json: String?): HlsAdapterConfig? = runCatching {
            if (json.isNullOrBlank()) return null
            val obj = JSONObject(json)
            if (obj.optString("protocol") != PROTOCOL || obj.optInt("version") != VERSION) return null
            val adapterId = obj.optString("adapterId").takeIf(String::isNotBlank) ?: return null
            val regexText = obj.optString("matchUrlRegex").takeIf { it.isNotBlank() && it.length <= 512 } ?: return null
            val regex = Regex(regexText)
            val template = obj.optString("proxyUrlTemplate").takeIf(String::isNotBlank) ?: return null
            if (!template.contains("{urlBase64Url}")) return null
            val videoId = obj.optString("videoId")
            if (template.contains("{videoId}") && videoId.isBlank()) return null
            val maxRetries = obj.optInt("maxRetries", 1).coerceIn(0, 1)
            val sample = template.replace("{videoId}", "sample").replace("{urlBase64Url}", "aHR0cHM6Ly9leGFtcGxlLmNvbS8=")
            val sampleUri = Uri.parse(sample)
            if (!sampleUri.scheme.equals("https", true) || sampleUri.host.isNullOrBlank()) return null
            HlsAdapterConfig(adapterId, regex, template, videoId, maxRetries)
        }.getOrNull()
    }
}
