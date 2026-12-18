package dev.ultragit.uploader.core

/** How a credential was minted. It decides which limits apply and whether GitHub reports scopes. */
enum class TokenKind { CLASSIC, FINE_GRAINED, OAUTH, APP, UNKNOWN }

/** One permission row in the sign-in sheet and on the account card. */
data class ScopeRow(
    val name: String,
    val required: Boolean,
    /** `null` when GitHub sent no scope header, so neither presence nor absence can be claimed. */
    val granted: Boolean?
)

/**
 * What the app knows about the stored credential: its kind, a fingerprint that can be read out loud,
 * and the permissions GitHub reported for it.
 */
data class TokenReport(
    val kind: TokenKind,
    val fingerprint: String,
    val header: String?,
    val rows: List<ScopeRow>
) {
    /** `null` when GitHub sent no header, so the UI can say "unknown" instead of "missing". */
    val granted: Set<String>? get() = TokenInspector.granted(header)

    val canWrite: Boolean? get() = Tokens.canWrite(header)

    /** Required permissions GitHub did not grant; empty when the header is absent. */
    val missingRequired: List<String>
        get() = rows.filter { it.required && it.granted == false }.map { it.name }
}

object TokenInspector {
    const val REPO = "repo"
    const val WORKFLOW = "workflow"

    /** What the sign-in flow asks for. Only `repo` is required for an upload. */
    val requested = listOf(REPO, WORKFLOW)

    fun kind(token: String): TokenKind {
        val t = Tokens.normalize(token)
        return when {
            t.startsWith("github_pat_") -> TokenKind.FINE_GRAINED
            t.startsWith("ghp_") -> TokenKind.CLASSIC
            t.startsWith("gho_") || t.startsWith("ghu_") -> TokenKind.OAUTH
            t.startsWith("ghs_") || t.startsWith("ghr_") -> TokenKind.APP
            else -> TokenKind.UNKNOWN
        }
    }

    /**
     * Enough to tell two tokens apart in a screenshot or a support message, and far too little to be
     * used as a credential.
     */
    fun fingerprint(token: String): String {
        val t = Tokens.normalize(token)
        if (t.length < 12) return "•".repeat(8)
        return t.take(4) + "…" + t.takeLast(4)
    }

    /**
     * `null` means GitHub sent no `x-oauth-scopes` header — fine-grained tokens and GitHub Apps never
     * do — while an empty header is a real answer: a token with no scopes at all.
     */
    fun granted(header: String?): Set<String>? {
        if (header == null) return null
        return header.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    fun report(token: String, header: String?): TokenReport {
        val type = kind(token)
        // GitHub sends an empty `x-oauth-scopes` for fine-grained PATs and App installation tokens,
        // where permissions live in the token itself. Reading that as "no scopes" would block a
        // credential that can write perfectly well.
        val effective = if (header.isNullOrBlank() && type != TokenKind.CLASSIC) null else header
        val granted = granted(effective)
        val rows = requested.map { ScopeRow(it, required = it == REPO, granted = granted?.contains(it)) }
        return TokenReport(type, fingerprint(token), effective, rows)
    }

    /** The scope string to ask the device flow for: everything, so one approval covers both. */
    fun requestScope(): String = requested.joinToString(",")
}
