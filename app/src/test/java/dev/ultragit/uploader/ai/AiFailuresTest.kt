package dev.ultragit.uploader.ai

import dev.ultragit.uploader.net.GitHubException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AiFailuresTest {

    @Test
    fun `a stale sha is reported as a conflict, not as a network failure`() {
        val mapped = AiFailures.of(
            GitHubException(409, "Conflict", """{"message":"sha does not match"}""")
        )

        assertEquals(AiFailure.CONFLICT, mapped.failure)
        assertEquals(409, mapped.status)
        assertEquals("sha does not match", mapped.providerMessage)
    }

    @Test
    fun `a rejected token stays a GitHub problem, not a provider one`() {
        val mapped = AiFailures.of(
            GitHubException(401, "Unauthorized", """{"message":"Bad credentials"}""")
        )

        assertEquals(AiFailure.GITHUB, mapped.failure)
        assertEquals("Bad credentials", mapped.providerMessage)
    }

    @Test
    fun `a missing path points at the path`() {
        val mapped = AiFailures.of(GitHubException(404, "Not Found", null))

        assertEquals(AiFailure.GITHUB, mapped.failure)
        assertEquals("Not found", mapped.message)
    }

    @Test
    fun `an html error page does not leak into the card`() {
        val mapped = AiFailures.of(GitHubException(500, "Server Error", "<html>oops</html>"))

        assertEquals(AiFailure.GITHUB, mapped.failure)
        assertEquals("Server Error", mapped.providerMessage)
        assertTrue(mapped.message?.contains('<') != true)
    }

    @Test
    fun `provider failures pass through untouched`() {
        val original = AiException(AiFailure.RATE_LIMIT, "slow down", status = 429)

        assertTrue(AiFailures.of(original) === original)
    }

    @Test
    fun `a dropped socket is still a network failure`() {
        val mapped = AiFailures.of(IOException("unexpected end of stream"))

        assertEquals(AiFailure.NETWORK, mapped.failure)
        assertEquals("unexpected end of stream", mapped.message)
    }
}
