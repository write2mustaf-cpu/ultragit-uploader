package dev.ultragit.uploader

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Renders the real Compose tree of the launcher activity and walks every destination. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `dashboard renders the wordmark, its heading and the primary actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()

        listOf(
            "UltraGit",
            context.getString(R.string.dash_title),
            context.getString(R.string.dash_quick),
            context.getString(R.string.pick_files)
        ).forEach { text ->
            val found = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
            assertTrue("\"$text\" did not render", found >= 1)
        }
    }

    @Test
    fun `every tab opens a destination that draws its heading`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val destinations = listOf(
            R.string.nav_files to R.string.files_title,
            R.string.nav_uploads to R.string.uploads_title,
            R.string.nav_repos to R.string.repos_title,
            R.string.nav_settings to R.string.settings_title
        )

        destinations.forEach { (tab, heading) ->
            rule.onNodeWithText(context.getString(tab))
                .performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()

            val title = context.getString(heading)
            val matches = rule.onAllNodesWithText(title).fetchSemanticsNodes().size
            assertTrue("$title did not render (found $matches nodes)", matches >= 1)
        }
    }
}
