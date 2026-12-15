package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.ThrottleException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * GitHub uses one status code for several different problems. These cases pin the distinction that
 * the UI depends on: a 403 is a quota problem only when GitHub says so, and a 404 during an asset
 * upload usually means "read-only token" rather than "deleted".
 */
class ErrorReportTest {

    @Test
    fun `401 is an invalid token`() {
        assertEquals(ErrorReport.AUTH_INVALID, ErrorReport.from(401, "Bad credentials").code)
    }

    @Test
    fun `403 with a quota message is a rate limit`() {
        assertEquals(ErrorReport.RATE_LIMIT, ErrorReport.from(403, "API rate limit exceeded for user").code)
        assertEquals(ErrorReport.RATE_LIMIT, ErrorReport.from(403, "You have exceeded a secondary rate limit").code)
    }

    @Test
    fun `403 about the token keeps github's own sentence`() {
        val diagnosis = ErrorReport.from(403, "Resource not accessible by personal access token")
        assertEquals(ErrorReport.TOKEN_SCOPE, diagnosis.code)
        assertEquals("Resource not accessible by personal access token", diagnosis.detail)
    }

    @Test
    fun `403 without a message falls back to the scopes`() {
        val diagnosis = ErrorReport.from(403, null, scopes = "repo, read:user")
        assertEquals(ErrorReport.TOKEN_SCOPE, diagnosis.code)
        assertEquals("repo, read:user", diagnosis.detail)
    }

    @Test
    fun `403 mentioning saml asks for sso authorization`() {
        assertEquals(ErrorReport.SSO_REQUIRED, ErrorReport.from(403, "Resource protected by organization SAML enforcement").code)
    }

    @Test
    fun `404 is not found and keeps a useful body`() {
        assertEquals(ErrorReport.NOT_FOUND, ErrorReport.from(404, "Not Found").code)
        assertNull("a bare 'Not Found' adds nothing", ErrorReport.from(404, "Not Found").detail)
    }

    @Test
    fun `payload, validation and server errors keep their own codes`() {
        assertEquals(ErrorReport.TOO_LARGE, ErrorReport.from(413, "Payload too large").code)
        assertEquals(ErrorReport.REJECTED, ErrorReport.from(422, "Validation Failed").code)
        assertEquals(ErrorReport.SERVER, ErrorReport.from(502, "Bad gateway").code)
    }

    @Test
    fun `a throttle exception becomes a rate limit with the wait time`() {
        val diagnosis = ErrorReport.from(ThrottleException("slow down", 42))
        assertEquals(ErrorReport.RATE_LIMIT, diagnosis.code)
        assertEquals("42", diagnosis.detail)
    }

    @Test
    fun `network failures and memory pressure keep their codes`() {
        assertEquals(ErrorReport.NETWORK, ErrorReport.from(IOException("timeout")).code)
        assertEquals(ErrorReport.OUT_OF_MEMORY, ErrorReport.from(OutOfMemoryError()).code)
    }

    @Test
    fun `a github exception carries the scopes it was created with`() {
        val diagnosis = ErrorReport.from(GitHubException(403, "", null, "repo"))
        assertEquals(ErrorReport.TOKEN_SCOPE, diagnosis.code)
        assertEquals("repo", diagnosis.detail)
    }

    @Test
    fun `encoded diagnoses survive a round trip including a bar in the detail`() {
        val original = Diagnosis(ErrorReport.REJECTED, "Validation Failed | already_exists")
        assertEquals(original, Diagnosis.decode(original.encode()))
        assertEquals("Validation Failed | already_exists", Diagnosis.decode(original.encode()).detail)
        assertEquals("QUEUED:2", Diagnosis.decode("QUEUED:2").code)
        assertNull(Diagnosis.decode("QUEUED:2").detail)
    }

    @Test
    fun `the code never swallows a detail that starts with a separator`() {
        val encoded = Diagnosis(ErrorReport.NETWORK, "|weird").encode()
        assertEquals(ErrorReport.NETWORK, Diagnosis.decode(encoded).code)
        assertTrue(Diagnosis.decode(encoded).detail!!.endsWith("weird"))
    }
}
