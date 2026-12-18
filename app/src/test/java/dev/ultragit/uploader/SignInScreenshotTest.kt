package dev.ultragit.uploader

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.ultragit.uploader.core.TokenInspector
import dev.ultragit.uploader.ui.components.DeviceCodeSheet
import dev.ultragit.uploader.ui.components.SignInSheet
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

/** The sheet that explains what the app is about to ask GitHub for, in the three shipped layouts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignInScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun render(dark: Boolean, clientId: String, report: dev.ultragit.uploader.core.TokenReport?) {
        rule.setContent {
            UltraGitTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SignInSheet(
                        busy = false,
                        clientId = clientId,
                        report = report,
                        onContinue = {},
                        onSignIn = {},
                        onOpenTokens = {},
                        onOpenOAuthApps = {}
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
    @Config(qualifiers = "w411dp-h1200dp-mdpi")
    fun connectedAccountCard() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    dev.ultragit.uploader.ui.screens.AccountCard(
                        auth = dev.ultragit.uploader.data.AuthState(
                            login = "write2mustaf-cpu",
                            hasToken = true,
                            scopes = "repo,workflow",
                            report = TokenInspector.report("ghp_" + "a".repeat(36), "repo,workflow")
                        ),
                        onSignIn = {},
                        onSignOut = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        save("37-account-card")
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp-mdpi")
    fun accountCardWithUnknownScopes() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    dev.ultragit.uploader.ui.screens.AccountCard(
                        auth = dev.ultragit.uploader.data.AuthState(
                            login = "write2mustaf-cpu",
                            hasToken = true,
                            scopes = "",
                            report = TokenInspector.report("ghu_" + "b".repeat(36), "")
                        ),
                        onSignIn = {},
                        onSignOut = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        save("38-account-card-app-token")
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp-mdpi")
    fun deviceCodeSheet() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                    DeviceCodeSheet(
                        code = "ABCD-1234",
                        verificationUri = "https://github.com/login/device?user_code=ABCD-1234",
                        waiting = true,
                        expiresInSeconds = 900,
                        onCopy = {},
                        onOpenBrowser = {},
                        onDismiss = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        save("39-device-code")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h1200dp-mdpi")
    fun deviceCodeSheetArabic() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                    DeviceCodeSheet(
                        code = "ABCD-1234",
                        verificationUri = "https://github.com/login/device?user_code=ABCD-1234",
                        waiting = true,
                        expiresInSeconds = 900,
                        onCopy = {},
                        onOpenBrowser = {},
                        onDismiss = {}
                    )
                }
            }
        }
        rule.waitForIdle()
        save("40-device-code-arabic")
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp-mdpi")
    fun firstSignIn() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(dark = false, clientId = "", report = null)
        save("33-sign-in")
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp-mdpi")
    fun connectedWithMissingScope() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(
            dark = false,
            clientId = "Iv1.0a1b2c3d4e5f6a7b",
            report = TokenInspector.report("ghp_" + "a".repeat(36), "workflow")
        )
        save("34-sign-in-missing-repo")
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp-night-mdpi")
    fun signInDark() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(dark = true, clientId = "Iv1.0a1b2c3d4e5f6a7b", report = null)
        save("35-sign-in-dark")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w411dp-h1200dp-mdpi")
    fun signInArabic() {
        assumeTrue("screenshots are opt-in", System.getenv("ULTRAGIT_SCREENSHOTS") == "1")
        render(dark = false, clientId = "Iv1.0a1b2c3d4e5f6a7b", report = null)
        save("36-sign-in-arabic")
    }
}
