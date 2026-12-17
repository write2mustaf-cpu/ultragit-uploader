package dev.ultragit.uploader.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * A share grants read access for as long as the receiving activity lives. An upload outlives that,
 * so the important question is not "did we get a stream" but "does the file still open after the
 * grant is gone".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareAdoptTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val resolver = SourceResolver(context)
    private val uri = Uri.parse("content://com.example.files/document/archive")

    private val bytes = ByteArray(64 * 1024) { (it % 251).toByte() }

    /** Stands in for a provider that has taken its grant back: every read now fails. */
    private class DeadProvider : InputStream() {
        override fun read(): Int = throw IOException("Permission Denial: no grant for this uri")
    }

    @Test
    fun `the shared bytes are still readable after the grant is revoked`() {
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))

        val adopted = resolver.adopt(uri) { false }
        assertTrue("the share was not adopted", adopted != null)

        shadowOf(context.contentResolver).registerInputStream(uri, DeadProvider())

        val read = resolver.openSource(Uri.parse(adopted!!.uri), adopted.size).use { source ->
            source.openStream(0, source.size).use { it.readBytes() }
        }
        assertArrayEquals(bytes, read)
        assertEquals(bytes.size.toLong(), adopted.size)
    }

    @Test
    fun `the shared name and size survive adoption`() {
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))

        val adopted = resolver.adopt(uri) { false }!!

        // Without OpenableColumns the provider name falls back to the last path segment; either way
        // the plan must not be built from a blank name.
        assertTrue(adopted.displayName.isNotBlank())
        assertEquals(bytes.size.toLong(), adopted.size)
    }

    @Test
    fun `a share that cannot be read is refused instead of becoming a zero byte file`() {
        val missing = Uri.parse("content://com.example.files/document/gone")

        val result = runCatching { resolver.adopt(missing) { false } }

        assertTrue("a dead share must raise, not return an empty file", result.isFailure)
    }
}
