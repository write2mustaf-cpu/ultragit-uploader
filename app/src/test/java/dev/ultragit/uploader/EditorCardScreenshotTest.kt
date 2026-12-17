package dev.ultragit.uploader

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.ai.AiFailure
import dev.ultragit.uploader.ai.TextDiff
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.net.GhUser
import dev.ultragit.uploader.ui.AiViewModel
import dev.ultragit.uploader.ui.screens.EditCard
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
 * Renders the editor card in the two states a conflict leaves behind, because those are the states
 * the flow test can only assert on: a phone cannot reach them without a real repository that moved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorCardScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val original = """
        # Demo
        Uploads live here, chunked and resumable.
    """.trimIndent()

    private val rewritten = """
        # Demo
        Uploads live here, chunked and resumable. Every archive is split at 100 MiB and every part
        carries its own SHA-256.
    """.trimIndent()

    private fun state(pending: String?) = AiViewModel.State(
        path = "README.md",
        original = original,
        edited = if (pending == null) rewritten else null,
        diff = if (pending == null) TextDiff.between(original, rewritten) else null,
        failure = if (pending == null) AiFailure.CONFLICT else null,
        error = if (pending == null) "README.md does not match 1a2b3c" else null,
        commitMessage = "Document chunking",
        pendingEdit = pending
    )

    private fun render(state: AiViewModel.State) {
        val vm = AiViewModel(ApplicationProvider.getApplicationContext<UltraGitApp>().container)
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                    EditCard(
                        vm,
                        state,
                        listOf(
                            GhRepo(
                                name = "ultragit-uploader",
                                fullName = "write2mustaf-cpu/ultragit-uploader",
                                owner = GhUser("write2mustaf-cpu")
                            )
                        )
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val view = rule.activity.window.decorView
        val spec = android.view.View.MeasureSpec.EXACTLY
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(view.width, spec),
            android.view.View.MeasureSpec.makeMeasureSpec(view.height, spec)
        )
        view.layout(0, 0, view.width, view.height)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot $name ${bitmap.width}x${bitmap.height}")
    }

    @Test
    @Config(qualifiers = "w320dp-h1200dp-mdpi")
    fun conflictAt320dp() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(state(pending = null))
        save("19-editor-conflict-320")
    }

    @Test
    @Config(qualifiers = "w320dp-h1200dp-mdpi")
    fun pendingRewriteAfterReload() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(state(pending = rewritten))
        save("20-editor-pending-320")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h1400dp-mdpi", fontScale = 2.0f)
    fun pendingRewriteArabicAt200() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(state(pending = rewritten))
        save("21-editor-pending-ar-200")
    }
}
