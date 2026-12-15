package dev.ultragit.uploader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalLayoutDirection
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
import dev.ultragit.uploader.ui.theme.LocalGlass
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
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

/** The wordmark strip that sits above every destination. */
@Composable
fun AppTopBar(
    connected: Boolean,
    login: String?,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Sky, Violet))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "UltraGit",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.app_short),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier
                .glass(shape = RoundedCornerShape(50), elevated = false)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (connected) Emerald else MaterialTheme.colorScheme.error)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (connected) (login ?: "") else stringResource(R.string.not_connected),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .glass(shape = CircleShape, elevated = false)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = stringResource(R.string.nav_settings),
                modifier = Modifier.size(19.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class NavTab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    NavTab("home", R.string.nav_home, Icons.Filled.Home),
    NavTab("files", R.string.nav_files, Icons.Filled.Folder),
    NavTab("uploads", R.string.nav_uploads, Icons.Filled.CloudUpload),
    NavTab("repos", R.string.nav_repos, Icons.Filled.Storage),
    NavTab("settings", R.string.nav_settings, Icons.Filled.Settings)
)

/** Floating pill instead of a full-width bar: the aurora background stays visible around it. */
@Composable
fun FloatingNav(current: String, activeUploads: Int, onNavigate: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .glass(shape = RoundedCornerShape(26.dp), strong = true)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val selected = current == tab.route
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
                    .clip(RoundedCornerShape(20.dp))
                    .background(fill)
                    .clickable { onNavigate(tab.route) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box {
                    Icon(
                        tab.icon,
                        contentDescription = stringResource(tab.label),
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
                                text = activeUploads.coerceAtMost(9).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(tab.label),
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 1
                )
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
    GlassCard(strong = true, contentPadding = PaddingValues(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                fraction = fraction,
                size = 96.dp,
                color = if (active) Sky else Emerald
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = ltrValue("${(fraction.coerceIn(0f, 1f) * 100).toInt()}%"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(if (active) R.string.dash_running else R.string.dash_idle_short),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ltrValue(speed),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = ltrValue("$transferred / $total"),
                    style = MaterialTheme.typography.labelMedium
                )
                if (eta != null) {
                    Text(
                        text = eta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (active || fraction > 0f) {
            Spacer(Modifier.height(12.dp))
            sparkline()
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
            .clip(RoundedCornerShape(22.dp))
            .glass(shape = RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        IconBubble(icon, tint, size = 36.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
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
            .glass(shape = RoundedCornerShape(18.dp), elevated = false)
            .background(tint.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(10.dp))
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
            .glass(shape = RoundedCornerShape(22.dp), elevated = false)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconBubble(icon, tint, size = 44.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(3.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            action()
        }
    }
}
