package io.legado.app.help.source

import io.legado.app.constant.AppLog
import io.legado.app.data.entities.BaseSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.CacheManager
import io.legado.app.help.IntentData
import io.legado.app.ui.association.VerificationCodeActivity
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.utils.isMainThread
import io.legado.app.utils.startActivity
import splitties.init.appCtx
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.LockSupport
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * 源验证
 */
object SourceVerificationHelp {

    private val waitTime = 1.minutes.inWholeNanoseconds
    private val maxWaitTime = 10.minutes.inWholeNanoseconds

    // One browser task per origin. Requests from different sources on the same
    // origin can share the verification result and the resulting site cookies.
    private class VerificationTask {
        private val latch = CountDownLatch(1)

        @Volatile
        private var value: Pair<String, String>? = null

        @Volatile
        private var failure: Throwable? = null

        fun complete(result: Pair<String, String>) {
            value = result
            latch.countDown()
        }

        fun completeExceptionally(error: Throwable) {
            failure = error
            latch.countDown()
        }

        fun await(timeoutNanos: Long): Pair<String, String> {
            if (!latch.await(timeoutNanos, TimeUnit.NANOSECONDS)) {
                throw NoStackTraceException("等待同站点验证超时")
            }
            failure?.let { throw it }
            return value?.takeIf { it.second.isNotEmpty() }
                ?: throw NoStackTraceException("验证未完成或已取消")
        }
    }

    private val activeTasks = ConcurrentHashMap<String, VerificationTask>()

    private fun getTaskKey(url: String, fallback: String): String {
        val httpUrl = url.toHttpUrlOrNull() ?: return fallback
        return "${httpUrl.scheme}://${httpUrl.host}:${httpUrl.port}"
    }

    private fun getVerificationResultKey(sourceKey: String, taskKey: String? = null) =
        if (taskKey.isNullOrBlank()) {
            "${sourceKey}_verificationResult"
        } else {
            "${sourceKey}_verificationResult@${taskKey}"
        }

    /**
     * 获取书源验证结果
     * 图片验证码 防爬 滑动验证码 点击字符 等等
     */
    fun getVerificationResult(
        source: BaseSource?,
        url: String,
        title: String,
        useBrowser: Boolean,
        refetchAfterSuccess: Boolean = true,
        html: String? = null,
        requestHeaders: Map<String, String>? = null,
        requestProxy: String? = null,
        requestDnsIp: String? = null,
        requestReadTimeout: Long? = null,
        requestCallTimeout: Long? = null
    ): Pair<String, String> {
        source
            ?: throw NoStackTraceException("getVerificationResult parameter source cannot be null")
        require(url.length < 64 * 1024) { "getVerificationResult parameter url too long" }
        check(!isMainThread) { "getVerificationResult must be called on a background thread" }

        val sourceKey = source.getKey()
        val taskKey = getTaskKey(url, sourceKey)
        val resultTaskKey = taskKey.takeIf { useBrowser }
        val activeTaskKey = resultTaskKey ?: sourceKey
        val resultKey = getVerificationResultKey(sourceKey, resultTaskKey)
        val newTask = VerificationTask()
        val activeTask = activeTasks.putIfAbsent(activeTaskKey, newTask)
        if (activeTask != null) {
            val completed = awaitTask(activeTask)
            return if (useBrowser) url to "" else completed
        }

        clearResult(sourceKey, resultTaskKey)
        try {
            if (!useBrowser) {
                appCtx.startActivity<VerificationCodeActivity> {
                    putExtra("imageUrl", url)
                    putExtra("sourceOrigin", sourceKey)
                    putExtra("sourceName", source.getTag())
                    putExtra("sourceType", source.getSourceType())
                    IntentData.put(resultKey, Thread.currentThread())
                }
            } else {
                startBrowser(
                    source,
                    url,
                    title,
                    true,
                    refetchAfterSuccess,
                    html,
                    requestHeaders,
                    requestProxy,
                    requestDnsIp,
                    requestReadTimeout,
                    requestCallTimeout,
                    taskKey
                )
            }

            val deadline = System.nanoTime() + maxWaitTime
            var waitUserInput = false
            while (getResult(sourceKey, resultTaskKey) == null) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) {
                    throw NoStackTraceException("网站验证等待超时")
                }
                if (!waitUserInput && html == null) {
                    AppLog.putDebug("等待浏览器完成网站验证...")
                    waitUserInput = true
                }
                LockSupport.parkNanos(this, minOf(waitTime, remaining))
                if (Thread.currentThread().isInterrupted) {
                    throw NoStackTraceException("网站验证已取消")
                }
            }

            val result = getResult(sourceKey, resultTaskKey)
                ?: throw NoStackTraceException("验证结果为空")
            if (result.second.isEmpty()) {
                throw NoStackTraceException("验证未完成或已取消")
            }
            newTask.complete(result)
            return result
        } catch (error: Throwable) {
            newTask.completeExceptionally(error)
            throw error
        } finally {
            activeTasks.remove(activeTaskKey, newTask)
            clearResult(sourceKey, resultTaskKey)
        }
    }

    private fun awaitTask(task: VerificationTask): Pair<String, String> {
        return try {
            task.await(maxWaitTime)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw NoStackTraceException("等待网站验证已中断")
        }
    }

    /**
     * 启动内置浏览器
     * @param saveResult 保存网页源代码到数据库
     */
    fun startBrowser(
        source: BaseSource?,
        url: String,
        title: String,
        saveResult: Boolean? = false,
        refetchAfterSuccess: Boolean? = true,
        html: String? = null,
        requestHeaders: Map<String, String>? = null,
        requestProxy: String? = null,
        requestDnsIp: String? = null,
        requestReadTimeout: Long? = null,
        requestCallTimeout: Long? = null,
        verificationTaskKey: String? = null
    ) {
        source ?: throw NoStackTraceException("startBrowser parameter source cannot be null")
        require(url.length < 64 * 1024) { "startBrowser parameter url too long" }
        appCtx.startActivity<WebViewActivity> {
            putExtra("title", title)
            putExtra("url", url)
            putExtra("sourceOrigin", source.getKey())
            putExtra("sourceName", source.getTag())
            putExtra("sourceType", source.getSourceType())
            putExtra("sourceVerificationEnable", saveResult)
            putExtra("refetchAfterSuccess", refetchAfterSuccess)
            putExtra("html", html)
            requestHeaders?.let {
                putExtra("requestHeaders", HashMap(it))
            }
            requestProxy?.let { putExtra("requestProxy", it) }
            requestDnsIp?.let { putExtra("requestDnsIp", it) }
            requestReadTimeout?.let { putExtra("requestReadTimeout", it) }
            requestCallTimeout?.let { putExtra("requestCallTimeout", it) }
            verificationTaskKey?.let { putExtra("verificationTaskKey", it) }
            IntentData.put(
                getVerificationResultKey(source.getKey(), verificationTaskKey),
                Thread.currentThread()
            )
        }
    }


    fun checkResult(sourceKey: String, taskKey: String? = null) {
        getResult(sourceKey, taskKey) ?: setResult(sourceKey, "", taskKey = taskKey)
        val thread = IntentData.get<Thread>(getVerificationResultKey(sourceKey, taskKey))
        LockSupport.unpark(thread)
    }

    fun setResult(
        sourceKey: String,
        result: String,
        url: String = "",
        taskKey: String? = null
    ) {
        val value = url to result
        CacheManager.putMemory(getVerificationResultKey(sourceKey, taskKey), value)
        val activeTaskKey = taskKey ?: sourceKey
        activeTasks[activeTaskKey]?.complete(value)
    }

    fun getResult(sourceKey: String, taskKey: String? = null): Pair<String, String>? {
        val pair = CacheManager.getFromMemory(getVerificationResultKey(sourceKey, taskKey)) as? Pair<*, *>
            ?: return null
        if (pair.first is String && pair.second is  String) {
            return pair.first as String to pair.second as String
        }
        return null
    }

    fun clearResult(sourceKey: String, taskKey: String? = null) {
        CacheManager.delete(getVerificationResultKey(sourceKey, taskKey))
    }
}
