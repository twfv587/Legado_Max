package io.legado.app.torrent

import android.os.Process
import splitties.init.appCtx
import java.io.File
import java.io.FileOutputStream

/**
 * 磁力启动面包屑：同步追加到内部文件，进程被杀/native 崩溃后仍可读。
 *
 * 调试日志只在内存中，全进程闪退时启动瞬间最后一步会丢失。面包屑只记
 * 脱敏阶段名与 pid，不记磁力链接、tracker 或 token；文件上限 64KB。
 */
object MagnetBreadcrumb {

    private const val MAX_BYTES = 64 * 1024L
    private val lock = Any()
    private var lastStep: String? = null
    private var lastStepAtMs: Long = 0L

    private fun file(): File = File(appCtx.filesDir, "magnet_breadcrumb.log")

    fun mark(step: String) {
        runCatching {
            synchronized(lock) {
                val now = System.currentTimeMillis()
                // 周期 sync 等重复阶段 5 秒内只记一次，避免 fsync
                // 洪水本身拖慢主流程并淹没真正的崩溃前最后一步。
                if (step == lastStep && now - lastStepAtMs < 5_000L) return
                lastStep = step
                lastStepAtMs = now
                val target = file()
                if (target.length() > MAX_BYTES) {
                    val tail = target.readText().takeLast(MAX_BYTES.toInt() / 2)
                    target.writeText(tail)
                }
                FileOutputStream(target, true).use { output ->
                    val line = "${System.currentTimeMillis()} pid=${Process.myPid()} " +
                        "thread=${Thread.currentThread().name} $step\n"
                    output.write(line.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
            }
        }
    }

    fun readTail(maxLines: Int = 40): List<String> = runCatching {
        synchronized(lock) {
            val target = file()
            if (!target.isFile) emptyList() else target.readLines().takeLast(maxLines)
        }
    }.getOrDefault(emptyList())
}
