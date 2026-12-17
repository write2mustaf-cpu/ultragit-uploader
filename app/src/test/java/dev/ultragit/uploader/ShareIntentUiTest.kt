package dev.ultragit.uploader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/**
 * The share path, driven the way the system drives it: a real `ACTION_SEND` intent into the real
 * activity, the real content resolver serving the bytes, and the file ending up on the Files screen
 * where the user picks a repository.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShareIntentUiTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a file shared into the app is selected and shown`() {
        val uri = Uri.parse("content://com.example.files/document/report.zip")
        val bytes = ByteArray(128 * 1024) { (it % 97).toByte() }
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            rule.waitUntil(timeoutMillis = 20_000) {
                rule.onAllNodesWithText("report.zip", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "the shared file never reached the Files screen",
                rule.onAllNodesWithText("report.zip", substring = true).fetchSemanticsNodes().isNotEmpty()
            )
        }
    }

    @Test
    fun `a plain launch selects nothing`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitForIdle()
            assertTrue(
                "the launcher intent must not invent a selection",
                rule.onAllNodesWithText("report.zip", substring = true).fetchSemanticsNodes().isEmpty()
            )
        }
    }
}
