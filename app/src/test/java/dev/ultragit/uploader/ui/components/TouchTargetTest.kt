package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every action on an upload card is a 48dp target. The pause and cancel buttons sit next to each
 * other, and a mis-tap on cancel throws away the manifest of a 50 GB upload.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TouchTargetTest {

    @get:Rule
    val rule = createComposeRule()

    private fun task(status: TaskStatus) = UploadTaskEntity(
        id = "t1",
        createdAt = 0,
        updatedAt = 0,
        fileName = "vacation-videos.zip",
        sourceUri = "content://x/1",
        fileSize = 10L * 1024 * 1024 * 1024,
        mimeType = "application/zip",
        strategy = "CHUNKED_RELEASE",
        strategyReason = "over 2 GiB",
        owner = "octocat",
        repo = "archive",
        branch = "main",
        releaseTag = "v1",
        remotePath = "vacation-videos.zip",
        partSize = 90L * 1024 * 1024,
        totalParts = 114,
        completedParts = 12,
        uploadedBytes = 12L * 90 * 1024 * 1024,
        status = status.name,
        speedBps = 3_200_000,
        manifestJson = "{}"
    )

    private fun parts(count: Int) = (0 until count).map { i ->
        PartEntity(
            taskId = "t1",
            idx = i,
            name = "part-$i",
            offset = i.toLong(),
            size = 90L * 1024 * 1024,
            sha256 = null,
            status = if (i < 12) "VERIFIED" else "PENDING"
        )
    }

    private fun assertTargets(label: String) {
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
            .fetchSemanticsNodes()
        assertTrue("$label has no clickable nodes", nodes.isNotEmpty())
        val scale = rule.density.density
        val min = Sizes.touch.value
        nodes.forEach { node ->
            val bounds = node.boundsInRoot
            val w = bounds.width / scale
            val h = bounds.height / scale
            assertTrue(
                "$label: a target measures ${w.toInt()}x${h.toInt()}dp, needs ${min.toInt()}dp",
                w + 0.5f >= min && h + 0.5f >= min
            )
        }
    }

    private fun render(status: TaskStatus) {
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    TaskCard(
                        task = task(status),
                        live = null,
                        parts = parts(40),
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onRetry = {},
                        onRemove = {}
                    )
                }
            }
        }
    }

    @Test
    fun `uploading card targets are at least 48dp`() {
        render(TaskStatus.UPLOADING)
        assertTargets("uploading")
    }

    @Test
    fun `paused card targets are at least 48dp`() {
        render(TaskStatus.PAUSED)
        assertTargets("paused")
    }

    @Test
    fun `failed card targets are at least 48dp`() {
        render(TaskStatus.FAILED)
        assertTargets("failed")
    }
}
