package dev.ultragit.uploader.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Staged shares are real copies on disk, so what is deleted and what is kept has to be exact. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InboxPurgeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val resolver = SourceResolver(context)

    private fun staged(name: String, ageMs: Long): File {
        val file = File(resolver.inboxDir(), name).apply { writeBytes(ByteArray(16)) }
        file.setLastModified(System.currentTimeMillis() - ageMs)
        return file
    }

    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `an old copy no task points at is removed`() {
        val orphan = staged("shared-old.bin", ageMs = 2 * day)

        val swept = resolver.purgeInbox(emptyList())

        assertEquals(1, swept)
        assertFalse(orphan.exists())
    }

    @Test
    fun `a copy an unfinished task still needs is kept`() {
        val live = staged("shared-live.bin", ageMs = 2 * day)

        val swept = resolver.purgeInbox(listOf(Uri.fromFile(live).toString()))

        assertEquals(0, swept)
        assertTrue(live.exists())
    }

    @Test
    fun `a copy made a moment ago is kept`() {
        // A share is copied before its task row exists; the sweeper must not race that window.
        val fresh = staged("shared-fresh.bin", ageMs = 60_000)

        val swept = resolver.purgeInbox(emptyList())

        assertEquals(0, swept)
        assertTrue(fresh.exists())
    }

    @Test
    fun `a finished task's copy is swept`() {
        val done = staged("shared-done.bin", ageMs = 2 * day)

        // liveSourceUris() only lists unfinished tasks, so a completed upload is absent here.
        val swept = resolver.purgeInbox(emptyList())

        assertEquals(1, swept)
        assertFalse(done.exists())
    }
}
