package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.core.SpeedLimiter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class GitHubApiTest {

    private lateinit var server: MockWebServer
    private lateinit var config: ApiConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        config = ApiConfig(
            apiBaseUrl = base,
            uploadsBaseUrl = base,
            webBaseUrl = base,
            oauthBaseUrl = base
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(token: String? = "test-token") =
        GitHubApi(config, { token }, OkHttpClient(), SpeedLimiter(0))

    private fun json(body: String, code: Int = 200) = MockResponse()
        .setResponseCode(code)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    @Test
    fun `current user is authenticated with a bearer token`() = runBlocking {
        server.enqueue(json("""{"login":"octocat","id":583231,"avatar_url":"https://example/avatar.png"}"""))

        val user = api().currentUser()
        val request = server.takeRequest()

        assertEquals("/user", request.path)
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
        assertNotNull(request.getHeader("User-Agent"))
        assertEquals("octocat", user.login)
        assertEquals("https://example/avatar.png", user.avatarUrl)
    }

    @Test
    fun `no token means no authorization header`() = runBlocking {
        server.enqueue(json("""{"login":"anonymous"}"""))
        api(token = null).currentUser()
        assertEquals(null, server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `repositories are paginated through the link header`() = runBlocking {
        val base = config.apiBaseUrl
        server.enqueue(
            json("""[{"id":1,"name":"alpha","full_name":"octo/alpha","default_branch":"main","private":false}]""")
                .addHeader("Link", "<$base/user/repos?page=2>; rel=\"next\"")
        )
        server.enqueue(json("""[{"id":2,"name":"beta","full_name":"octo/beta","default_branch":"trunk","private":true}]"""))

        val repos = api().listRepos()

        assertEquals(2, repos.size)
        assertEquals("octo/alpha", repos[0].fullName)
        assertEquals("octo/beta", repos[1].fullName)
        assertTrue(repos[1].private)
        assertTrue(server.takeRequest().path!!.startsWith("/user/repos"))
        assertEquals("/user/repos?page=2", server.takeRequest().path)
    }

    @Test
    fun `blob upload streams base64 json without buffering`() = runBlocking {
        server.enqueue(json("""{"sha":"95b966ae1c166bd92f8ae225a9d3c9b8f8f8f8f8","size":5}"""))

        val blob = api().createBlob("octo", "repo", 5, { ByteArrayInputStream("hello".toByteArray()) })

        val request = server.takeRequest()
        assertEquals("/repos/octo/repo/git/blobs", request.path)
        assertEquals("POST", request.method)
        assertEquals("application/json", request.getHeader("Content-Type"))
        assertEquals("""{"content":"aGVsbG8=","encoding":"base64"}""", request.body.readUtf8())
        assertEquals(5L, blob.size)
    }

    @Test
    fun `release assets are uploaded as a raw stream`() = runBlocking {
        server.enqueue(
            json(
                """{"id":9,"name":"archive.zip.part001","size":11,"state":"uploaded",
                   "digest":"sha256:2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"}"""
            )
        )

        val asset = api().uploadReleaseAsset(
            owner = "octo",
            repo = "repo",
            releaseId = 7,
            name = "archive.zip.part001",
            length = 11,
            openStream = { ByteArrayInputStream("hello world".toByteArray()) },
            label = "part 1"
        )

        val request = server.takeRequest()
        assertTrue(request.path!!.startsWith("/repos/octo/repo/releases/7/assets?name=archive.zip.part001"))
        assertEquals("POST", request.method)
        assertEquals("application/octet-stream", request.getHeader("Content-Type"))
        assertEquals("11", request.getHeader("Content-Length"))
        assertEquals("hello world", request.body.readUtf8())
        assertEquals(9L, asset.id)
        assertEquals("sha256:2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", asset.digest)
    }

    @Test
    fun `http errors become typed exceptions`() = runBlocking {
        server.enqueue(json("""{"message":"Bad credentials"}""", code = 401))
        try {
            api().currentUser()
            fail("Expected GitHubException")
        } catch (e: GitHubException) {
            assertEquals(401, e.status)
            assertEquals("Bad credentials", e.message)
        }
    }

    @Test
    fun `missing file returns null sha instead of throwing`() = runBlocking {
        server.enqueue(json("""{"message":"Not Found"}""", code = 404))
        assertEquals(null, api().getFileSha("octo", "repo", "missing.bin", "main"))
    }

    @Test
    fun `lfs batch posts the object description`() = runBlocking {
        server.enqueue(
            json(
                """{"transfer":"basic","objects":[{"oid":"abc","size":5,
                   "actions":{"upload":{"href":"https://example/upload","header":{"Authorization":"Basic x"}}}}]}"""
            )
        )
        val batch = api().lfsBatch("octo", "repo", "abc", 5)
        val request = server.takeRequest()
        assertEquals("/octo/repo.git/info/lfs/objects/batch", request.path)
        assertEquals("application/vnd.git-lfs+json", request.getHeader("Accept"))
        assertEquals(
            "LFS authenticates with basic auth, not the REST bearer token",
            "Basic " + Base64Codec.encode("x-access-token:test-token".toByteArray()),
            request.getHeader("Authorization")
        )
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"objects\":[{\"oid\":\"abc\",\"size\":5}]"))
        assertTrue(body.contains("\"operation\":\"upload\""))
        assertEquals("https://example/upload", batch.objects.first().actions["upload"]?.href)
    }

    @Test
    fun `lfs verify finalises the upload`() = runBlocking {
        server.enqueue(json("{}"))

        api().verifyLfsObject("${config.webBaseUrl}/verify", mapOf("Authorization" to "RemoteAuth x"), "abc", 5)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/verify", request.path)
        assertEquals("RemoteAuth x", request.getHeader("Authorization"))
        assertEquals("""{"oid":"abc","size":5}""", request.body.readUtf8())
    }

    @Test
    fun `rate limit resources are parsed`() = runBlocking {
        server.enqueue(
            json("""{"resources":{"core":{"limit":5000,"remaining":4999,"reset":1700000000,"used":1}}}""")
        )
        val core = api().rateLimit()
        assertEquals(5000, core?.limit)
        assertEquals(4999, core?.remaining)
    }
}
