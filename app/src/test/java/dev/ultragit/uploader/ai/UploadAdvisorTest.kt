package dev.ultragit.uploader.ai

import dev.ultragit.uploader.core.GitHubLimits
import dev.ultragit.uploader.core.UploadStrategy
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The model proposes, the advisor disposes. Every test here is a case where trusting the model
 * blindly would have produced an upload GitHub rejects.
 */
class UploadAdvisorTest {

    private val mib = 1024L * 1024L

    private fun facts(sizeMiB: Long, name: String = "archive.zip") = UploadAdvisor.Facts(
        fileName = name,
        sizeBytes = sizeMiB * mib,
        mimeType = "application/zip",
        repo = "owner/repo",
        branch = "main"
    )

    private fun answer(json: String) = """Sure, here is the plan:
        ```json
        $json
        ```
    """.trimIndent()

    @Test
    fun `a fenced answer with chatter in front is still read`() {
        val advice = UploadAdvisor.parse(
            answer("""{"strategy":"CHUNKED_RELEASE","part_mib":512,"release_tag":"v2.0.0","commit_message":"Add archive","reason":"It is big."}"""),
            facts(6_000)
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, advice.strategy)
        assertEquals(512, advice.partMiB)
        assertEquals("v2.0.0", advice.releaseTag)
        assertEquals("Add archive", advice.commitMessage)
        assertEquals("It is big.", advice.reason)
        assertEquals(UploadAdvisor.Source.AI, advice.source)
        assertTrue(advice.notes.isEmpty())
    }

    @Test
    fun `a commit suggested for a 3 GiB file is replaced by a chunked release`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"REPO_COMMIT","part_mib":0,"release_tag":null,"commit_message":"big","reason":"try"}""",
            facts(3_072)
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, advice.strategy)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.STRATEGY_REJECTED_BY_LIMITS))
        assertTrue(advice.partMiB in 8..1984)
        assertTrue(advice.releaseTag != null)
    }

    @Test
    fun `a release asset suggested for a 3 GiB file is replaced too`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"RELEASE_ASSET","part_mib":0,"release_tag":"v1","commit_message":"x","reason":"y"}""",
            facts(3_072)
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, advice.strategy)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.STRATEGY_REJECTED_BY_LIMITS))
    }

    @Test
    fun `an LFS suggestion that fits is kept`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"LFS","part_mib":0,"release_tag":null,"commit_message":"Add","reason":"history"}""",
            facts(500)
        )
        assertEquals(UploadStrategy.LFS, advice.strategy)
        assertEquals(0, advice.partMiB)
        assertEquals(null, advice.releaseTag)
    }

    @Test
    fun `an LFS suggestion beyond 2 GiB is refused`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"LFS","part_mib":0,"release_tag":null,"commit_message":"Add","reason":"history"}""",
            facts(3_000)
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, advice.strategy)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.STRATEGY_REJECTED_BY_LIMITS))
    }

    @Test
    fun `a part size above the asset limit is clamped and reported`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":5000,"release_tag":"v1","commit_message":"m","reason":"r"}""",
            facts(20_000)
        )
        assertEquals(1984, advice.partMiB)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.PART_SIZE_CLAMPED))
    }

    @Test
    fun `a part size below the minimum is clamped up`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":1,"release_tag":"v1","commit_message":"m","reason":"r"}""",
            facts(4_000)
        )
        assertEquals(8, advice.partMiB)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.PART_SIZE_CLAMPED))
    }

    @Test
    fun `a part bigger than the file becomes one part`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":1984,"release_tag":"v1","commit_message":"m","reason":"r"}""",
            facts(1_200)
        )
        assertEquals(1200, advice.partMiB)
    }

    @Test
    fun `a tag with spaces and punctuation is cleaned instead of failing the push`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":512,"release_tag":"v 1.0 / beta!","commit_message":"m","reason":"r"}""",
            facts(4_000)
        )
        assertEquals("v1.0-beta", advice.releaseTag)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.TAG_SANITIZED))
    }

    @Test
    fun `a 300 character commit message is cut to 200`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":512,"release_tag":"v1","commit_message":"${"m".repeat(300)}","reason":"r"}""",
            facts(4_000)
        )
        assertEquals(200, advice.commitMessage.length)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.MESSAGE_TRUNCATED))
    }

    @Test
    fun `an empty message and reason fall back to the local ones`() {
        val advice = UploadAdvisor.parse(
            """{"strategy":"CHUNKED_RELEASE","part_mib":512,"release_tag":"v1","commit_message":"  ","reason":""}""",
            facts(4_000)
        )
        assertTrue(advice.commitMessage.startsWith("Add archive.zip"))
        assertTrue(advice.reason.isNotBlank())
        assertTrue(advice.notes.contains(UploadAdvisor.Note.REASON_EMPTY))
    }

    @Test
    fun `an unknown strategy name falls back instead of inventing one`() {
        val small = facts(10, "notes.txt")
        val advice = UploadAdvisor.parse(
            """{"strategy":"TORRENT","part_mib":0,"release_tag":null,"commit_message":"m","reason":"r"}""",
            small
        )
        assertEquals(UploadStrategy.REPO_COMMIT, advice.strategy)
        assertEquals(UploadAdvisor.local(small).strategy, advice.strategy)
        assertTrue(advice.notes.contains(UploadAdvisor.Note.STRATEGY_REJECTED_BY_LIMITS))
    }

    @Test
    fun `a reply without JSON is an error, not a silent local plan`() {
        val failure = runCatching {
            UploadAdvisor.parse("I would use a release, but I cannot say more.", facts(10))
        }.exceptionOrNull()
        assertTrue(failure is AiException)
        assertEquals(AiFailure.BAD_RESPONSE, (failure as AiException).failure)
    }

    @Test
    fun `the local plan matches the selector for small and huge files`() {
        val small = UploadAdvisor.local(facts(10, "notes.txt"))
        assertEquals(UploadStrategy.REPO_COMMIT, small.strategy)
        assertEquals(0, small.partMiB)
        assertEquals(null, small.releaseTag)

        val huge = UploadAdvisor.local(facts(50_000))
        assertEquals(UploadStrategy.CHUNKED_RELEASE, huge.strategy)
        assertEquals((GitHubLimits.DEFAULT_PART_SIZE / mib).toInt(), huge.partMiB)
        assertTrue(huge.releaseTag!!.startsWith("v"))
        assertEquals(UploadAdvisor.Source.LOCAL, huge.source)
    }

    @Test
    fun `a ZIP the user allows unpacking is planned as a tree when it fits`() {
        val advice = UploadAdvisor.local(facts(120, "app.zip"))
        assertEquals(UploadStrategy.REPO_TREE, advice.strategy)
    }

    @Test
    fun `advise sends the limits and the file facts to the model`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"{\"strategy\":\"CHUNKED_RELEASE\",\"part_mib\":256,\"release_tag\":\"v3.0.0\",\"commit_message\":\"Add build\",\"reason\":\"الحجم كبير\"}"}}]}"""
                )
            )
            val client = AiClient(keyProvider = { "k" })
            val config = AiConfig(
                provider = AiProvider.OPENAI,
                baseUrl = server.url("/v1").toString().trimEnd('/')
            )
            val advice = UploadAdvisor.advise(client, config, facts(9_000).copy(language = "ar"))

            assertEquals(UploadStrategy.CHUNKED_RELEASE, advice.strategy)
            assertEquals(256, advice.partMiB)
            assertEquals("الحجم كبير", advice.reason)

            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("2 GiB"))
            assertTrue(body.contains("archive.zip"))
            assertTrue(body.contains("Arabic"))
            assertTrue(body.contains("9437184000"))
        } finally {
            server.shutdown()
        }
    }
}
