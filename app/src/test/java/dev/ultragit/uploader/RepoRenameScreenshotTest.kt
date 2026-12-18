package dev.ultragit.uploader

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.net.GhContentEntry
import dev.ultragit.uploader.testutil.capture
import dev.ultragit.uploader.testutil.captureDialog
import dev.ultragit.uploader.ui.components.RepoFilesCard
import dev.ultragit.uploader.ui.components.SelectionDeletion
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The move dialog is photographed rather than driven: a Compose text field repaints forever, so
 * Robolectric's idling never settles once it is on screen. Freezing the clock and advancing it by
 * hand still composes and draws it. Opt-in: `-Pscreenshots=1`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RepoRenameScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun showCard(selectionDeletion: SelectionDeletion? = null, narrow: Boolean = false) {
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.then(if (narrow) Modifier.width(320.dp) else Modifier.fillMaxWidth())) {
                    RepoFilesCard(
                        repoName = "write2mustaf-cpu/ultragit-uploader",
                        branch = "main",
                        path = "",
                        entries = listOf(
                            GhContentEntry(name = "docs", path = "docs", sha = "d1", type = "dir"),
                            GhContentEntry(
                                name = "UltraGit-Uploader-2.4.2-release.apk",
                                path = "UltraGit-Uploader-2.4.2-release.apk",
                                sha = "b1",
                                size = 13_469_030,
                                type = "file"
                            )
                        ),
                        busy = false,
                        error = null,
                        onOpenFolder = {},
                        onUp = {},
                        onRefresh = {},
                        onDelete = {},
                        onDismiss = {},
                        onRename = { _, _ -> },
                        selectionDeletion = selectionDeletion
                    )
                    }
                }
            }
        }
    }

    @Test
    fun `capture the selection bar`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        showCard()
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithContentDescription("Select UltraGit-Uploader-2.4.2-release.apk").performClick()
        // Assert before drawing: a picture of the wrong state is worse than no picture.
        rule.onNodeWithText("Move 2…").assertExists()
        rule.onNodeWithText("Delete 2…").assertExists()
        capture(rule.activity, "29-repo-files-selected")
    }

    @Test
    fun `capture the selection bar at the 320dp floor`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        showCard(narrow = true)
        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithContentDescription("Select UltraGit-Uploader-2.4.2-release.apk").performClick()
        rule.onNodeWithText("Delete 2…").assertExists()
        rule.onNodeWithText("Move 2…").assertExists()
        capture(rule.activity, "32-repo-files-selected-320")
    }

    @Test
    fun `capture the batch delete confirmation`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        showCard(selectionDeletion = SelectionDeletion(count = 7, paths = List(7) { "p$it" }))
        rule.onNodeWithText("Delete 7 files in one commit on main?", substring = true).assertExists()
        captureDialog("31-delete-selection-confirm")
    }

    @Test
    fun `capture the move-to-folder dialog`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        showCard()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Select").performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithContentDescription("Select UltraGit-Uploader-2.4.2-release.apk").performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Move 2…").performClick()
        rule.mainClock.advanceTimeBy(600)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        captureDialog("30-move-batch-dialog")
    }

    @Test
    fun `capture the move dialog`() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    RepoFilesCard(
                        repoName = "write2mustaf-cpu/ultragit-uploader",
                        branch = "main",
                        path = "",
                        entries = listOf(
                            GhContentEntry(name = "docs", path = "docs", sha = "d1", type = "dir"),
                            GhContentEntry(
                                name = "UltraGit-Uploader-2.4.2-release.apk",
                                path = "UltraGit-Uploader-2.4.2-release.apk",
                                sha = "b1",
                                size = 13_469_030,
                                type = "file"
                            )
                        ),
                        busy = false,
                        error = null,
                        onOpenFolder = {},
                        onUp = {},
                        onRefresh = {},
                        onDelete = {},
                        onDismiss = {},
                        onRename = { _, _ -> },
                    )
                }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithContentDescription("More actions")[1].performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Rename or move…").performClick()
        rule.mainClock.advanceTimeBy(600)
        // Bounded looper time: the dialog window needs a traversal, but unbounded idling would spin
        // on the text field's repaints forever.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        captureDialog("28-move-dialog")
    }
}
