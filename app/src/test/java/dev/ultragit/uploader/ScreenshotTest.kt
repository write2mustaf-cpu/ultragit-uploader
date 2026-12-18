package dev.ultragit.uploader

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders every destination and writes a PNG, so the screenshots in the README come from the real
 * Compose tree instead of a mock-up. Opt-in: `ULTRAGIT_SCREENSHOTS=1`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `capture every destination`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        save("1-dashboard")

        val tabs = listOf(
            R.string.nav_files to "2-files",
            R.string.nav_uploads to "3-uploads",
            R.string.nav_repos to "4-repositories",
            R.string.nav_settings to "5-settings"
        )
        tabs.forEach { (tab, name) ->
            rule.onNodeWithContentDescription(context.getString(tab)).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            save(name)
        }
    }

    /**
     * The default is the cream light theme, so `+night` alone no longer produces a dark screen: the
     * test flips the in-app switch and comes back, which is the path a user takes.
     */
    @Test
    fun `capture the dashboard in dark theme`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_settings)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.theme_dark)).performClick()
        // The switch is persisted through DataStore on another thread; the test thread is the main
        // thread here, so waitUntil would block the very queue that delivers the result. Pump instead.
        val settings = (context as UltraGitApp).container.settings
        var attempts = 0
        while (settings.current.theme != "dark" && attempts++ < 60) {
            rule.waitForIdle()
            Thread.sleep(20)
        }
        rule.waitForIdle()
        org.junit.Assert.assertEquals("the in-app switch did not reach the store", "dark", settings.current.theme)
        rule.onNodeWithContentDescription(context.getString(R.string.nav_home)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        save("9-dark-dashboard")
        // The store outlives a single test, so put the cream theme back for whichever capture runs next.
        rule.onNodeWithContentDescription(context.getString(R.string.nav_settings)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.theme_light)).performClick()
        attempts = 0
        while (settings.current.theme != "light" && attempts++ < 60) {
            rule.waitForIdle()
            Thread.sleep(20)
        }
    }

    /** A 320dp phone: the smallest width the app claims to support. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `capture the dashboard on a small screen`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.waitForIdle()
        save("7-small-screen")
    }

    /** Landscape with a cutout on the side: the horizontal inset path. */
    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun `capture the dashboard in landscape`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.waitForIdle()
        save("8-landscape")
    }

    /** Same dashboard in Arabic, to prove the shell mirrors instead of overlapping. */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h891dp-xxhdpi")
    fun `capture the dashboard in arabic`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.waitForIdle()
        save("6-arabic-dashboard")
    }

    /** The strategy section on Files, where the assistant shortcut lives, below the fold. */
    @Test
    fun `capture the files strategy section`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_files)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText(context.getString(R.string.upload_strategy)))
        rule.waitForIdle()
        save("16-files-strategy")
    }

    /** The assistant tab: provider picker, key field, advice and editor sections. */
    @Test
    fun `capture the assistant screen`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_ai)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        save("14-ai")
    }

    /** The assistant on the smallest screen the app claims to support. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `capture the assistant on a small screen`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_ai)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        save("17-ai-small")
    }

    /** A user who runs 200% text: nothing may clip, the chips must wrap, the buttons must stay. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2.0f)
    fun `capture the assistant at double text size`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_ai)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        save("18-ai-large-text")
    }

    /** Arabic RTL: the provider chips scroll the other way and the key field mirrors. */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h891dp-xxhdpi")
    fun `capture the assistant screen in arabic`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context.getString(R.string.nav_ai)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        save("15-ai-arabic")
    }

    private fun save(name: String) {
        val view = rule.activity.window.decorView
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(view.height, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.width, view.height)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot $name ${bitmap.width}x${bitmap.height}")
    }
}
