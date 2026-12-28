package io.legado.app.ui.video.magnet

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.legado.app.R
import io.legado.app.constant.AppConst
import java.io.File
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.legado.app.base.BaseComposeActivity
import io.legado.app.constant.AppLog
import io.legado.app.torrent.MagnetBreadcrumb
import io.legado.app.ui.video.VideoPlayerActivity
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 磁力中心入口：资源 / 下载 / 记录三页签。
 *
 * “我的”菜单、magnet scheme VIEW 和文本 SEND 都落到这里；外部链接只在
 * 首次创建或 onNewIntent 时交给 ViewModel 添加一次，退出页面后资源、下载
 * 任务和观看记录仍可从列表找回。
 */
class MagnetCenterActivity : BaseComposeActivity() {

    private val viewModel: MagnetCenterViewModel by viewModels {
        MagnetCenterViewModel.Factory
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        // 任务开始时偶发弹回首页的定位诊断：记录进程与恢复状态，并读取
        // 上一进程退出原因（API 30+），区分进程被杀/崩溃与 Activity finish。
        AppLog.putDebug(
            "[磁力中心诊断] Activity onCreate：pid=${Process.myPid()}, " +
                "restored=${savedInstanceState != null}, action=${intent?.action}, " +
                "taskId=$taskId"
        )
        lifecycleScope.launch { logProcessExitHistory() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    runCatching {
                    when (event) {
                        is MagnetCenterEvent.Toast -> {
                            if (event.args.isEmpty()) {
                                toastOnUi(event.resId)
                            } else {
                                toastOnUi(
                                    getString(event.resId, *event.args.toTypedArray())
                                )
                            }
                        }

                        is MagnetCenterEvent.OpenDownloadDirectory -> {
                            openDownloadDirectory(event.path)
                        }

                        is MagnetCenterEvent.Play -> {
                            startActivity(
                                Intent(
                                    this@MagnetCenterActivity,
                                    VideoPlayerActivity::class.java,
                                ).apply {
                                    putExtra("videoUrl", event.request.url)
                                    putExtra("videoTitle", event.request.title)
                                    putExtra(
                                        VideoPlayerActivity.EXTRA_MAGNET_STREAM_GENERATION,
                                        event.request.generation,
                                    )
                                    putExtra(
                                        VideoPlayerActivity.EXTRA_MAGNET_START_POSITION,
                                        event.request.startPositionMs,
                                    )
                                }
                            )
                        }
                    }
                    }.onFailure { error ->
                        AppLog.put(
                            "处理磁力中心界面事件失败: ${error.localizedMessage}",
                            error,
                            true,
                        )
                        toastOnUi(error.localizedMessage ?: "操作失败")
                    }
                }
            }
        }
        if (savedInstanceState == null) {
            viewModel.handleExternalLink(extractMagnetLink(intent))
        }
    }

    override fun onDestroy() {
        // 区分用户返回、配置重建与进程/Activity 被系统回收；偶尔退回首页时
        // 可结合 isFinishing 判断是 finish 还是任务栈/进程问题。
        AppLog.putDebug(
            "[磁力中心诊断] Activity onDestroy：pid=${Process.myPid()}, " +
                "isFinishing=$isFinishing, " +
                "isChangingConfigurations=$isChangingConfigurations, taskId=$taskId"
        )
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleExternalLink(extractMagnetLink(intent))
    }

    @Composable
    override fun ComposeContent() {
        MagnetCenterScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
        )
    }

    private suspend fun logProcessExitHistory() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        withContext(Dispatchers.IO) {
            runCatching {
                val manager = getSystemService(ActivityManager::class.java) ?: return@runCatching
                val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
                val runtime = Runtime.getRuntime()
                AppLog.putDebug(
                    "[磁力中心诊断] 内存：availMB=${memory.availMem / 1048576}, " +
                        "totalMB=${memory.totalMem / 1048576}, lowMemory=${memory.lowMemory}, " +
                        "thresholdMB=${memory.threshold / 1048576}, " +
                        "heapUsedMB=${(runtime.totalMemory() - runtime.freeMemory()) / 1048576}, " +
                        "heapMaxMB=${runtime.maxMemory() / 1048576}"
                )
                // 历史记录包含 WebView isolated 等子进程；只取第一条会把
                // isolated not needed 误报成主进程退出。主进程优先并保留多条。
                MagnetBreadcrumb.readTail().forEach { line ->
                    AppLog.putDebug("[磁力中心诊断] 启动面包屑：$line")
                }
                val exits = manager.getHistoricalProcessExitReasons(packageName, 0, 8)
                val ordered = exits.sortedWith(
                    compareByDescending<ApplicationExitInfo> {
                        it.processName == packageName
                    }.thenByDescending { it.timestamp }
                )
                ordered.forEach { exit ->
                    AppLog.putDebug(
                        "[磁力中心诊断] 进程退出历史：process=${exit.processName}, " +
                            "pid=${exit.pid}, reason=${exit.reason}(${exitReasonName(exit.reason)}), " +
                            "status=${exit.status}, importance=${exit.importance}, " +
                            "pssMB=${exit.pss / 1024}, rssMB=${exit.rss / 1024}, " +
                            "timestamp=${exit.timestamp}, description=${exit.description}"
                    )
                }
            }.onFailure { error ->
                AppLog.putDebug("[磁力中心诊断] 读取进程退出原因失败: ${error.localizedMessage}")
            }
        }
    }

    private fun exitReasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_UNKNOWN -> "unknown"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit_self"
        ApplicationExitInfo.REASON_SIGNALED -> "signaled"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory"
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash_native"
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization_failure"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission_change"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive_resource_usage"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user_requested"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user_stopped"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency_died"
        ApplicationExitInfo.REASON_OTHER -> "other"
        ApplicationExitInfo.REASON_FREEZER -> "freezer"
        else -> "reason_$reason"
    }

    private fun openDownloadDirectory(path: String) {
        val dir = File(path).apply { if (!exists()) mkdirs() }
        val uri = runCatching {
            FileProvider.getUriForFile(this, AppConst.authority, dir)
        }.getOrNull()
        val opened = uri != null && runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "vnd.android.document/directory")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        }.isSuccess
        if (!opened) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("magnet_dir", path))
            toastOnUi(getString(R.string.magnet_download_directory_copied, path))
        }
    }

    private fun extractMagnetLink(intent: Intent?): String? {
        if (intent == null) return null
        val candidates = listOfNotNull(
            intent.dataString,
            intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        return candidates.firstNotNullOfOrNull { text ->
            val trimmed = text.trim()
            val start = trimmed.indexOf("magnet:?", ignoreCase = true)
            if (start < 0) {
                null
            } else {
                trimmed.substring(start).substringBefore('\n').substringBefore(' ').trim()
            }
        }
    }
}
