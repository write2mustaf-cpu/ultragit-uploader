package dev.ultragit.uploader.ui.components

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.TokenInspector
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sign-in sheet is the only place a credential can be entered, so its states are pinned here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignInDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun s(id: Int) = context.getString(id)

    @Test
    fun `both permissions are explained before anything is tapped`() {
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                SignInDialog(
                    busy = false,
                    clientId = "client-1",
                    report = null,
                    onContinue = {},
                    onSignIn = {},
                    onOpenTokens = {},
                    onOpenOAuthApps = {},
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(s(R.string.permission_repo_title)).assertExists()
        rule.onNodeWithText(s(R.string.permission_workflow_title)).assertExists()
        rule.onNodeWithText(s(R.string.permission_required)).assertExists()
        rule.onNodeWithText(s(R.string.permission_optional)).assertExists()
    }

    @Test
    fun `with a client id the continue button signs in on the first tap`() {
        var used: String? = null
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                SignInDialog(
                    busy = false,
                    clientId = "client-1",
                    report = null,
                    onContinue = { used = it },
                    onSignIn = {},
                    onOpenTokens = {},
                    onOpenOAuthApps = {},
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(s(R.string.continue_with_github)).assertIsEnabled().performClick()
        assertEquals("client-1", used)
    }

    @Test
    fun `without a client id the button waits for the setup field`() {
        var used: String? = null
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                SignInDialog(
                    busy = false,
                    clientId = "",
                    report = null,
                    onContinue = { used = it },
                    onSignIn = {},
                    onOpenTokens = {},
                    onOpenOAuthApps = {},
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(s(R.string.continue_with_github)).assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("client-9")
        rule.onNodeWithText(s(R.string.continue_with_github)).assertIsEnabled().performClick()
        assertEquals("client-9", used)
    }

    @Test
    fun `the personal token field only appears when asked for`() {
        var signed: String? = null
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                SignInDialog(
                    busy = false,
                    clientId = "client-1",
                    report = null,
                    onContinue = {},
                    onSignIn = { signed = it },
                    onOpenTokens = {},
                    onOpenOAuthApps = {},
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(s(R.string.token_label)).assertDoesNotExist()
        rule.onNodeWithText(s(R.string.use_personal_token)).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("ghp_" + "a".repeat(36))
        rule.onNodeWithText(s(R.string.sign_in)).performScrollTo().assertIsEnabled().performClick()
        assertEquals("ghp_" + "a".repeat(36), signed)
    }

    @Test
    fun `a signed in account shows which permission is missing`() {
        val report = TokenInspector.report("ghp_" + "a".repeat(36), "read:user")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                SignInDialog(
                    busy = false,
                    clientId = "client-1",
                    report = report,
                    onContinue = {},
                    onSignIn = {},
                    onOpenTokens = {},
                    onOpenOAuthApps = {},
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(s(R.string.permission_missing)).assertExists()
        assertNull("the sheet never claims an unknown scope", TokenInspector.report("ghp_" + "a".repeat(36), null).rows.first().granted)
        assertTrue(report.missingRequired.contains("repo"))
    }
}
