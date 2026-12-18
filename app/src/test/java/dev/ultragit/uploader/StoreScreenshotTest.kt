package dev.ultragit.uploader

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.data.KeystoreCrypto
import dev.ultragit.uploader.data.SoftwareCrypto
import dev.ultragit.uploader.data.VaultCrypto
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadTaskEntity
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * Store-listing screenshots of the real screens with a realistic account and queue behind them: a
 * local server plays GitHub, the database is seeded with the jobs a user would have, and the frames
 * are drawn from the live Compose tree. Nothing here is a mock-up.
 *
 * Opt-in: `ULTRAGIT_SCREENSHOTS=1`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var server: MockWebServer
    private val tokenPolls = AtomicInteger(0)

    private val app get() = ApplicationProvider.getApplicationContext<UltraGitApp>()

    companion object {
        @BeforeClass
        @JvmStatic
        fun installCrypto() {
            VaultCrypto.factory = { SoftwareCrypto() }
        }

        @AfterClass
        @JvmStatic
        fun restoreCrypto() {
            VaultCrypto.factory = { KeystoreCrypto() }
        }

        val REPOS = """
        [
          {"id":1,"name":"media-archive","full_name":"write2mustaf-cpu/media-archive",
           "default_branch":"main","private":true,"updated_at":"2026-12-18T09:12:00Z",
           "permissions":{"admin":true,"push":true,"pull":true}},
          {"id":2,"name":"ultragit-uploader","full_name":"write2mustaf-cpu/ultragit-uploader",
           "default_branch":"main","private":false,"updated_at":"2026-12-18T07:40:00Z",
           "permissions":{"admin":true,"push":true,"pull":true}},
          {"id":3,"name":"rom-dumps","full_name":"write2mustaf-cpu/rom-dumps",
           "default_branch":"main","private":true,"updated_at":"2026-12-11T18:03:00Z",
           "permissions":{"admin":true,"push":true,"pull":true}},
          {"id":4,"name":"isos","full_name":"write2mustaf-cpu/isos",
           "default_branch":"main","private":false,"updated_at":"2026-11-29T12:00:00Z",
           "permissions":{"admin":true,"push":true,"pull":true}}
        ]
        """.trimIndent()
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty().removePrefix("/api/v3")
                return when {
                    path.startsWith("/login/device/code") -> MockResponse().setBody(
                        """{"device_code":"dc","user_code":"ABCD-1234",
                            "verification_uri":"https://github.com/login/device",
                            "verification_uri_complete":"https://github.com/login/device?user_code=ABCD-1234",
                            "expires_in":900,"interval":1}"""
                    )
                    path.startsWith("/login/oauth/access_token") ->
                        if (tokenPolls.incrementAndGet() == 1) {
                            MockResponse().setBody("""{"error":"authorization_pending"}""")
                        } else {
                            MockResponse().setBody(
                                """{"access_token":"gho_${"a".repeat(36)}","token_type":"bearer","scope":"repo,workflow"}"""
                            )
                        }
                    path.startsWith("/user/repos") -> MockResponse().setBody(REPOS)
                    path.startsWith("/user") -> MockResponse()
                        .setHeader("x-oauth-scopes", "repo,workflow")
                        .setBody("""{"login":"write2mustaf-cpu","avatar_url":null}""")
                    path.startsWith("/rate_limit") -> MockResponse().setBody(
                        """{"resources":{"core":{"limit":5000,"remaining":4612,"reset":1893456000}}}"""
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        runBlocking {
            app.container.settings.update {
                it.copy(apiBaseUrl = server.url("/").toString().trimEnd('/'), oauthClientId = "Iv1.store")
            }
        }
        idle()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle(advanceMillis: Long = 100) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(advanceMillis))
    }

    private fun awaitText(text: String, seconds: Int = 20) {
        val end = System.currentTimeMillis() + seconds * 1_000L
        while (System.currentTimeMillis() < end) {
            idle()
            if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
        }
        throw AssertionError("\"$text\" did not render within ${seconds}s")
    }

    private fun signIn() {
        rule.waitForIdle()
        rule.onNodeWithTag("account-chip").performClick()
        awaitText("ABCD-1234")
        awaitText("write2mustaf-cpu", seconds = 25)
        // The "connected" snackbar sits over the content for a few seconds. Its timeout runs on the
        // Compose frame clock, which only moves when the test clock does.
        rule.mainClock.advanceTimeBy(8_000)
        rule.waitForIdle()
        idle(500)
    }

    private fun seedQueue() {
        val now = System.currentTimeMillis()
        val dao = app.container.database.uploadDao()
        runBlocking {
            dao.upsert(
                UploadTaskEntity(
                    id = "job-running", createdAt = now - 60_000, updatedAt = now,
                    fileName = "vacation-footage-4k.zip", sourceUri = "content://seed/1",
                    fileSize = 10_737_418_240L, mimeType = "application/zip",
                    strategy = "CHUNKED_RELEASE",
                    strategyReason = "Above the 2 GiB per-file limit: split into 512 MiB parts.",
                    owner = "write2mustaf-cpu", repo = "media-archive", branch = "main",
                    releaseTag = "v2026-summer", remotePath = "vacation-footage-4k.zip",
                    partSize = 536_870_912L, totalParts = 20, completedParts = 8,
                    uploadedBytes = 4_294_967_296L, status = "UPLOADING",
                    speedBps = 3_355_443L, attempts = 1
                )
            )
            dao.upsert(
                UploadTaskEntity(
                    id = "job-done", createdAt = now - 3_600_000, updatedAt = now - 3_000_000,
                    fileName = "UltraGit-Uploader-3.1.1-release.apk", sourceUri = "content://seed/2",
                    fileSize = 13_513_570L, mimeType = "application/vnd.android.package-archive",
                    strategy = "RELEASE_ASSET", strategyReason = "A release asset fits the 2 GiB limit.",
                    owner = "write2mustaf-cpu", repo = "ultragit-uploader", branch = "main",
                    releaseTag = "v3.1.1", remotePath = "UltraGit-Uploader-3.1.1-release.apk",
                    partSize = 13_513_570L, totalParts = 1, completedParts = 1,
                    uploadedBytes = 13_513_570L, status = "COMPLETED", speedBps = 2_100_000,
                    attempts = 1, verified = true
                )
            )
            dao.upsert(
                UploadTaskEntity(
                    id = "job-failed", createdAt = now - 7_200_000, updatedAt = now - 7_000_000,
                    fileName = "backup-2026-12.tar", sourceUri = "content://seed/3",
                    fileSize = 2_147_483_648L, mimeType = "application/x-tar",
                    strategy = "GIT_LFS", strategyReason = "Large but under the LFS quota.",
                    owner = "write2mustaf-cpu", repo = "media-archive", branch = "main",
                    releaseTag = null, remotePath = "backup/backup-2026-12.tar",
                    partSize = 2_147_483_648L, totalParts = 1, completedParts = 0,
                    uploadedBytes = 812_000_000L, status = "FAILED",
                    error = "HTTP 403: this token may not push to this repository",
                    attempts = 3
                )
            )
            dao.upsertParts(
                (0 until 20).map { idx ->
                    PartEntity(
                        taskId = "job-running", idx = idx,
                        name = "vacation-footage-4k.zip.part${"%03d".format(idx + 1)}",
                        offset = idx * 536_870_912L, size = 536_870_912L,
                        sha256 = null,
                        status = if (idx < 8) "DONE" else "PENDING"
                    )
                }
            )
        }
        idle(600)
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(view.height, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.width, view.height)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val dir = File("build/store-screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("store screenshot $name ${bitmap.width}x${bitmap.height}")
    }

    private fun tab(labelRes: Int) {
        rule.onNodeWithContentDescription(
            ApplicationProvider.getApplicationContext<android.content.Context>().getString(labelRes)
        ).performSemanticsAction(SemanticsActions.OnClick)
        idle(400)
    }

    @Test
    fun `capture the store listing`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        signIn()
        seedQueue()

        idle(1_000)
        save("store-home")
        tab(R.string.nav_uploads)
        save("store-uploads")
        tab(R.string.nav_repos)
        save("store-repos")
        tab(R.string.nav_files)
        save("store-files")
        tab(R.string.nav_home)
    }
}
