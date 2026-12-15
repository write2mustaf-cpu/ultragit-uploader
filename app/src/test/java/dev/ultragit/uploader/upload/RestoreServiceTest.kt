package dev.ultragit.uploader.upload

import android.app.Notification
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.UltraGitApp
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Drives [RestoreService] the way the UI does: start it, let it talk to a failing API, and check it
 * ran as a foreground service and reported the failure instead of dying silently.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltraGitApp::class)
class RestoreServiceTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(401).setBody("""{"message":"Bad credentials"}""")
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** The container's settings collector may still write the default base once; win the race. */
    private fun pointAtFakeApi(app: UltraGitApp) {
        val base = server.url("/").toString().trimEnd('/')
        val config = dev.ultragit.uploader.net.ApiConfig(base, base, base, base)
        repeat(4) {
            app.container.apiConfig.value = config
            Thread.sleep(50)
        }
        assertEquals(base, app.container.apiConfig.value.apiBaseUrl)
    }

    @Test
    fun `runs in the foreground and reports a failed restore`() {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        pointAtFakeApi(app)

        val target = File(folder.root, "out.zip")
        RestoreService.start(
            app,
            RestoreRunner.Request("o", "r", 7L, "v1.2.3", Uri.fromFile(target))
        )
        val intent = requireNotNull(shadowOf(app).nextStartedService) { "service was not started" }
        val controller = Robolectric.buildService(RestoreService::class.java, intent).create()
        controller.startCommand(0, 0)
        val service = controller.get()

        val notification: Notification = requireNotNull(shadowOf(service).lastForegroundNotification) {
            "restore must run as a foreground service"
        }
        assertEquals(RestoreNotifier.PROGRESS_ID, shadowOf(service).lastForegroundNotificationId)
        assertNotNull(notification)

        val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(60)
        while (System.currentTimeMillis() < deadline && RestoreService.status.value.error == null) {
            Thread.sleep(100)
        }
        val status = RestoreService.status.value
        assertTrue("expected a reported failure, got $status", status.error != null)
        assertEquals("failed", status.phase)
        assertTrue("the service stops itself when the work is over", shadowOf(service).isStoppedBySelf)
        assertTrue("no partial work is left behind", !dev.ultragit.uploader.core.RestorePaths.workDir(app, 7L).exists())
    }

    @Test
    fun `cancel aborts a restore that is waiting on the network`() {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        pointAtFakeApi(app)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("[]").setBodyDelay(3, TimeUnit.SECONDS)
        }

        val target = File(folder.root, "cancelled.zip")
        RestoreService.start(app, RestoreRunner.Request("o", "r", 9L, "v2", Uri.fromFile(target)))
        val start = requireNotNull(shadowOf(app).nextStartedService)
        val controller = Robolectric.buildService(RestoreService::class.java, start).create()
        controller.startCommand(0, 0)

        Thread.sleep(300)
        val cancel = android.content.Intent(app, RestoreService::class.java)
            .setAction(RestoreService.ACTION_CANCEL)
        controller.get().onStartCommand(cancel, 0, 1)

        val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(30)
        while (System.currentTimeMillis() < deadline && RestoreService.status.value.phase == "prepare") {
            Thread.sleep(100)
        }
        assertEquals("cancelled", RestoreService.status.value.phase)
        assertTrue("no partial work is left behind", !dev.ultragit.uploader.core.RestorePaths.workDir(app, 9L).exists())
    }
}
