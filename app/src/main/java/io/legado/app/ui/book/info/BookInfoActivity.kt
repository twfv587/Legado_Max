package io.legado.app.ui.book.info

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * 旧详情入口兼容层。
 *
 * 旧版详情 UI 与 ViewBinding 已移除。尚未迁移的内部调用仍可启动此类，
 * 它会把原始作品参数完整转交给 NewBookDetailActivity。
 */
@Deprecated("Use NewBookDetailActivity")
class BookInfoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forwardToNewDetail(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        forwardToNewDetail(intent)
    }

    private fun forwardToNewDetail(source: Intent) {
        val target = Intent(this, NewBookDetailActivity::class.java).apply {
            source.extras?.let { extras -> putExtras(extras) }
            source.getStringExtra("videoPlaylistId")?.let {
                putExtra("videoPlaylistId", it)
            }
        }
        @Suppress("DEPRECATION")
        startActivityForResult(target, REQUEST_NEW_DETAIL)
    }

    @Deprecated("Use NewBookDetailActivity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_NEW_DETAIL) {
            setResult(resultCode, data)
            finish()
        }
    }

    companion object {
        private const val REQUEST_NEW_DETAIL = 7801

        /**
         * 保留旧调用点的跳转方法，但目标已经统一切换为新版详情 Activity。
         */
        fun jumpToBookInfo(context: Context, configIntent: Intent.() -> Unit) {
            val target = Intent(context, NewBookDetailActivity::class.java).apply(configIntent)
            if (context !is Activity) {
                target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(target)
        }
    }
}
