package dev.ultragit.uploader

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.net.GhContentEntry
import dev.ultragit.uploader.ui.components.FolderDeletion
import dev.ultragit.uploader.ui.components.RepoFilesCard
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import dev.ultragit.uploader.testutil.capture
import dev.ultragit.uploader.testutil.captureDialog
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The repository browser at the widths it has to survive: a 411dp phone, the 320dp floor, and
 * Arabic. Opt-in: `ULTRAGIT_SCREENSHOTS=1`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RepoFilesScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val entries = listOf(
        GhContentEntry(name = "app", path = "app", sha = "d1", type = "dir"),
        GhContentEntry(name = "docs", path = "docs", sha = "d2", type = "dir"),
        GhContentEntry(
            name = "UltraGit-Uploader-2.3.0-release.apk",
            path = "UltraGit-Uploader-2.3.0-release.apk",
            sha = "b1",
            size = 13_432_606,
            type = "file"
        ),
        GhContentEntry(name = "ultragit-uploader-2.3.0-source.tar.gz", path = "ultragit-uploader-2.3.0-source.tar.gz", sha = "b2", size = 19_871_271, type = "file"),
        GhContentEntry(name = "SHA256SUMS", path = "SHA256SUMS", sha = "b3", size = 1248, type = "file")
    )

    private fun render(
        name: String,
        branch: String = "main",
        branches: List<String> = listOf("main", "feature/chunked-resume", "release/2.4"),
        path: String = ""
    ) {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    RepoFilesCard(
                        repoName = "write2mustaf-cpu/ultragit-uploader",
                        branch = branch,
                        path = path,
                        entries = entries,
                        busy = false,
                        error = null,
                        onOpenFolder = {},
                        onUp = {},
                        onRefresh = {},
                        onDelete = {},
                        onDismiss = {},
                        branches = branches,
                        onSelectBranch = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.activity.runOnUiThread { capture(rule.activity, name) }
    }

    @Test
    fun `capture the repository browser`() = render("23-repo-files")

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `capture the repository browser on a small screen`() = render("24-repo-files-320")

    @Test
    fun `capture the folder delete confirmation`() {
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
                        entries = entries,
                        busy = false,
                        error = null,
                        onOpenFolder = {},
                        onUp = {},
                        onRefresh = {},
                        onDelete = {},
                        onDismiss = {},
                        folderDeletion = FolderDeletion("build/outputs/apk", 12),
                        onConfirmFolderDelete = {},
                        onCancelFolderDelete = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        captureDialog("27-delete-folder-confirm")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `capture the branch picker on a long branch name`() = render(
        "26-repo-files-branch-chip",
        branch = "feature/chunked-resume",
        path = "build/outputs/apk/release"
    )

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h891dp-xxhdpi")
    fun `capture the repository browser in arabic`() = render("25-repo-files-arabic")
}
