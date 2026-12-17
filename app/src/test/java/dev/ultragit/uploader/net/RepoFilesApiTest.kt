package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Contents API answers two shapes on one URL; the client must not care which one it gets. */
class RepoFilesApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: GitHubApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        api = GitHubApi(
            ApiConfig(apiBaseUrl = base, uploadsBaseUrl = base, webBaseUrl = base, oauthBaseUrl = base),
            { "test-token" },
            OkHttpClient(),
            SpeedLimiter(0)
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    @Test
    fun `a directory is read as rows with folders flagged`() = runBlocking {
        server.enqueue(
            json(
                """
                [
                  {"name":"docs","path":"docs","sha":"abc","size":0,"type":"dir"},
                  {"name":"app-release.apk","path":"app-release.apk","sha":"def","size":1048576,"type":"file",
                   "download_url":"https://example.test/app-release.apk"}
                ]
                """.trimIndent()
            )
        )

        val entries = api.listContents("owner", "repo", "", "main")

        assertEquals(listOf("docs", "app-release.apk"), entries.map { it.name })
        assertTrue(entries[0].isDirectory)
        assertFalse(entries[1].isDirectory)
        assertEquals(1048576L, entries[1].size)
        assertEquals("def", entries[1].sha)
        assertEquals(
            "/repos/owner/repo/contents?ref=main",
            server.takeRequest().path
        )
    }

    @Test
    fun `a single file comes back as one row`() = runBlocking {
        // Asking for a file path returns an object, not an array: the same call, a different shape.
        server.enqueue(
            json("""{"name":"notes.txt","path":"docs/notes.txt","sha":"123","size":42,"type":"file"}""")
        )

        val entries = api.listContents("owner", "repo", "docs/notes.txt", "main")

        assertEquals(1, entries.size)
        assertEquals("docs/notes.txt", entries.single().path)
        assertEquals("/repos/owner/repo/contents/docs/notes.txt?ref=main", server.takeRequest().path)
    }

    @Test
    fun `a nested path and a branch with a slash are both encoded`() = runBlocking {
        server.enqueue(json("[]"))

        api.listContents("owner", "repo", "build/outputs/app release.apk", "feature/big-files")

        val path = server.takeRequest().path ?: ""
        assertTrue(path, path.startsWith("/repos/owner/repo/contents/build/outputs/app%20release.apk?ref="))
        assertTrue(path, path.endsWith("feature%2Fbig-files"))
    }

    @Test
    fun `a 404 is an empty folder, not an error`() = runBlocking {
        // An empty repository has no tree at all; the browser shows "empty", not a failure.
        server.enqueue(json("""{"message":"This repository is empty."}""", 404))

        assertTrue(api.listContents("owner", "repo", "", "main").isEmpty())
    }

    @Test
    fun `deleting a file sends the blob sha and the commit message`() = runBlocking {
        server.enqueue(json("""{"commit":{"sha":"newcommit"}}""", 200))

        api.deleteFile(
            owner = "owner",
            repo = "repo",
            path = "docs/notes.txt",
            sha = "blobsha",
            message = "Delete docs/notes.txt",
            branch = "main"
        )

        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/repos/owner/repo/contents/docs/notes.txt", request.path)
        val body = request.body.readUtf8()
        assertTrue(body, body.contains("\"sha\":\"blobsha\""))
        assertTrue(body, body.contains("\"message\":\"Delete docs/notes.txt\""))
        assertTrue(body, body.contains("\"branch\":\"main\""))
    }

    @Test
    fun `a rejected delete surfaces the status so the UI can explain it`() = runBlocking {
        server.enqueue(json("""{"message":"sha does not match"}""", 409))

        val failure = runCatching {
            api.deleteFile("owner", "repo", "notes.txt", "stale", "Delete notes.txt", "main")
        }.exceptionOrNull()

        assertTrue(failure is GitHubException)
        assertTrue((failure as GitHubException).isConflict)
    }
}
