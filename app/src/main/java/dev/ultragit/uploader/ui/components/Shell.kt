package dev.ultragit.uploader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home

import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.LocalGlass
import dev.ultragit.uploader.ui.theme.Radius
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Violet
import dev.ultragit.uploader.ui.theme.glass

/**
 * Numbers with Latin units are reordered by the bidi algorithm inside an Arabic sentence ("0 B/s"
 * becomes "B/s 0"). Isolating them is only needed when the layout is RTL, so LTR text stays plain.
 */
@Composable
fun ltrValue(value: String): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) Formatting.ltr(value) else value

/**
 * Chips that wrap instead of running off the edge. A horizontal scroll hid the last option behind
 * the screen edge, which is exactly where a user cannot reach it in RTL or with a large font.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.sm)
    ) { content() }
}

/** Shared page heading: one type scale, one rhythm, in every destination. */
@Composable
fun ScreenHeading(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(Space.xs))
                // Body copy, not a label: at 200% text a two-line cap turned it into a fragment.
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * The one header for the whole app: logo, product name, what it does, and who is signed in. It owns
 * the status bar inset, so no screen has to guess where the cutout is. Settings lives in the bottom
 * navigation only; a second copy here was pure duplication.
 */
@Composable
fun AppTopBar(
    connected: Boolean,
    login: String?,
    onAccount: () -> Unit,
    modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets.statusBars
) {
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    val showTagline = LocalDensity.current.fontScale < 1.4f
    Box(
        modifier = modifier.fillMaxWidth().windowInsetsPadding(insets),
        contentAlignment = Alignment.Center
    ) {
    Row(
        modifier = Modifier
            .widthIn(max = Sizes.contentMaxWidth)
            .fillMaxWidth()
            .padding(start = Layout.gutter, end = Layout.gutter, top = Space.sm, bottom = Space.xs)
            .testTag("app-top-bar"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(Sizes.logo)
                .clip(RoundedCornerShape(Radius.chip))
                .background(Brush.linearGradient(listOf(Sky, Violet))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.CloudUpload,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (showTagline) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showTagline) {
                Text(
                    text = stringResource(R.string.app_short),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(Space.sm))
        AccountChip(connected = connected, login = login, compact = narrow, onClick = onAccount)
    }
    }
}

/**
 * Who is signed in, in one pill. Long logins are cut, never pushed under the edge; the pill is a
 * full touch target and doubles as the sign-in entry point.
 */
@Composable
private fun AccountChip(connected: Boolean, login: String?, compact: Boolean, onClick: () -> Unit) {
    val label = when {
        connected -> login?.takeIf { it.isNotBlank() } ?: stringResource(R.string.account_signed_in)
        compact -> stringResource(R.string.connect_short)
        else -> stringResource(R.string.connect_github)
    }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = Sizes.touch)
            .glass(shape = RoundedCornerShape(Radius.pill), elevated = false)
            .clip(RoundedCornerShape(Radius.pill))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.md)
            .testTag("account-chip"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (connected) Emerald else MaterialTheme.colorScheme.error)
        )
        Spacer(Modifier.width(Space.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = if (compact) 84.dp else 132.dp)
        )
    }
}

private data class NavTab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    NavTab("home", R.string.nav_home, Icons.Filled.Home),
    NavTab("files", R.string.nav_files, Icons.Filled.Folder),
    NavTab("uploads", R.string.nav_uploads, Icons.Filled.CloudUpload),
    NavTab("ai", R.string.nav_ai, Icons.Filled.AutoAwesome),
    NavTab("repos", R.string.nav_repos, Icons.Filled.Storage),
    NavTab("settings", R.string.nav_settings, Icons.Filled.Settings)
)

/**
 * Floating pill instead of a full-width bar: the aurora background stays visible around it. The pill
 * owns the navigation bar inset, so it clears both gesture and three-button navigation, and every tab
 * is a 48dp target. Labels drop out when the user runs a very large font, which would otherwise be cut
 * in five columns; the icon keeps its description for screen readers.
 */
@Composable
fun FloatingNav(
    current: String,
    activeUploads: Int,
    insets: WindowInsets = WindowInsets.navigationBars,
    onNavigate: (String) -> Unit
) {
    val labelsFit = LocalDensity.current.fontScale < 1.6f
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(insets)
            .padding(horizontal = Space.md, vertical = Space.sm),
        contentAlignment = Alignment.Center
    ) {
    // ~64dp per tab is what the longest label needs; below that the pill is icon-only.
    val roomForLabels = labelsFit && maxWidth >= 64.dp * tabs.size && maxHeight > 480.dp
    Row(
        modifier = Modifier
            .widthIn(max = Sizes.contentMaxWidth)
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(Radius.sheet), strong = true)
            .padding(horizontal = Space.xs, vertical = Space.xs)
            .testTag("bottom-nav"),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val selected = current == tab.route
            val label = stringResource(tab.label)
            val tint by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                tween(180),
                label = "navTint"
            )
            val fill by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                tween(180),
                label = "navFill"
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Sizes.touch)
                    .clip(RoundedCornerShape(Radius.card))
                    .background(fill)
                    .clickable(role = Role.Tab, onClickLabel = label) { onNavigate(tab.route) }
                    .semantics { contentDescription = label }
                    .padding(vertical = Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box {
                    Icon(
                        tab.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    if (tab.route == "uploads" && activeUploads > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ltrValue(activeUploads.coerceAtMost(9).toString()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError
                            )
                        }
                    }
                }
                if (roomForLabels) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    }
}

/** Progress ring with the number that matters in the middle. */
@Composable
fun ProgressRing(
    fraction: Float,
    size: Dp,
    stroke: Dp = 9.dp,
    color: Color = Sky,
    track: Color = LocalGlass.current.stroke,
    content: @Composable () -> Unit
) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(400), label = "ring")
    Box(contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size)) {
            val inset = stroke.toPx() / 2
            val arcSize = Size(this.size.width - stroke.toPx(), this.size.height - stroke.toPx())
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
            )
            if (animated > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(color, color.copy(alpha = 0.55f), color)),
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/**
 * The one card that answers "what is happening right now": overall progress, live speed, remaining
 * time and bytes, in a single glance.
 */
@Composable
fun HeroTransfer(
    fraction: Float,
    headline: String,
    speed: String,
    eta: String?,
    transferred: String,
    total: String,
    active: Boolean,
    sparkline: @Composable () -> Unit
) {
    GlassCard(strong = true, contentPadding = PaddingValues(Space.lg)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            // With a 200% font the ring and the numbers cannot share a line without breaking "MiB/s"
            // across two rows, so the card stacks instead of squeezing.
            val stacked = fontScale >= 1.4f || maxWidth < 340.dp
            val bigFont = fontScale >= 1.4f
            val ringSize = if (maxWidth < 340.dp) Sizes.ringCompact else Sizes.ring

            val ring: @Composable () -> Unit = {
                ProgressRing(
                    fraction = fraction,
                    size = ringSize,
                    color = if (active) Sky else Emerald
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = ltrValue("${(fraction.coerceIn(0f, 1f) * 100).toInt()}%"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        // The caption does not fit inside the ring once the font is doubled.
                        if (!bigFont) {
                            Text(
                                text = stringResource(if (active) R.string.dash_running else R.string.dash_idle_short),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val texts: @Composable () -> Unit = {
                Column {
                    Text(
                        text = ltrValue(speed),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(Space.sm))
                    Text(
                        text = ltrValue("$transferred / $total"),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (eta != null) {
                        Text(
                            text = eta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (stacked) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ring()
                    Spacer(Modifier.height(Space.md))
                    Box(Modifier.fillMaxWidth()) { texts() }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ring()
                    Spacer(Modifier.width(Space.lg))
                    Box(Modifier.weight(1f)) { texts() }
                }
            }

            if (active || fraction > 0f) {
                Spacer(Modifier.height(Space.md))
                sparkline()
            }
        }
    }
}

/** A tappable shortcut tile: icon, title, one line of context. */
@Composable
fun ActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .heightIn(min = Sizes.tileMinHeight)
            .clip(RoundedCornerShape(Radius.card))
            .glass(shape = RoundedCornerShape(Radius.card))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Space.md)
    ) {
        IconBubble(icon, tint, size = 36.dp)
        Spacer(Modifier.height(Space.sm))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Inline message with a colour that carries meaning, used for failures and warnings. */
@Composable
fun Banner(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(Radius.chip), elevated = false)
            .background(tint.copy(alpha = 0.10f), RoundedCornerShape(Radius.chip))
            .padding(horizontal = Space.md, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(Space.md))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        action?.invoke()
    }
}

/** Consistent empty state: icon, one sentence, optional call to action. */
@Composable
fun EmptyBlock(
    icon: ImageVector,
    title: String,
    body: String,
    tint: Color = Indigo,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(Radius.card), elevated = false)
            .padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconBubble(icon, tint, size = 44.dp)
        Spacer(Modifier.height(Space.md))
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(Space.md))
            action()
        }
    }
}
