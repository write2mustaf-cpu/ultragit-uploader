package dev.ultragit.uploader.core

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A restore of a 40 GB release must survive an upgrade *and* the system's cache cleaner, so the work
 * directory moved from cacheDir to filesDir. Both properties are asserted here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestorePathsTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `work stays in filesDir, which the system does not clear`() {
        val dir = RestorePaths.workDir(context, 42L)

        assertTrue(dir.path.startsWith(context.filesDir.path))
        assertFalse("cache is evictable; a partial restore must not live there", dir.path.startsWith(context.cacheDir.path))
        assertEquals("42", dir.name)
    }

    @Test
    fun `work left in the cache by an older version is carried over`() {
        File(context.cacheDir, "restore/7").mkdirs()
        val legacy = File(context.cacheDir, "restore/7")
        val journal = File(legacy, RestoreJournal.FILE_NAME)
        journal.writeText("""{"owner":"o","repo":"r","releaseId":7,"releaseName":"n","target":"content://t","originalName":"a.zip","size":10,"sha256":"x","appendedParts":["p1"],"appendedBytes":5}""")

        RestorePaths.migrateLegacy(context)

        val moved = File(RestorePaths.workDir(context, 7L), RestoreJournal.FILE_NAME)
        assertTrue("the journal must survive the move", moved.isFile)
        assertEquals(5L, RestoreJournal.read(RestorePaths.workDir(context, 7L))?.appendedBytes)
        assertFalse("the cache copy must be gone", legacy.exists())
    }

    @Test
    fun `migrating twice keeps the work intact`() {
        val legacy = File(context.cacheDir, "restore/8").apply { mkdirs() }
        File(legacy, RestoreJournal.FILE_NAME).writeText(
            """{"owner":"o","repo":"r","releaseId":8,"releaseName":"n","target":"content://t","originalName":"a.zip","size":10,"sha256":"x","appendedParts":["p1"],"appendedBytes":5}"""
        )

        RestorePaths.migrateLegacy(context)
        RestorePaths.migrateLegacy(context)

        assertTrue(File(RestorePaths.workDir(context, 8L), RestoreJournal.FILE_NAME).isFile)
    }
}
