package dev.ultragit.uploader.upload

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.data.db.UltraGitDatabase
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SelfTestTest {

    private lateinit var server: MockWebServer
    private lateinit var db: UltraGitDatabase
    private lateinit var api: GitHubApi
    private lateinit var subject: SelfTest

    private var uploadedBytes = 0
    private var uploadedDigest: String? = null
    private var releaseDeleted = false
    private lateinit var loggerScope: CoroutineScope
    private var repoStatus = 200

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl?.encodedPath ?: ""
                return when {
                    path == "/user" -> json("""{"login":"tester","id":1}""")
                    path == "/repos/o/r" && repoStatus != 200 -> json("""{"message":"Not Found"}""", repoStatus)
                    path == "/repos/o/r" -> json(
                        """{"name":"r","full_name":"o/r","default_branch":"main","permissions":{"push":true,"pull":true}}"""
                    )
                    path == "/repos/o/r/releases/tags/ultragit-selfcheck" -> json("""{"message":"Not Found"}""", 404)
                    path == "/repos/o/r/releases" && request.method == "POST" ->
                        json("""{"id":7,"tag_name":"ultragit-selfcheck"}""", 201)
                    path == "/repos/o/r/releases/7/assets" && request.method == "POST" -> {
                        val body = request.body.readByteArray()
                        uploadedBytes = body.size
                        val digest = MessageDigest.getInstance("SHA-256").digest(body)
                            .joinToString("") { "%02x".format(it) }
                        uploadedDigest = digest
                        json("""{"id":9,"name":"ultragit-selfcheck.bin","size":${body.size},"digest":"sha256:$digest"}""", 201)
                    }
                    path == "/repos/o/r/releases/7" && request.method == "DELETE" -> {
                        releaseDeleted = true
                        MockResponse().setResponseCode(204)
                    }
                    else -> json("""{"message":"Not Found $path"}""", 404)
                }
            }
        }
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        val config = ApiConfig(base, base, base, base)
        api = GitHubApi(config, { "t" }, OkHttpClient())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java).allowMainThreadQueries().build()
        loggerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        subject = SelfTest({ api }, AppLogger(db.logDao(), loggerScope))
    }

    @After
    fun tearDown() {
        server.shutdown()
        // Log writes are launched asynchronously; closing the database under an open insert deadlocks.
        loggerScope.cancel()
        db.close()
    }

    private fun json(body: String, code: Int = 200) = MockResponse()
        .setResponseCode(code)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    @Test
    fun `a healthy account passes every step and cleans up after itself`() = runBlocking {
        val steps = subject.run("o", "r")

        assertEquals(listOf("token", "scopes", "repo", "release", "upload", "cleanup"), steps.map { it.key })
        assertTrue("all steps pass: $steps", steps.all { it.ok })
        assertEquals(64 * 1024, uploadedBytes)
        assertTrue(uploadedDigest!!.matches(Regex("[0-9a-f]{64}")))
        assertTrue("the temporary release is removed", releaseDeleted)
    }

    @Test
    fun `a missing repository stops the check after the token step`() = runBlocking {
        repoStatus = 404
        val steps = subject.run("o", "r")

        assertEquals(listOf("token", "scopes", "repo"), steps.map { it.key })
        assertTrue(steps[0].ok)
        assertTrue("scopes are reported, not judged", steps[1].ok)
        assertFalse(steps[2].ok)
        assertEquals(0, uploadedBytes)
        assertFalse(releaseDeleted)
    }

    @Test
    fun `a bad token is reported on its own step`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                json("""{"message":"Bad credentials"}""", 401)
        }
        val steps = subject.run("o", "r")

        assertEquals(1, steps.size)
        assertEquals("token", steps[0].key)
        assertFalse(steps[0].ok)
    }
}
