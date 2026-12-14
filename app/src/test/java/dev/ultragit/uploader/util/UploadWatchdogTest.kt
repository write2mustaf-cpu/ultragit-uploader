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
        UploadWatchdog.start(context, "task-2", "huge.zip", 5L * 1024 * 1024 * 1024)

        val report = UploadWatchdog.consume(context)

        assertNotNull(report)
        assertTrue(report!!.contains("task=task-2"))
        assertTrue(report.contains("file=huge.zip"))
        assertTrue(report.contains("heapMax="))
        assertNull("the marker must not repeat on the next launch", UploadWatchdog.consume(context))
    }
}
