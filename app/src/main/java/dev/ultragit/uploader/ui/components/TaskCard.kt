package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.ui.statusColor
import dev.ultragit.uploader.ui.statusText
import dev.ultragit.uploader.upload.TaskProgress
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.glass
import androidx.compose.foundation.shape.RoundedCornerShape

@Composable
fun TaskCard(
    task: UploadTaskEntity,
    live: TaskProgress?,
    parts: List<PartEntity>,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val uploaded = live?.uploadedBytes ?: task.uploadedBytes
    val total = task.fileSize.coerceAtLeast(1L)
    val fraction = (uploaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val speed = live?.speedBps ?: task.speedBps.toDouble()
    val active = task.status.let {
        it == TaskStatus.PREPARING.name || it == TaskStatus.HASHING.name ||
            it == TaskStatus.UPLOADING.name || it == TaskStatus.VERIFYING.name
    }
    val color = statusColor(task.status)
    val partStates = parts.map { part ->
        when (part.status) {
            "VERIFIED", "UPLOADED" -> PartVisual.Done
            "UPLOADING" -> PartVisual.Active
            "FAILED" -> PartVisual.Failed
            else -> PartVisual.Pending
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(22.dp))
            .padding(PaddingValues(horizontal = 14.dp, vertical = 13.dp))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(progress = fraction, size = if (compact) 48.dp else 56.dp, stroke = 5.dp, color = color) {
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ltrValue(task.fileName),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        statusText(task.status),
                        color,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = ltrValue(Formatting.range(uploaded, task.fileSize)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ltrValue("${task.owner}/${task.repo} · ${task.branch}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (speed > 0 && active) {
                        Text(
                            text = ltrValue(Formatting.speed(speed)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            TaskActions(task, active, onPause, onResume, onCancel, onRetry, onRemove)
        }

        if (parts.size > 1) {
            Spacer(Modifier.height(10.dp))
            PartGrid(states = partStates, activeColor = color)
        }

        if (active && speed > 0) {
            Spacer(Modifier.height(6.dp))
            val remaining = (total - uploaded).coerceAtLeast(0)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringEta(remaining, speed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${task.completedParts}/${task.totalParts}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!task.error.isNullOrBlank() && task.status == TaskStatus.FAILED.name) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = task.error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TaskActions(
    task: UploadTaskEntity,
    active: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when {
            active -> {
                IconButton(onClick = onPause, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            task.status == TaskStatus.PAUSED.name || task.status == TaskStatus.QUEUED.name -> {
                IconButton(onClick = onResume, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            task.status == TaskStatus.FAILED.name || task.status == TaskStatus.CANCELED.name -> {
                IconButton(onClick = onRetry, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            else -> {
                IconButton(onClick = onRemove, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun stringEta(remaining: Long, speed: Double): String =
    if (speed <= 1.0) "—" else Formatting.eta(remaining, speed)
