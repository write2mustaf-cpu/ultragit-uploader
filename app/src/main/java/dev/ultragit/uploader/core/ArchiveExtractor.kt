package dev.ultragit.uploader.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Unpacks a ZIP into a scratch directory so every entry can be committed as its own file.
 *
 * Two rules matter more than speed here: an entry may never escape the target directory (zip-slip),
 * and a decompression bomb must be stopped by a byte budget rather than by the disk filling up.
 */
/** The archive is valid but too big to commit file by file; the caller falls back to one blob. */
class ArchiveTooLargeException(message: String) : IOException(message)

object ArchiveExtractor {

    data class Extracted(val file: File, val path: String, val size: Long)

    fun extract(
        input: java.io.InputStream,
        targetDir: File,
        maxEntries: Int = ArchiveLimits.MAX_ENTRIES,
        maxEntryBytes: Long = ArchiveLimits.MAX_ENTRY_BYTES,
        maxTotalBytes: Long = ArchiveLimits.MAX_TOTAL_BYTES,
        onProgress: (entries: Int, bytes: Long) -> Unit = { _, _ -> }
    ): List<Extracted> {
        val root = targetDir.canonicalFile
        if (!root.exists() && !root.mkdirs()) throw IOException("Cannot create ${root.name}")
        val result = mutableListOf<Extracted>()
        var total = 0L
        val buffer = ByteArray(128 * 1024)

        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val path = sanitize(entry.name)
                if (path == null) {
                    throw IOException("Archive entry is not safe to extract: ${entry.name}")
                }
                if (result.size >= maxEntries) {
                    throw ArchiveTooLargeException("Archive has more than $maxEntries files")
                }
                val target = File(root, path).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) {
                    throw IOException("Archive entry escapes the target directory: ${entry.name}")
                }
                target.parentFile?.mkdirs()

                var written = 0L
                target.outputStream().use { out ->
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > maxEntryBytes) {
                            target.delete()
                            throw ArchiveTooLargeException(
                                "${entry.name} is larger than ${Formatting.bytes(maxEntryBytes)}"
                            )
                        }
                        total += read
                        if (total > maxTotalBytes) {
                            target.delete()
                            throw ArchiveTooLargeException(
                                "Archive expands beyond ${Formatting.bytes(maxTotalBytes)}"
                            )
                        }
                        out.write(buffer, 0, read)
                    }
                }
                zip.closeEntry()
                result += Extracted(target, path, written)
                onProgress(result.size, total)
            }
        }
        if (result.isEmpty()) throw IOException("Archive contains no files")
        return result
    }

    /** Returns a repository-safe relative path, or null when the entry must be rejected. */
    fun sanitize(rawName: String): String? {
        val name = rawName.replace('\\', '/').trim()
        if (name.isEmpty() || name.startsWith("/") || name.contains(":")) return null
        val parts = name.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return null
        if (parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }
}
