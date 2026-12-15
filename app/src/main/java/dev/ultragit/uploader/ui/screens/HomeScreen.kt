package dev.ultragit.uploader.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.components.EmptyState
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.IconBubble
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.SpeedSparkline
import dev.ultragit.uploader.ui.components.StatTile
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.components.TaskCard
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.ui.statusColor
import dev.ultragit.uploader.ui.statusText
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.util.CrashReporter
import dev.ultragit.uploader.ui.theme.Teal
import dev.ultragit.uploader.ui.theme.Violet
import dev.ultragit.uploader.ui.theme.glass

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onNavigate: (String) -> Unit,
    onSignIn: () -> Unit
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val auth by vm.auth.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val samples by vm.speedSamples.collectAsStateWithLifecycle()
    val uploaded by vm.uploadedBytes.collectAsStateWithLifecycle()
    val completed by vm.completedCount.collectAsStateWithLifecycle()
    val failed by vm.failedCount.collectAsStateWithLifecycle()
    val remaining by vm.remainingParts.collectAsStateWithLifecycle()
    val rateLimit by vm.rateLimit.collectAsStateWithLifecycle()
    val allParts by vm.allParts.collectAsStateWithLifecycle()
    val partsByTask = remember(allParts) { allParts.groupBy { it.taskId } }

    val context = LocalContext.current
    var crash by remember { mutableStateOf<String?>(CrashReporter.last(context)) }

    val totalSpeed = progress.values.sumOf { it.speedBps }
    val active = tasks.filter { !TaskStatus.valueOf(it.status).isTerminal }
    val failedTasks = tasks.filter { it.status == TaskStatus.FAILED.name }
    val primary = progress.values.maxByOrNull { it.speedBps }
        ?: progress.values.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (auth.isConnected) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Sky, Violet))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (auth.login ?: "?").take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                } else {
                    Button(
                        onClick = onSignIn,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(stringResource(R.string.connect_github))
                    }
                }
            }
        }

        if (crash != null) {
            item {
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = stringResource(R.string.crash_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = crash!!.lines().take(3).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.crash_title))
                                putExtra(Intent.EXTRA_TEXT, crash)
                            }
                            context.startActivity(Intent.createChooser(send, context.getString(R.string.crash_share)))
                        }) { Text(stringResource(R.string.crash_share)) }
                        TextButton(onClick = {
                            CrashReporter.clear(context)
                            crash = null
                        }) { Text(stringResource(R.string.crash_dismiss)) }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(shape = RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (auth.isConnected) Emerald else MaterialTheme.colorScheme.error)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (auth.isConnected) stringResource(R.string.connected_as, auth.login ?: "")
                    else stringResource(R.string.not_connected),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                rateLimit?.let { limit ->
                    Text(
                        text = stringResource(R.string.rate_limit_remaining, limit.remaining, limit.limit),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            GlassCard(strong = true, contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.speed_now),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = Formatting.speed(totalSpeed),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconBubble(Icons.Filled.Speed, Sky, size = 44.dp)
                }
                Spacer(Modifier.height(10.dp))
                SpeedSparkline(
                    samples = samples,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    color = Sky
                )
                if (primary != null) {
                    Spacer(Modifier.height(10.dp))
                    val task = tasks.firstOrNull { it.id == primary.taskId }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = task?.fileName ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val percent = Formatting.percent(primary.uploadedBytes, primary.totalBytes)
                        Text(
                            text = if (primary.speedBps > 1) {
                                "$percent% · " + stringResource(
                                    R.string.estimated_time,
                                    Formatting.eta(primary.totalBytes - primary.uploadedBytes, primary.speedBps)
                                )
                            } else "$percent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.no_active),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = stringResource(R.string.files_uploaded),
                    value = completed.toString(),
                    icon = Icons.Filled.CheckCircle,
                    tint = Emerald,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.data_uploaded),
                    value = Formatting.bytes(uploaded),
                    icon = Icons.Filled.DataUsage,
                    tint = Teal,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.parts_remaining),
                    value = remaining.toString(),
                    icon = Icons.Filled.Inventory2,
                    tint = Indigo,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPickFiles,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pick_files), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onPickFolder,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pick_folder), maxLines = 1)
                }
            }
        }

        if (failedTasks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(18.dp))
                        .clickable { onNavigate("uploads") }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.failed_count, failedTasks.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = errorText(failedTasks.first().error),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = stringResource(R.string.nav_logs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.active_transfers),
                action = {
                    Text(
                        text = stringResource(R.string.all),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onNavigate("uploads") }
                    )
                }
            )
        }

        if (active.isEmpty()) {
            item {
                GlassCard {
                    EmptyState(
                        icon = Icons.Filled.CloudUpload,
                        title = stringResource(R.string.no_active),
                        subtitle = stringResource(R.string.home_subtitle)
                    )
                }
            }
        } else {
            items(active.take(3), key = { it.id }) { task ->
                TaskCard(
                    task = task,
                    live = progress[task.id],
                    parts = partsByTask[task.id].orEmpty(),
                    onPause = { vm.pause(task.id) },
                    onResume = { vm.resume(task.id) },
                    onCancel = { vm.cancel(task.id) },
                    onRetry = { vm.retry(task.id) },
                    onRemove = { vm.removeTask(task.id) },
                    compact = true
                )
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.recent_activity),
                action = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onNavigate("logs") }
                    ) {
                        Text(
                            text = stringResource(R.string.nav_logs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            Icons.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            )
        }

        if (logs.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        text = stringResource(R.string.empty_logs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(logs.take(4), key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when (entry.level) {
                                    "ERROR" -> MaterialTheme.colorScheme.error
                                    "WARN" -> dev.ultragit.uploader.ui.theme.Amber
                                    else -> Sky
                                }
                            )
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (failed > 0) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(stringResource(R.string.status_failed), statusColor("FAILED"))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.success_fail) + ": $completed / $failed",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
