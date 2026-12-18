package dev.ultragit.uploader.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.ultragit.uploader.ui.theme.motionMillis
import androidx.compose.runtime.getValue

/**
 * The cream palette, in one place. Screens never write a colour: they read [MaterialTheme.colorScheme]
 * or the semantic surfaces from [LocalSurfaces], so a value that is wrong here is wrong everywhere and
 * fixed once.
 */
internal object Cream {
    val background = Color(0xFFFFF8F3)
    val surface = Color(0xFFFFFFFF)
    val surfaceAlt = Color(0xFFF6EBE1)
    val primary = Color(0xFF8B5220)
    val onPrimary = Color(0xFFFFFFFF)
    val primaryContainer = Color(0xFFF1DFCC)
    val onPrimaryContainer = Color(0xFF4A2A10)
    val ink = Color(0xFF2B1A10)
    val inkMuted = Color(0xFF6B5748)
    val border = Color(0xFFE8D9CB)
    val secondary = Color(0xFF7A6248)
    val secondaryContainer = Color(0xFFF3E6D8)
    val onSecondaryContainer = Color(0xFF3B2A1B)
    val success = Color(0xFF4F7A4A)
    val warning = Color(0xFFB7791F)
    val danger = Color(0xFFB4453A)
}

/** The same warmth with the lights off: cocoa browns, never blue-black. */
internal object Cocoa {
    val background = Color(0xFF1A120C)
    val surface = Color(0xFF231A13)
    val surfaceAlt = Color(0xFF2C211A)
    val primary = Color(0xFFE2B183)
    val onPrimary = Color(0xFF3A2210)
    val primaryContainer = Color(0xFF57391F)
    val onPrimaryContainer = Color(0xFFF8E5D0)
    val ink = Color(0xFFF4E8DC)
    val inkMuted = Color(0xFFCBB8A7)
    val border = Color(0xFF4A3A2D)
    val secondary = Color(0xFFD8BFA4)
    val secondaryContainer = Color(0xFF3A2C21)
    val onSecondaryContainer = Color(0xFFF0DFCE)
    val success = Color(0xFF9CC08F)
    val warning = Color(0xFFE0B15C)
    val danger = Color(0xFFE9A097)
}

/**
 * Named accents still describe what a row *means* (a file, a warning, a finished task), but every one
 * of them is now a warm earth tone so no screen can reintroduce a cool colour of its own.
 */
val Sky = Cream.primary
val Teal = Color(0xFF4F6B4F)
val Indigo = Cream.inkMuted
val Violet = Color(0xFF7B5B52)
val Amber = Cream.warning
val Rose = Cream.danger
val Emerald = Cream.success

internal val Accents = listOf(Sky, Teal, Indigo, Violet, Amber, Rose, Emerald)

internal val CreamLightScheme = lightColorScheme(
    primary = Cream.primary,
    onPrimary = Cream.onPrimary,
    primaryContainer = Cream.primaryContainer,
    onPrimaryContainer = Cream.onPrimaryContainer,
    inversePrimary = Cocoa.primary,
    secondary = Cream.secondary,
    onSecondary = Color.White,
    secondaryContainer = Cream.secondaryContainer,
    onSecondaryContainer = Cream.onSecondaryContainer,
    tertiary = Cream.success,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE8D5),
    onTertiaryContainer = Color(0xFF2A3A26),
    background = Cream.background,
    onBackground = Cream.ink,
    surface = Cream.surface,
    onSurface = Cream.ink,
    surfaceVariant = Cream.surfaceAlt,
    onSurfaceVariant = Cream.inkMuted,
    surfaceTint = Cream.primary,
    surfaceBright = Color(0xFFFFFDFB),
    surfaceDim = Color(0xFFF3E7DB),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFBF7),
    surfaceContainer = Cream.surfaceAlt,
    surfaceContainerHigh = Color(0xFFF2E5D8),
    surfaceContainerHighest = Color(0xFFEDDFD0),
    outline = Cream.border,
    outlineVariant = Color(0xFFF1E4D8),
    error = Cream.danger,
    onError = Color.White,
    errorContainer = Color(0xFFF8E0DB),
    onErrorContainer = Color(0xFF5A1E17),
    inverseSurface = Color(0xFF3A2A1E),
    inverseOnSurface = Color(0xFFF8EDE3),
    scrim = Cream.ink
)

internal val CocoaDarkScheme = darkColorScheme(
    primary = Cocoa.primary,
    onPrimary = Cocoa.onPrimary,
    primaryContainer = Cocoa.primaryContainer,
    onPrimaryContainer = Cocoa.onPrimaryContainer,
    inversePrimary = Cream.primary,
    secondary = Cocoa.secondary,
    onSecondary = Color(0xFF3A2C1E),
    secondaryContainer = Cocoa.secondaryContainer,
    onSecondaryContainer = Cocoa.onSecondaryContainer,
    tertiary = Cocoa.success,
    onTertiary = Color(0xFF22301F),
    tertiaryContainer = Color(0xFF35492F),
    onTertiaryContainer = Color(0xFFDCEBD4),
    background = Cocoa.background,
    onBackground = Cocoa.ink,
    surface = Cocoa.surface,
    onSurface = Cocoa.ink,
    surfaceVariant = Cocoa.surfaceAlt,
    onSurfaceVariant = Cocoa.inkMuted,
    surfaceTint = Cocoa.primary,
    surfaceBright = Color(0xFF3A2C22),
    surfaceDim = Color(0xFF140E09),
    surfaceContainerLowest = Color(0xFF130D08),
    surfaceContainerLow = Color(0xFF1F1610),
    surfaceContainer = Cocoa.surface,
    surfaceContainerHigh = Cocoa.surfaceAlt,
    surfaceContainerHighest = Color(0xFF382A21),
    outline = Cocoa.border,
    outlineVariant = Color(0xFF3A2C22),
    error = Cocoa.danger,
    onError = Color(0xFF45120D),
    errorContainer = Color(0xFF5E2A24),
    onErrorContainer = Color(0xFFFBDDD7),
    inverseSurface = Cocoa.ink,
    inverseOnSurface = Cocoa.background,
    scrim = Color.Black
)

/**
 * Titles are Medium, body copy is Regular, and nothing is smaller than 11sp: the scale has to stay
 * readable on a 5" phone at arm's length.
 */
private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 32.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.2.sp)
)

/** 20dp cards, 24dp dialogs and sheets, full pills for buttons. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Surfaces the palette needs but Material does not name: the two card fills, the hairline border and
 * the status colours. Read through [LocalSurfaces]; never re-declared in a screen.
 */
@Immutable
data class AppSurfaces(
    val dark: Boolean,
    val card: Color,
    val cardAlt: Color,
    val border: Color,
    val success: Color,
    val warning: Color,
    val danger: Color
)

internal val CreamSurfaces = AppSurfaces(
    dark = false,
    card = Cream.surface,
    cardAlt = Cream.surfaceAlt,
    border = Cream.border,
    success = Cream.success,
    warning = Cream.warning,
    danger = Cream.danger
)

internal val CocoaSurfaces = AppSurfaces(
    dark = true,
    card = Cocoa.surface,
    cardAlt = Cocoa.surfaceAlt,
    border = Cocoa.border,
    success = Cocoa.success,
    warning = Cocoa.warning,
    danger = Cocoa.danger
)

val LocalSurfaces = staticCompositionLocalOf { CreamSurfaces }

/** Kept for the contrast test and the progress tracks: the card fill a widget is drawn on. */
@Immutable
data class GlassTokens(val dark: Boolean, val surface: Color, val surfaceStrong: Color, val stroke: Color)

internal fun surfacesFor(dark: Boolean): AppSurfaces = if (dark) CocoaSurfaces else CreamSurfaces

internal fun glassTokensFor(dark: Boolean): GlassTokens {
    val surfaces = surfacesFor(dark)
    return GlassTokens(dark = dark, surface = surfaces.cardAlt, surfaceStrong = surfaces.card, stroke = surfaces.border)
}

/**
 * True when the phone has not asked for reduced motion. Every animation in the app is built from
 * [motionMillis], so honouring the system switch is one decision, not twenty.
 */
val LocalMotion = staticCompositionLocalOf { true }

@Composable
fun motionMillis(duration: Int): Int = if (LocalMotion.current) duration else 0

@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        scale != 0f
    }
}

/** A value that animates, or snaps when motion is off. */
@Composable
fun animatedFraction(target: Float, duration: Int = 400): Float {
    val enabled = LocalMotion.current
    val value by animateFloatAsState(
        targetValue = target.coerceIn(0f, 1f),
        animationSpec = tween(if (enabled) duration else 0),
        label = "fraction"
    )
    return value
}

/**
 * Status and navigation bar icons follow the app theme, not the system one: a user who picked the
 * cream theme while the phone is dark still needs dark icons on a light bar. The bar colours
 * themselves are the theme background, so the system chrome is cream too.
 */
@Composable
fun SystemBarsEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = (view.context as? Activity)?.window ?: return
    val background = schemeFor(darkTheme).background
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(background.toArgb()))
        @Suppress("DEPRECATION")
        run {
            // Ignored under edge-to-edge on 35+, where the cream background shows through instead.
            window.statusBarColor = background.toArgb()
            window.navigationBarColor = background.toArgb()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }
}

internal fun schemeFor(dark: Boolean): ColorScheme = if (dark) CocoaDarkScheme else CreamLightScheme

/**
 * Accents are painted as text and icons on a low-alpha wash of themselves, so they are mixed toward
 * the ink colour (light) or lifted toward white (dark) until the wash carries them. `ContrastTest`
 * holds both directions at WCAG AA.
 */
internal fun tintFor(color: Color, dark: Boolean): Color =
    if (dark) lerp(color, Color.White, 0.40f) else lerp(color, Cream.ink, 0.28f)

@Composable
fun tintOnSurface(color: Color): Color = tintFor(color, LocalSurfaces.current.dark)

@Composable
fun UltraGitTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val surfaces = surfacesFor(darkTheme)
    val motion = rememberMotionEnabled()
    SystemBarsEffect(darkTheme)
    MaterialTheme(
        colorScheme = schemeFor(darkTheme),
        typography = AppTypography,
        shapes = AppShapes
    ) {
        CompositionLocalProvider(
            LocalSurfaces provides surfaces,
            LocalMotion provides motion,
            // Cards paint their own fill, so nothing else would set the content colour.
            LocalContentColor provides MaterialTheme.colorScheme.onSurface
        ) { content() }
    }
}
