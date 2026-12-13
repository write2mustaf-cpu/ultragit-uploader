package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkPlannerTest {

    @Test
    fun `small file is a single part`() {
        val parts = ChunkPlanner.plan(size = 1024, chunkSize = 90L * 1024 * 1024, baseName = "a.zip")
        assertEquals(1, parts.size)
        assertEquals(0L, parts[0].offset)
        assertEquals(1024L, parts[0].size)
        assertEquals("a.zip", parts[0].name)
    }

    @Test
    fun `parts cover the file exactly`() {
        val size = 5L * 1024 * 1024 * 1024 + 12345
        val chunk = 1L * 1024 * 1024 * 1024
        val parts = ChunkPlanner.plan(size, chunk, "big.iso")
        assertEquals(6, parts.size)
        assertEquals(0L, parts.first().offset)
        assertEquals(size, parts.last().offset + parts.last().size)
        assertTrue(parts.zipWithNext().all { (a, b) -> a.offset + a.size == b.offset })
        assertTrue(parts.all { it.size <= chunk })
        assertEquals("big.iso.part001", parts[0].name)
        assertEquals("big.iso.part006", parts[5].name)
    }

    @Test
    fun `part count matches plan`() {
        assertEquals(0, ChunkPlanner.partCount(0, 100))
        assertEquals(1, ChunkPlanner.partCount(100, 100))
        assertEquals(2, ChunkPlanner.partCount(101, 100))
        assertEquals(3, ChunkPlanner.partCount(201, 100))
    }

    @Test
    fun `auto chunk size stays inside platform limits`() {
        val chunk = ChunkPlanner.autoChunkSize(50L * 1024 * 1024 * 1024)
        assertTrue(chunk in GitHubLimits.MIN_PART_SIZE..GitHubLimits.SAFE_PART_LIMIT)
        assertTrue(chunk < GitHubLimits.RELEASE_ASSET_LIMIT)
    }
}
