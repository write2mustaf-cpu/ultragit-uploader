package dev.ultragit.uploader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.testutil.capture
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream

/**
 * The share result as the user sees it: the file already selected, its plan previewed, ready for a
 * repository. Opt-in like the other captures: `ULTRAGIT_SCREENSHOTS=1`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareScreenshotTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `capture a shared file on the files screen`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val uri = Uri.parse("content://com.example.files/document/android-14-x86_64.zip")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(ByteArray(4096)))

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            rule.waitUntil(timeoutMillis = 20_000) {
                rule.onAllNodesWithText("android-14-x86_64.zip", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            rule.waitForIdle()
            scenario.onActivity { activity -> capture(activity, "22-shared-file") }
        }
    }
}
