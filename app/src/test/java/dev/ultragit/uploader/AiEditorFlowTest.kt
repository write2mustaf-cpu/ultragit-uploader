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

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/chat/completions") -> json(completion(rewritten))
                    path.startsWith("/repos/me/demo/contents/README.md") &&
                        request.method == "PUT" -> MockResponse().setResponseCode(409)
                        .setBody("""{"message":"README.md does not match 1a2b3c"}""")
                    path.startsWith("/repos/me/demo/contents/README.md") -> json(fileBody())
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

    // ------------------------------------------------------------------ helpers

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

    private fun fileBody(): String =
        """{"name":"README.md","path":"README.md","sha":"1a2b3c","encoding":"base64","content":"${
            Base64Codec.encode(readme.toByteArray())
        }"}"""

    private fun completion(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":"${
            content.replace("\n", "\\n").replace("\"", "\\\"")
        }"}}]}"""
}
