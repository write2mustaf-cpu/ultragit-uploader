package dev.ultragit.uploader.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import dev.ultragit.uploader.BuildConfig
import java.io.File

/**
 * Records that an upload is running on disk. If the process disappears without clearing the marker
 * — the system killing the app for memory, an OEM battery manager, a native crash — the next launch
 * turns that silence into a readable error instead of "the app closed by itself".
 */
object UploadWatchdog {

    private const val FILE_NAME = "upload-active.txt"

    fun start(context: Context, taskId: String, name: String, size: Long) {
        val app = context.applicationContext
        val text = buildString {
            appendLine("since=${System.currentTimeMillis()}")
            appendLine("version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("task=$taskId")
            appendLine("file=$name")
            appendLine("size=$size")
            appendLine("android=${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}")
            val memory = memorySummary(app)
            if (memory != null) appendLine(memory)
        }
        runCatching { File(app.filesDir, FILE_NAME).writeText(text) }
    }

    fun stop(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }

    /** Returns the previous run's report, if the process died mid-upload, and clears the marker. */
    fun consume(context: Context): String? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull()
        runCatching { file.delete() }
        return text
    }

    private fun memorySummary(context: Context): String? = runCatching {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val lowRam = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) manager.isLowRamDevice else false
        "heapMax=${Runtime.getRuntime().maxMemory() / (1024 * 1024)}MB " +
            "deviceAvail=${info.availMem / (1024 * 1024)}MB lowRam=$lowRam"
    }.getOrNull()
}
