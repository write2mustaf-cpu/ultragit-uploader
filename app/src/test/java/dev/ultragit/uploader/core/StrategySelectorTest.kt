package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrategySelectorTest {

    private val mib = 1024L * 1024L

    @Test
    fun `small files go through a normal commit`() {
        val plan = StrategySelector.select(size = 10 * mib)
        assertEquals(UploadStrategy.REPO_COMMIT, plan.strategy)
        assertEquals(StrategyReason.FITS_REPO_LIMIT, plan.reason)
        assertEquals(1, plan.parts.size)
    }

    @Test
    fun `files between the safe payload and the repo limit avoid a giant base64 commit`() {
        val plan = StrategySelector.select(size = 60 * mib)
        assertEquals(UploadStrategy.RELEASE_ASSET, plan.strategy)
        assertEquals(StrategyReason.EXCEEDS_API_PAYLOAD, plan.reason)
        assertEquals(60 * mib, plan.parts.single().size)
    }

    @Test
    fun `an explicit commit request is still honoured inside the repo limit`() {
        val plan = StrategySelector.select(size = 60 * mib, requested = UploadStrategy.REPO_COMMIT)
        assertEquals(UploadStrategy.REPO_COMMIT, plan.strategy)
        assertEquals(StrategyReason.USER_CHOSEN, plan.reason)
    }

    @Test
    fun `files above the repo limit become release assets`() {
        val plan = StrategySelector.select(size = 500 * mib)
        assertEquals(UploadStrategy.RELEASE_ASSET, plan.strategy)
        assertEquals(StrategyReason.EXCEEDS_REPO_LIMIT, plan.reason)
    }

    @Test
    fun `files above the release limit are split`() {
        val size = 6L * 1024 * 1024 * 1024
        val plan = StrategySelector.select(size = size)
        assertEquals(UploadStrategy.CHUNKED_RELEASE, plan.strategy)
        assertTrue(plan.parts.size >= 3)
        assertTrue("parts stay small enough to resume cheaply", plan.parts.all { it.size <= GitHubLimits.DEFAULT_PART_SIZE })
        assertEquals(size, plan.parts.sumOf { it.size })
        assertTrue(plan.parts.all { it.size < GitHubLimits.RELEASE_ASSET_LIMIT })
    }

    @Test
    fun `release tag forces release assets`() {
        val plan = StrategySelector.select(size = 10 * mib, releaseRequested = true)
        assertEquals(UploadStrategy.RELEASE_ASSET, plan.strategy)
        assertEquals(StrategyReason.RELEASE_REQUESTED, plan.reason)
    }

    @Test
    fun `lfs preference is honoured when the object fits`() {
        val plan = StrategySelector.select(size = 300 * mib, preferLfs = true)
        assertEquals(UploadStrategy.LFS, plan.strategy)
        assertEquals(StrategyReason.LFS_PREFERRED, plan.reason)
    }

    @Test
    fun `lfs above its limit falls back to split releases`() {
        val plan = StrategySelector.select(size = 4L * 1024 * 1024 * 1024, preferLfs = true)
        assertEquals(UploadStrategy.CHUNKED_RELEASE, plan.strategy)
        assertEquals(StrategyReason.EXCEEDS_LFS_LIMIT, plan.reason)
    }

    @Test
    fun `manual strategy is respected and clamped`() {
        val plan = StrategySelector.select(
            size = 3L * 1024 * 1024 * 1024,
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 512 * mib
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, plan.strategy)
        assertEquals(StrategyReason.USER_CHOSEN, plan.reason)
        assertTrue(plan.parts.all { it.size <= 512 * mib })
        assertEquals(6, plan.parts.size)
    }

    @Test
    fun `a repository choice that cannot fit the file falls back to releases`() {
        val tooBig = 3L * 1024 * 1024 * 1024
        val commit = StrategySelector.select(tooBig, UploadStrategy.REPO_COMMIT)
        assertEquals(UploadStrategy.CHUNKED_RELEASE, commit.strategy)
        assertEquals(StrategyReason.EXCEEDS_REPO_LIMIT, commit.reason)
        assertEquals("the plan still covers every byte", tooBig, commit.parts.sumOf { it.size })

        val tree = StrategySelector.select(tooBig, UploadStrategy.REPO_TREE)
        assertEquals(UploadStrategy.CHUNKED_RELEASE, tree.strategy)
        assertEquals(StrategyReason.EXCEEDS_REPO_LIMIT, tree.reason)

        val fits = StrategySelector.select(60 * mib, UploadStrategy.REPO_COMMIT)
        assertEquals(UploadStrategy.REPO_COMMIT, fits.strategy)
        assertEquals(StrategyReason.USER_CHOSEN, fits.reason)
    }

    @Test
    fun `manual part size splits files that fit in a single asset`() {
        val plan = StrategySelector.select(
            size = 12 * mib,
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 8 * mib
        )
        assertEquals(UploadStrategy.CHUNKED_RELEASE, plan.strategy)
        assertEquals(2, plan.parts.size)
        assertEquals(12 * mib, plan.parts.sumOf { it.size })
    }

    @Test
    fun `tiny manual part size is clamped to the minimum`() {
        val plan = StrategySelector.select(
            size = 100 * mib,
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 1
        )
        assertTrue(plan.chunkSize >= GitHubLimits.MIN_PART_SIZE)
    }

    @Test
    fun `oversized manual part size never exceeds the safe limit`() {
        val plan = StrategySelector.select(
            size = 10L * 1024 * 1024 * 1024,
            requested = UploadStrategy.CHUNKED_RELEASE,
            manualPartSize = 5L * 1024 * 1024 * 1024
        )
        assertTrue(plan.chunkSize <= GitHubLimits.SAFE_PART_LIMIT)
    }

    @Test
    fun `a zip archive is unpacked when the setting is on`() {
        val plan = StrategySelector.select(
            size = 4L * 1024 * 1024,
            fileName = "bundle.zip",
            unpackArchives = true
        )

        assertEquals(UploadStrategy.REPO_TREE, plan.strategy)
        assertEquals(StrategyReason.EXTRACTED_ARCHIVE, plan.reason)
    }

    @Test
    fun `apk counts as a zip archive`() {
        val plan = StrategySelector.select(size = 20L * 1024 * 1024, fileName = "app.APK", unpackArchives = true)

        assertEquals(UploadStrategy.REPO_TREE, plan.strategy)
    }

    @Test
    fun `an archive past the unpacking budget is stored as one file`() {
        val plan = StrategySelector.select(
            size = ArchiveLimits.MAX_TOTAL_BYTES + 1,
            fileName = "huge.zip",
            unpackArchives = true
        )

        assertTrue(plan.strategy != UploadStrategy.REPO_TREE)
    }

    @Test
    fun `unpacking is off when the setting is off`() {
        val plan = StrategySelector.select(size = 4L * 1024 * 1024, fileName = "bundle.zip", unpackArchives = false)

        assertEquals(UploadStrategy.REPO_COMMIT, plan.strategy)
    }

    @Test
    fun `a non archive file is never unpacked`() {
        val plan = StrategySelector.select(size = 4L * 1024 * 1024, fileName = "photo.jpg", unpackArchives = true)

        assertEquals(UploadStrategy.REPO_COMMIT, plan.strategy)
    }
}
