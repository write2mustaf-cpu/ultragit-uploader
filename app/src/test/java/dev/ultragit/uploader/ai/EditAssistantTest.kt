package dev.ultragit.uploader.ai

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditAssistantTest {

    private val readme = "# UltraGit\n\nUpload files from Android.\n"

    private fun client(server: MockWebServer, key: String? = "k") =
        AiClient(keyProvider = { key }) to AiConfig(
            provider = AiProvider.OPENAI,
            baseUrl = server.url("/v1").toString().trimEnd('/')
        )

    @Test
    fun `the whole file and the instruction reach the model`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"# UltraGit\n\nBetter.\n"}}]}"""))
            val (client, config) = client(server)

            val result = EditAssistant.edit(
                client,
                config,
                EditAssistant.Request("README.md", readme, "Make it shorter", language = "en")
            )

            assertEquals("# UltraGit\n\nBetter.\n", result)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("README.md"))
            assertTrue(body.contains("Make it shorter"))
            assertTrue(body.contains("Upload files from Android."))
            assertTrue(body.contains("Return the complete new file content"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `a fenced answer loses its fence and keeps its trailing newline`() {
        val fenced = "```markdown\nline one\nline two\n```"
        assertEquals("line one\nline two", EditAssistant.extractFile(fenced))
    }

    @Test
    fun `an unfenced answer is returned untouched`() {
        val plain = "just text\n"
        assertEquals("just text\n", EditAssistant.extractFile(plain))
    }

    @Test
    fun `an empty instruction never reaches the network`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            val (client, config) = client(server)
            val failure = runCatching {
                EditAssistant.edit(client, config, EditAssistant.Request("a.txt", "x", "   "))
            }.exceptionOrNull()
            assertEquals(AiFailure.BAD_REQUEST, (failure as AiException).failure)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `a file beyond the editor limit is refused with its real size`() {
        val big = "x".repeat(EditAssistant.MAX_CHARS + 1)
        val failure = runCatching {
            EditAssistant.validate(EditAssistant.Request("big.txt", big, "shrink it"))
        }.exceptionOrNull()
        assertEquals(AiFailure.LIMIT, (failure as AiException).failure)
        assertTrue(failure.message!!.contains("200001"))
    }

    @Test
    fun `a binary file is refused instead of being turned into text`() {
        val failure = runCatching {
            EditAssistant.validate(EditAssistant.Request("app.apk", "MZ\u0000\u0000binary", "rename it"))
        }.exceptionOrNull()
        assertEquals(AiFailure.LIMIT, (failure as AiException).failure)
    }

    @Test
    fun `an identical file reports no change`() {
        val diff = TextDiff.between(readme, readme)
        assertTrue(diff.identical)
        assertEquals(0, diff.added)
        assertEquals(0, diff.removed)
        assertTrue(diff.preview.isEmpty())
    }

    @Test
    fun `one rewritten block counts the lines it touched`() {
        val old = "a\nb\nc\nd\n"
        val new = "a\nB\nC\nd\n"
        val diff = TextDiff.between(old, new)
        assertFalse(diff.identical)
        assertEquals(2, diff.removed)
        assertEquals(2, diff.added)
        assertEquals(listOf("b", "c"), diff.preview.filter { it.kind == TextDiff.Kind.REMOVED }.map { it.text })
        assertEquals(listOf("B", "C"), diff.preview.filter { it.kind == TextDiff.Kind.ADDED }.map { it.text })
    }

    @Test
    fun `an appended section counts only the new lines`() {
        val diff = TextDiff.between("a\nb\n", "a\nb\nc\nd\n")
        assertEquals(2, diff.added)
        assertEquals(0, diff.removed)
    }

    @Test
    fun `the preview is capped so a full rewrite cannot freeze the card`() {
        val old = (1..500).joinToString("\n") { "old $it" }
        val new = (1..500).joinToString("\n") { "new $it" }
        val diff = TextDiff.between(old, new, previewLimit = 5)
        assertEquals(500, diff.removed)
        assertEquals(500, diff.added)
        assertEquals(10, diff.preview.size)
    }

    @Test
    fun `a refusal that replaces the file is flagged before it can be committed`() {
        val original = (1..40).joinToString("\n") { "line $it of the real file" }
        val refusal = "I'm sorry, but I can't help with that request."
        val diff = TextDiff.between(original, refusal)
        assertTrue("removed=${diff.removed} added=${diff.added} total=${diff.totalLines}", diff.looksDestructive)
    }

    @Test
    fun `an ordinary edit is not flagged as destructive`() {
        val original = (1..40).joinToString("\n") { "line $it" }
        val edited = original.replace("line 7", "line seven")
        assertFalse(TextDiff.between(original, edited).looksDestructive)
    }

    @Test
    fun `the token hint is what tells a user their file is too big for a small model`() {
        assertEquals(1, EditAssistant.estimateTokens(4))
        // The editor's own cap is already past a small model's context, which is why the card warns
        // before the call instead of letting the provider answer with a 400.
        val atCap = EditAssistant.estimateTokens(EditAssistant.MAX_CHARS)
        assertEquals(50_000, atCap)
        assertTrue(atCap > EditAssistant.COMFORTABLE_TOKENS)
    }

    @Test
    fun `a rewrite of a whole short file is reported, not blocked`() {
        val original = "a\nb\nc"
        val rewritten = "x\ny\nz"
        val diff = TextDiff.between(original, rewritten)
        assertEquals(3, diff.totalLines)
        assertFalse(diff.looksDestructive)
    }
}
