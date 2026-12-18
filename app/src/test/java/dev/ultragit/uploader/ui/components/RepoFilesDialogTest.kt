package dev.ultragit.uploader.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import dev.ultragit.uploader.net.GhContentEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    /** Rows expose one menu, so a destructive or moving action is two taps: open, then choose. */
    private fun openRowMenu(index: Int, item: String) {
        rule.onAllNodesWithContentDescription("More actions")[index].performClick()
        rule.onNodeWithText(item).performClick()
    }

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
        onSelectBranch: (String) -> Unit = {},
        folderDeletion: FolderDeletion? = null,
        onDeleteFolder: (GhContentEntry) -> Unit = {},
        onConfirmFolderDelete: () -> Unit = {},
        onCancelFolderDelete: () -> Unit = {},
        onRename: (GhContentEntry, String) -> Unit = { _, _ -> },
        onMoveSelection: (List<GhContentEntry>, String) -> Unit = { _, _ -> },
        onDeleteSelection: (List<GhContentEntry>) -> Unit = {},
        selectionDeletion: SelectionDeletion? = null,
        onConfirmSelectionDelete: () -> Unit = {},
        onCancelSelectionDelete: () -> Unit = {}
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
                onSelectBranch = onSelectBranch,
                folderDeletion = folderDeletion,
                onDeleteFolder = onDeleteFolder,
                onConfirmFolderDelete = onConfirmFolderDelete,
                onCancelFolderDelete = onCancelFolderDelete,
                onRename = onRename,
                onMoveSelection = onMoveSelection,
                onDeleteSelection = onDeleteSelection,
                selectionDeletion = selectionDeletion,
                onConfirmSelectionDelete = onConfirmSelectionDelete,
                onCancelSelectionDelete = onCancelSelectionDelete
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

        openRowMenu(1, "Delete file")

        // The confirmation names the exact file and branch, not a generic "are you sure".
        rule.onNodeWithText("Delete “build/app-release.apk” from main? This creates a commit on the branch.")
            .assertExists()
        assertNull("nothing may be deleted before the user confirms", deleted)
    }

    @Test
    fun `confirming hands back the row with its blob sha`() {
        var deleted: GhContentEntry? = null
        render(onDelete = { deleted = it })

        openRowMenu(1, "Delete file")
        rule.onNode(hasText("Delete") and hasClickAction()).performClick()

        assertEquals("build/app-release.apk", deleted?.path)
        assertEquals("blobsha", deleted?.sha)
    }

    @Test
    fun `cancelling leaves the file alone`() {
        var deleted: GhContentEntry? = null
        render(onDelete = { deleted = it })

        openRowMenu(1, "Delete file")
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
    fun `a folder carries its own delete action`() {
        var asked: GhContentEntry? = null
        render(onDeleteFolder = { asked = it })

        openRowMenu(0, "Delete folder")

        assertEquals("docs", asked?.path)
        assertTrue("the folder must be flagged as a folder", asked?.isDirectory == true)
    }

    /**
     * The menu is asserted, not driven: choosing "Rename or move…" opens a text field, and a text
     * field never lets Robolectric's idling settle (it repaints forever), so the dialog itself is
     * covered by `RepoRenameScreenshotTest` and by the live test instead.
     */
    @Test
    fun `every row offers the same two actions`() {
        render()

        assertEquals("one menu per row", 2, rule.onAllNodesWithContentDescription("More actions").fetchSemanticsNodes().size)

        rule.onAllNodesWithContentDescription("More actions")[0].performClick()
        rule.onNodeWithText("Rename or move…").assertExists()
        rule.onNodeWithText("Delete folder").assertExists()
    }

    @Test
    fun `selecting two rows offers one move for both`() {
        render()

        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select app-release.apk").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()

        rule.onNodeWithText("Move 2…").assertExists()
        // The cancel label shares its space with the actions and drops out on a narrow screen; the
        // header's close button is always there.
        rule.onNodeWithContentDescription("Cancel selection").assertExists()
    }

    @Test
    fun `a picked row can be unpicked and the action disappears`() {
        render()

        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithText("Move 1…").assertExists()

        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithText("Move 1…").assertDoesNotExist()
    }

    @Test
    fun `leaving selection mode clears what was picked`() {
        render()

        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithContentDescription("Cancel selection").performClick()

        rule.onNodeWithText("Move 1…").assertDoesNotExist()
        rule.onNodeWithContentDescription("Select").assertExists()
    }

    @Test
    fun `the selection bar offers a delete for the picked rows`() {
        var asked: List<GhContentEntry>? = null
        render(onDeleteSelection = { asked = it })

        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()
        rule.onNodeWithContentDescription("Select app-release.apk").performClick()
        rule.onNodeWithText("Delete 2…").performClick()

        assertEquals(listOf("docs", "build/app-release.apk"), asked?.map { it.path })
    }

    @Test
    fun `a batch delete asks first and names the count`() {
        render(selectionDeletion = SelectionDeletion(count = 7, paths = listOf("a", "b")))

        rule.onNodeWithText("Delete 7…").assertExists()
        rule.onNodeWithText("Delete 7 files in one commit on main?", substring = true).assertExists()
    }

    @Test
    fun `confirming a batch delete reports once`() {
        var confirmed = 0
        render(selectionDeletion = SelectionDeletion(count = 3), onConfirmSelectionDelete = { confirmed++ })

        rule.onNode(hasText("Delete") and hasClickAction()).performClick()

        assertEquals(1, confirmed)
    }

    @Test
    fun `picking a folder does not open it`() {
        var opened: GhContentEntry? = null
        render(onOpen = { opened = it })

        rule.onNodeWithContentDescription("Select").performClick()
        rule.onNodeWithContentDescription("Select docs").performClick()

        assertNull("a pick is not a navigation", opened)
    }

    @Test
    fun `a file row offers its own delete wording`() {
        render()

        openRowMenu(1, "Delete file")

        rule.onNodeWithText("Delete “build/app-release.apk” from main?", substring = true).assertExists()
    }

    @Test
    fun `deleting a folder asks with the number of files it will remove`() {
        var confirmed = false
        var cancelled = false
        render(
            folderDeletion = FolderDeletion("docs", 37),
            onConfirmFolderDelete = { confirmed = true },
            onCancelFolderDelete = { cancelled = true }
        )

        rule.onNodeWithText("Delete all 37 files under “docs” in main?", substring = true).assertExists()
        assertFalse(confirmed)
        assertFalse(cancelled)
    }

    @Test
    fun `a folder deletion that is confirmed reports once`() {
        var confirmed = 0
        render(folderDeletion = FolderDeletion("docs", 3), onConfirmFolderDelete = { confirmed++ })

        // The title and the body also contain "Delete": aim at the button itself.
        rule.onNode(hasText("Delete") and hasClickAction()).performClick()

        assertEquals(1, confirmed)
    }

    @Test
    fun `an empty folder says so instead of showing nothing`() {
        render(entries = emptyList())

        rule.onNodeWithText("This folder is empty.").assertExists()
    }
}
