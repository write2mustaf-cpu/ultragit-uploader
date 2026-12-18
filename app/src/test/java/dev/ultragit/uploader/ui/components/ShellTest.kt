package dev.ultragit.uploader.ui.components

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ui.theme.Sizes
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
                AppNavigationBar(current = "home", activeUploads = 0) { navigated = it }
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

    @Test
    fun `the header carries the brand, the tagline and the account but no second settings button`() {
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                AppTopBar(connected = true, login = "octocat", onAccount = {})
            }
        }

        rule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.app_short)).assertIsDisplayed()
        rule.onNodeWithText("octocat").assertIsDisplayed()
        // Settings is reachable from the bottom navigation only; a copy in the header was the
        // duplicate the design review flagged.
        rule.onNodeWithContentDescription(context.getString(R.string.nav_settings)).assertDoesNotExist()
    }

    @Test
    fun `the account pill is a full touch target and signs in when disconnected`() {
        var tapped = 0
        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                AppTopBar(connected = false, login = null, onAccount = { tapped++ })
            }
        }

        val chip = rule.onNodeWithTag("account-chip").getUnclippedBoundsInRoot()
        assertEquals(true, chip.bottom - chip.top >= Sizes.touch)
        rule.onNodeWithText(context.getString(R.string.connect_github)).performClick()
        assertEquals(1, tapped)
    }

    @Test
    fun `a very large font drops the navigation labels but keeps them readable to a screen reader`() {
        val density = rule.density
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                UltraGitTheme(darkTheme = true) {
                    AppNavigationBar(current = "home", activeUploads = 0) {}
                }
            }
        }

        rule.onNodeWithText(context.getString(R.string.nav_repos)).assertDoesNotExist()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_repos)).assertIsDisplayed()
        val nav = rule.onNodeWithTag("bottom-nav").getUnclippedBoundsInRoot()
        assertEquals(true, nav.bottom - nav.top >= Sizes.touch)
    }

    @Test
    fun `the api meter states what the number counts and draws the proportion`() {
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                MeterCard(
                    title = "GitHub API requests left",
                    value = "4962 / 5000",
                    fraction = 4962f / 5000f,
                    caption = "Refills at 14:20",
                    tint = dev.ultragit.uploader.ui.theme.Emerald,
                    icon = Icons.Filled.Speed
                )
            }
        }

        rule.onNodeWithText("GitHub API requests left").assertIsDisplayed()
        rule.onNodeWithText("4962 / 5000").assertIsDisplayed()
        rule.onNodeWithText("Refills at 14:20").assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasProgressBarRangeInfo(
            androidx.compose.ui.semantics.ProgressBarRangeInfo(4962f / 5000f, 0f..1f, 0)
        )).assertExists()
    }

    @Test
    fun `the four dashboard tiles keep one height so the numbers line up`() {
        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .width(360.dp)
                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                ) {
                    StatTile(
                        label = "Files uploaded",
                        value = "12",
                        icon = Icons.Filled.CheckCircle,
                        tint = dev.ultragit.uploader.ui.theme.Emerald,
                        modifier = androidx.compose.ui.Modifier.weight(1f).fillMaxHeight()
                    )
                    StatTile(
                        label = "A much longer label that wraps",
                        value = "1.4 GiB",
                        icon = Icons.Filled.DataUsage,
                        tint = dev.ultragit.uploader.ui.theme.Teal,
                        modifier = androidx.compose.ui.Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }

        val short = rule.onNodeWithText("Files uploaded").getUnclippedBoundsInRoot()
        val long = rule.onNodeWithText("A much longer label that wraps").getUnclippedBoundsInRoot()
        assertEquals(true, short.top == long.top && short.bottom == long.bottom)
    }
}
