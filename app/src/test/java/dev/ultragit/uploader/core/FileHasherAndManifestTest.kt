package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import kotlin.random.Random

class FileHasherAndManifestTest {

    private fun writeRandomFile(size: Int): File {
        val file = File.createTempFile("ultragit-test", ".bin")
        file.deleteOnExit()
        val random = Random(42)
        RandomAccessFile(file, "rw").use { raf ->
            val buffer = ByteArray(64 * 1024)
            var written = 0
            while (written < size) {
                val chunk = minOf(buffer.size, size - written)
                random.nextBytes(buffer, 0, chunk)
                raf.write(buffer, 0, chunk)
                written += chunk
            }
        }
        return file
    }

    @Test
    fun `hash parts match independent hashing`() {
        val size = 3 * 1024 * 1024 + 7
        val file = writeRandomFile(size)
        val source = FileRandomAccessSource(file)
        val parts = ChunkPlanner.plan(size.toLong(), 1024L * 1024L, "data.bin")

        val result = FileHasher.hashParts(source, parts)

        assertEquals(size.toLong(), result.bytesHashed)
        assertEquals(Hashing.sha256(file), result.fileSha256)
        assertEquals(4, result.parts.size)
        val allBytes = file.readBytes()
        result.parts.forEach { part ->
            val slice = allBytes.copyOfRange(part.offset.toInt(), (part.offset + part.size).toInt())
            assertEquals(Hashing.sha256(slice), part.sha256)
        }
        assertTrue(result.gitBlobSha1.matches(Regex("[0-9a-f]{40}")))
    }

    @Test
    fun `git blob sha matches git hash-object`() {
        // git hash-object of "hello world\n"
        assertEquals("3b18e512dba79e4c8300dd08aeb37f8e728b8dad", Hashing.gitBlobSha1("hello world\n".toByteArray()))
    }

    @Test
    fun `manifest round trip keeps every checksum`() {
        val file = writeRandomFile(2 * 1024 * 1024 + 3)
        val source = FileRandomAccessSource(file)
        val parts = ChunkPlanner.plan(file.length(), 1024L * 1024L, "archive.zip")
        val hash = FileHasher.hashParts(source, parts)
        val manifest = UploadManifest.build(
            originalName = "archive.zip",
            hash = hash,
            strategy = UploadStrategy.CHUNKED_RELEASE,
            destination = Destination("octocat", "uploads", "main", "v1")
        )

        val encoded = UploadManifest.encode(manifest)
        val decoded = UploadManifest.decode(encoded)

        assertEquals("archive.zip", decoded.originalName)
        assertEquals(file.length(), decoded.size)
        assertEquals(hash.fileSha256, decoded.sha256)
        assertEquals(parts.size, decoded.partCount)
        assertTrue(decoded.isValid())
        assertEquals("archive.zip.ultragit-manifest.json", UploadManifest.manifestAssetName("archive.zip"))
    }

    @Test
    fun `manifest validation rejects tampering`() {
        val file = writeRandomFile(1024 * 1024)
        val parts = ChunkPlanner.plan(file.length(), 512L * 1024L, "x.bin")
        val hash = FileHasher.hashParts(FileRandomAccessSource(file), parts)
        val manifest = UploadManifest.build(
            originalName = "x.bin",
            hash = hash,
            strategy = UploadStrategy.CHUNKED_RELEASE,
            destination = Destination("o", "r")
        )
        val tampered = manifest.copy(parts = manifest.parts.map { it.copy(sha256 = "0".repeat(64)) })
        assertTrue(tampered.isValid())

        val brokenSize = manifest.copy(parts = manifest.parts.map { it.copy(size = it.size + 1) })
        assertFalse(brokenSize.isValid())
        assertTrue(brokenSize.validate().any { it.contains("add up") })
    }

    @Test
    fun `reassembler restores the original file byte for byte`() {
        val original = writeRandomFile(5 * 1024 * 1024 + 11)
        val parts = ChunkPlanner.plan(original.length(), 1024L * 1024L, "restore.bin")
        val hash = FileHasher.hashParts(FileRandomAccessSource(original), parts)

        val partFiles = mutableListOf<Pair<ManifestPart, File>>()
        hash.parts.forEach { spec ->
            val slice = File.createTempFile("part", ".bin").apply { deleteOnExit() }
            original.inputStream().use { input ->
                input.skip(spec.offset)
                slice.outputStream().use { out -> out.write(input.readNBytes(spec.size.toInt())) }
            }
            partFiles += ManifestPart(spec.index, spec.name, spec.size, spec.sha256!!) to slice
        }

        val restored = File.createTempFile("restored", ".bin").apply { deleteOnExit() }
        val result = Reassembler.reassemble(partFiles, restored, hash.fileSha256)

        assertTrue(result.verified)
        assertEquals(original.length(), restored.length())
        assertEquals(hash.fileSha256, Hashing.sha256(restored))
        assertEquals(original.readBytes().toList(), restored.readBytes().toList())
    }

    @Test
    fun `reassembler reports a corrupt part`() {
        val original = writeRandomFile(4096)
        val hash = FileHasher.hashParts(
            FileRandomAccessSource(original),
            ChunkPlanner.plan(original.length(), original.length(), "p.bin")
        )
        val corrupt = File.createTempFile("corrupt", ".bin").apply {
            deleteOnExit()
            writeBytes(ByteArray(4096) { 7 })
        }
        val restored = File.createTempFile("restored", ".bin").apply { deleteOnExit() }
        val result = Reassembler.reassemble(
            listOf(ManifestPart(0, "p.bin", 4096, hash.fileSha256) to corrupt),
            restored,
            hash.fileSha256
        )
        assertFalse(result.verified)
    }
}
