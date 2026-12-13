package dev.ultragit.uploader.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Translucent, bordered surfaces with a light-catching edge. Real backdrop blur needs API 31, so the
 * depth here comes from layered gradients that work identically from Android 7 upwards.
 */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    elevated: Boolean = true
): Modifier = composed {
    val tokens = LocalGlass.current
    val fill = if (strong) tokens.surfaceStrong else tokens.surface
    var modifier = this
        .clip(shape)
        .then(
            if (elevated) {
                Modifier.shadow(18.dp, shape, ambientColor = tokens.shadow, spotColor = tokens.shadow)
            } else Modifier
        )
        .background(
            Brush.linearGradient(
                listOf(
                    fill.copy(alpha = (fill.alpha * 1.25f).coerceAtMost(0.98f)),
                    fill.copy(alpha = fill.alpha * 0.72f)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(tokens.highlight, tokens.stroke.copy(alpha = tokens.stroke.alpha * 0.4f))
            ),
            shape = shape
        )
    modifier
}

fun Modifier.softGlow(color: Color, radius: Dp = 26.dp): Modifier = composed {
    this.blur(radius).background(
        Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f))),
        RoundedCornerShape(percent = 50)
    )
}

@Composable
fun AuroraBackground(content: @Composable () -> Unit) {
    val dark = LocalGlass.current.dark
    val base = if (dark) Color(0xFF05080F) else Color(0xFFF3F7FE)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        base,
                        if (dark) Color(0xFF081426) else Color(0xFFE8F1FF),
                        if (dark) Color(0xFF070F1C) else Color(0xFFF7FAFF)
                    )
                )
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Sky.copy(alpha = if (dark) 0.20f else 0.16f), Color.Transparent),
                        center = Offset(180f, 90f),
                        radius = 900f
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Violet.copy(alpha = if (dark) 0.18f else 0.12f), Color.Transparent),
                        center = Offset(1050f, 1500f),
                        radius = 1100f
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Teal.copy(alpha = if (dark) 0.12f else 0.10f), Color.Transparent),
                        center = Offset(200f, 1900f),
                        radius = 800f
                    )
                )
        )
        content()
    }
}
