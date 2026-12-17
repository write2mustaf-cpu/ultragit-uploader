package dev.ultragit.uploader.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val Sky = Color(0xFF38BDF8)
val Teal = Color(0xFF2DD4BF)
val Indigo = Color(0xFF818CF8)
val Violet = Color(0xFFA78BFA)
val Amber = Color(0xFFFBBF24)
val Rose = Color(0xFFFB7185)
val Emerald = Color(0xFF34D399)

internal val Accents = listOf(Sky, Teal, Indigo, Violet, Amber, Rose, Emerald)

internal val DarkScheme = darkColorScheme(
    primary = Sky,
    onPrimary = Color(0xFF04121F),
    primaryContainer = Color(0xFF0C3A55),
    onPrimaryContainer = Color(0xFFD9F2FF),
    secondary = Teal,
    onSecondary = Color(0xFF03201C),
    tertiary = Indigo,
    background = Color(0xFF060A14),
    onBackground = Color(0xFFEAF2FF),
    surface = Color(0xFF0B1220),
    onSurface = Color(0xFFEAF2FF),
    surfaceVariant = Color(0xFF162033),
    onSurfaceVariant = Color(0xFFA9BAD3),
    outline = Color(0xFF33415A),
    error = Rose,
    onError = Color(0xFF2A0710)
)

internal val LightScheme = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6ECFF),
    onPrimaryContainer = Color(0xFF00263D),
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    tertiary = Color(0xFF4338CA),
    background = Color(0xFFF1F5FD),
    onBackground = Color(0xFF0B1526),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B1526),
    surfaceVariant = Color(0xFFE3EBF7),
    onSurfaceVariant = Color(0xFF41526B),
    outline = Color(0xFFB4C3D8),
    error = Color(0xFFB91C1C),
    onError = Color.White
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, letterSpacing = 0.4.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Immutable
data class GlassTokens(
    val dark: Boolean,
    val surface: Color,
    val surfaceStrong: Color,
    val stroke: Color,
    val highlight: Color,
    val shadow: Color
)

val LocalGlass = staticCompositionLocalOf {
    GlassTokens(
        dark = true,
        surface = Color.White.copy(alpha = 0.06f),
        surfaceStrong = Color.White.copy(alpha = 0.11f),
        stroke = Color.White.copy(alpha = 0.18f),
        highlight = Color.White.copy(alpha = 0.30f),
        shadow = Color.Black.copy(alpha = 0.35f)
    )
}

/**
 * Status and navigation bar icons follow the app theme, not the system one: a user who picked the
 * light theme in the app while the phone is dark still needs dark icons on a light bar.
 */
@Composable
fun SystemBarsEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = (view.context as? Activity)?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }
}

internal fun schemeFor(dark: Boolean): ColorScheme = if (dark) DarkScheme else LightScheme

internal fun glassTokensFor(dark: Boolean): GlassTokens = if (dark) DarkTokens else LightTokens

private val DarkTokens = GlassTokens(
    dark = true,
    surface = Color(0xFF0E1728).copy(alpha = 0.62f),
    surfaceStrong = Color(0xFF152138).copy(alpha = 0.85f),
    stroke = Color.White.copy(alpha = 0.13f),
    highlight = Color.White.copy(alpha = 0.22f),
    shadow = Color.Black.copy(alpha = 0.45f)
)

private val LightTokens = GlassTokens(
    dark = false,
    surface = Color.White.copy(alpha = 0.68f),
    surfaceStrong = Color.White.copy(alpha = 0.90f),
    stroke = Color(0xFF1D4ED8).copy(alpha = 0.10f),
    highlight = Color.White.copy(alpha = 0.95f),
    shadow = Color(0xFF1E3A8A).copy(alpha = 0.12f)
)

/**
 * Accents are painted as text and icons on a low-alpha wash of themselves. On a light surface the
 * pastel lands at 1.5–2.5:1, so it is mixed toward the ink colour; on dark, indigo lands at 4.47:1,
 * just under AA, so every accent is lifted slightly. `ContrastTest` holds both directions.
 */
internal fun tintFor(color: Color, dark: Boolean): Color =
    if (dark) lerp(color, Color.White, 0.12f) else lerp(color, LightScheme.onSurface, 0.55f)

@Composable
fun tintOnSurface(color: Color): Color = tintFor(color, LocalGlass.current.dark)

@Composable
fun UltraGitTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val tokens = glassTokensFor(darkTheme)
    SystemBarsEffect(darkTheme)
    MaterialTheme(
        colorScheme = schemeFor(darkTheme),
        typography = AppTypography,
        shapes = AppShapes
    ) {
        // The app draws glass instead of Material surfaces, so nothing ever set the content colour and
        // text fell back to Compose's default black — invisible on a dark card.
        CompositionLocalProvider(
            LocalGlass provides tokens,
            LocalContentColor provides MaterialTheme.colorScheme.onSurface
        ) { content() }
    }
}
