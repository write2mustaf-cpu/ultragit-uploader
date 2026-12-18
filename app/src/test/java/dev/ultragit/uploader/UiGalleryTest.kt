package dev.ultragit.uploader

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import android.graphics.Canvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.ui.components.ActionTile
import dev.ultragit.uploader.ui.components.AppTopBar
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.ui.strategyText
import dev.ultragit.uploader.ui.strategyTint
import dev.ultragit.uploader.ui.components.TaskCard
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.core.UploadStrategy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import dev.ultragit.uploader.ui.theme.card
import dev.ultragit.uploader.ui.components.AppNavigationBar
import dev.ultragit.uploader.ui.components.ltrValue
import dev.ultragit.uploader.ui.components.HeroTransfer
import dev.ultragit.uploader.ui.components.MeterCard
import dev.ultragit.uploader.ui.components.StatGrid
import dev.ultragit.uploader.ui.components.StatSpec
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Rose
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Teal
import dev.ultragit.uploader.ui.theme.UltraGitTheme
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
 * Renders the shell pieces at the sizes that break layouts: 320dp, 200% font, and right-to-left.
 * Opt-in with `ULTRAGIT_SCREENSHOTS=1`; the PNGs land in build/gallery.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiGalleryTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `gallery at 411dp`() = capture("gallery-411dp", 1f)

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `gallery on a 320dp phone`() = capture("gallery-320dp", 1f)

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `gallery at 200 percent font`() = capture("gallery-font-200", 2f)

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h891dp-xxhdpi")
    fun `gallery in arabic`() = capture("gallery-arabic", 1f)

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun `gallery in dark`() = capture("gallery-dark", 1f, dark = true)

    private fun capture(name: String, fontScale: Float, dark: Boolean = false) {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        val density = context.resources.displayMetrics.density
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                UltraGitTheme(darkTheme = dark) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        AppTopBar(connected = true, login = "octocat-with-a-very-long-login", onAccount = {})
                        Gallery()
                    }
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(view.height, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.width, view.height)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("build/gallery").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("gallery $name ${bitmap.width}x${bitmap.height}")
    }

    @Composable
    private fun Gallery() {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeroTransfer(
                fraction = 0.42f,
                headline = "vacation-videos.zip",
                speed = "3.2 MiB/s",
                eta = context.getString(R.string.estimated_time, "2m 10s"),
                transferred = "4.2 GiB",
                total = "10 GiB",
                active = true,
                sparkline = {}
            )
            StatGrid(
                items = listOf(
                    StatSpec(
                        label = context.getString(R.string.files_uploaded),
                        value = "12",
                        icon = Icons.Filled.CheckCircle,
                        tint = Emerald
                    ),
                    StatSpec(
                        label = context.getString(R.string.data_uploaded),
                        value = "1.4 TiB",
                        icon = Icons.Filled.DataUsage,
                        tint = Teal
                    ),
                    StatSpec(
                        label = context.getString(R.string.parts_remaining),
                        value = "148",
                        icon = Icons.Filled.Inventory2,
                        tint = Indigo
                    ),
                    StatSpec(
                        label = context.getString(R.string.dash_failures),
                        value = "2",
                        icon = Icons.Filled.ErrorOutline,
                        tint = Rose
                    )
                )
            )
            MeterCard(
                title = context.getString(R.string.rate_limit_title),
                value = context.getString(R.string.rate_limit_remaining, 4962, 5000),
                fraction = 4962f / 5000f,
                caption = context.getString(R.string.rate_limit_resets, "14:20"),
                tint = Emerald,
                icon = Icons.Filled.Speed
            )
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                ActionTile(
                    icon = Icons.Filled.CloudUpload,
                    title = context.getString(R.string.pick_files),
                    subtitle = context.getString(R.string.dash_pick_files_hint),
                    tint = Sky,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {}
                )
                ActionTile(
                    icon = Icons.Filled.Folder,
                    title = context.getString(R.string.pick_folder),
                    subtitle = context.getString(R.string.dash_pick_folder_hint),
                    tint = Teal,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {}
                )
            }
            TaskCard(
                task = UploadTaskEntity(
                    id = "g1",
                    createdAt = 0,
                    updatedAt = 0,
                    fileName = "vacation-videos.zip",
                    sourceUri = "content://gallery/1",
                    fileSize = 10L * 1024 * 1024 * 1024,
                    mimeType = "application/zip",
                    strategy = "CHUNKED_RELEASE",
                    strategyReason = "Over the 2 GiB per-file limit",
                    owner = "octocat",
                    repo = "archive",
                    branch = "main",
                    releaseTag = "v3",
                    remotePath = "vacation-videos.zip",
                    partSize = 90L * 1024 * 1024,
                    totalParts = 114,
                    completedParts = 12,
                    uploadedBytes = 12L * 90 * 1024 * 1024,
                    status = TaskStatus.UPLOADING.name,
                    speedBps = 3_200_000,
                    manifestJson = "{}"
                ),
                live = null,
                parts = (0 until 60).map { i ->
                    PartEntity(
                        taskId = "g1",
                        idx = i,
                        name = "part-$i",
                        offset = 0,
                        size = 90L * 1024 * 1024,
                        sha256 = null,
                        status = if (i < 12) "VERIFIED" else if (i == 12) "UPLOADING" else "PENDING"
                    )
                },
                onPause = {},
                onResume = {},
                onCancel = {},
                onRetry = {},
                onRemove = {}
            )
            // Worst case of the Files plan row: the longest strategy label next to a long name.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .card(shape = RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    strategyText(UploadStrategy.CHUNKED_RELEASE),
                    strategyTint(UploadStrategy.CHUNKED_RELEASE),
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = ltrValue("2026-summer-trip-raw-footage-part2.zip"),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            AppNavigationBar(current = "home", activeUploads = 3) {}
        }
    }
}
