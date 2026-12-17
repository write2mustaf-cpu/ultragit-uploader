package dev.ultragit.uploader.data

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The share sheet is the way most files reach this app, so its parsing is not allowed to be fussy. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareIntakeTest {

    private val zip = Uri.parse("content://com.example.files/document/zip-1")
    private val apk = Uri.parse("content://com.example.files/document/apk-2")

    @Test
    fun `a single shared stream is read`() {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, zip)

        assertEquals(listOf(zip), ShareIntake.uris(intent))
    }

    @Test
    fun `a multi share keeps its order and drops the duplicate`() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(zip, apk, zip))

        assertEquals(listOf(zip, apk), ShareIntake.uris(intent))
    }

    @Test
    fun `a sender that only fills the clip data is still read`() {
        val clip = ClipData.newRawUri("files", zip).apply { addItem(ClipData.Item(apk)) }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").apply { clipData = clip }

        assertEquals(listOf(zip, apk), ShareIntake.uris(intent))
    }

    @Test
    fun `the launcher intent carries no files`() {
        assertEquals(emptyList<Uri>(), ShareIntake.uris(Intent(Intent.ACTION_MAIN)))
        assertEquals(emptyList<Uri>(), ShareIntake.uris(null))
    }

    @Test
    fun `a web link shared as text is not a file`() {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("https://example.com/archive.zip"))

        assertEquals(emptyList<Uri>(), ShareIntake.uris(intent))
    }

    @Test
    fun `a local file uri is accepted`() {
        val file = Uri.fromFile(java.io.File("/sdcard/Download/archive.zip"))
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, file)

        assertEquals(listOf(file), ShareIntake.uris(intent))
    }
}
