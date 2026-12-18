package dev.ultragit.uploader.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The wording the user actually reads when an upload fails. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun inArabic(block: (Context) -> Unit) {
        val config = android.content.res.Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        block(context.createConfigurationContext(config))
    }

    @Test
    fun `a token scope failure explains both token types`() {
        val text = messageText(context, "TOKEN_SCOPE|Resource not accessible by personal access token")
        assertTrue(text, text.contains("Contents: Read and write"))
        assertTrue("github's own sentence is kept", text.contains("Resource not accessible"))
    }

    @Test
    fun `a bare code is translated without a trailing separator`() {
        val text = messageText(context, "NOT_FOUND")
        assertTrue(text.isNotBlank())
        assertFalse(text, text.endsWith("·"))
    }

    @Test
    fun `a rejection shows the api reason`() {
        val text = messageText(context, "REJECTED|Validation Failed")
        assertTrue(text, text.contains("Validation Failed"))
    }

    @Test
    fun `a folder delete and a move are worded, not shown as raw codes`() {
        val deleted = messageText(context, "FOLDER_DELETED:12")
        assertTrue(deleted, deleted.contains("12"))
        assertFalse("the code must not leak into the banner", deleted.contains("FOLDER_DELETED"))

        val moved = messageText(context, "RENAMED:app-release.apk:archive/app-release.apk")
        assertTrue(moved, moved.contains("archive/app-release.apk"))
        assertFalse(moved, moved.contains("RENAMED"))
    }

    @Test
    fun `arabic wording is used when the locale is arabic`() {
        inArabic { localized ->
            val text = messageText(localized, "TOKEN_SCOPE|Resource not accessible by personal access token")
            assertTrue(text, text.contains("Contents: Read and write"))
            assertTrue("must not fall back to the English sentence", !text.startsWith("The token is valid"))
        }
    }

    @Test
    fun `unknown codes are shown as they are instead of disappearing`() {
        assertTrue(messageText(context, "HTTP 418").contains("418"))
    }
}
