package dev.ultragit.uploader.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The UI is drawn on translucent glass, so contrast has to be computed from the tokens rather than
 * read off a screenshot: composite the surface over the background, then apply WCAG 2.1.
 *
 * This is the test the 2.0.8 dark-theme defect would have failed.
 */
class ContrastTest {

    private fun composite(fg: Color, bg: Color): Color {
        val a = fg.alpha
        return Color(
            red = fg.red * a + bg.red * (1 - a),
            green = fg.green * a + bg.green * (1 - a),
            blue = fg.blue * a + bg.blue * (1 - a)
        )
    }

    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }

    private fun luminance(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun card(dark: Boolean): Color =
        composite(glassTokensFor(dark).surfaceStrong, schemeFor(dark).background)

    private fun check(label: String, fg: Color, bg: Color, min: Double) {
        val r = ratio(fg, bg)
        assertTrue("$label is ${"%.2f".format(r)}:1, needs $min:1", r >= min)
    }

    @Test
    fun `body text clears 4_5 to 1 in both themes`() {
        listOf(true, false).forEach { dark ->
            val scheme = schemeFor(dark)
            val bg = card(dark)
            check("onSurface (dark=$dark)", scheme.onSurface, bg, 4.5)
            check("onSurfaceVariant (dark=$dark)", scheme.onSurfaceVariant, bg, 4.5)
            check("error (dark=$dark)", scheme.error, bg, 4.5)
        }
    }

    @Test
    fun `button text clears 4_5 to 1`() {
        listOf(true, false).forEach { dark ->
            val scheme = schemeFor(dark)
            check("onPrimary (dark=$dark)", scheme.onPrimary, scheme.primary, 4.5)
            check("onSecondary (dark=$dark)", scheme.onSecondary, scheme.secondary, 4.5)
        }
    }

    /** Status pills paint the accent on a 14% wash of the same accent. */
    @Test
    fun `accent pills clear 4_5 to 1`() {
        listOf(true, false).forEach { dark ->
            val glass = card(dark)
            Accents.forEach { accent ->
                val wash = composite(accent.copy(alpha = 0.14f), glass)
                val text = tintFor(accent, dark)
                check("pill ${accent.value} (dark=$dark)", text, wash, 4.5)
            }
        }
    }

    /** Icons only need 3:1, but they sit on a stronger 26% wash. */
    @Test
    fun `icon bubbles clear 3 to 1`() {
        listOf(true, false).forEach { dark ->
            val glass = card(dark)
            Accents.forEach { accent ->
                val wash = composite(accent.copy(alpha = 0.26f), glass)
                val icon = tintFor(accent, dark)
                check("icon ${accent.value} (dark=$dark)", icon, wash, 3.0)
            }
        }
    }
}
