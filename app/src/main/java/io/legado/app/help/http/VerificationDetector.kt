package io.legado.app.help.http

/**
 * Detects real browser-verification interstitials without treating ordinary
 * authorization errors or media responses as verification pages.
 *
 * This is intentionally conservative: only HTML responses with strong
 * challenge markers are eligible.
 */
object VerificationDetector {

    private val mediaPath = Regex(
        """\.(m3u8|m3u|ts|m4s|mp4|m4v|webm|mp3|aac|jpg|jpeg|png|gif|webp)(?:$|/)""",
        RegexOption.IGNORE_CASE
    )

    private val cloudflareMarkers = listOf(
        "__cf_chl_opt",
        "cf-chl-",
        "cf_chl_",
        "/cdn-cgi/challenge-platform/",
        "cf-browser-verification"
    )

    // KEY-cookie JavaScript interstitials set a KEY cookie and reload the page.
    // HTTP clients cannot execute this script, so it must be handed to a WebView.
    private val keyCookieAssignment = Regex(
        """document\s*\.\s*cookie\s*=\s*["'][^"']*\bKEY\s*=""",
        RegexOption.IGNORE_CASE
    )
    private val keyChallengeReload = Regex(
        """(?:document\s*\.\s*location|window\s*\.\s*location|location)\s*\.\s*reload\s*\(""",
        RegexOption.IGNORE_CASE
    )
    private val keyChallengeCalculator = Regex("""\bleastFactor\s*\(""", RegexOption.IGNORE_CASE)

    private val humanVerificationPhrases = listOf(
        "verify you are human",
        "checking your browser",
        "checking if the site connection is secure",
        "complete the security check",
        "performing security verification"
    )

    private val challengeWidgets = listOf(
        "captcha",
        "turnstile",
        "hcaptcha",
        "recaptcha",
        "challenge-platform"
    )

    fun isChallenge(
        url: String,
        statusCode: Int,
        contentType: String?,
        body: String
    ): Boolean {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return false
        }
        if (mediaPath.containsMatchIn(url.substringBefore('?').substringBefore('#'))) {
            return false
        }
        if (statusCode !in setOf(200, 401, 403, 429, 503)) {
            return false
        }
        if (body.isBlank() || body.length > 2 * 1024 * 1024) {
            return false
        }

        val type = contentType.orEmpty().lowercase()
        if (type.isNotEmpty() &&
            !type.contains("text/html") &&
            !type.contains("application/xhtml")
        ) {
            return false
        }

        val html = body.lowercase()
        if (!html.contains("<html") && !html.contains("<!doctype html")) {
            return false
        }

        if (cloudflareMarkers.any(html::contains)) {
            return true
        }

        // Require the complete signature; a normal KEY cookie reference alone
        // must not trigger the verification browser.
        if (keyCookieAssignment.containsMatchIn(body) &&
            keyChallengeReload.containsMatchIn(body) &&
            keyChallengeCalculator.containsMatchIn(body)
        ) {
            return true
        }

        val hasHumanVerificationPhrase = humanVerificationPhrases.any(html::contains)
        val hasChallengeWidget = challengeWidgets.any(html::contains)
        return hasHumanVerificationPhrase && hasChallengeWidget
    }
}
