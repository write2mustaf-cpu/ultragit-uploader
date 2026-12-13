package dev.ultragit.uploader

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders the real Compose tree of the launcher activity and checks visible text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `dashboard renders the app name, tagline and primary actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()

        rule.onNodeWithText(context.getString(R.string.app_name), substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.app_tagline), substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.pick_files), substring = true)
            .assertIsDisplayed()
    }
}
