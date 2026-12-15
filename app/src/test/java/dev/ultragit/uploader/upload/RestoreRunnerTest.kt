package dev.ultragit.uploader.upload

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.core.ManifestPart
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.UploadManifest
import dev.ultragit.uploader.data.db.UltraGitDatabase
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

/**
 * Restores a split release through the real [ReleaseRestoreService] against a fake asset API, and
 * checks the parts are verified, consumed and reassembled into a byte-identical file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestoreRunnerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: UltraGitDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var context: Context

    private val payload = ByteArray(3 * 1024 * 1024) { (it % 253).toByte() }
    private val splitAt = 1024 * 1024

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        server = MockWebServer()
        server.dispatcher = FakeAssets()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun manifest(): UploadManifest {
        val first = payload.copyOfRange(0, splitAt)
        val second = payload.copyOfRange(splitAt, payload.size)
        return UploadManifest(
            originalName = "archive.zip",
            size = payload.size.toLong(),
            sha256 = sha256(payload),
            partSize = splitAt.toLong(),
            partCount = 2,
            parts = listOf(
                ManifestPart(0, "archive.zip.part001", first.size.toLong(), sha256(first)),
                ManifestPart(1, "archive.zip.part002", second.size.toLong(), sha256(second))
            ),
            createdAt = 1L
        )
    }

    private fun service() = ReleaseRestoreService(
        context = context,
        apiFactory = {
            val base = server.url("/").toString().trimEnd('/')
            GitHubApi(ApiConfig(base, base, base, base), { "test-token" }, OkHttpClient(), SpeedLimiter(0))
        },
        logger = AppLogger(db.logDao(), scope),
        limiter = SpeedLimiter(0)
    )

    @Test
    fun `restores the original bytes and releases every part`() = runBlocking {
        val out = File(folder.root, "restored.zip")
        val phases = mutableListOf<String>()

        val result = RestoreRunner.run(
            context = context,
            request = RestoreRunner.Request("o", "r", RELEASE_ID, "v1", Uri.fromFile(out)),
            service = service()
        ) { status ->
            synchronized(phases) { phases += status.phase }
        }

        assertArrayEquals(payload, out.readBytes())
        assertEquals(payload.size.toLong(), result.size)
        assertEquals(sha256(payload), result.sha256)
        assertTrue("saw download phase", phases.contains("download"))
        assertTrue("saw reassemble phase", phases.contains("reassemble"))
        val workDir = dev.ultragit.uploader.core.RestorePaths.workDir(context, RELEASE_ID)
        assertFalse("parts are deleted once appended", workDir.exists())
    }

    @Test
    fun `rejects a part whose digest does not match the manifest`() = runBlocking {
        corrupted = true
        val out = File(folder.root, "bad.zip")
        val error = runCatching {
            RestoreRunner.run(
                context = context,
                request = RestoreRunner.Request("o", "r", RELEASE_ID, "v1", Uri.fromFile(out)),
                service = service()
            ) { }
        }.exceptionOrNull()

        assertTrue("expected a checksum failure, got $error", error is java.io.IOException)
        assertEquals("nothing is written when a part fails verification", 0L, out.length())
        val journal = dev.ultragit.uploader.core.RestoreJournal.read(dev.ultragit.uploader.core.RestorePaths.workDir(context, RELEASE_ID))
        assertEquals("a failed first part leaves nothing to resume", 0L, journal?.appendedBytes ?: 0L)
    }

    @Test
    fun `resumes after a broken transfer without re-downloading finished parts`() = runBlocking {
        failPart = "archive.zip.part002"
        val out = File(folder.root, "resumed.zip")
        val request = RestoreRunner.Request("o", "r", RELEASE_ID, "v1", Uri.fromFile(out))

        val first = runCatching { RestoreRunner.run(context, request, service()) { } }
        assertTrue("the first attempt must fail on part 2", first.isFailure)
        val journal = dev.ultragit.uploader.core.RestoreJournal.read(dev.ultragit.uploader.core.RestorePaths.workDir(context, RELEASE_ID))
        assertEquals(listOf("archive.zip.part001"), journal?.appendedParts)
        assertEquals(splitAt.toLong(), journal?.appendedBytes)

        failPart = null
        val phases = mutableListOf<String>()
        val result = RestoreRunner.run(context, request, service()) { status ->
            synchronized(phases) { phases += status.phase }
        }

        assertArrayEquals(payload, out.readBytes())
        assertEquals(sha256(payload), result.sha256)
        assertEquals("part 1 must not be downloaded twice", 1, downloads["archive.zip.part001"])
        assertEquals("part 2 is fetched by the resume", 1, downloads["archive.zip.part002"])
        assertTrue("the prefix is re-hashed, not re-downloaded", phases.contains("verify"))
        assertFalse("the work dir is gone once the file is verified", dev.ultragit.uploader.core.RestorePaths.workDir(context, RELEASE_ID).exists())
    }

    @Test
    fun `truncates a prefix that grew past the journal before resuming`() = runBlocking {
        failPart = "archive.zip.part002"
        val out = File(folder.root, "truncated.zip")
        val request = RestoreRunner.Request("o", "r", RELEASE_ID, "v1", Uri.fromFile(out))
        runCatching { RestoreRunner.run(context, request, service()) { } }

        // A kill during the append leaves bytes the journal never recorded.
        val workDir = dev.ultragit.uploader.core.RestorePaths.workDir(context, RELEASE_ID)
        File(workDir, ReleaseRestoreService.ASSEMBLED).appendBytes(ByteArray(4096) { 7 })

        failPart = null
        RestoreRunner.run(context, request, service()) { }

        assertArrayEquals(payload, out.readBytes())
    }

    private var corrupted = false
    private var failPart: String? = null
    private val downloads = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private inner class FakeAssets : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.requestUrl?.encodedPath ?: return MockResponse().setResponseCode(404)
            return when {
                path == "/repos/o/r/releases/$RELEASE_ID/assets" -> json(assetsJson())
                path.startsWith("/download/") -> {
                    val name = path.removePrefix("/download/")
                    if (name == failPart) {
                        return MockResponse().setResponseCode(500).setBody("{\"message\":\"boom\"}")
                    }
                    val bytes = partBytes(name) ?: return MockResponse().setResponseCode(404)
                    downloads.merge(name, 1, Int::plus)
                    MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        private fun partBytes(name: String): ByteArray? {
            val first = payload.copyOfRange(0, splitAt)
            val second = payload.copyOfRange(splitAt, payload.size)
            return when (name) {
                "archive.zip.part001" -> if (corrupted) first.also { it[10] = (it[10] + 1).toByte() } else first
                "archive.zip.part002" -> second
                "archive.zip.ultragit-manifest.json" -> UploadManifest.encode(manifest()).toByteArray()
                else -> null
            }
        }

        private fun assetsJson(): String {
            val base = server.url("/").toString().trimEnd('/')
            val manifest = manifest()
            val entries = mutableListOf<String>()
            manifest.parts.forEach { part ->
                entries += """{"id":${part.index + 1},"name":"${part.name}","size":${part.size},""" +
                    """"state":"uploaded","url":"$base/download/${part.name}",""" +
                    """"content_type":"application/octet-stream"}"""
            }
            val manifestSize = UploadManifest.encode(manifest).length
            entries += """{"id":99,"name":"archive.zip.ultragit-manifest.json","size":$manifestSize,""" +
                """"state":"uploaded","url":"$base/download/archive.zip.ultragit-manifest.json"}"""
            return entries.joinToString(",", "[", "]")
        }

        private fun json(body: String) = MockResponse()
            .setResponseCode(200)
            .addHeader("Content-Type", "application/json")
            .setBody(body)
    }

    companion object {
        private const val RELEASE_ID = 7L
    }
}
