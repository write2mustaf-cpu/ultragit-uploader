package dev.ultragit.uploader.core

import android.content.Context
import java.io.File

/**
 * Scratch space for restores. It lives in `filesDir`, not `cacheDir`: the system is free to wipe the
 * cache under storage pressure, and losing 40 GB of assembled output to a cleanup pass defeats the
 * whole point of the journal.
 */
object RestorePaths {

    fun root(context: Context): File = File(context.filesDir, "restore")

    fun workDir(context: Context, releaseId: Long): File = File(root(context), releaseId.toString())

    /** Carries resumable work over from versions that kept it in the cache. */
    fun migrateLegacy(context: Context) {
        val legacy = File(context.cacheDir, "restore")
        if (!legacy.isDirectory) return
        val target = root(context)
        if (!target.exists() && legacy.renameTo(target)) return
        target.mkdirs()
        legacy.listFiles()?.forEach { dir ->
            val dest = File(target, dir.name)
            if (!dest.exists() && !dir.renameTo(dest)) runCatching { dir.deleteRecursively() }
        }
        runCatching { if (legacy.listFiles().isNullOrEmpty()) legacy.delete() }
    }
}
