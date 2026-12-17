package dev.ultragit.uploader.ai

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Each provider has its own idea of where a key goes, where the prompt goes and where the text comes
 * back from. These tests pin all three against a real HTTP server, so a refactor cannot quietly send
 * an OpenAI body to Anthropic.
 */
class AiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: AiClient
    private var key: String? = "sk-test-key"

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        client = AiClient(keyProvider = { key })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun base() = server.url("/v1").toString().trimEnd('/')

    @Test
    fun `an OpenAI-compatible call sends bearer auth and reads choices 0 message content`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"choices":[{"message":{"role":"assistant","content":"hello from gpt"}}]}"""
            )
        )
        val config = AiConfig(provider = AiProvider.OPENAI, model = "gpt-4o-mini", baseUrl = base())

        val answer = client.complete(config, "be brief", "say hello")

        assertEquals("hello from gpt", answer)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer sk-test-key", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"model\":\"gpt-4o-mini\""))
        assertTrue(body.contains("\"role\":\"system\""))
        assertTrue(body.contains("be brief"))
        assertTrue(body.contains("say hello"))
    }

    @Test
    fun `a content array is joined instead of dropped`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"choices":[{"message":{"content":[{"type":"text","text":"part one "},{"type":"text","text":"part two"}]}}]}"""
            )
        )
        val config = AiConfig(provider = AiProvider.CUSTOM, baseUrl = base(), model = "local")
        assertEquals("part one part two", client.complete(config, "s", "u"))
    }

    @Test
    fun `an Anthropic call uses x-api-key, a version header and the system field`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"content":[{"type":"text","text":"claude says hi"}]}"""))
        val config = AiConfig(provider = AiProvider.ANTHROPIC, model = "claude-3-5-haiku-latest", baseUrl = base())

        assertEquals("claude says hi", client.complete(config, "system text", "user text"))

        val request = server.takeRequest()
        assertEquals("/v1/messages", request.path)
        assertEquals("sk-test-key", request.getHeader("x-api-key"))
        assertEquals("2023-06-01", request.getHeader("anthropic-version"))
        assertEquals(null, request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"system\":\"system text\""))
        assertTrue(body.contains("\"max_tokens\""))
    }

    @Test
    fun `a Gemini call puts the key in a header and the model in the path`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"candidates":[{"content":{"parts":[{"text":"gemini "},{"text":"answer"}]}}]}"""
            )
        )
        val config = AiConfig(provider = AiProvider.GEMINI, model = "gemini-2.0-flash", baseUrl = base())

        assertEquals("gemini answer", client.complete(config, "sys", "usr"))

        val request = server.takeRequest()
        assertEquals("/v1/models/gemini-2.0-flash:generateContent", request.path)
        assertEquals("sk-test-key", request.getHeader("x-goog-api-key"))
        assertTrue(!request.path!!.contains("key="))
        val body = request.body.readUtf8()
        assertTrue(body.contains("system_instruction"))
        assertTrue(body.contains("\"role\":\"user\""))
    }

    @Test
    fun `a rejected key is reported as such, with the provider's own words`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key provided"}}""")
        )
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()

        assertTrue(failure is AiException)
        assertEquals(AiFailure.INVALID_KEY, (failure as AiException).failure)
        assertEquals(401, failure.status)
        assertTrue(failure.message!!.contains("Incorrect API key provided"))
    }

    @Test
    fun `an exhausted quota is not confused with a rate limit`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("""{"error":{"message":"You exceeded your current quota","code":"insufficient_quota"}}""")
        )
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.QUOTA, (failure as AiException).failure)
    }

    @Test
    fun `an unknown model is reported separately from a bad key`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"model not found"}}"""))
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.MODEL_NOT_FOUND, (failure as AiException).failure)
    }

    @Test
    fun `a 500 is a provider problem, not a user mistake`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"overloaded"}"""))
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.PROVIDER_DOWN, (failure as AiException).failure)
    }

    @Test
    fun `an empty answer is an error instead of an empty upload plan`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"   "}}]}"""))
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.BAD_RESPONSE, (failure as AiException).failure)
    }

    @Test
    fun `a missing key fails before a socket is opened`() = runBlocking {
        key = null
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.NO_KEY, (failure as AiException).failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a custom endpoint needs no key at all`() = runBlocking {
        key = null
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"local ok"}}]}"""))
        val config = AiConfig(provider = AiProvider.CUSTOM, baseUrl = base(), model = "llama3.2")
        assertEquals("local ok", client.complete(config, "s", "u"))
    }

    @Test
    fun `probing lists the models the key can actually see`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"gpt-4o-mini"},{"id":"gpt-4o"},{"id":"o3-mini"}]}"""))
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        assertEquals(listOf("gpt-4o", "gpt-4o-mini", "o3-mini"), client.probe(config))
        assertEquals("/v1/models", server.takeRequest().path)
    }

    @Test
    fun `probing Gemini strips the models prefix`() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"models":[{"name":"models/gemini-2.0-flash"},{"name":"models/gemini-1.5-pro"}]}""")
        )
        val config = AiConfig(provider = AiProvider.GEMINI, baseUrl = base())
        assertEquals(listOf("gemini-1.5-pro", "gemini-2.0-flash"), client.probe(config))
    }

    @Test
    fun `probing Anthropic makes the cheapest real call`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"content":[{"type":"text","text":"ok"}]}"""))
        val config = AiConfig(provider = AiProvider.ANTHROPIC, baseUrl = base())
        assertEquals(listOf(config.model), client.probe(config))
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"max_tokens\":8"))
    }

    @Test
    fun `an unreachable host is a network failure, not a bad key`() = runBlocking {
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = "http://127.0.0.1:1/v1")
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.NETWORK, (failure as AiException).failure)
    }

    @Test
    fun `an empty base URL fails before a socket is opened`() = runBlocking {
        val config = AiConfig(provider = AiProvider.CUSTOM, baseUrl = "  ", model = "local")
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.BAD_URL, (failure as AiException).failure)
    }

    @Test
    fun `a truncated JSON body is a bad response, not a crash`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"""))
        val config = AiConfig(provider = AiProvider.OPENAI, baseUrl = base())
        val failure = runCatching { client.complete(config, "s", "u") }.exceptionOrNull()
        assertEquals(AiFailure.BAD_RESPONSE, (failure as AiException).failure)
    }
}
