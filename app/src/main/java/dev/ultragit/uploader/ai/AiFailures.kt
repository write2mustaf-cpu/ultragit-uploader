package dev.ultragit.uploader.ai

import dev.ultragit.uploader.net.GitHubException

/**
 * The assistant talks to two services, and both throw into the same `catch`. Reporting a GitHub 409
 * as "no connection to the provider" sent users to check their Wi-Fi while the real answer was that
 * the file had changed underneath them. Everything that leaves the editor is mapped here, once.
 */
object AiFailures {

    fun of(t: Throwable): AiException = when (t) {
        is AiException -> t
        is GitHubException -> fromGitHub(t)
        else -> AiException(AiFailure.NETWORK, t.message ?: t::class.java.simpleName, cause = t)
    }

    private fun fromGitHub(e: GitHubException): AiException {
        val detail = gitHubMessage(e)
        return when {
            e.isConflict -> AiException(
                AiFailure.CONFLICT,
                detail ?: "The file changed on GitHub",
                status = e.status,
                providerMessage = detail
            )

            e.isNotFound -> AiException(
                AiFailure.GITHUB,
                detail ?: "Not found",
                status = e.status,
                providerMessage = detail
            )

            else -> AiException(
                AiFailure.GITHUB,
                detail ?: e.message,
                status = e.status,
                providerMessage = detail ?: e.message
            )
        }
    }

    /** GitHub answers `{"message":"...","documentation_url":"..."}`; the sentence is all we show. */
    private fun gitHubMessage(e: GitHubException): String? =
        MESSAGE.find(e.responseBody.orEmpty())?.groupValues?.get(1)?.take(300)

    private val MESSAGE = Regex("\"message\"\\s*:\\s*\"([^\"]{1,300})\"")
}
