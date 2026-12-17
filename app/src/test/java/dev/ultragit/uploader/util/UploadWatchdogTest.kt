package dev.ultragit.uploader.util

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UploadWatchdogTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `a finished upload leaves no marker`() {
        UploadWatchdog.start(context, "task-1", "bundle.zip", 1024)
        UploadWatchdog.stop(context)

        assertNull(UploadWatchdog.consume(context))
    }

    @Test
    fun `a killed upload is reported once with its memory budget`() {
        // The container's own startup coroutine consumes the marker as soon as the process boots,
        // which in this test can land between start() and consume(). Re-arming until that one-shot
        // consume has passed keeps the assertion about the marker itself, not about the race.
        var report: String? = null
        val deadline = System.currentTimeMillis() + 5_000
        while (report == null && System.currentTimeMillis() < deadline) {
            UploadWatchdog.start(context, "task-2", "huge.zip", 5L * 1024 * 1024 * 1024)
            report = UploadWatchdog.consume(context)
            if (report == null) Thread.sleep(50)
        }

        assertNotNull(report)
        assertTrue(report!!.contains("task=task-2"))
        assertTrue(report.contains("file=huge.zip"))
        assertTrue(report.contains("heapMax="))
        assertNull("the marker must not repeat on the next launch", UploadWatchdog.consume(context))
    }
}
