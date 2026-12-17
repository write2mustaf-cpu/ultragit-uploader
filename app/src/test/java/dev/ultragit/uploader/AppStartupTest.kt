package dev.ultragit.uploader

import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.data.db.UploadTaskEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Boots the real [UltraGitApp] on the JVM: verifies that the container builds, Room opens with the
 * current schema and settings round-trip through DataStore. This is the closest thing to "does the
 * app start" that can run without a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStartupTest {

    @Test
    fun `container opens the database and round-trips a task with parts`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        val container = app.container
        val dao = container.database.uploadDao()
        val now = System.currentTimeMillis()

        dao.upsert(
            UploadTaskEntity(
                id = "task-1",
                createdAt = now,
                updatedAt = now,
                fileName = "archive.zip",
                sourceUri = "content://test/archive.zip",
                fileSize = 3L * 1024 * 1024 * 1024,
                mimeType = "application/zip",
                strategy = "CHUNKED_RELEASE",
                strategyReason = "EXCEEDS_REPO_LIMIT",
                owner = "owner",
                repo = "repo",
                branch = "main",
                releaseTag = "ultragit-test",
                remotePath = "",
                partSize = 1024L * 1024 * 1024,
                totalParts = 3,
                // PAUSED on purpose: the live container kicks the queue at startup, so a QUEUED row
                // would be picked up and failed before this test could read it back.
                status = "PAUSED"
            )
        )

        val stored = dao.task("task-1")
        assertNotNull(stored)
        assertEquals(3L * 1024 * 1024 * 1024, stored!!.fileSize)
        assertEquals(0, dao.activeCount())
        assertNull(dao.nextQueued())
        assertEquals(listOf("task-1"), dao.observeTasks().first().map { it.id })
    }

    @Test
    fun `settings survive a write and reach the limiter`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        val settings = app.container.settings

        settings.update { it.copy(maxRetries = 3, parallelParts = 4, speedLimitKBps = 512) }
        val stored = settings.state.first { it.maxRetries == 3 }

        assertEquals(4, stored.parallelParts)
        assertEquals(512, stored.speedLimitKBps)
        assertEquals(512L * 1024L, stored.speedLimitBytesPerSecond)
    }

    @Test
    fun `app label and locales are packaged`() {
        val app = ApplicationProvider.getApplicationContext<UltraGitApp>()
        assertEquals("UltraGit Uploader", app.getString(R.string.app_name))
        assertTrue(app.getString(R.string.notif_progress).contains("%1\$d"))
    }
}
