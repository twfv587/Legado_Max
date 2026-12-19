package io.legado.app.help.http

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationDetectorTest {

    @Test
    fun `Cloudflare challenge is detected on forbidden HTML response`() {
        assertTrue(
            VerificationDetector.isChallenge(
                url = "https://example.com/recommended",
                statusCode = 403,
                contentType = "text/html; charset=UTF-8",
                body = """<!doctype html><html><head><script>window.__cf_chl_opt = {};</script></head><body>Just a moment...</body></html>"""
            )
        )
    }

    @Test
    fun `Cloudflare challenge is detected even when returned with status 200`() {
        assertTrue(
            VerificationDetector.isChallenge(
                url = "https://example.com/",
                statusCode = 200,
                contentType = "text/html",
                body = """<html><script src="/cdn-cgi/challenge-platform/scripts/jsd/main.js"></script></html>"""
            )
        )
    }

    @Test
    fun `Cloudflare challenge is detected on unauthorized HTML response`() {
        assertTrue(
            VerificationDetector.isChallenge(
                url = "https://example.com/verify",
                statusCode = 401,
                contentType = "text/html",
                body = """<html><script>window.__cf_chl_opt = {};</script></html>"""
            )
        )
    }

    @Test
    fun `ordinary forbidden page is not treated as verification`() {
        assertFalse(
            VerificationDetector.isChallenge(
                url = "https://example.com/private",
                statusCode = 403,
                contentType = "text/html",
                body = """<html><body>Access denied</body></html>"""
            )
        )
    }

    @Test
    fun `JSON API response is never treated as browser verification`() {
        assertFalse(
            VerificationDetector.isChallenge(
                url = "https://example.com/api/list",
                statusCode = 403,
                contentType = "application/json",
                body = """{"error":"__cf_chl_opt"}"""
            )
        )
    }

    @Test
    fun `media playlist is excluded even if its text contains challenge markers`() {
        assertFalse(
            VerificationDetector.isChallenge(
                url = "https://cdn.example.com/video/index.m3u8",
                statusCode = 403,
                contentType = "application/vnd.apple.mpegurl",
                body = """#EXTM3U __cf_chl_opt"""
            )
        )
    }

    @Test
    fun keyJavaScriptCookieChallengeIsDetectedOnHttp200Html() {
        val keyChallenge = """<!doctype html><html><head><script>
            function leastFactor(n) { return n; }
            function go() {
                document.cookie="KEY=123*456:789:123456:1;path=/;";
                document.location.reload(true);
            }
        </script></head><body onload="go()">Loading...</body></html>"""
        assertTrue(
            VerificationDetector.isChallenge(
                url = "https://example.com/recommended",
                statusCode = 200,
                contentType = "text/html; charset=UTF-8",
                body = keyChallenge
            )
        )
    }

    @Test
    fun ordinaryKeyCookieReferenceWithoutChallengeReloadIsNotDetected() {
        assertFalse(
            VerificationDetector.isChallenge(
                url = "https://example.com/account",
                statusCode = 200,
                contentType = "text/html",
                body = """<html><body><script>document.cookie="KEY=enabled";</script></body></html>"""
            )
        )
    }

    @Test
    fun `human verification needs both phrase and challenge widget`() {
        assertTrue(
            VerificationDetector.isChallenge(
                url = "https://example.com/verify",
                statusCode = 503,
                contentType = "text/html",
                body = """<html><body>Verify you are human <div class="hcaptcha"></div></body></html>"""
            )
        )
    }
}
