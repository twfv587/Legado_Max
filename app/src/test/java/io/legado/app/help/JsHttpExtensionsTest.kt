package io.legado.app.help

import com.script.ScriptBindings
import com.script.rhino.RhinoScriptEngine
import io.legado.app.data.entities.BaseSource
import org.jsoup.Connection
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 回归：书源 JS 传入 JSON.stringify(headers) 时，Rhino 必须能匹配
 * get/head/post 的字符串请求头重载，并将请求头解析为 Map。
 */
class JsHttpExtensionsTest {

    private class HeaderProbe : JsHttpExtensions {
        var lastGetHeaders: Map<String, String>? = null
        var lastHeadHeaders: Map<String, String>? = null
        var lastPostHeaders: Map<String, String>? = null

        override fun getSource(): BaseSource? = null

        override fun getTag(): String? = null

        override fun get(urlStr: String, headers: Map<String, String>): Connection.Response {
            lastGetHeaders = headers
            throw IllegalStateException("captured")
        }

        override fun head(urlStr: String, headers: Map<String, String>): Connection.Response {
            lastHeadHeaders = headers
            throw IllegalStateException("captured")
        }

        override fun post(urlStr: String, body: String, headers: Map<String, String>): Connection.Response {
            lastPostHeaders = headers
            throw IllegalStateException("captured")
        }
    }

    @Test
    fun jsonStringHeadersResolveInRhino() {
        val probe = HeaderProbe()
        val bindings = ScriptBindings()
        bindings["java"] = probe

        runCatching {
            RhinoScriptEngine.eval(
                """java.get("https://example.com/", JSON.stringify({"Referer":"https://example.com/"}))""",
                bindings,
            )
        }
        assertEquals(mapOf("Referer" to "https://example.com/"), probe.lastGetHeaders)

        runCatching {
            RhinoScriptEngine.eval(
                """java.head("https://example.com/", JSON.stringify({"Accept":"*/*"}))""",
                bindings,
            )
        }
        assertEquals(mapOf("Accept" to "*/*"), probe.lastHeadHeaders)

        runCatching {
            RhinoScriptEngine.eval(
                """java.post("https://example.com/", "{}", JSON.stringify({"Content-Type":"application/json"}))""",
                bindings,
            )
        }
        assertEquals(mapOf("Content-Type" to "application/json"), probe.lastPostHeaders)
    }
}
