package dev.ultragit.uploader.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.ultragit.uploader.net.GhContentEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The delete button is the only destructive control in the browser, so it is driven for real: it
 * must ask first, and it must hand back the exact row — with the blob sha the API needs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RepoFilesDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private val folder = GhContentEntry(name = "docs", path = "docs", sha = "dirsha", type = "dir")
    private val file = GhContentEntry(
        name = "app-release.apk",
        path = "build/app-release.apk",
        sha = "blobsha",
        size = 13_432_606,
        type = "file"
    )

    private fun render(
        path: String = "",
        entries: List<GhContentEntry> = listOf(folder, file),
        branches: List<String> = listOf("main", "feature/chunked-resume"),
        onOpen: (GhContentEntry) -> Unit = {},
        onUp: () -> Unit = {},
        onDelete: (GhContentEntry) -> Unit = {},
        onSelectBranch: (String) -> Unit = {}
    ) {
        rule.setContent {
            RepoFilesDialog(
                repoName = "write2mustaf-cpu/ultragit-uploader",
                branch = "main",
                path = path,
                entries = entries,
                busy = false,
                error = null,
                onOpenFolder = onOpen,
                onUp = onUp,
                onRefresh = {},
                onDelete = onDelete,
                onDismiss = {},
                branches = branches,
                onSelectBranch = onSelectBranch
            )
        }
    }

    @Test
    fun `rows show the file size and folders are clickable`() {
        var opened: GhContentEntry? = null
        render(onOpen = { opened = it })

        rule.onNodeWithText("app-release.apk").assertExists()
        rule.onNodeWithText("12.81 MiB", substring = true).assertExists()
        rule.onNodeWithText("docs").performClick()

        assertEquals("docs", opened?.path)
    }

    @Test
    fun `delete asks before it does anything`() {
        var deleted: GhContentEntry? = null
        render(onDelete = { deleted = it })

        rule.onNodeWithContentDescription("Delete file").performClick()

        // The confirmation names the exact file and branch, not a generic "are you sure".
        rule.onNodeWithText("Delete “build/app-release.apk” from main? This creates a commit on the branch.")
            .assertExists()
        assertNull("nothing may be deleted before the user confirms", deleted)
    }

    @Test
    fun `confirming hands back the row with its blob sha`() {
        var deleted: GhContentEntry? = null
        render(onDelete = { deleted = it })

        rule.onNodeWithContentDescription("Delete file").performClick()
        rule.onNodeWithText("Delete").performClick()

        assertEquals("build/app-release.apk", deleted?.path)
        assertEquals("blobsha", deleted?.sha)
    }

    @Test
    fun `cancelling leaves the file alone`() {
        var deleted: GhContentEntry? = null
        render(onDelete = { deleted = it })

        rule.onNodeWithContentDescription("Delete file").performClick()
        rule.onNodeWithText("Cancel").performClick()

        assertNull(deleted)
        rule.onNodeWithText("app-release.apk").assertExists()
    }

    @Test
    fun `the branch subtitle opens a menu and reports the branch that was picked`() {
        var picked: String? = null
        render(onSelectBranch = { picked = it })

        rule.onNodeWithContentDescription("Switch branch").performClick()
        rule.onNodeWithText("feature/chunked-resume").performClick()

        assertEquals("feature/chunked-resume", picked)
    }

    @Test
    fun `a repository with one branch offers no menu`() {
        var picked: String? = null
        render(branches = listOf("main"), onSelectBranch = { picked = it })

        rule.onNodeWithContentDescription("Switch branch").performClick()

        // Nothing to switch to: the label stays a label and no item was added for it.
        assertEquals(1, rule.onAllNodesWithText("main", substring = true).fetchSemanticsNodes().size)
        assertNull(picked)
    }

    @Test
    fun `a deep folder shows its path in the list header, not squeezed into the branch`() {
        render(path = "build/outputs/apk")

        rule.onNodeWithText("build/outputs/apk").assertExists()
        // The branch keeps the header line to itself, so it is never cut to make room for the path.
        rule.onNodeWithText("main").assertExists()
    }

    @Test
    fun `an empty folder says so instead of showing nothing`() {
        render(entries = emptyList())

        rule.onNodeWithText("This folder is empty.").assertExists()
    }
}
