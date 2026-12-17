package dev.ultragit.uploader

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.ultragit.uploader.ai.AiFailure
import dev.ultragit.uploader.ai.AiProvider
import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.net.GhUser
import dev.ultragit.uploader.ui.AiViewModel
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The editor is the only part of the app that writes to GitHub, and the only path where a stale
 * read turns into a lost commit. This drives load → rewrite → commit against a local server, so the
 * assertions are about real HTTP, real base64, real diffing and the sentence the user ends up
 * reading when GitHub refuses.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AiEditorFlowTest {

    private val server = MockWebServer()

    private val repo = GhRepo(
        id = 1,
        name = "demo",
        fullName = "me/demo",
        defaultBranch = "main",
        owner = GhUser(login = "me", id = 1)
    )

    private val readme = "# Demo\nUploads live here.\n"
    private val rewritten = "# Demo\nUploads live here, chunked and resumable.\n"

    /** How many times the file has been read; the second read is the reload after the conflict. */
    private val reads = java.util.concurrent.atomic.AtomicInteger(0)

    /** The commit is refused while this is false, accepted once the user has reloaded. */
    @Volatile
    private var acceptCommit = false

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/chat/completions") -> json(completion(rewritten))
                    path.startsWith("/repos/me/demo/contents/README.md") &&
                        request.method == "PUT" -> if (acceptCommit) {
                        json("""{"content":{"sha":"9z8y7x"},"commit":{"sha":"c0ffee"}}""")
                    } else {
                        MockResponse().setResponseCode(409)
                            .setBody("""{"message":"README.md does not match 1a2b3c"}""")
                    }
                    path.startsWith("/repos/me/demo/contents/README.md") -> {
                        val fresh = reads.incrementAndGet() > 1
                        json(fileBody(if (fresh) "9z8y7x" else "1a2b3c"))
                    }
                    else -> MockResponse().setResponseCode(404)
                        .setBody("""{"message":"no route $path"}""")
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `load, rewrite, and a refused commit ends in a conflict the user can act on`() {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        val vm = AiViewModel(app.container)
        vm.selectProvider(AiProvider.CUSTOM)
        vm.saveBaseUrl(server.url("/v1").toString().trimEnd('/'))
        vm.saveModel("local-small")

        // The container derives its API host from settings, so a write to settings resets it. The
        // AI fields are the last settings this test touches; point GitHub at the server afterwards.
        // Settings are persisted asynchronously, and the container re-derives its host from them on
        // every write. Re-applying the host for a moment outlives the last pending write.
        val base = server.url("/").toString().trimEnd('/')
        repeat(12) {
            app.container.apiConfig.value = ApiConfig(apiBaseUrl = base)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(30)
        }
        assertEquals(base, app.container.apiConfig.value.apiBaseUrl)

        vm.setPath("README.md")
        vm.loadFile(repo, "main")
        await("the file to load") { vm.state.value.original != null }
        assertEquals(readme, vm.state.value.original)
        assertEquals("Update README.md", vm.state.value.commitMessage)

        vm.edit("mention that uploads are chunked")
        await("the rewrite to arrive") { vm.state.value.edited != null }
        val diff = vm.state.value.diff
        assertNotNull("a rewrite must produce a diff before it can be committed", diff)
        assertEquals(1, diff!!.added)
        assertEquals(1, diff.removed)

        vm.commit(repo, "main")
        await("GitHub to refuse the stale commit") { vm.state.value.failure != null }

        assertEquals(
            "a refused commit must read as a conflict, not as ${vm.state.value.failure}",
            AiFailure.CONFLICT,
            vm.state.value.failure
        )
        assertEquals("README.md does not match 1a2b3c", vm.state.value.error)
        assertTrue("the edit must survive a refused commit", vm.state.value.edited == rewritten)
    }

    @Test
    fun `the rewrite survives the conflict and commits after a reload`() {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        val vm = configured(app)
        vm.setPath("README.md")
        vm.loadFile(repo, "main")
        await("the file to load") { vm.state.value.original != null }

        vm.edit("mention that uploads are chunked")
        await("the rewrite to arrive") { vm.state.value.edited != null }

        vm.commit(repo, "main")
        await("the refusal") { vm.state.value.failure != null }
        assertEquals(AiFailure.CONFLICT, vm.state.value.failure)
        assertEquals("the rewrite must be kept for the retry", rewritten, vm.state.value.pendingEdit)

        // The user reloads: the edit is gone from the card, but the rewrite is not lost.
        vm.loadFile(repo, "main")
        // `loadFile` clears the failure synchronously, so only `busy` tells when the read is done.
        await("the reload") { !vm.state.value.busy && vm.state.value.failure == null }
        assertEquals(null, vm.state.value.edited)
        assertEquals(rewritten, vm.state.value.pendingEdit)

        vm.applyPendingEdit()
        assertEquals(rewritten, vm.state.value.edited)
        assertNotNull("re-applying must rebuild the diff", vm.state.value.diff)

        acceptCommit = true
        vm.commit(repo, "main")
        await("the commit") { vm.state.value.committed || vm.state.value.failure != null }
        assertEquals(null, vm.state.value.failure)
        assertTrue("the retried commit did not land", vm.state.value.committed)
        assertEquals(null, vm.state.value.pendingEdit)

        val put = generateSequence { server.takeRequest(50, java.util.concurrent.TimeUnit.MILLISECONDS) }
            .firstOrNull { it.method == "PUT" && it.path.orEmpty().contains("contents/README.md") }
        assertNotNull("no PUT reached the server", put)
        val body = put!!.body.readUtf8()
        val sent = String(
            java.util.Base64.getMimeDecoder()
                .decode(Regex("\"content\":\"([^\"]+)\"").find(body)!!.groupValues[1])
        )
        assertEquals(rewritten, sent)
        // The retry must carry the sha the reload returned, or GitHub would refuse it again.
        assertEquals("9z8y7x", Regex("\"sha\":\"([^\"]+)\"").find(body)?.groupValues?.get(1))
    }

    // ------------------------------------------------------------------ helpers

    private fun configured(app: UltraGitApp): AiViewModel {
        val vm = AiViewModel(app.container)
        vm.selectProvider(AiProvider.CUSTOM)
        vm.saveBaseUrl(server.url("/v1").toString().trimEnd('/'))
        vm.saveModel("local-small")
        val base = server.url("/").toString().trimEnd('/')
        repeat(12) {
            app.container.apiConfig.value = ApiConfig(apiBaseUrl = base)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(30)
        }
        return vm
    }

    private fun await(what: String, timeoutMs: Long = 8_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("timed out waiting for $what")
    }

    private fun json(body: String) = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun fileBody(sha: String = "1a2b3c"): String =
        """{"name":"README.md","path":"README.md","sha":"$sha","encoding":"base64","content":"${
            Base64Codec.encode(readme.toByteArray())
        }"}"""

    private fun completion(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":"${
            content.replace("\n", "\\n").replace("\"", "\\\"")
        }"}}]}"""
}
