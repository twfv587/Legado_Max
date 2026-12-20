package io.legado.app.help.http

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationDetectorTest {

    private val url = "https://example.com/"
    private val html = """<!doctype html><html><head></head><body>%s</body></html>"""

    @Test
    fun ordinaryPageReferencingCloudflareResourcesIsNotChallenge() {
        val body = html.format(
            """<script src="/cdn-cgi/challenge-platform/scripts/jsd/main.js"></script>"""
        )
        assertFalse(VerificationDetector.isChallenge(url, 200, "text/html", body))
    }

    @Test
    fun cloudflareMarkerWithExplicitVerificationMessageIsChallenge() {
        val body = html.format(
            """<title>Just a moment</title><script src="/cdn-cgi/challenge-platform/scripts/jsd/main.js"></script>"""
        )
        assertTrue(VerificationDetector.isChallenge(url, 403, "text/html", body))
    }

    @Test
    fun cloudflareMarkerWithoutExplicitVerificationMessageIsNotChallenge() {
        val body = html.format(
            """<script>var path = "/cdn-cgi/challenge-platform/";</script><p>Welcome</p>"""
        )
        assertFalse(VerificationDetector.isChallenge(url, 200, "text/html", body))
    }

    @Test
    fun keyChallengeRequiresCookieReloadAndCalculatorTogether() {
        val body = html.format(
            """<script>document.cookie = "KEY=abc"; location.reload(); function leastFactor() {}</script>"""
        )
        assertTrue(VerificationDetector.isChallenge(url, 200, "text/html", body))
    }

    @Test
    fun partialKeyChallengeMarkersAreNotEnough() {
        val body = html.format(
            """<script>document.cookie = "KEY=abc"; location.reload();</script>"""
        )
        assertFalse(VerificationDetector.isChallenge(url, 200, "text/html", body))
    }

    @Test
    fun mediaAndNonHtmlResponsesAreNotChallenges() {
        val challenge = html.format(
            """<title>Just a moment</title><script src="/cdn-cgi/challenge-platform/"></script>"""
        )
        assertFalse(
            VerificationDetector.isChallenge(
                "https://example.com/video.m3u8", 403, "text/html", challenge
            )
        )
        assertFalse(
            VerificationDetector.isChallenge(
                url, 403, "application/json", challenge
            )
        )
    }
}
