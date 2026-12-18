package dev.ultragit.uploader.net

/**
 * Expands a selection of rows into the blob paths a tree write has to drop: a folder stands for
 * every blob under it, and an entry that is no longer in the tree contributes nothing.
 */
object DeletePlan {

    fun paths(entries: List<GhContentEntry>, tree: List<GhTreeEntry>): List<String> {
        val blobs = tree.filter { it.type == "blob" }.map { it.path }
        return entries
            .flatMap { entry ->
                if (entry.isDirectory) blobs.filter { it.startsWith("${entry.path}/") } else listOf(entry.path)
            }
            .filter { it in blobs }
            .distinct()
    }
}
