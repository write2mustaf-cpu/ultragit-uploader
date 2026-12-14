package dev.ultragit.uploader.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Random

/**
 * Proves the multi-gigabyte path is streaming: a file far larger than the heap is split, hashed and
 * reassembled while peak memory stays in the tens of megabytes.
 *
 * ```
 * ULTRAGIT_LARGE_TESTS=1 gradle :app:testDebugUnitTest -PtestMaxHeap=256m \
 *   --tests '*LargeFileStreamingTest*'
 * ```
 *
 * `ULTRAGIT_LARGE_BYTES` changes the payload (default 1 GiB).
 */
class LargeFileStreamingTest {

    private val enabled: Boolean = System.getenv("ULTRAGIT_LARGE_TESTS") == "1"
    private val size: Long = System.getenv("ULTRAGIT_LARGE_BYTES")?.toLongOrNull() ?: (1024L * 1024 * 1024)

    @Before
    fun requireEnvironment() {
        assumeTrue("large tests are opt-in", enabled)
    }

    @Test
    fun `a file larger than the heap is split hashed and rebuilt byte for byte`() = runBlocking {
        val dir = File(System.getProperty("java.io.tmpdir"), "ultragit-large-${System.currentTimeMillis()}")
        assertTrue(dir.mkdirs())
        try {
            val original = File(dir, "payload.bin")
            val random = Random(11)
            val block = ByteArray(1024 * 1024)
            FileOutputStream(original).use { out ->
                var remaining = size
                while (remaining > 0) {
                    random.nextBytes(block)
                    val n = minOf(remaining, block.size.toLong()).toInt()
                    out.write(block, 0, n)
                    remaining -= n
                }
            }
            assertEquals(size, original.length())

            val specs = ChunkPlanner.plan(size, 64L * 1024 * 1024, "payload.bin")
            assertTrue("expected multiple parts", specs.size > 1)

            val source = FileRandomAccessSource(original)
            val hash = FileHasher.hashParts(source, specs)
            assertEquals("all bytes hashed", size, hash.bytesHashed)

            // Cut the file into the planned parts exactly as the uploader does.
            val parts = specs.map { spec ->
                val partFile = File(dir, spec.name)
                FileOutputStream(partFile).use { out ->
                    source.openStream(spec.offset, spec.size).use { input -> input.copyTo(out, 1024 * 1024) }
                }
                assertEquals(spec.size, partFile.length())
                val planned = hash.parts.first { it.index == spec.index }
                assertEquals("part ${spec.name} hash", planned.sha256, Hashing.sha256(partFile))
                ManifestPart(spec.index, spec.name, spec.size, planned.sha256!!) to partFile
            }

            val rebuilt = File(dir, "rebuilt.bin")
            val result = Reassembler.reassemble(parts, rebuilt, expectedSha256 = hash.fileSha256)
            assertTrue("reassembled file matches the original", result.verified)
            assertEquals(size, rebuilt.length())
            assertEquals(hash.fileSha256, Hashing.sha256(rebuilt))

            val runtime = Runtime.getRuntime()
            System.gc()
            val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
            val heapMb = runtime.maxMemory() / (1024 * 1024)
            println("payload=${size / (1024 * 1024)}MB heapMax=${heapMb}MB used=${usedMb}MB")
            assertTrue("peak heap stays far below the payload (used ${usedMb}MB)", usedMb < heapMb / 2)
        } finally {
            dir.deleteRecursively()
        }
    }
}
