package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReassemblerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun part(name: String, bytes: ByteArray) =
        ManifestPart(index = 0, name = name, size = bytes.size.toLong(), sha256 = Hashing.sha256(bytes)) to
            folder.newFile(name).apply { writeBytes(bytes) }

    @Test
    fun `parts are concatenated in order and hashed as one file`() {
        val whole = ByteArray(300_000) { (it * 7 % 251).toByte() }
        val pieces = listOf(
            whole.copyOfRange(0, 120_000),
            whole.copyOfRange(120_000, 200_000),
            whole.copyOfRange(200_000, 300_000)
        )
        val parts = pieces.mapIndexed { index, bytes -> part("p$index", bytes) }
        val output = folder.newFile("out.bin")

        val result = Reassembler.reassemble(parts, output, Hashing.sha256(whole))

        assertTrue("sha mismatch", result.verified)
        assertEquals(whole.size.toLong(), result.outputSize)
        assertTrue(output.readBytes().contentEquals(whole))
    }

    @Test
    fun `a consumed part is released so a restore never needs two copies`() {
        val whole = ByteArray(90_000) { it.toByte() }
        val parts = listOf(
            part("a", whole.copyOfRange(0, 30_000)),
            part("b", whole.copyOfRange(30_000, 60_000)),
            part("c", whole.copyOfRange(60_000, 90_000))
        )
        val output = folder.newFile("out.bin")
        val released = mutableListOf<String>()

        val result = Reassembler.reassemble(
            parts,
            output,
            Hashing.sha256(whole),
            onPartConsumed = { file ->
                released += file.name
                file.delete()
            }
        )

        assertTrue(result.verified)
        assertEquals(listOf("a", "b", "c"), released)
        assertTrue("parts must be gone", parts.none { it.second.exists() })
        assertTrue(output.readBytes().contentEquals(whole))
    }

    @Test
    fun `a part whose size does not match the manifest is rejected`() {
        val (spec, file) = part("short", ByteArray(10))
        val output = folder.newFile("out.bin")

        val failure = runCatching {
            Reassembler.reassemble(listOf(spec.copy(size = 11) to file), output)
        }

        assertTrue(failure.isFailure)
        assertTrue(failure.exceptionOrNull()!!.message!!.contains("expected 11"))
    }

    @Test
    fun `a wrong digest is reported instead of silently accepted`() {
        val (spec, file) = part("only", ByteArray(1024) { 1 })
        val output = folder.newFile("out.bin")

        val result = Reassembler.reassemble(listOf(spec to file), output, "0".repeat(64))

        assertFalse(result.verified)
    }

    @Test
    fun `the space estimate covers every part plus the reassembled file`() {
        val size = 50L * 1024 * 1024 * 1024
        val largest = 1024L * 1024 * 1024

        assertEquals(size + largest + RestoreSpace.MARGIN, RestoreSpace.required(size, largest))
        assertTrue(RestoreSpace.enough(size, largest, RestoreSpace.required(size, largest)))
        assertFalse(RestoreSpace.enough(size, largest, RestoreSpace.required(size, largest) - 1))
    }
}
