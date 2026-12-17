package dev.ultragit.uploader

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.ui.AppViewModel
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The whole assistant, driven the way a user drives it: a real HTTP server answers, the real Compose
 * tree is tapped, the real view model and parser run. Nothing here stubs the client — a change that
 * breaks the endpoint path, the JSON shape or the button wiring fails this test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AiEndToEndUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var server: MockWebServer

    private val plan = """
        {"strategy":"CHUNKED_RELEASE","part_mib":512,"release_tag":"v9.0.0","commit_message":"Add the archive","reason":"Above the per-file limit."}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.endsWith("/models") == true ->
                    MockResponse().setBody("""{"data":[{"id":"local-small"},{"id":"local-large"}]}""")
                request.path?.endsWith("/chat/completions") == true ->
                    MockResponse().setBody(
                        """{"choices":[{"message":{"role":"assistant","content":${quote(plan)}}}]}"""
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun quote(text: String) = buildString {
        append('"')
        text.forEach { c ->
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                else -> append(c)
            }
        }
        append('"')
    }

    private fun context() = ApplicationProvider.getApplicationContext<Context>()

    /**
     * Compose idleness says nothing about a response that is still on the wire, so a bare assertion
     * after a tap races the server. This waits for the text to appear instead.
     */
    private fun awaitText(text: String, what: String = "\"$text\"") {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
        }
        throw AssertionError("$what did not render within 5s")
    }

    private fun openAssistant() {
        rule.waitForIdle()
        rule.onNodeWithContentDescription(context().getString(R.string.nav_ai))
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** The assistant is long; a node below the fold has to be brought into the window first. */
    private fun tap(text: String) {
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** Points the assistant at the local server through the same fields a user types into. */
    private fun pointAtServer() {
        tap("Custom (OpenAI-compatible)")
        rule.onNodeWithTag("ai-base-url")
            .performScrollTo()
            .performTextReplacement(server.url("/v1").toString().trimEnd('/'))
        rule.waitForIdle()
    }

    @Test
    fun `testing the connection lists the models the endpoint actually returned`() {
        openAssistant()
        pointAtServer()

        tap(context().getString(R.string.ai_test))

        val expected = context().getString(R.string.ai_ok, 2)
        awaitText(expected)
        // The names live in the model menu; opening it and picking one must reach the field.
        tap(context().getString(R.string.ai_models_count, 2))
        assertTrue(
            "the returned model names were not offered",
            rule.onAllNodesWithText("local-large").fetchSemanticsNodes().isNotEmpty()
        )
        tap("local-large")
        assertTrue(
            "picking a model did not fill the model field",
            rule.onAllNodesWithText("local-large").fetchSemanticsNodes().isNotEmpty()
        )
        val request = server.takeRequest()
        assertEquals("/v1/models", request.path)
    }

    @Test
    fun `a plan from the endpoint reaches the card, and applying it fills the upload form`() {
        // The advice card needs a selected file; the picker cannot run headless, so the flow is
        // entered at the same state the picker leaves behind.
        val appVm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        appVm.selectedFiles.value = listOf(
            SourceFile(uri = "content://test/archive.zip", displayName = "archive.zip", size = 6_000L * 1024 * 1024, mimeType = "application/zip")
        )

        openAssistant()
        pointAtServer()

        tap(context().getString(R.string.ai_advise))

        awaitText(context().getString(R.string.ai_source_ai), "the plan from the model")
        assertTrue(
            "the release tag from the answer is missing",
            rule.onAllNodesWithText(context().getString(R.string.ai_tag, "v9.0.0")).fetchSemanticsNodes().isNotEmpty()
        )

        tap(context().getString(R.string.ai_apply))

        // Applying navigates to Files; the form must now carry the advice.
        assertTrue(
            "the commit message from the advice is not in the form",
            rule.onAllNodesWithText("Add the archive").fetchSemanticsNodes().isNotEmpty()
        )
        assertEquals("Add the archive", appVm.commitMessage.value)
    }

    @Test
    fun `the assistant keeps its state when the user walks to another tab and back`() {
        openAssistant()
        pointAtServer()
        tap(context().getString(R.string.ai_test))

        rule.onNodeWithContentDescription(context().getString(R.string.nav_files))
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        openAssistant()

        awaitText(
            context().getString(R.string.ai_ok, 2),
            "the connection status after walking to another tab and back"
        )
    }
}
