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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Which of the two cream fills a card uses. */
enum class CardTone { Surface, Alt, Clear }

/**
 * A Material 3 card: a flat fill, a hairline border and, only when asked for, a 2dp shadow. The old
 * translucent "glass" gradient is gone — depth now comes from the border, which reads the same on a
 * cream phone in daylight and costs nothing to draw.
 */
fun Modifier.card(
    shape: Shape = RoundedCornerShape(Radius.card),
    tone: CardTone = CardTone.Surface,
    elevated: Boolean = false,
    outline: Boolean = true
): Modifier = composed {
    val surfaces = LocalSurfaces.current
    val fill = when (tone) {
        CardTone.Surface -> surfaces.card
        CardTone.Alt -> surfaces.cardAlt
        CardTone.Clear -> Color.Transparent
    }
    var result = this.clip(shape)
    if (elevated) {
        result = result.shadow(
            elevation = 2.dp,
            shape = shape,
            ambientColor = Color(0x1F2B1A10),
            spotColor = Color(0x142B1A10)
        )
    }
    result = result.background(fill)
    if (outline) result = result.border(1.dp, surfaces.border, shape)
    result
}

/** The page background: one flat cream, no gradients, so text contrast is predictable. */
@Composable
fun CreamBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
}
