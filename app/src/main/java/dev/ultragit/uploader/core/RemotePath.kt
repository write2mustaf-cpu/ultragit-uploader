package dev.ultragit.uploader.core

/**
 * Turns what the user typed into the path GitHub expects. The field is optional, people type a
 * folder as often as a file, and a stray slash makes the tree API reject the commit.
 */
object RemotePath {

    /** Path of a single file; a trailing slash means "place the file inside this folder". */
    fun file(raw: String, fileName: String): String {
        val cleaned = clean(raw)
        val asFolder = raw.trim().endsWith("/")
        return when {
            cleaned.isEmpty() -> fileName
            asFolder -> "$cleaned/$fileName"
            else -> cleaned
        }
    }

    /** Folder that receives the entries of an unpacked archive. */
    fun folder(raw: String, fileName: String): String {
        val cleaned = clean(raw)
        if (cleaned.isNotEmpty()) return cleaned
        return fileName.substringBeforeLast('.', fileName).ifBlank { "archive" }
    }

    private fun clean(raw: String): String = raw.trim()
        .split('/')
        .filter { it.isNotEmpty() && it != "." && it != ".." }
        .joinToString("/")
}
