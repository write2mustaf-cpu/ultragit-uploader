package dev.ultragit.uploader.upload

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.PartStatus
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
import kotlinx.coroutines.cancel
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
import java.security.MessageDigest

/**
 * Drives the real [UploadEngine] against an in-memory Room database and a fake GitHub release API.
 * The fake keeps the bytes it receives, so the tests can prove that a chunked upload reassembles to
 * the original file byte for byte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseUploadEngineTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var fake: FakeGitHub
    private lateinit var db: UltraGitDatabase
    private lateinit var engine: UploadEngine
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        fake = FakeGitHub()
        server = MockWebServer().apply {
            dispatcher = fake
            start()
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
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

    private fun archive(size: Int = 17 * 1024 * 1024): Pair<SourceFile, ByteArray> {
        val bytes = ByteArray(size) { (it % 251).toByte() }
        val file = folder.newFile("archive.zip").apply { writeBytes(bytes) }
        val source = SourceFile(
            uri = Uri.fromFile(file).toString(),
            displayName = "archive.zip",
            size = size.toLong(),
            mimeType = "application/zip"
        )
        return source to bytes
    }

    private suspend fun runQueue() {
        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }
    }

    /** [UploadEngine.resume] is fire-and-forget, so poll until the queue settles on a terminal state. */
    private suspend fun awaitFinished(taskId: String) = withTimeout(180_000) {
        while (true) {
            val task = db.uploadDao().task(taskId)
            if (task != null && task.status in TERMINAL) return@withTimeout task
            kotlinx.coroutines.delay(50)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    @Test
    fun `a chunked release upload reassembles byte for byte and verifies every part`() = runBlocking {
        val (source, payload) = archive()
        val created = engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        assertEquals(1, created)
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.COMPLETED.name, task.status)
        assertEquals(payload.size.toLong(), task.fileSize)

        val parts = db.uploadDao().parts(task.id).sortedBy { it.idx }
        assertEquals(3, parts.size)
        assertTrue(parts.all { it.status == PartStatus.VERIFIED.name })
        assertTrue("every part carries its digest", parts.all { !it.sha256.isNullOrBlank() })

        val rebuilt = parts.map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
        assertArrayEquals(payload, rebuilt)

        assertTrue("manifest is published for split uploads", fake.assets.containsKey("archive.zip.ultragit-manifest.json"))
        val manifest = String(fake.assets.getValue("archive.zip.ultragit-manifest.json").bytes)
        assertTrue(manifest.contains("\"parts\""))
        assertTrue(manifest.contains(parts.first().sha256!!))
    }

    @Test
    fun `a part whose server digest disagrees is deleted and uploaded again`() = runBlocking {
        fake.badDigestOnce = "archive.zip.part001"
        val (source, payload) = archive()
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.COMPLETED.name, task.status)
        assertEquals("the bad attempt is retried", 2, fake.uploadCounts["archive.zip.part001"])
        assertEquals(1, fake.deletedAssets)
        val parts = db.uploadDao().parts(task.id).sortedBy { it.idx }
        val rebuilt = parts.map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
        assertArrayEquals(payload, rebuilt)
    }

    @Test
    fun `a read-only token fails before anything is uploaded`() = runBlocking {
        fake.canPush = false
        val (source, _) = archive(1024 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.RELEASE_ASSET,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, task.status)
        assertTrue(task.error!!.contains("o/r"))
        assertTrue("no release is created", !fake.releaseCreated)
        assertTrue("nothing is uploaded", fake.assets.isEmpty())
    }

    @Test
    fun `a token that cannot write is stored as a scope problem, not a rate limit`() = runBlocking {
        fake.releaseError = 403 to """{"message":"Resource not accessible by personal access token"}"""
        val (source, _) = archive(1024 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.RELEASE_ASSET,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, task.status)
        assertTrue(task.error!!, task.error!!.startsWith("TOKEN_SCOPE|"))
        assertTrue(task.error!!, task.error!!.contains("Resource not accessible"))
        assertTrue(fake.assets.isEmpty())
    }

    @Test
    fun `a missing repository reports a readable error`() = runBlocking {
        fake.repoMissing = true
        val (source, _) = archive(1024 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.RELEASE_ASSET,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, task.status)
        assertTrue(task.error!!.contains("o/r"))
        assertTrue(fake.assets.isEmpty())
    }

    @Test
    fun `resuming after a failure adopts the parts that already landed`() = runBlocking {
        fake.rejectPart = "archive.zip.part002"
        val (source, payload) = archive()
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        runQueue()

        val failed = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, failed.status)
        assertEquals("neighbouring parts landed", 1, fake.uploadCounts["archive.zip.part001"])
        assertEquals(1, fake.uploadCounts["archive.zip.part003"])
        assertTrue(!fake.assets.containsKey("archive.zip.part002"))

        fake.rejectPart = null
        engine.resume(failed.id)
        kotlinx.coroutines.delay(300)
        runQueue()

        val done = awaitFinished(failed.id)
        assertEquals("error=${done.error}", TaskStatus.COMPLETED.name, done.status)
        assertEquals("the failed part is sent again", 2, fake.uploadCounts["archive.zip.part002"])
        assertEquals("uploaded parts are adopted, not re-sent", 1, fake.uploadCounts["archive.zip.part001"])
        assertEquals(1, fake.uploadCounts["archive.zip.part003"])

        val parts = db.uploadDao().parts(done.id).sortedBy { it.idx }
        assertTrue(parts.all { it.status == PartStatus.VERIFIED.name })
        val rebuilt = parts.map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
        assertArrayEquals(payload, rebuilt)
    }

    /**
     * The promise users care about is not "retry" but "the app was killed and the upload continued".
     * Nothing survives that except the database, so the second attempt runs on a new engine, a new
     * database handle and a new settings store over the same file.
     */
    @Test
    fun `a restart between attempts finishes the upload from the database alone`() = runBlocking {
        fake.rejectPart = "archive.zip.part002"
        val (source, payload) = archive()
        val dbFile = folder.newFolder("restart").resolve("upload.db").absolutePath
        val context = ApplicationProvider.getApplicationContext<Context>()
        val base = server.url("/").toString().trimEnd('/')

        fun openEngine(): Pair<UltraGitDatabase, Pair<UploadEngine, CoroutineScope>> {
            val database = Room.databaseBuilder(context, UltraGitDatabase::class.java, dbFile)
                .allowMainThreadQueries()
                .build()
            val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val http = OkHttpClient()
            val config = ApiConfig(base, base, base, base)
            val built = UploadEngine(
                context = context,
                dao = database.uploadDao(),
                settings = SettingsStore(context, engineScope),
                sourceResolver = SourceResolver(context),
                apiFactory = { GitHubApi(config, { "test-token" }, http, SpeedLimiter(0)) },
                logger = AppLogger(database.logDao(), engineScope),
                notifier = UploadNotifier(context),
                limiter = SpeedLimiter(0),
                versionName = "test"
            )
            return database to (built to engineScope)
        }

        // First process: dies with one part rejected.
        val (firstDb, first) = openEngine()
        val firstEngine = first.first
        firstEngine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        firstEngine.kick()
        val failed = withTimeout(180_000) {
            while (true) {
                val row = firstDb.uploadDao().observeTasks().first().single()
                if (row.status in TERMINAL) return@withTimeout row
                kotlinx.coroutines.delay(50)
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        }
        assertEquals(TaskStatus.FAILED.name, failed.status)
        assertEquals(1, fake.uploadCounts["archive.zip.part001"])
        assertEquals(1, fake.uploadCounts["archive.zip.part003"])

        // Process death: no engine, no scope, no open database.
        first.second.cancel()
        firstDb.close()

        fake.rejectPart = null

        // Second process: only the database remembers what happened.
        val (secondDb, second) = openEngine()
        try {
            val restarted = second.first
            // resume() is fire-and-forget: wait for the row to leave FAILED before waiting for it to
            // reach a terminal state, or the poll below returns the row from the first process.
            restarted.resume(failed.id)
            withTimeout(60_000) {
                while (secondDb.uploadDao().task(failed.id)!!.status == TaskStatus.FAILED.name) {
                    kotlinx.coroutines.delay(20)
                }
            }
            val done = withTimeout(180_000) {
                while (true) {
                    val row = secondDb.uploadDao().task(failed.id)!!
                    if (row.status in TERMINAL) return@withTimeout row
                    kotlinx.coroutines.delay(50)
                }
                @Suppress("UNREACHABLE_CODE") error("unreachable")
            }
            assertEquals("error=${done.error}", TaskStatus.COMPLETED.name, done.status)
            assertEquals("the failed part is sent again", 2, fake.uploadCounts["archive.zip.part002"])
            assertEquals("landed parts are adopted, not re-sent", 1, fake.uploadCounts["archive.zip.part001"])
            assertEquals(1, fake.uploadCounts["archive.zip.part003"])

            val parts = secondDb.uploadDao().parts(done.id).sortedBy { it.idx }
            assertTrue(parts.all { it.status == PartStatus.VERIFIED.name })
            val rebuilt = parts.map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
            assertArrayEquals(payload, rebuilt)
        } finally {
            second.second.cancel()
            secondDb.close()
        }
    }

    /**
     * What `UltraGitApp` runs on every launch. A task the system killed is still marked UPLOADING in
     * the database, and nothing else in the app would ever look at it again.
     */
    @Test
    fun `a task killed mid-upload is re-queued and finished on the next launch`() = runBlocking {
        fake.rejectPart = "archive.zip.part002"
        val (source, payload) = archive()
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        runQueue()

        val stopped = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, stopped.status)
        assertEquals(1, fake.uploadCounts["archive.zip.part001"])
        assertEquals(1, fake.uploadCounts["archive.zip.part003"])

        // The system killed the process while the task was still running: the row never reached a
        // terminal state, so it is exactly the shape a real kill leaves behind.
        db.uploadDao().update(
            stopped.copy(status = TaskStatus.UPLOADING.name, updatedAt = System.currentTimeMillis() - 60_000)
        )
        fake.rejectPart = null

        engine.recoverInterrupted()
        withTimeout(180_000) { engine.awaitIdle() }

        val done = db.uploadDao().task(stopped.id)!!
        assertEquals("error=${done.error}", TaskStatus.COMPLETED.name, done.status)
        assertEquals("landed parts are adopted, not re-sent", 1, fake.uploadCounts["archive.zip.part001"])
        assertEquals("the interrupted part is sent again", 2, fake.uploadCounts["archive.zip.part002"])
        assertEquals(1, fake.uploadCounts["archive.zip.part003"])

        val parts = db.uploadDao().parts(done.id).sortedBy { it.idx }
        assertTrue(parts.all { it.status == PartStatus.VERIFIED.name })
        val rebuilt = parts.map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
        assertArrayEquals(payload, rebuilt)
    }

    @Test
    fun `a task left queued is picked up by the launch kick`() = runBlocking {
        val (source, payload) = archive()
        // Written straight to the database, the way a process kill leaves it: no engine has ever
        // seen this task, and enqueue() is not involved, so only the launch kick can start it.
        val planned = TaskFactory.create(
            file = source,
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            preferLfs = false,
            commitMessage = null,
            now = System.currentTimeMillis(),
            unpackArchives = false
        )
        db.uploadDao().upsert(planned.task)
        if (planned.parts.isNotEmpty()) db.uploadDao().upsertParts(planned.parts)
        assertEquals(TaskStatus.QUEUED.name, db.uploadDao().task(planned.task.id)!!.status)

        engine.kick()
        withTimeout(180_000) { engine.awaitIdle() }

        val done = db.uploadDao().task(planned.task.id)!!
        assertEquals("error=${done.error}", TaskStatus.COMPLETED.name, done.status)
        val rebuilt = db.uploadDao().parts(done.id).sortedBy { it.idx }
            .map { fake.assets.getValue(it.name).bytes }.reduce { a, b -> a + b }
        assertArrayEquals(payload, rebuilt)
    }

    @Test
    fun `a task that is still moving is not treated as an orphan`() = runBlocking {
        fake.rejectPart = "archive.zip.part002"
        val (source, _) = archive()
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8L * 1024 * 1024,
            commitMessage = null
        )
        runQueue()
        val stopped = db.uploadDao().observeTasks().first().single()

        // Recovery runs from the worker as well, so a row another job in this process is working on
        // must not be claimed and uploaded a second time.
        db.uploadDao().update(stopped.copy(status = TaskStatus.UPLOADING.name))
        val attemptsBefore = fake.uploadCounts.toMap()
        fake.rejectPart = null
        engine.recoverInterrupted()

        assertEquals(TaskStatus.UPLOADING.name, db.uploadDao().task(stopped.id)!!.status)
        assertEquals("nothing is uploaded again", attemptsBefore, fake.uploadCounts)
    }

    private companion object {
        val TERMINAL = setOf(
            TaskStatus.COMPLETED.name,
            TaskStatus.FAILED.name,
            TaskStatus.CANCELED.name,
            TaskStatus.PAUSED.name
        )
    }

    @Test
    fun `an LFS upload stores the object, verifies it, and tracks the pattern`() = runBlocking {
        val (source, bytes) = archive(512 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "build/archive.zip"),
            requested = UploadStrategy.LFS,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals("error=${task.error}", TaskStatus.COMPLETED.name, task.status)

        val oid = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "one batch to upload, one to prove the object is stored",
            listOf(oid, oid),
            fake.lfsRequests
        )
        assertArrayEquals("the exact bytes reached LFS storage", bytes, fake.lfsBytes)
        assertEquals("verify is what registers the object", 1, fake.lfsVerified)

        assertEquals("*.zip filter=lfs diff=lfs merge=lfs -text\n", fake.gitAttributes)
        val pointer = fake.committed["build/archive.zip"]
        assertEquals(
            "version https://git-lfs.github.com/spec/v1\noid sha256:$oid\nsize ${bytes.size}\n",
            pointer
        )
    }

    @Test
    fun `an extensionless file is tracked by its path, not by a dot in a folder name`() = runBlocking {
        val (source, _) = archive(64 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", path = "v1.0/archive"),
            requested = UploadStrategy.LFS,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals("error=${task.error}", TaskStatus.COMPLETED.name, task.status)
        assertEquals("v1.0/archive filter=lfs diff=lfs merge=lfs -text\n", fake.gitAttributes)
    }

    @Test
    fun `an LFS upload on a repository without LFS explains itself`() = runBlocking {
        fake.lfsDisabled = true
        val (source, _) = archive(1024 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main"),
            requested = UploadStrategy.LFS,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(TaskStatus.FAILED.name, task.status)
        assertTrue("error=${task.error}", task.error!!.contains("LFS"))
        assertTrue(task.error!!.contains("o/r"))
    }

    @Test
    fun `a release upload into an empty repository creates the first commit`() = runBlocking {
        fake.hasCommits = false
        val (source, payload) = archive(1024 * 1024)
        engine.enqueue(
            files = listOf(source),
            destination = Destination("o", "r", "main", releaseTag = "v1"),
            requested = UploadStrategy.RELEASE_ASSET,
            manualPartSize = null,
            commitMessage = null
        )
        runQueue()

        val task = db.uploadDao().observeTasks().first().single()
        assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
        assertEquals("the repository gets a README commit", setOf("README.md"), fake.committed.keys)
        assertTrue("the release is created afterwards", fake.releaseCreated)
        assertArrayEquals(payload, fake.assets.getValue("archive.zip").bytes)
    }

    private class StoredAsset(val id: Long, val name: String, val bytes: ByteArray, val digest: String)

    private class FakeGitHub : Dispatcher() {
        val assets = LinkedHashMap<String, StoredAsset>()
        val uploadCounts = HashMap<String, Int>()
        var deletedAssets = 0
        var releaseCreated = false
        var canPush = true
        var repoMissing = false

        /** False models a repository that has never received a commit. */
        var hasCommits = true

        /** Set to make release creation fail the way a read-only token does. */
        var releaseError: Pair<Int, String>? = null
        var badDigestOnce: String? = null
        var rejectPart: String? = null
        var lfsDisabled = false
        val lfsRequests = mutableListOf<String>()
        var lfsBytes: ByteArray? = null
        var lfsVerified = 0
        var gitAttributes: String? = null
        val committed = LinkedHashMap<String, String>()
        private var nextId = 100L

        private fun json(code: Int, body: String) = MockResponse()
            .setResponseCode(code)
            .addHeader("Content-Type", "application/json")
            .setBody(body)

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun assetJson(asset: StoredAsset) =
            """{"id":${asset.id},"name":"${asset.name}","size":${asset.bytes.size},"state":"uploaded",""" +
                """"digest":"${asset.digest}","content_type":"application/octet-stream"}"""

        override fun dispatch(request: RecordedRequest): MockResponse {
            val url = request.requestUrl ?: return json(404, """{"message":"bad url"}""")
            val path = url.encodedPath
            return when {
                path == "/repos/o/r" && request.method == "GET" ->
                    if (repoMissing) json(404, """{"message":"Not Found"}""")
                    else json(
                        200,
                        """{"id":1,"full_name":"o/r","default_branch":"main","private":true,""" +
                            """"permissions":{"admin":false,"push":$canPush,"pull":true}}"""
                    )

                path.startsWith("/repos/o/r/git/ref/heads/") ->
                    if (hasCommits) json(200, """{"ref":"refs/heads/main","object":{"sha":"base1"}}""")
                    else json(409, """{"message":"Git Repository is empty."}""")

                path == "/repos/o/r/releases/tags/v1" -> json(404, """{"message":"Not Found"}""")

                path == "/o/r.git/info/lfs/objects/batch" ->
                    if (lfsDisabled) json(404, """{"message":"Git LFS is not enabled"}""")
                    else {
                        val body = request.body.readUtf8()
                        val oid = Regex("\"oid\":\"([0-9a-f]+)\"").find(body)?.groupValues?.get(1) ?: ""
                        val size = Regex("\"size\":(\\d+)").find(body)?.groupValues?.get(1)?.toLong() ?: 0L
                        lfsRequests += oid
                        val base = "${url.scheme}://${url.host}:${url.port}"
                        if (lfsVerified > 0) return json(200, """{"objects":[{"oid":"$oid","size":$size,"actions":{}}]}""")
                        json(
                            200,
                            """{"transfer":"basic","objects":[{"oid":"$oid","size":$size,"actions":{""" +
                                """"upload":{"href":"$base/lfs/upload","header":{}},""" +
                                """"verify":{"href":"$base/lfs/verify","header":{"Authorization":"RemoteAuth x"}}}}]}"""
                        )
                    }

                path == "/lfs/upload" && request.method == "PUT" -> {
                    lfsBytes = request.body.readByteArray()
                    json(200, "{}")
                }

                path == "/lfs/verify" && request.method == "POST" -> {
                    lfsVerified += 1
                    json(200, "{}")
                }

                path == "/repos/o/r/contents/.gitattributes" && request.method == "GET" ->
                    gitAttributes?.let {
                        val encoded = java.util.Base64.getEncoder().encodeToString(it.toByteArray())
                        json(200, """{"sha":"x","encoding":"base64","content":"$encoded"}""")
                    } ?: json(404, """{"message":"Not Found"}""")

                path == "/repos/o/r/contents/.gitattributes" && request.method == "PUT" -> {
                    val body = request.body.readUtf8()
                    val content = Regex("\"content\":\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: ""
                    gitAttributes = String(java.util.Base64.getDecoder().decode(content))
                    json(201, """{"sha":"y","path":".gitattributes"}""")
                }

                path.startsWith("/repos/o/r/contents/") && request.method == "GET" -> {
                    val file = path.removePrefix("/repos/o/r/contents/")
                    if (file == ".gitattributes" && gitAttributes != null || committed.containsKey(file)) {
                        json(200, """{"sha":"committed","path":"$file","size":1,"type":"file"}""")
                    } else {
                        json(404, """{"message":"Not Found"}""")
                    }
                }

                path.startsWith("/repos/o/r/contents/") && request.method == "PUT" -> {
                    val body = request.body.readUtf8()
                    val content = Regex("\"content\":\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: ""
                    committed[path.removePrefix("/repos/o/r/contents/")] =
                        String(java.util.Base64.getDecoder().decode(content))
                    json(201, """{"sha":"z","path":"${path.removePrefix("/repos/o/r/contents/")}"}""")
                }

                path == "/repos/o/r/releases" && request.method == "POST" ->
                    releaseError?.let { (code, body) -> json(code, body) } ?: run {
                        releaseCreated = true
                        json(201, """{"id":1,"tag_name":"v1","name":"v1","draft":false,"prerelease":false}""")
                    }

                path == "/repos/o/r/releases/1/assets" && request.method == "GET" ->
                    json(200, assets.values.joinToString(",", "[", "]") { assetJson(it) })

                path == "/repos/o/r/releases/1/assets" && request.method == "POST" -> {
                    val name = url.queryParameter("name") ?: "unnamed"
                    val body = request.body.readByteArray()
                    val count = (uploadCounts[name] ?: 0) + 1
                    uploadCounts[name] = count
                    if (name == rejectPart) return json(400, """{"message":"transient failure"}""")
                    val digest = "sha256:" + sha256(body)
                    val reported = if (name == badDigestOnce && count == 1) "sha256:" + "0".repeat(64) else digest
                    val stored = StoredAsset(nextId++, name, body, digest)
                    assets[name] = stored
                    json(201, assetJson(stored).replace(stored.digest, reported))
                }

                path.startsWith("/repos/o/r/releases/assets/") && request.method == "DELETE" -> {
                    val id = path.substringAfterLast('/').toLongOrNull()
                    assets.entries.removeIf { it.value.id == id }
                    deletedAssets++
                    json(204, "")
                }

                else -> json(404, """{"message":"Not Found $path"}""")
            }
        }
    }
}
