package dev.ultragit.uploader.upload

import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.UploadStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskFactoryTest {

    private val destination = Destination(owner = "octo", repo = "archive", branch = "main")
    private val now = 1_700_000_000_000L

    private fun zip(size: Long) = SourceFile(
        uri = "content://downloads/archive.zip",
        displayName = "archive.zip",
        size = size,
        mimeType = "application/zip"
    )

    @Test
    fun `a zip whose size the provider hides is queued instead of dropped`() {
        val planned = TaskFactory.create(
            file = zip(-1L),
            destination = destination,
            requested = UploadStrategy.AUTO,
            manualPartSize = null,
            preferLfs = false,
            commitMessage = null,
            now = now
        )

        assertEquals(TaskStatus.QUEUED.name, planned.task.status)
        assertEquals(UploadStrategy.AUTO.name, planned.task.strategy)
        assertEquals("SIZE_UNKNOWN", planned.task.strategyReason)
        assertEquals(0L, planned.task.fileSize)
        assertEquals(0, planned.task.totalParts)
        assertTrue("parts are planned after the first read", planned.parts.isEmpty())
        assertNull(planned.task.releaseTag)
    }

    @Test
    fun `a hidden-size zip keeps an explicit release destination`() {
        val release = destination.copy(releaseTag = "v1")
        val planned = TaskFactory.create(
            file = zip(0L),
            destination = release,
            requested = UploadStrategy.RELEASE_ASSET,
            manualPartSize = null,
            preferLfs = false,
            commitMessage = null,
            now = now
        )

        assertEquals(UploadStrategy.RELEASE_ASSET.name, planned.task.strategy)
        assertEquals("v1", planned.task.releaseTag)
    }

    @Test
    fun `a small zip commits straight to the repository`() {
        val planned = TaskFactory.create(
            file = zip(5L * 1024 * 1024),
            destination = destination,
            requested = UploadStrategy.AUTO,
            manualPartSize = null,
            preferLfs = false,
            commitMessage = "add archive",
            now = now
        )

        assertEquals(UploadStrategy.REPO_COMMIT.name, planned.task.strategy)
        assertEquals(5L * 1024 * 1024, planned.task.fileSize)
        assertEquals(1, planned.task.totalParts)
        assertEquals(1, planned.parts.size)
        assertEquals("archive.zip", planned.task.remotePath)
        assertEquals("add archive", planned.task.commitMessage)
        assertNull(planned.task.releaseTag)
    }

    @Test
    fun `a multi-gigabyte zip is split into release parts with a tag`() {
        val size = 6L * 1024 * 1024 * 1024
        val planned = TaskFactory.create(
            file = zip(size),
            destination = destination,
            requested = UploadStrategy.AUTO,
            manualPartSize = null,
            preferLfs = false,
            commitMessage = null,
            now = now
        )

        assertEquals(UploadStrategy.CHUNKED_RELEASE.name, planned.task.strategy)
        assertTrue(planned.task.totalParts > 1)
        assertEquals(planned.task.totalParts, planned.parts.size)
        assertEquals(size, planned.parts.sumOf { it.size })
        assertNotNull(planned.task.releaseTag)
        assertEquals(planned.task.id, planned.parts.first().taskId)
    }
}
