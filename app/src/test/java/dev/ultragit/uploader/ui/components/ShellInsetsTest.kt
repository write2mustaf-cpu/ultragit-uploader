package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Edge-to-edge is only correct if the shell pays the system bars back. The bars take the inset as a
 * parameter (defaults are the status and navigation bars), so the arithmetic is asserted with exact
 * values instead of whatever Robolectric happens to report.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShellInsetsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the header clears the status bar and the navigation clears the system bar`() {
        val statusBar = 28.dp
        val navBar = 42.dp

        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                Column(Modifier.fillMaxSize()) {
                    AppTopBar(
                        connected = true,
                        login = "octocat",
                        onAccount = {},
                        insets = WindowInsets(0, with(rule.density) { statusBar.roundToPx() }, 0, 0)
                    )
                    AppNavigationBar(
                        current = "home",
                        activeUploads = 0,
                        insets = WindowInsets(0, 0, 0, with(rule.density) { navBar.roundToPx() })
                    ) {}
                }
            }
        }
        rule.waitForIdle()

        val header = rule.onNodeWithTag("app-top-bar").getUnclippedBoundsInRoot()
        assertTrue("the header starts at ${header.top}, inside a $statusBar status bar", header.top >= statusBar - 1.dp)

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val nav = rule.onNodeWithTag("bottom-nav").getUnclippedBoundsInRoot()
        assertTrue(
            "the pill ends at ${nav.bottom} but the system bar starts at ${root.bottom - navBar}",
            nav.bottom <= root.bottom - navBar + 1.dp
        )
        assertTrue("a tab is ${(nav.bottom - nav.top)} tall, below the touch minimum", (nav.bottom - nav.top) >= Sizes.touch)
    }

    @Test
    @Config(qualifiers = "w1000dp-h600dp-land-mdpi")
    fun `content stops stretching on a wide screen`() {
        rule.setContent {
            UltraGitTheme(darkTheme = true) {
                Column(Modifier.fillMaxSize()) {
                    AppTopBar(connected = false, login = null, onAccount = {})
                    AppNavigationBar(current = "home", activeUploads = 0) {}
                }
            }
        }
        rule.waitForIdle()

        // fillMax* before widthIn sets an exact width, so the cap only works in this order.
        val header = rule.onNodeWithTag("app-top-bar").getUnclippedBoundsInRoot()
        val headerWidth = header.right - header.left
        assertTrue("header is $headerWidth wide, expected at most ${Sizes.contentMaxWidth}", headerWidth <= Sizes.contentMaxWidth)

        val nav = rule.onNodeWithTag("bottom-nav").getUnclippedBoundsInRoot()
        val navWidth = nav.right - nav.left
        assertTrue("navigation is $navWidth wide, expected at most ${Sizes.contentMaxWidth}", navWidth <= Sizes.contentMaxWidth)
    }
}
