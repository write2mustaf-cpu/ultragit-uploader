package dev.ultragit.uploader.core

/**
 * Personal access tokens arrive from a browser address bar, a password manager or a chat app, so they
 * carry stray spaces and newlines. GitHub answers those with 401 "Bad credentials", which reads like
 * the token is wrong when it is only wrapped.
 */
object Tokens {

    private val PREFIXES = listOf("ghp_", "github_pat_", "gho_", "ghu_", "ghs_", "ghr_")
    private val LEGACY = Regex("^[0-9a-f]{40}$")

    fun normalize(raw: String): String = raw.filterNot { it.isWhitespace() }

    /**
     * Whether the scopes GitHub reported allow a write, or `null` when GitHub sent no scope header
     * (fine-grained tokens and GitHub Apps), in which case only the API can answer.
     */
    fun canWrite(scopes: String?): Boolean? {
        if (scopes == null) return null
        val list = scopes.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return list.any { it == "repo" || it == "public_repo" || it.startsWith("write:") }
    }

    /** A hint for the UI only: enterprise installs still hand out plain 40-character hex tokens. */
    fun looksValid(token: String): Boolean =
        LEGACY.matches(token) || (token.length >= 30 && PREFIXES.any { token.startsWith(it) })
}
