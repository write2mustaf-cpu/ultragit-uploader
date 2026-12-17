package dev.ultragit.uploader.upload

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.data.SettingsStore
import dev.ultragit.uploader.data.SourceResolver
import dev.ultragit.uploader.data.db.UltraGitDatabase
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.testutil.closeDatabase
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * A phone that loses the network for a moment must not lose the upload: the first lookup hangs until
 * the socket times out, the engine waits for the network and then finishes the very same task.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkRetryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: UltraGitDatabase
    private lateinit var engine: UploadEngine
    private lateinit var scope: CoroutineScope
    private lateinit var context: Context

    private var repoLookups = 0
    private var hangFirstLookup = true
    private val blobs = linkedMapOf<String, ByteArray>()
    private val contentShas = mutableMapOf<String, String>()
    private var branchTip = "parent1"
    private var commits = 0

    @Before
    fun setUp() {
        server = MockWebServer().apply { dispatcher = FakeGit(); start() }
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val base = server.url("/").toString().trimEnd('/')
        val config = ApiConfig(base, base, base, base)
        val http = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build()
        engine = UploadEngine(
            context = context,
            dao = db.uploadDao(),
            settings = SettingsStore(context, scope),
            sourceResolver = SourceResolver(context),
            apiFactory = { GitHubApi(config, { "test-token" }, http, SpeedLimiter(0)) },
            logger = AppLogger(db.logDao(), scope),
            notifier = UploadNotifier(context),
            limiter = SpeedLimiter(0),
            versionName = "test",
            awaitNetwork = { true }
        )
    }

    @After
    fun tearDown() {
        engine.close()
        server.shutdown()
        closeDatabase(db, scope)
    }

    @Test
    fun `a socket that times out is waited for and the upload finishes`() = runBlocking {
        val bytes = ByteArray(4096) { (it * 7).toByte() }
        val file = folder.newFile("payload.bin").apply { writeBytes(bytes) }

        engine.enqueue(
            files = listOf(SourceFile(Uri.fromFile(file).toString(), "payload.bin", bytes.size.toLong(), "application/octet-stream")),
            destination = Destination("o", "r", "main"),
            requested = UploadStrategy.REPO_COMMIT,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(120_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
        assertNull("the waiting notice is cleared once the upload resumes", task.error)
        assertTrue("the task was tried again after the timeout", repoLookups >= 2)
        assertTrue("the bytes reached GitHub", blobs.isNotEmpty())
    }

    private inner class FakeGit : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.requestUrl?.encodedPath ?: ""
            val method = request.method
            return when {
                path == "/repos/o/r" -> {
                    repoLookups++
                    if (hangFirstLookup && repoLookups == 1) {
                        // Accepts the connection and never answers: the client times out.
                        MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                    } else {
                        json("""{"name":"r","full_name":"o/r","default_branch":"main","permissions":{"push":true,"pull":true}}""")
                    }
                }
                path == "/repos/o/r/git/ref/heads/main" ->
                    json("""{"ref":"refs/heads/main","object":{"sha":"$branchTip"}}""")
                path.startsWith("/repos/o/r/branches/") -> json("""{"name":"main","commit":{"sha":"$branchTip"}}""")
                path.startsWith("/repos/o/r/git/refs/heads/") && method == "PATCH" -> {
                    branchTip = Regex("\"sha\":\"([^\"]+)\"").find(request.body.readUtf8())!!.groupValues[1]
                    json("""{"ref":"refs/heads/main"}""")
                }
                path.startsWith("/repos/o/r/git/commits/") -> json("""{"sha":"${path.substringAfterLast('/')}","tree":{"sha":"tree0"}}""")
                path.startsWith("/repos/o/r/git/blobs/") -> {
                    val sha = path.substringAfterLast('/')
                    if (blobs.containsKey(sha)) json("""{"sha":"$sha"}""") else json("""{"message":"Not Found"}""", 404)
                }
                path.startsWith("/repos/o/r/contents/") -> {
                    val sha = contentShas[path.removePrefix("/repos/o/r/contents/")]
                    if (sha == null) json("""{"message":"Not Found"}""", 404) else json("""{"sha":"$sha"}""")
                }
                path == "/repos/o/r/git/blobs" && method == "POST" -> {
                    val encoded = request.body.readUtf8().substringAfter("\"content\":\"").substringBefore("\"")
                    val content = Base64.getDecoder().decode(encoded)
                    val sha = gitBlobSha(content)
                    blobs[sha] = content
                    json("""{"sha":"$sha"}""", 201)
                }
                path == "/repos/o/r/git/trees" && method == "POST" -> {
                    val body = request.body.readUtf8()
                    Regex("\"path\":\"([^\"]+)\",\"mode\":\"[^\"]+\",\"type\":\"[^\"]+\",\"sha\":\"([^\"]+)\"")
                        .findAll(body).forEach { contentShas[it.groupValues[1]] = it.groupValues[2] }
                    json("""{"sha":"tree1"}""", 201)
                }
                path == "/repos/o/r/git/commits" && method == "POST" -> {
                    commits++
                    json("""{"sha":"commit-$commits","tree":{"sha":"tree1"}}""", 201)
                }
                else -> json("""{"message":"Not Found $method $path"}""", 404)
            }
        }

        private fun gitBlobSha(content: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-1")
            digest.update("blob ${content.size}\u0000".toByteArray(Charsets.US_ASCII))
            digest.update(content)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun json(body: String, code: Int = 200) = MockResponse()
            .setResponseCode(code)
            .setHeader("Content-Type", "application/json")
            .setBody(body)
    }
}
