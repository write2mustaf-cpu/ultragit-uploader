package dev.ultragit.uploader.ui

/**
 * Lazy list keys share one namespace per list, so two sections that show the same file (its row and
 * its plan) must not derive the key from the file alone. A duplicated key is a crash, not a warning.
 */
object ItemKeys {
    fun fileRow(uri: String): String = "file:$uri"

    fun planRow(uri: String): String = "plan:$uri"

    fun repoRow(id: Long): String = "repo:$id"

    fun releaseRow(id: Long): String = "release:$id"
}
