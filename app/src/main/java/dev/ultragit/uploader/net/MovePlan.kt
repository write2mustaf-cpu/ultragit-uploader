package dev.ultragit.uploader.net

/**
 * Turns "these entries go into that folder" into concrete from/to pairs, each keeping its own name.
 * Pure so the rules are testable without a device: the folder may be blank (the repository root),
 * entries already in the folder drop out, and one destination is never claimed twice.
 */
object MovePlan {

    fun targets(entries: List<GhContentEntry>, folder: String): List<Pair<String, String>> {
        val dest = folder.trim().trim('/')
        return entries
            .map { it.path to if (dest.isEmpty()) it.name else "$dest/${it.name}" }
            .filter { (from, to) -> from != to }
            .distinctBy { it.second }
    }
}
