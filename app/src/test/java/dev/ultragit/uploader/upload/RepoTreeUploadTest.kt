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
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Uploads a ZIP as a tree: every entry must arrive as its own blob under the requested folder, in a
 * single commit, with the exact bytes the archive contained.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepoTreeUploadTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: UltraGitDatabase
    private lateinit var engine: UploadEngine
    private lateinit var scope: CoroutineScope

    private val blobs = linkedMapOf<String, ByteArray>()
    private val treePaths = mutableListOf<String>()
    private val contentShas = mutableMapOf<String, String>()
    private val createdBranches = mutableListOf<String>()
    private var branchTip = "parent1"
    private var commits = 0
    private var treeRequested = false

    /** A repository that has never received a commit: no refs, and ref reads answer 409. */
    private var emptyRepo = false
    private val commitParents = mutableListOf<List<String>>()

    @Before
    fun setUp() {
        server = MockWebServer().apply { dispatcher = FakeGit(); start() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val base = server.url("/").toString().trimEnd('/')
        val config = ApiConfig(base, base, base, base)
        val http = OkHttpClient()
        engine = UploadEngine(
            context = context,
            dao = db.uploadDao(),
            settings = SettingsStore(context, scope),
            sourceResolver = SourceResolver(context),
            apiFactory = { GitHubApi(config, { "test-token" }, http, SpeedLimiter(0)) },
            logger = AppLogger(db.logDao(), scope),
            notifier = UploadNotifier(context),
            limiter = SpeedLimiter(0),
            versionName = "test"
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun zipOf(entries: Map<String, ByteArray>): Pair<SourceFile, ByteArray> {
        val file = folder.newFile("bundle.zip")
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        val bytes = file.readBytes()
        return SourceFile(
            uri = Uri.fromFile(file).toString(),
            displayName = "bundle.zip",
            size = bytes.size.toLong(),
            mimeType = "application/zip"
        ) to bytes
    }

    @Test
    fun `every archive entry becomes its own file in one commit`() = runBlocking {
        val logo = ByteArray(700_000) { (it % 253).toByte() }
        val (source, _) = zipOf(
            mapOf(
                "src/main.kt" to "fun main() = println(42)\n".toByteArray(),
                "assets/logo.bin" to logo,
                "README.md" to "# bundle\n".toByteArray()
            )
        )

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "extracted"),
            requested = UploadStrategy.REPO_TREE,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.COMPLETED.name, task.status)
        assertEquals(
            listOf("extracted/README.md", "extracted/assets/logo.bin", "extracted/src/main.kt"),
            treePaths.sorted()
        )
        assertEquals(3, blobs.size)
        assertTrue("logo bytes must survive the round trip", blobs.values.any { it.contentEquals(logo) })
        assertEquals(1, commits)
        assertEquals("the branch moves to the new commit", "commit-1", branchTip)
        assertTrue(treeRequested)
    }

    @Test
    fun `an archive with a traversal entry fails without committing anything`() = runBlocking {
        val file = folder.newFile("evil.zip")
        ZipOutputStream(file.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("../escape.txt"))
            out.write("pwned".toByteArray())
            out.closeEntry()
        }
        val bytes = file.readBytes()
        val source = SourceFile(Uri.fromFile(file).toString(), "evil.zip", bytes.size.toLong(), "application/zip")

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "extracted"),
            requested = UploadStrategy.REPO_TREE,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, task.status)
        assertTrue(task.error!!.contains("not safe"))
        assertEquals("nothing is committed", 0, commits)
        assertEquals("parent1", branchTip)
        assertTrue(blobs.isEmpty())
    }

    @Test
    fun `an archive with too many files falls back to one exact blob`() = runBlocking {
        val entries = (1..401).associate { "f$it.txt" to "file $it".toByteArray() }
        val (source, archiveBytes) = zipOf(entries)

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "extracted"),
            requested = UploadStrategy.REPO_TREE,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.COMPLETED.name, task.status)
        assertEquals(UploadStrategy.REPO_COMMIT.name, task.strategy)
        assertEquals("extracted/bundle.zip", task.remotePath)
        assertEquals("only the archive itself is committed", listOf("extracted/bundle.zip"), treePaths)
        assertEquals("exactly one blob holds the archive", 1, blobs.size)
        assertTrue("the archive is stored byte for byte", blobs.values.single().contentEquals(archiveBytes))
    }

    @Test
    fun `a branch that does not exist yet is created from the default branch`() = runBlocking {
        val entries = mapOf("hello.txt" to "hello".toByteArray())
        val (source, _) = zipOf(entries)

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "release/1.0", path = "extracted"),
            requested = UploadStrategy.REPO_TREE,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.COMPLETED.name, task.status)
        assertEquals(listOf("release/1.0"), createdBranches)
    }

    @Test
    fun `a folder path ending in a slash keeps the file inside that folder`() = runBlocking {
        val file = folder.newFile("archive.zip").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val source = SourceFile(
            uri = Uri.fromFile(file).toString(),
            displayName = "archive.zip",
            size = file.length(),
            mimeType = "application/zip"
        )

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "/dist//"),
            requested = UploadStrategy.REPO_COMMIT,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
        assertEquals("the stray slashes are gone and the file keeps its name", listOf("dist/archive.zip"), treePaths)
    }

    @Test
    fun `an empty repository receives its first commit on the requested branch`() = runBlocking {
        emptyRepo = true
        val (source, _) = zipOf(mapOf("hello.txt" to "hello".toByteArray()))

        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "extracted"),
            requested = UploadStrategy.REPO_TREE,
            manualPartSize = null,
            commitMessage = null
        )
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
        assertEquals("the first commit has no parent", listOf(emptyList<String>()), commitParents)
        assertEquals("the branch is created from that commit", listOf("main"), createdBranches)
        assertEquals(listOf("extracted/hello.txt"), treePaths)
    }

    private inner class FakeGit : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.requestUrl?.encodedPath ?: ""
            val method = request.method
            return when {
                path == "/repos/o/r" -> json(
                    """{"name":"r","full_name":"o/r","default_branch":"main","permissions":{"push":true,"pull":true}}"""
                )
                path == "/repos/o/r/git/ref/heads/main" ->
                    if (emptyRepo) json("""{"message":"Git Repository is empty."}""", 409)
                    else json("""{"ref":"refs/heads/main","object":{"sha":"$branchTip"}}""")
                path.startsWith("/repos/o/r/branches/") -> {
                    val name = decode(path.removePrefix("/repos/o/r/branches/"))
                    if (name == "main" || createdBranches.contains(name)) {
                        json("""{"name":"$name","commit":{"sha":"$branchTip"}}""")
                    } else {
                        json("""{"message":"Not Found"}""", 404)
                    }
                }
                path.startsWith("/repos/o/r/git/ref/heads/") -> {
                    val name = decode(path.removePrefix("/repos/o/r/git/ref/heads/"))
                    if (createdBranches.contains(name)) {
                        json("""{"ref":"refs/heads/$name","object":{"sha":"$branchTip"}}""")
                    } else {
                        json("""{"message":"Not Found"}""", 404)
                    }
                }
                path == "/repos/o/r/git/refs" && method == "POST" -> {
                    val body = request.body.readUtf8()
                    val name = body.substringAfter("refs/heads/").substringBefore('"')
                    createdBranches += name
                    branchTip = Regex("\"sha\":\"([^\"]+)\"").find(body)!!.groupValues[1]
                    emptyRepo = false
                    json("""{"ref":"refs/heads/$name","object":{"sha":"$branchTip"}}""", 201)
                }
                path.startsWith("/repos/o/r/git/refs/heads/") && method == "PATCH" -> {
                    branchTip = Regex("\"sha\":\"([^\"]+)\"").find(request.body.readUtf8())!!.groupValues[1]
                    json("""{"ref":"refs/heads/main"}""")
                }
                path == "/repos/o/r/branches/main" -> json(
                    """{"name":"main","commit":{"sha":"$branchTip"}}"""
                )
                path.startsWith("/repos/o/r/git/commits/") -> json(
                    """{"sha":"${path.substringAfterLast('/')}","tree":{"sha":"tree0"}}"""
                )
                path.startsWith("/repos/o/r/git/blobs/") -> {
                    val sha = path.substringAfterLast('/')
                    if (blobs.containsKey(sha)) json("""{"sha":"$sha"}""") else json("""{"message":"Not Found"}""", 404)
                }
                path.startsWith("/repos/o/r/contents/") -> {
                    val file = path.removePrefix("/repos/o/r/contents/")
                    val sha = contentShas[file]
                    if (sha == null) json("""{"message":"Not Found"}""", 404) else json("""{"sha":"$sha"}""")
                }
                path == "/repos/o/r/git/blobs" && method == "POST" -> {
                    val body = request.body.readUtf8()
                    val encoded = body.substringAfter("\"content\":\"").substringBefore("\"")
                    val bytes = Base64.getDecoder().decode(encoded)
                    val sha = gitBlobSha(bytes)
                    blobs[sha] = bytes
                    json("""{"sha":"$sha"}""", 201)
                }
                path == "/repos/o/r/git/trees" && method == "POST" -> {
                    treeRequested = true
                    val body = request.body.readUtf8()
                    Regex("\"path\":\"([^\"]+)\",\"mode\":\"[^\"]+\",\"type\":\"[^\"]+\",\"sha\":\"([^\"]+)\"").findAll(body)
                        .forEach { contentShas[it.groupValues[1]] = it.groupValues[2] }
                    Regex("\"path\":\"([^\"]+)\"").findAll(body).forEach { treePaths += it.groupValues[1] }
                    json("""{"sha":"tree1"}""", 201)
                }
                path == "/repos/o/r/git/commits" && method == "POST" -> {
                    commits++
                    val body = request.body.readUtf8()
                    commitParents += Regex("\"sha\":\"([^\"]+)\"").findAll(body.substringAfter("\"parents\":"))
                        .map { it.groupValues[1] }.toList()
                    json("""{"sha":"commit-$commits","tree":{"sha":"tree1"}}""", 201)
                }
                else -> json("""{"message":"Not Found $method $path"}""", 404)
            }
        }

        private fun decode(value: String): String = java.net.URLDecoder.decode(value, "UTF-8")

        private fun gitBlobSha(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-1")
            digest.update("blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII))
            digest.update(bytes)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun json(body: String, code: Int = 200) = MockResponse()
            .setResponseCode(code)
            .addHeader("Content-Type", "application/json")
            .setBody(body)
    }
}
