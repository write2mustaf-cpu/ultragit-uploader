package dev.ultragit.uploader

import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.data.KeystoreCrypto
import dev.ultragit.uploader.data.SoftwareCrypto
import dev.ultragit.uploader.data.VaultCrypto
import dev.ultragit.uploader.net.ApiConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * The sign-in flow driven the way a user drives it: one tap on the account pill, a real HTTP server
 * playing GitHub, the real Compose tree, the real view model, the real device-flow client.
 *
 * The server is reached through the same `apiBaseUrl` field a user types into, so a wrong endpoint,
 * a wrong form field or a dialog that never closes fails this test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SignInEndToEndUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var server: MockWebServer
    private val tokenRequests = AtomicInteger(0)
    private val deviceCodeRequests = AtomicInteger(0)
    private val requestedForm = StringBuilder()
    private val paths = java.util.Collections.synchronizedList(mutableListOf<String>())

    private val app get() = ApplicationProvider.getApplicationContext<UltraGitApp>()

    companion object {
        /** The JVM has no `AndroidKeyStore`; the vault gets the same AES/GCM with a process key. */
        @BeforeClass
        @JvmStatic
        fun installCrypto() {
            VaultCrypto.factory = { SoftwareCrypto() }
        }

        @AfterClass
        @JvmStatic
        fun restoreCrypto() {
            VaultCrypto.factory = { KeystoreCrypto() }
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val raw = request.path.orEmpty()
                paths.add(raw)
                // The app derives its API base from the field as http://host/api/v3, the way it does
                // for a GitHub Enterprise Server; the paths below are the REST paths after that.
                val path = raw.removePrefix("/api/v3")
                return when {
                    path.startsWith("/login/device/code") -> {
                        deviceCodeRequests.incrementAndGet()
                        requestedForm.append(request.body.readUtf8())
                        MockResponse().setBody(
                            """
                            {"device_code":"dc-e2e","user_code":"ABCD-1234",
                             "verification_uri":"https://github.com/login/device",
                             "verification_uri_complete":"https://github.com/login/device?user_code=ABCD-1234",
                             "expires_in":900,"interval":1}
                            """.trimIndent()
                        )
                    }
                    // Pending once, then approved: the poll has to survive the first "not yet".
                    path.startsWith("/login/oauth/access_token") ->
                        if (tokenRequests.incrementAndGet() == 1) {
                            MockResponse().setBody("""{"error":"authorization_pending"}""")
                        } else {
                            MockResponse().setBody(
                                """{"access_token":"gho_${"a".repeat(36)}","token_type":"bearer","scope":"repo,workflow"}"""
                            )
                        }
                    path.startsWith("/user/repos") -> MockResponse().setBody(
                        """
                        [{"id":1,"name":"demo","full_name":"e2e-user/demo","default_branch":"main",
                          "private":false,"permissions":{"admin":true,"push":true,"pull":true}}]
                        """.trimIndent()
                    )
                    path.startsWith("/user") -> MockResponse()
                        .setHeader("x-oauth-scopes", "repo,workflow")
                        .setBody("""{"login":"e2e-user","avatar_url":null}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        // The same field a user fills in: the app derives api/uploads/web/oauth hosts from it.
        runBlocking {
            app.container.settings.update {
                it.copy(apiBaseUrl = server.url("/").toString().trimEnd('/'), oauthClientId = "Iv1.e2e")
            }
        }
        idle()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /**
     * The device flow waits at least five seconds between polls, and that wait is a coroutine
     * `delay` on the main looper — idle() alone runs due tasks without moving the clock, so the
     * virtual time has to be advanced too.
     */
    private fun idle(advanceMillis: Long = 100) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(advanceMillis))
    }

    private fun awaitText(text: String, seconds: Int = 15) {
        val end = System.currentTimeMillis() + seconds * 1_000L
        while (System.currentTimeMillis() < end) {
            idle()
            if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
        }
        throw AssertionError(
            "\"$text\" did not render within ${seconds}s; requests=${server.requestCount} " +
                "tokenPolls=${tokenRequests.get()} state=${app.container.auth.state.value} " +
                "vault=${app.container.vault.hasToken()} paths=$paths"
        )
    }

    private fun awaitGone(text: String, seconds: Int = 15) {
        val end = System.currentTimeMillis() + seconds * 1_000L
        while (System.currentTimeMillis() < end) {
            idle()
            if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) return
            Thread.sleep(20)
        }
        throw AssertionError("\"$text\" was still on screen after ${seconds}s")
    }

    @Test
    fun `one tap on the account pill signs in and the code sheet closes itself`() {
        rule.waitForIdle()
        assertEquals(ApiConfig(apiBaseUrl = server.url("/").toString().trimEnd('/') + "/api/v3").apiBaseUrl,
            app.container.apiConfig.value.apiBaseUrl)

        rule.onNodeWithTag("account-chip").performClick()

        // The code the server handed out is on screen: the flow really started.
        awaitText("ABCD-1234")
        assertEquals("the device code must be requested once", 1, deviceCodeRequests.get())
        assertTrue(
            "the approval must ask for both scopes, asked for: $requestedForm",
            requestedForm.contains("scope=repo%2Cworkflow") || requestedForm.contains("scope=repo,workflow")
        )

        // GitHub approves on the second poll; the sheet closes itself and the chip shows the login.
        awaitText("e2e-user", seconds = 20)
        awaitGone("ABCD-1234")
        assertTrue("the poll must have asked at least twice", tokenRequests.get() >= 2)
        assertTrue("a token must be stored", app.container.vault.hasToken())
        assertEquals("e2e-user", app.container.auth.state.value.login)
        assertEquals(setOf("repo", "workflow"), app.container.auth.state.value.report?.granted)
        assertEquals(true, app.container.auth.state.value.report?.canWrite)
    }
}
