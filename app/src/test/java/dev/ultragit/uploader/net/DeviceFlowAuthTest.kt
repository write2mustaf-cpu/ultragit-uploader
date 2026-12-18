package dev.ultragit.uploader.net

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * The approval happens in a browser on a phone: the poll has to survive a dropped connection and
 * follow GitHub's own pacing instead of giving up on the first hiccup.
 */
class DeviceFlowAuthTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun flow(): DeviceFlowAuth = DeviceFlowAuth(
        http = OkHttpClient(),
        config = ApiConfig(oauthBaseUrl = server.url("/").toString().trimEnd('/')),
        sleep = { }
    )

    private fun device() = DeviceCodeResponse(
        deviceCode = "dev-1",
        userCode = "ABCD-1234",
        verificationUri = "https://github.com/login/device",
        verificationUriComplete = "https://github.com/login/device?user_code=ABCD-1234",
        expiresIn = 900,
        interval = 5
    )

    private fun pending() = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"error":"authorization_pending"}""")

    private fun granted() = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"access_token":"gho_test","token_type":"bearer","scope":"repo,workflow"}""")

    @Test
    fun `the code request carries the client id and both scopes`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                """{"device_code":"dev-1","user_code":"ABCD-1234",
                   "verification_uri":"https://github.com/login/device",
                   "verification_uri_complete":"https://github.com/login/device?user_code=ABCD-1234",
                   "expires_in":900,"interval":5}"""
            )
        )
        val device = flow().requestCode("client-1", "repo,workflow")
        val request = server.takeRequest()
        val body = request.body.readUtf8()
        assertEquals("/login/device/code", request.path)
        assertTrue(body, body.contains("client_id=client-1"))
        assertTrue(body, body.contains("scope=repo%2Cworkflow"))
        assertEquals("ABCD-1234", device.userCode)
        assertEquals("https://github.com/login/device?user_code=ABCD-1234", device.verificationUriComplete)
    }

    @Test
    fun `a pending answer is polled again until the token arrives`() = runBlocking {
        server.enqueue(pending())
        server.enqueue(pending())
        server.enqueue(granted())
        var ticks = 0
        val token = flow().pollForToken("client-1", device()) { ticks++ }
        assertEquals("gho_test", token)
        assertEquals(3, server.requestCount)
        assertEquals(3, ticks)
    }

    @Test
    fun `slow_down adds five seconds to the next wait`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"error":"slow_down"}""")
        )
        server.enqueue(granted())
        val waits = mutableListOf<Long>()
        val flow = DeviceFlowAuth(
            http = OkHttpClient(),
            config = ApiConfig(oauthBaseUrl = server.url("/").toString().trimEnd('/')),
            sleep = { waits += it }
        )
        assertEquals("gho_test", flow.pollForToken("client-1", device()))
        assertEquals(listOf(5_000L, 10_000L), waits)
    }

    @Test
    fun `a dropped connection does not throw the approval away`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(granted())
        assertEquals("gho_test", flow().pollForToken("client-1", device()))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `a denied approval stops instead of polling forever`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"error":"access_denied"}""")
        )
        val thrown = assertThrows(IOException::class.java) {
            runBlocking { flow().pollForToken("client-1", device()) }
        }
        assertTrue(thrown.message.orEmpty().contains("denied"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an expired code stops with a message that says to start again`() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"error":"expired_token"}""")
        )
        val thrown = assertThrows(IOException::class.java) {
            runBlocking { flow().pollForToken("client-1", device()) }
        }
        assertTrue(thrown.message.orEmpty().contains("expired"))
    }

    @Test
    fun `an empty client id never reaches the network`() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { flow().requestCode("  ") }
        }
        assertEquals(0, server.requestCount)
    }
}
