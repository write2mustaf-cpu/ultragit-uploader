package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveExtractorTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun zip(entries: List<Pair<String, ByteArray>>, rawNames: List<String> = emptyList()): File {
        val file = temp.newFile("archive.zip")
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
            for (name in rawNames) {
                out.putNextEntry(ZipEntry(name))
                out.write(byteArrayOf(1, 2, 3))
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `extracts entries with nested paths and exact bytes`() {
        val payload = ByteArray(300_000) { (it % 251).toByte() }
        val archive = zip(
            listOf(
                "src/main.kt" to "fun main() = println(\"hi\")".toByteArray(),
                "assets/logo.bin" to payload,
                "empty.txt" to ByteArray(0)
            )
        )
        val dir = temp.newFolder("out")

        val entries = archive.inputStream().use { ArchiveExtractor.extract(it, dir) }

        assertEquals(listOf("assets/logo.bin", "empty.txt", "src/main.kt"), entries.map { it.path }.sorted())
        val logo = File(dir, "assets/logo.bin")
        assertEquals(payload.size.toLong(), logo.length())
        assertTrue("payload must round-trip", payload.contentEquals(logo.readBytes()))
        assertEquals(0L, File(dir, "empty.txt").length())
    }

    @Test
    fun `rejects entries that escape the target directory`() {
        val archive = zip(emptyList(), rawNames = listOf("../evil.sh"))

        val error = runCatching {
            archive.inputStream().use { ArchiveExtractor.extract(it, temp.newFolder("out")) }
        }.exceptionOrNull()

        assertTrue("zip-slip must be refused", error is IOException)
        assertTrue(error!!.message!!.contains("not safe"))
    }

    @Test
    fun `refuses an archive that expands past the byte budget`() {
        val archive = zip(listOf("big.bin" to ByteArray(2 * 1024 * 1024)))

        val error = runCatching {
            archive.inputStream().use {
                ArchiveExtractor.extract(it, temp.newFolder("out"), maxEntryBytes = 1024 * 1024)
            }
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("larger than"))
    }

    @Test
    fun `refuses more entries than the limit`() {
        val archive = zip((1..5).map { "f$it.txt" to byteArrayOf(1) })

        val error = runCatching {
            archive.inputStream().use { ArchiveExtractor.extract(it, temp.newFolder("out"), maxEntries = 3) }
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("more than 3 files"))
    }

    @Test
    fun `an empty archive is an error rather than an empty commit`() {
        val archive = zip(emptyList())

        val error = runCatching {
            archive.inputStream().use { ArchiveExtractor.extract(it, temp.newFolder("out")) }
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error!!.message!!.contains("no files"))
    }

    @Test
    fun `sanitize normalises safe paths and rejects the rest`() {
        assertEquals("a/b/c.txt", ArchiveExtractor.sanitize("./a//b/c.txt"))
        assertEquals("a/b.txt", ArchiveExtractor.sanitize("a\\b.txt"))
        assertNull(ArchiveExtractor.sanitize("../a.txt"))
        assertNull(ArchiveExtractor.sanitize("/etc/passwd"))
        assertNull(ArchiveExtractor.sanitize("C:/windows/system32"))
        assertNull(ArchiveExtractor.sanitize("  "))
    }
}
