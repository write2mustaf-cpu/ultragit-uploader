package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalDensity
import dev.ultragit.uploader.ui.theme.tintOnSurface
import dev.ultragit.uploader.ui.theme.Layout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ui.theme.CardTone
import dev.ultragit.uploader.ui.theme.LocalSurfaces
import dev.ultragit.uploader.ui.theme.Radius
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.card
import dev.ultragit.uploader.ui.components.AppCard

/**
 * The app's card: a white 20dp surface with a hairline border. [strong] paints the slightly darker
 * cream fill used for the hero card; [elevated] adds a 2dp shadow for surfaces that float over content.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(Space.lg),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .card(
                tone = if (strong) CardTone.Alt else CardTone.Surface,
                elevated = elevated
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)
        )
        action?.invoke()
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.heightIn(min = Sizes.statMinHeight),
        contentPadding = PaddingValues(Space.md)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(Radius.chip))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ltrValue(value),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Two lines always: a one-line label next to a two-line one used to shift the
                    // numbers out of alignment across the row.
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** One dashboard number: what it counts, the number, and the accent that identifies it. */
data class StatSpec(
    val label: String,
    val value: String,
    val icon: ImageVector,
    val tint: Color
)

/**
 * The dashboard grid. Two columns while the labels fit; below 300dp or at a 200% font a label such
 * as "Failures" cannot be broken across a half-width tile, so the grid falls back to one column.
 */
@Composable
fun StatGrid(items: List<StatSpec>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 300.dp && LocalDensity.current.fontScale < 1.6f
        Column(verticalArrangement = Arrangement.spacedBy(Layout.sectionGap)) {
            if (twoColumns) {
                items.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(Layout.sectionGap)
                    ) {
                        pair.forEach { spec ->
                            StatTile(
                                label = spec.label,
                                value = spec.value,
                                icon = spec.icon,
                                tint = spec.tint,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            } else {
                items.forEach { spec ->
                    StatTile(
                        label = spec.label,
                        value = spec.value,
                        icon = spec.icon,
                        tint = spec.tint,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * A number that only makes sense with its ceiling: "4962 / 5000" is the GitHub API budget, not disk
 * space. The card states what is being counted, draws the proportion and says when it refills.
 */
@Composable
fun MeterCard(
    title: String,
    value: String,
    fraction: Float,
    caption: String?,
    tint: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    AppCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, tint, size = 34.dp)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = ltrValue(value),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(Space.md))
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(Radius.pill)),
            color = tint,
            trackColor = tint.copy(alpha = 0.16f)
        )
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(Space.sm))
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 66.dp,
    stroke: Dp = 7.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
    content: @Composable BoxScope.() -> Unit = {}
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(size)) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(this.size.width - strokePx, this.size.height - strokePx),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(color, color.copy(alpha = 0.55f), color)),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(this.size.width - strokePx, this.size.height - strokePx),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        content()
    }
}

@Composable
fun SpeedSparkline(
    samples: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val data = if (samples.size >= 2) samples else listOf(0f, 0f)
    if (data.all { it <= 0.5f }) {
        // A flat line reads as a stalled progress bar; say what is actually true instead.
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.dash_no_traffic),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    Canvas(modifier = modifier) {
        val maxValue = (data.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val stepX = size.width / (data.size - 1).coerceAtLeast(1)
        val path = Path()
        val fill = Path()
        data.forEachIndexed { index, value ->
            val x = index * stepX
            val y = size.height - (value / maxValue) * size.height * 0.86f - size.height * 0.05f
            if (index == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, size.height)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(size.width, size.height)
        fill.close()
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), Color.Transparent))
        )
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(listOf(color.copy(alpha = 0.65f), color)),
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )
        val lastY = size.height - ((data.last() / maxValue) * size.height * 0.86f) - size.height * 0.05f
        drawCircle(color = color, radius = 3.2.dp.toPx(), center = Offset(size.width, lastY))
    }
}

enum class PartVisual { Pending, Active, Done, Failed }

@Composable
fun PartGrid(
    states: List<PartVisual>,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    doneColor: Color = LocalSurfaces.current.success,
    failedColor: Color = MaterialTheme.colorScheme.error
) {
    val tokens = LocalSurfaces.current
    Canvas(modifier = modifier.fillMaxWidth().height(if (states.size <= 8) 26.dp else 44.dp)) {
        if (states.isEmpty()) return@Canvas
        val columns = if (states.size <= 16) 8 else 16
        val rows = ((states.size + columns - 1) / columns).coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val cellW = (size.width - gap * (columns - 1)) / columns
        val cellH = (size.height - gap * (rows - 1)) / rows
        states.forEachIndexed { index, state ->
            val col = index % columns
            val row = index / columns
            val color = when (state) {
                PartVisual.Pending -> tokens.border.copy(alpha = 0.55f)
                PartVisual.Active -> activeColor
                PartVisual.Done -> doneColor
                PartVisual.Failed -> failedColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(col * (cellW + gap), row * (cellH + gap)),
                size = Size(cellW, cellH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(minOf(cellW, cellH) * 0.28f)
            )
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tintOnSurface(color),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = Space.lg)
        )
        Spacer(Modifier.height(Space.xs))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = Space.lg)
        )
        if (action != null) {
            Spacer(Modifier.height(Space.md))
            action()
        }
    }
}

@Composable
fun IconBubble(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 38.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(
                Brush.linearGradient(listOf(tint.copy(alpha = 0.26f), tint.copy(alpha = 0.10f)))
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tintOnSurface(tint), modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

/**
 * One permission, as the sign-in sheet explains it and as the account card reports it.
 * `granted == null` means GitHub sent no scope header, so the row shows a neutral marker instead of
 * claiming the permission is missing.
 */
@Composable
fun PermissionRow(
    title: String,
    body: String,
    required: Boolean,
    granted: Boolean?,
    modifier: Modifier = Modifier
) {
    val surfaces = LocalSurfaces.current
    val marker = when (granted) {
        true -> Icons.Filled.Check
        false -> Icons.Filled.Close
        null -> Icons.Outlined.RadioButtonUnchecked
    }
    val markerColor = when (granted) {
        true -> surfaces.success
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(marker, contentDescription = null, tint = markerColor, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusPill(
            text = when {
                granted == true -> stringResource(R.string.permission_granted)
                !required -> stringResource(R.string.permission_optional)
                granted == false -> stringResource(R.string.permission_missing)
                else -> stringResource(R.string.permission_required)
            },
            color = when {
                granted == true -> surfaces.success
                granted == false && required -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
