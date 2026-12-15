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
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * Runs the real [UploadEngine] against github.com. Opt-in, like [dev.ultragit.uploader.net.GitHubLiveTest]:
 *
 * ```
 * ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
 *   gradle :app:testDebugUnitTest --tests '*EngineLiveTest*'
 * ```
 *
 * The upload lands on a throw-away branch that is deleted afterwards, so the default branch is never
 * touched. The committed bytes are read back through the raw Contents API and compared with the file
 * on disk, which checks the app's own blob/tree/commit path instead of trusting its verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EngineLiveTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val token: String? = System.getenv("GITHUB_TOKEN")
    private val slug: String? = System.getenv("ULTRAGIT_TEST_REPO")
    private val enabled: Boolean = System.getenv("ULTRAGIT_LIVE_TESTS") == "1"

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.MINUTES)
        .readTimeout(10, TimeUnit.MINUTES)
        .build()

    @Before
    fun requireEnvironment() {
        assumeTrue("live tests are opt-in", enabled)
        assumeTrue("GITHUB_TOKEN is required", !token.isNullOrBlank())
        assumeTrue("ULTRAGIT_TEST_REPO is required", !slug.isNullOrBlank())
    }

    @Test
    fun `a small file lands in a new branch with the exact bytes`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val api = GitHubApi(ApiConfig(), { token }, http, SpeedLimiter(0))
        val engine = UploadEngine(
            context = context,
            dao = db.uploadDao(),
            settings = SettingsStore(context, scope),
            sourceResolver = SourceResolver(context),
            apiFactory = { api },
            logger = AppLogger(db.logDao(), scope),
            notifier = UploadNotifier(context),
            limiter = SpeedLimiter(0),
            versionName = "engine-live"
        )
        val payload = ByteArray(3 * 1024 * 1024 + 17).also { Random(7).nextBytes(it) }
        val file = folder.newFile("engine-live.bin").apply { writeBytes(payload) }
        val branch = "ultragit-live-${System.currentTimeMillis()}"

        try {
            engine.enqueue(
                files = listOf(
                    SourceFile(
                        uri = Uri.fromFile(file).toString(),
                        displayName = "engine-live.bin",
                        size = payload.size.toLong(),
                        mimeType = "application/octet-stream"
                    )
                ),
                destination = Destination(owner, repo, branch, releaseTag = null),
                requested = UploadStrategy.REPO_COMMIT,
                manualPartSize = null,
                commitMessage = "Engine live test"
            )
            engine.kick()
            val task = withTimeout(300_000) {
                while (true) {
                    val row = db.uploadDao().observeTasks().first().single()
                    if (row.status in setOf(TaskStatus.COMPLETED.name, TaskStatus.FAILED.name)) return@withTimeout row
                    kotlinx.coroutines.delay(200)
                }
                @Suppress("UNREACHABLE_CODE") error("unreachable")
            }

            assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
            val head = api.getBranch(owner, repo, branch)
            assertTrue("the branch was created", head?.commit?.sha != null)
            assertEquals("github reports the same blob", task.gitBlobSha1, api.getFileSha(owner, repo, "engine-live.bin", branch))

            val remote = rawFile(owner, repo, "engine-live.bin", branch)
            assertArrayEquals("github stored different bytes", payload, remote)
        } finally {
            runCatching { deleteBranch(owner, repo, branch) }
            db.close()
        }
    }

    @Test
    fun `an archive is unpacked into a new branch with every file intact`() = runBlocking {
        val (owner, repo) = slug!!.split("/")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val api = GitHubApi(ApiConfig(), { token }, http, SpeedLimiter(0))
        val engine = UploadEngine(
            context = context,
            dao = db.uploadDao(),
            settings = SettingsStore(context, scope),
            sourceResolver = SourceResolver(context),
            apiFactory = { api },
            logger = AppLogger(db.logDao(), scope),
            notifier = UploadNotifier(context),
            limiter = SpeedLimiter(0),
            versionName = "engine-live"
        )
        val entries = mapOf(
            "readme.txt" to "unpacked by UltraGit Uploader".toByteArray(),
            "nested/data.bin" to ByteArray(64 * 1024) { (it % 251).toByte() }
        )
        val archive = folder.newFile("bundle.zip")
        java.util.zip.ZipOutputStream(archive.outputStream()).use { out ->
            entries.forEach { (name, bytes) ->
                out.putNextEntry(java.util.zip.ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        val branch = "ultragit-tree-${System.currentTimeMillis()}"
        val prefix = "extracted"

        try {
            engine.enqueue(
                files = listOf(
                    SourceFile(
                        uri = Uri.fromFile(archive).toString(),
                        displayName = "bundle.zip",
                        size = archive.length(),
                        mimeType = "application/zip"
                    )
                ),
                destination = Destination(owner, repo, branch, releaseTag = null, path = prefix),
                requested = UploadStrategy.REPO_TREE,
                manualPartSize = null,
                commitMessage = "Engine live tree test"
            )
            engine.kick()
            val task = withTimeout(300_000) {
                while (true) {
                    val row = db.uploadDao().observeTasks().first().single()
                    if (row.status in setOf(TaskStatus.COMPLETED.name, TaskStatus.FAILED.name)) return@withTimeout row
                    kotlinx.coroutines.delay(200)
                }
                @Suppress("UNREACHABLE_CODE") error("unreachable")
            }

            assertEquals(task.error, TaskStatus.COMPLETED.name, task.status)
            assertEquals("the branch points at the uploaded commit", task.gitBlobSha1, api.getBranch(owner, repo, branch)?.commit?.sha)
            entries.forEach { (name, bytes) ->
                val remote = rawFile(owner, repo, "$prefix/$name", branch)
                assertArrayEquals("$name came back different", bytes, remote)
            }
        } finally {
            runCatching { deleteBranch(owner, repo, branch) }
            db.close()
        }
    }

    private fun deleteBranch(owner: String, repo: String, branch: String) {
        http.newCall(
            Request.Builder()
                .url("https://api.github.com/repos/$owner/$repo/git/refs/heads/$branch")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        ).execute().close()
    }

    private fun rawFile(owner: String, repo: String, path: String, branch: String): ByteArray {
        val response = http.newCall(
            Request.Builder()
                .url("https://api.github.com/repos/$owner/$repo/contents/$path?ref=$branch")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github.raw")
                .build()
        ).execute()
        response.use {
            assertEquals("contents request failed", 200, it.code)
            return it.body!!.bytes()
        }
    }
}
