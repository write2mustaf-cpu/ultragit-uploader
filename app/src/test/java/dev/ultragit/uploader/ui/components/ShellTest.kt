package dev.ultragit.uploader.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shell is what every screen depends on, so its contract is asserted on the real tree. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShellTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `every destination is reachable from the floating navigation`() {
        var navigated: String? = null
        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                FloatingNav(current = "home", activeUploads = 0) { navigated = it }
            }
        }

        listOf(R.string.nav_files, R.string.nav_uploads, R.string.nav_repos, R.string.nav_settings)
            .forEach { rule.onNodeWithText(context.getString(it)).assertExists() }

        rule.onNodeWithText(context.getString(R.string.nav_repos)).performClick()
        assertEquals("repos", navigated)
    }

    @Test
    fun `the hero reports progress, speed and time left together`() {
        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                HeroTransfer(
                    fraction = 0.42f,
                    headline = "big.zip",
                    speed = "3.2 MiB/s",
                    eta = "2m 10s left",
                    transferred = "4.2 GiB",
                    total = "10 GiB",
                    active = true,
                    sparkline = {}
                )
            }
        }

        // Robolectric measures glyphs as zero-width without native graphics, so these assertions
        // check the semantics tree; the screenshot test covers how the card actually looks.
        rule.onNodeWithText("42%").assertExists()
        rule.onNodeWithText("3.2 MiB/s").assertExists()
        rule.onNodeWithText("2m 10s left").assertExists()
        rule.onNodeWithText("4.2 GiB / 10 GiB").assertExists()
        rule.onNodeWithText("big.zip").assertExists()
    }

    @Test
    fun `an idle hero shows no chart at all`() {
        var chartDrawn = false
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                HeroTransfer(
                    fraction = 0f,
                    headline = "No active transfers",
                    speed = "0 B/s",
                    eta = null,
                    transferred = "0 B",
                    total = "0 B",
                    active = false,
                    sparkline = { chartDrawn = true }
                )
            }
        }

        rule.onNodeWithText("0%").assertExists()
        assertEquals("an idle card must not reserve room for a speed chart", false, chartDrawn)
    }
}
