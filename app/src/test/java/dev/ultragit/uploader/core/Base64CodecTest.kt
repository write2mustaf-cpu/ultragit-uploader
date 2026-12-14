package dev.ultragit.uploader.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

class Base64CodecTest {

    @Test
    fun `encodes the reference vectors`() {
        assertEquals("", Base64Codec.encode(ByteArray(0)))
        assertEquals("Zg==", Base64Codec.encode("f".toByteArray()))
        assertEquals("Zm8=", Base64Codec.encode("fo".toByteArray()))
        assertEquals("Zm9v", Base64Codec.encode("foo".toByteArray()))
        assertEquals("Zm9vYg==", Base64Codec.encode("foob".toByteArray()))
        assertEquals("Zm9vYmE=", Base64Codec.encode("fooba".toByteArray()))
        assertEquals("Zm9vYmFy", Base64Codec.encode("foobar".toByteArray()))
    }

    @Test
    fun `agrees with the JDK for every length up to a kilobyte`() {
        val random = Random(5)
        for (length in 0..1024) {
            val bytes = ByteArray(length).also { random.nextBytes(it) }
            assertEquals("length $length", Base64.getEncoder().encodeToString(bytes), Base64Codec.encode(bytes))
            assertArrayEquals("round trip $length", bytes, Base64Codec.decode(Base64Codec.encode(bytes)))
        }
    }

    @Test
    fun `decodes the wrapped text GitHub returns`() {
        val text = "version https://git-lfs.github.com/spec/v1\noid sha256:abc\nsize 12\n"
        val wrapped = Base64.getMimeEncoder().encodeToString(text.toByteArray())
        assertEquals(text, String(Base64Codec.decode(wrapped)))
    }
}
