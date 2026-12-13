package dev.ultragit.uploader.util

import android.util.Log
import dev.ultragit.uploader.data.db.LogDao
import dev.ultragit.uploader.data.db.LogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Persistent activity log. Every message is scrubbed of token-shaped strings before it is written
 * to the database, so exported logs can be shared safely.
 */
class AppLogger(
    private val dao: LogDao,
    private val scope: CoroutineScope
) {
    fun info(tag: String, message: String) = write("INFO", tag, message)
    fun warn(tag: String, message: String) = write("WARN", tag, message)
    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val detail = buildString {
            append(message)
            if (throwable != null) append(" — ").append(throwable::class.java.simpleName).append(": ").append(throwable.message)
        }
        write("ERROR", tag, detail)
    }

    fun write(level: String, tag: String, message: String) {
        val clean = redact(message)
        when (level) {
            "ERROR" -> Log.e(tag, clean)
            "WARN" -> Log.w(tag, clean)
            else -> Log.i(tag, clean)
        }
        scope.launch(Dispatchers.IO) {
            runCatching { dao.insert(LogEntity(ts = System.currentTimeMillis(), level = level, tag = tag, message = clean)) }
        }
    }

    fun redact(text: String): String = text
        .replace(TOKEN_GH, "gh*_***redacted***")
        .replace(TOKEN_PAT, "github_pat_***redacted***")
        .replace(TOKEN_BEARER, "Bearer ***redacted***")

    companion object {
        private val TOKEN_GH = Regex("gh[pousr]_[A-Za-z0-9]{16,}")
        private val TOKEN_PAT = Regex("github_pat_[A-Za-z0-9_]{16,}")
        private val TOKEN_BEARER = Regex("(?i)bearer\\s+[A-Za-z0-9._-]{8,}")
    }
}
