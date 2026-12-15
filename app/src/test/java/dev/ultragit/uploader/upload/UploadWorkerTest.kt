package dev.ultragit.uploader.upload

import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import dev.ultragit.uploader.UltraGitApp
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WorkManager runs expedited work inside a foreground service on Android 11 and older and asks the
 * worker for its notification. The default implementation throws "Not implemented", which left the
 * queue unable to start at all on those versions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = UltraGitApp::class)
class UploadWorkerTest {

    @Test
    fun `offers a foreground notification for expedited work`() = kotlinx.coroutines.runBlocking {
        val worker = TestListenableWorkerBuilder<UploadWorker>(
            ApplicationProvider.getApplicationContext<UltraGitApp>()
        ).build()

        val info = worker.getForegroundInfo()

        assertNotNull("a foreground notification is required below API 31", info.notification)
        assertTrue("the upload channel must be used", info.notification.channelId == UploadNotifier.CHANNEL_PROGRESS)
    }
}
