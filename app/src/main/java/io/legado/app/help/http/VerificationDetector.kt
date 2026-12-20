package io.legado.app.help.http

/**
 * 只识别具有明确挑战特征的 HTML 验证页，避免把普通 403、JSON API 或媒体响应误判为验证。
 */
object VerificationDetector {

    private val mediaPath = Regex(
        """\\.(m3u8|m3u|ts|m4s|mp4|m4v|webm|mp3|aac|jpg|jpeg|png|gif|webp)(?:$|/)""",
        RegexOption.IGNORE_CASE
    )
    // 这些标记也可能出现在普通网页引用的 Cloudflare 资源中，必须与明确的验证页文案同时出现。
    private val cloudflareMarkers = listOf(
        "__cf_chl_opt", "cf-chl-", "cf_chl_", "/cdn-cgi/challenge-platform/",
        "cf-browser-verification"
    )
    private val cloudflareVerificationPhrases = listOf(
        "just a moment",
        "attention required! | cloudflare",
        "checking your browser before accessing",
        "verify you are human",
        "performing security verification",
        "checking if the site connection is secure"
    )
    private val keyCookieAssignment = Regex(
        """document\\s*\\.\\s*cookie\\s*=\\s*["'][^"']*\\bKEY\\s*=""",
        RegexOption.IGNORE_CASE
    )
    private val keyChallengeReload = Regex(
        """(?:document\\s*\\.\\s*location|window\\s*\\.\\s*location|location)\\s*\\.\\s*reload\\s*\\(""",
        RegexOption.IGNORE_CASE
    )
    private val keyChallengeCalculator = Regex("""\\bleastFactor\\s*\\(""", RegexOption.IGNORE_CASE)
    private val humanVerificationPhrases = listOf(
        "verify you are human", "checking your browser",
        "checking if the site connection is secure",
        "complete the security check", "performing security verification"
    )
    private val challengeWidgets = listOf("captcha", "turnstile", "hcaptcha", "recaptcha", "challenge-platform")

    fun isChallenge(url: String, statusCode: Int, contentType: String?, body: String): Boolean {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
        if (mediaPath.containsMatchIn(url.substringBefore('?').substringBefore('#'))) return false
        if (statusCode !in setOf(200, 401, 403, 429, 503)) return false
        if (body.isBlank() || body.length > 2 * 1024 * 1024) return false
        val type = contentType.orEmpty().lowercase()
        if (type.isNotEmpty() && !type.contains("text/html") && !type.contains("application/xhtml")) return false
        if (!body.contains("<html", true) && !body.contains("<!doctype html", true)) return false

        val html = body.lowercase()
        // KEY 验证必须同时具备 cookie 写入、页面重载和专用计算函数，不能仅凭单个脚本词汇触发。
        if (keyCookieAssignment.containsMatchIn(body) &&
            keyChallengeReload.containsMatchIn(body) &&
            keyChallengeCalculator.containsMatchIn(body)
        ) return true

        // Cloudflare 的资源标记本身不代表验证页；要求再出现明确的拦截/验证提示。
        if (cloudflareMarkers.any(html::contains) &&
            cloudflareVerificationPhrases.any(html::contains)
        ) return true

        // 其他 CAPTCHA/人机验证也要求提示文案与验证组件同时存在。
        return humanVerificationPhrases.any(html::contains) &&
            challengeWidgets.any(html::contains)
    }
}
