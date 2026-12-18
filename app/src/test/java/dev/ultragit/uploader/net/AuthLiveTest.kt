package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.TokenInspector
import dev.ultragit.uploader.core.TokenKind
import dev.ultragit.uploader.core.Tokens
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Reads the real credential the sign-in flow would store and checks that the report the account card
 * shows is built from what GitHub actually answers, not from an assumption.
 *
 * ```
 * GITHUB_TOKEN=... gradle :app:testDebugUnitTest --tests '*AuthLiveTest*'
 * ```
 */
class AuthLiveTest {

    private val token: String? = System.getenv("GITHUB_TOKEN")

    @Before
    fun requireToken() {
        assumeTrue("GITHUB_TOKEN is required", !token.isNullOrBlank())
    }

    @Test
    fun `the account card data matches the live API`() = runBlocking {
        val api = GitHubApi(ApiConfig(), { token }, OkHttpClient())
        val user = api.currentUser()
        assertFalse("a login must come back", user.login.isNullOrBlank())

        val scopes = api.lastScopes
        assertNotNull("GitHub always sends the scope header", scopes)
        val report = TokenInspector.report(token!!, scopes)
        assertTrue("a working token must never be reported read-only", report.canWrite != false)
        assertTrue("nothing may be called missing", report.missingRequired.isEmpty())
        // The authoritative answer: the repository's own permissions block.
        val repo = api.getRepo("write2mustaf-cpu", "ultragit-uploader")
        assertTrue("the live token must be able to push", repo.canPush)
        assertTrue("the token shape must be recognised", Tokens.looksValid(Tokens.normalize(token!!)))
        assertTrue(report.kind != TokenKind.UNKNOWN)
        // Printed on purpose: no part of the token, only what the UI would show.
        println("live auth: user=${user.login} scopes=${report.granted} kind=${report.kind}")
    }
}
