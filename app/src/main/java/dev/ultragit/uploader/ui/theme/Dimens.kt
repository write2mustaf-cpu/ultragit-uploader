package dev.ultragit.uploader.ui.theme

import androidx.compose.ui.unit.dp

/**
 * One scale for the whole app. Screens must not invent their own 14.dp or 18.dp paddings: a value
 * that is not on this list is a decision that belongs here instead.
 */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object Radius {
    val chip = 12.dp
    val card = 20.dp
    val sheet = 24.dp
    val pill = 50.dp
}

object Sizes {
    /** Material's minimum touch target: nothing tappable may measure less. */
    val touch = 48.dp
    /** Every primary button in the app is this tall. */
    val button = 56.dp
    val icon = 20.dp
    val logo = 40.dp
    val ring = 96.dp
    val ringCompact = 80.dp
    val statMinHeight = 80.dp
    /** Tablets and landscape stop stretching: content stays a readable column. */
    val contentMaxWidth = 720.dp
    val tileMinHeight = 104.dp
}

/** Page rhythm shared by every destination. */
object Layout {
    val gutter = Space.lg
    val screenTop = Space.sm
    /** Bottom padding for a scrolling list: clears the navigation bar. */
    val screenBottom = 96.dp
    val sectionGap = Space.md
}
