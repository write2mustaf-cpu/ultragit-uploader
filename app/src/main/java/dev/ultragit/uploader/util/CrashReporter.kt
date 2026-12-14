package dev.ultragit.uploader.util

import android.content.Context
import android.os.Build
import android.util.Log
import dev.ultragit.uploader.BuildConfig
import java.io.File

/**
 * Records the last fatal error before the process dies, so "the app closes by itself" becomes a
 * readable report the user can share. Tokens are scrubbed with the same rules as [AppLogger].
 */
object CrashReporter {

    private const val FILE_NAME = "last-crash.txt"

    fun install(context: Context, logger: AppLogger) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { write(app, thread, throwable, logger::redact) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(app: Context, thread: Thread, throwable: Throwable, redact: (String) -> String) {
        val report = buildString {
            appendLine("time=${System.currentTimeMillis()}")
            appendLine("app=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("android=${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("thread=${thread.name}")
            appendLine()
            appendLine(Log.getStackTraceString(throwable))
        }
        File(app.filesDir, FILE_NAME).writeText(redact(report))
    }

    fun last(context: Context): String? =
        File(context.applicationContext.filesDir, FILE_NAME).takeIf { it.isFile }?.readText()

    fun clear(context: Context) {
        File(context.applicationContext.filesDir, FILE_NAME).delete()
    }

}
