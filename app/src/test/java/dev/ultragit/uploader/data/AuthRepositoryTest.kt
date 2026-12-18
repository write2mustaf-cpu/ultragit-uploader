package dev.ultragit.uploader.data

import dev.ultragit.uploader.data.db.LogDao
import dev.ultragit.uploader.data.db.LogEntity
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.DeviceFlowAuth
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.GitHubException
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A token GitHub rejects must never reach the vault. Storing first is what left the app repeating
 * "Bad credentials" on every request with no way out but signing in again.
 */
class AuthRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var store: FakeStore

    private class FakeStore : TokenStore {
        var saved: String? = null
        var login: String? = null
        override fun saveToken(token: String) { saved = token }
        override fun token(): String? = saved
        override fun hasToken(): Boolean = saved != null
        override fun clear() { saved = null }
        override fun saveLogin(login: String) { this.login = login }
        override fun login(): String? = login
    }

    private class SilentLogDao : LogDao {
        override suspend fun insert(log: LogEntity) = Unit
        override fun observe(): Flow<List<LogEntity>> = flowOf(emptyList())
        override suspend fun all(): List<LogEntity> = emptyList()
        override suspend fun clear() = Unit
        override suspend fun trim(before: Long) = Unit
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        store = FakeStore()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun repo(): AuthRepository {
        val config = ApiConfig(apiBaseUrl = server.url("/").toString().trimEnd('/'))
        val http = OkHttpClient()
        fun api(token: () -> String?) = GitHubApi(config, token, http)
        return AuthRepository(
            vault = store,
            apiFactory = { api { store.saved } },
            tokenApiFactory = { token -> api { token } },
            deviceFlowFactory = { error("device flow is not part of this test") },
            logger = AppLogger(SilentLogDao(), CoroutineScope(Dispatchers.IO))
        )
    }

    @Test
    fun `a rejected token is reported and never stored`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Bad credentials"}"""))

        val error = assertThrows(GitHubException::class.java) {
            runBlocking { repo().signInWithToken("ghp_" + "x".repeat(36)) }
        }

        assertEquals(401, error.status)
        assertNull("a rejected token must not be persisted", store.saved)
    }

    @Test
    fun `a token that works is stored without the whitespace around it`() {
        server.enqueue(
            MockResponse().setBody("""{"login":"octocat","id":1,"avatar_url":"https://x/y.png"}""")
        )

        val user = runBlocking { repo().signInWithToken("  ghp_" + "y".repeat(36) + "\n") }

        assertEquals("octocat", user.login)
        assertEquals("ghp_" + "y".repeat(36), store.saved)
        assertEquals("octocat", store.login)
    }

    @Test
    fun `refresh drops a token GitHub no longer accepts`() {
        store.saved = "ghp_" + "z".repeat(36)
        store.login = "octocat"
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Bad credentials"}"""))

        val repo = repo()
        runBlocking { repo.refresh() }

        assertNull("the dead token must be erased", store.saved)
        assertFalse("the UI must go back to signed out", repo.state.value.isConnected)
        assertEquals("AUTH_INVALID", repo.state.value.error)
        assertTrue("no login may survive the failure", store.login.isNullOrBlank())
    }

    @Test
    fun `the scopes GitHub reports become a report the UI can render`() {
        server.enqueue(
            MockResponse()
                .setHeader("x-oauth-scopes", "repo, workflow")
                .setBody("""{"login":"octocat","id":1,"avatar_url":"https://x/y.png"}""")
        )

        val repo = repo()
        runBlocking { repo.signInWithToken("ghp_" + "s".repeat(36)) }

        val report = repo.state.value.report
        assertEquals(setOf("repo", "workflow"), report?.granted)
        assertEquals("ghp_…ssss", report?.fingerprint)
        assertEquals(true, report?.canWrite)
        assertTrue(report?.missingRequired.orEmpty().isEmpty())
        assertFalse(repo.state.value.needsWriteScope)
    }

    @Test
    fun `a token without the repo scope is flagged before an upload starts`() {
        server.enqueue(
            MockResponse()
                .setHeader("x-oauth-scopes", "read:user")
                .setBody("""{"login":"octocat","id":1,"avatar_url":"https://x/y.png"}""")
        )

        val repo = repo()
        runBlocking { repo.signInWithToken("ghp_" + "r".repeat(36)) }

        assertEquals(listOf("repo"), repo.state.value.report?.missingRequired)
        assertTrue("a read-only token must be caught up front", repo.state.value.needsWriteScope)
    }

    @Test
    fun `the device flow asks GitHub for both scopes in one approval`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"device_code":"dev-1","user_code":"ABCD-1234","expires_in":900,"interval":5}"""
            )
        )
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"gho_x","token_type":"bearer","scope":"repo,workflow"}""")
        )
        server.enqueue(
            MockResponse()
                .setHeader("x-oauth-scopes", "repo,workflow")
                .setBody("""{"login":"octocat","id":1,"avatar_url":"https://x/y.png"}""")
        )
        val base = server.url("/").toString().trimEnd('/')
        val config = ApiConfig(apiBaseUrl = base, oauthBaseUrl = base)
        val http = OkHttpClient()
        val repo = AuthRepository(
            vault = store,
            apiFactory = { GitHubApi(config, { store.saved }, http) },
            tokenApiFactory = { token -> GitHubApi(config, { token }, http) },
            deviceFlowFactory = { DeviceFlowAuth(http, config, sleep = { }) },
            logger = AppLogger(SilentLogDao(), CoroutineScope(Dispatchers.IO))
        )

        var code = ""
        runBlocking { repo.signInWithDeviceFlow("client-1") { code = it.userCode } }

        assertEquals("ABCD-1234", code)
        val codeRequest = server.takeRequest()
        assertEquals("/login/device/code", codeRequest.path)
        assertTrue(
            "one approval has to cover both scopes",
            codeRequest.body.readUtf8().contains("scope=repo%2Cworkflow")
        )
        assertEquals("/login/oauth/access_token", server.takeRequest().path)
        assertEquals("gho_x", store.saved)
        assertEquals(true, repo.state.value.report?.canWrite)
    }

    @Test
    fun `a fine-grained token is not called read-only without evidence`() {
        server.enqueue(
            MockResponse().setBody("""{"login":"octocat","id":1,"avatar_url":"https://x/y.png"}""")
        )

        val repo = repo()
        runBlocking { repo.signInWithToken("github_pat_" + "f".repeat(22)) }

        assertNull(repo.state.value.report?.granted)
        assertFalse("unknown scopes must never block an upload", repo.state.value.needsWriteScope)
    }
}
