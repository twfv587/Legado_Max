package io.legado.app.help

import android.content.Context
import io.legado.app.constant.SourceType
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.utils.startActivity

/**
 * 打开当前地址到 App 内置浏览器。仅导航，不接管或重放发起方请求。
 */
object InnerBrowserHelp {
    fun open(
        context: Context,
        url: String,
        title: String,
        sourceKey: String = "",
        sourceName: String = "",
        sourceType: Int = SourceType.book,
    ) {
        val target = url.trim()
        if (!target.startsWith("http://", true) && !target.startsWith("https://", true)) return
        context.startActivity<WebViewActivity> {
            putExtra("title", title)
            putExtra("url", target)
            putExtra("sourceOrigin", sourceKey)
            putExtra("sourceName", sourceName)
            putExtra("sourceType", sourceType)
            putExtra("sourceVerificationEnable", false)
            putExtra("refetchAfterSuccess", false)
        }
    }
}
