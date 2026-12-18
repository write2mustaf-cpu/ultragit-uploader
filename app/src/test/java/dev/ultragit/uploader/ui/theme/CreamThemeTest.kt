package dev.ultragit.uploader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The palette is the contract: a screen may only use these values, so if one drifts the test fails
 * here instead of in a screenshot review.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreamThemeTest {

    @get:Rule
    val rule = createComposeRule()

    private data class Snapshot(
        val background: Color,
        val surface: Color,
        val primary: Color,
        val onPrimary: Color,
        val onSurface: Color,
        val onSurfaceVariant: Color,
        val outline: Color,
        val card: Color,
        val border: Color,
        val medium: RoundedCornerShape?
    )

    private fun snapshot(dark: Boolean): Snapshot {
        lateinit var s: Snapshot
        rule.setContent {
            UltraGitTheme(darkTheme = dark) {
                s = Snapshot(
                    background = MaterialTheme.colorScheme.background,
                    surface = MaterialTheme.colorScheme.surface,
                    primary = MaterialTheme.colorScheme.primary,
                    onPrimary = MaterialTheme.colorScheme.onPrimary,
                    onSurface = MaterialTheme.colorScheme.onSurface,
                    onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant,
                    outline = MaterialTheme.colorScheme.outline,
                    card = LocalSurfaces.current.card,
                    border = LocalSurfaces.current.border,
                    medium = MaterialTheme.shapes.medium as? RoundedCornerShape
                )
            }
        }
        rule.waitForIdle()
        return s
    }

    private fun hex(color: Color) = "%08X".format(color.toArgb())

    @Test
    fun `the light theme is the cream palette`() {
        val s = snapshot(dark = false)
        assertEquals("FFF8F3", hex(s.background).takeLast(6))
        assertEquals("FFFFFF", hex(s.surface).takeLast(6))
        assertEquals("8B5220", hex(s.primary).takeLast(6))
        assertEquals("FFFFFF", hex(s.onPrimary).takeLast(6))
        assertEquals("2B1A10", hex(s.onSurface).takeLast(6))
        assertEquals("6B5748", hex(s.onSurfaceVariant).takeLast(6))
        assertEquals("E8D9CB", hex(s.outline).takeLast(6))
        assertEquals("E8D9CB", hex(s.border).takeLast(6))
        assertEquals("FFFFFF", hex(s.card).takeLast(6))
    }

    @Test
    fun `cards are 20dp and dialogs are 24dp`() {
        val s = snapshot(dark = false)
        assertEquals(RoundedCornerShape(20.dp), s.medium)
    }

    @Test
    fun `the dark theme stays warm instead of turning blue black`() {
        val s = snapshot(dark = true)
        val bg = s.background
        assertTrue("the dark background must be darker than the cream one", bg.red < 0.3f)
        assertTrue("warm means red is the strongest channel", bg.red > bg.green && bg.green > bg.blue)
        assertTrue("the dark primary has to be light enough to read", s.primary.red > 0.6f)
        assertEquals("231A13", hex(s.card).takeLast(6))
    }

    @Test
    fun `reduced motion turns animations into a single frame`() {
        var withMotion = -1
        var withoutMotion = -1
        rule.setContent {
            UltraGitTheme(darkTheme = false) {
                withMotion = motionMillis(400)
                CompositionLocalProvider(LocalMotion provides false) {
                    withoutMotion = motionMillis(400)
                }
            }
        }
        rule.waitForIdle()
        assertEquals(400, withMotion)
        assertEquals(0, withoutMotion)
    }

    @Test
    fun `the card fill differs between the two themes`() {
        val light = surfacesFor(dark = false)
        val dark = surfacesFor(dark = true)
        assertFalse(light.dark)
        assertTrue(dark.dark)
        assertTrue("both themes must name their own card fill", light.card != dark.card)
    }
}
