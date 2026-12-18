package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.LocalizedException
import dev.ultragit.uploader.core.RetryExhaustedException
import dev.ultragit.uploader.core.ThrottleException
import java.io.IOException

/**
 * A failure reduced to a code the UI can word in the user's language, plus the sentence GitHub sent
 * when it carries information the code cannot ("Resource not accessible by personal access token").
 *
 * Stored as `CODE|detail` so a queue row, a notification and the log all say the same thing without
 * any of them needing the original exception.
 */
data class Diagnosis(val code: String, val detail: String? = null) {

    fun encode(): String = if (detail.isNullOrBlank()) code else "$code|$detail"

    companion object {
        fun decode(raw: String?): Diagnosis {
            if (raw.isNullOrBlank()) return Diagnosis("")
            val split = raw.indexOf('|')
            return if (split < 0) Diagnosis(raw) else Diagnosis(raw.substring(0, split), raw.substring(split + 1))
        }
    }
}

object ErrorReport {

    const val AUTH_INVALID = "AUTH_INVALID"
    const val RATE_LIMIT = "RATE_LIMIT"
    const val TOKEN_SCOPE = "TOKEN_SCOPE"
    const val SSO_REQUIRED = "SSO_REQUIRED"
    const val NOT_FOUND = "NOT_FOUND"
    const val TOO_LARGE = "TOO_LARGE"
    const val REJECTED = "REJECTED"
    const val SERVER = "SERVER"
    const val NETWORK = "NETWORK"
    const val OUT_OF_MEMORY = "ERR_OOM"
    const val NO_PUSH = "NO_PUSH"
    const val REPO_NOT_FOUND = "REPO_NOT_FOUND"
    const val NO_FILE_ACCESS = "NO_FILE_ACCESS"

    /** The device refused to encrypt, so no token could be stored. */
    const val VAULT_UNAVAILABLE = "VAULT_UNAVAILABLE"

    /** The detail is already the user-facing sentence; the UI must not add anything to it. */
    const val LOCALIZED = "LOCALIZED"

    fun from(t: Throwable): Diagnosis = when (t) {
        is OutOfMemoryError -> Diagnosis(OUT_OF_MEMORY)
        is dev.ultragit.uploader.data.VaultUnavailableException -> Diagnosis(VAULT_UNAVAILABLE)
        is ThrottleException -> Diagnosis(RATE_LIMIT, t.waitSeconds.toString())
        is LocalizedException -> Diagnosis(LOCALIZED, t.message)
        is RetryExhaustedException -> t.cause?.let { from(it) } ?: Diagnosis(NETWORK, t.message)
        is GitHubException -> from(t.status, t.message, t.scopes)
        // A grant taken before a reboot or a reinstall can be gone by the time the part is read.
        is SecurityException -> Diagnosis(NO_FILE_ACCESS, t.message)
        is IOException -> if (t.isPermissionDenial()) Diagnosis(NO_FILE_ACCESS, t.message) else Diagnosis(NETWORK, t.message)
        else -> Diagnosis(t::class.java.simpleName, t.message)
    }

    /**
     * GitHub answers 403 for both "you are out of quota" and "this token may not do that", and 404
     * for both "it does not exist" and "you may not see it" — including release asset uploads made
     * with a read-only token. Telling them apart is the difference between a fixable hint and a
     * dead end, so the message body decides.
     */
    fun from(status: Int, apiMessage: String?, scopes: String? = null): Diagnosis {
        val message = apiMessage.orEmpty()
        return when {
            status == 401 -> Diagnosis(AUTH_INVALID)
            status == 429 -> Diagnosis(RATE_LIMIT)
            status == 403 && message.isRateLimit() -> Diagnosis(RATE_LIMIT)
            status == 403 && message.isSso() -> Diagnosis(SSO_REQUIRED, message)
            status == 403 -> Diagnosis(TOKEN_SCOPE, message.ifBlank { scopes })
            status == 404 -> Diagnosis(NOT_FOUND, message.takeIf { it.isNotBlank() && it != "Not Found" })
            status == 413 -> Diagnosis(TOO_LARGE, message.ifBlank { null })
            status == 422 -> Diagnosis(REJECTED, message)
            status in 500..599 -> Diagnosis(SERVER, "HTTP $status")
            else -> Diagnosis("HTTP $status", message.ifBlank { null })
        }
    }

    private fun IOException.isPermissionDenial(): Boolean =
        message?.contains("permission denial", ignoreCase = true) == true ||
            message?.contains("EACCES", ignoreCase = true) == true

    private fun String.isRateLimit(): Boolean =
        contains("rate limit", ignoreCase = true) || contains("abuse", ignoreCase = true)

    private fun String.isSso(): Boolean =
        contains("saml", ignoreCase = true) || contains("sso", ignoreCase = true)
}
