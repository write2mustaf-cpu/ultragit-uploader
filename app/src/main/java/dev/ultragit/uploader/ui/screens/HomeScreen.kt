package dev.ultragit.uploader.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.Tokens
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.components.ActionTile
import dev.ultragit.uploader.ui.components.Banner
import dev.ultragit.uploader.ui.components.EmptyBlock
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.HeroTransfer
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.SpeedSparkline
import dev.ultragit.uploader.ui.components.StatTile
import dev.ultragit.uploader.ui.components.TaskCard
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Rose
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Teal
import dev.ultragit.uploader.util.CrashReporter

/**
 * The dashboard answers four questions in order: is GitHub connected, what is transferring, how much
 * has gone through overall, and what can I start next.
 */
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
    val samples by vm.speedSamples.collectAsStateWithLifecycle()
    val uploaded by vm.uploadedBytes.collectAsStateWithLifecycle()
    val completed by vm.completedCount.collectAsStateWithLifecycle()
    val failed by vm.failedCount.collectAsStateWithLifecycle()
    val remaining by vm.remainingParts.collectAsStateWithLifecycle()
    val rateLimit by vm.rateLimit.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashReporter.last(context)) }

    val totalSpeed = progress.values.sumOf { it.speedBps }
    val activeTasks = tasks.filter { !TaskStatus.valueOf(it.status).isTerminal }
    val failedTasks = tasks.filter { it.status == TaskStatus.FAILED.name }
    val primary = progress.values.maxByOrNull { it.speedBps } ?: progress.values.firstOrNull()

    val transferred = progress.values.sumOf { it.uploadedBytes }
    val total = progress.values.sumOf { it.totalBytes }
    val fraction = if (total > 0) (transferred.toFloat() / total) else 0f
    val eta = primary?.takeIf { it.speedBps > 1 && it.totalBytes > it.uploadedBytes }?.let {
        Formatting.eta(it.totalBytes - it.uploadedBytes, it.speedBps)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeading(
                title = stringResource(R.string.dash_title),
                subtitle = if (auth.isConnected) {
                    stringResource(R.string.connected_as, auth.login ?: "")
                } else {
                    stringResource(R.string.dash_sign_in_hint)
                },
                trailing = if (auth.isConnected) null else {
                    { TextButton(onClick = onSignIn) { Text(stringResource(R.string.connect_github)) } }
                }
            )
        }

        if (Tokens.canWrite(auth.scopes) == false) {
            item {
                Banner(
                    text = stringResource(R.string.token_no_write_scope),
                    tint = MaterialTheme.colorScheme.error
                )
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
            HeroTransfer(
                fraction = fraction,
                headline = primary?.let { p ->
                    tasks.firstOrNull { it.id == p.taskId }?.fileName ?: stringResource(R.string.dash_running)
                } ?: stringResource(R.string.no_active),
                speed = Formatting.speed(totalSpeed),
                eta = eta?.let { stringResource(R.string.estimated_time, it) },
                transferred = Formatting.bytes(transferred),
                total = Formatting.bytes(total),
                active = activeTasks.isNotEmpty(),
                sparkline = {
                    SpeedSparkline(
                        samples = samples,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        color = Sky
                    )
                }
            )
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
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = stringResource(R.string.parts_remaining),
                    value = remaining.toString(),
                    icon = Icons.Filled.Inventory2,
                    tint = Indigo,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.dash_failures),
                    value = failed.toString(),
                    icon = Icons.Filled.ErrorOutline,
                    tint = if (failed > 0) Rose else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item { SectionHeader(stringResource(R.string.dash_quick)) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(
                    icon = Icons.Filled.CloudUpload,
                    title = stringResource(R.string.pick_files),
                    subtitle = stringResource(R.string.dash_pick_files_hint),
                    tint = Sky,
                    modifier = Modifier.weight(1f),
                    onClick = onPickFiles
                )
                ActionTile(
                    icon = Icons.Filled.Folder,
                    title = stringResource(R.string.pick_folder),
                    subtitle = stringResource(R.string.dash_pick_folder_hint),
                    tint = Teal,
                    modifier = Modifier.weight(1f),
                    onClick = onPickFolder
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(
                    icon = Icons.Filled.Storage,
                    title = stringResource(R.string.nav_repos),
                    subtitle = stringResource(R.string.dash_repos_hint),
                    tint = Indigo,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("repos") }
                )
                ActionTile(
                    icon = Icons.Filled.Inventory2,
                    title = stringResource(R.string.nav_uploads),
                    subtitle = stringResource(R.string.dash_queue_hint),
                    tint = Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("uploads") }
                )
            }
        }

        rateLimit?.let { limit ->
            item {
                Banner(
                    text = stringResource(R.string.rate_limit_remaining, limit.remaining, limit.limit),
                    tint = if (limit.remaining < 100) Rose else Emerald
                )
            }
        }

        if (failedTasks.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.dash_recent_failures)) }
            items(failedTasks.take(3), key = { "failed:${it.id}" }) { task ->
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                task.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                errorText(task.error),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { vm.retry(task.id) }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.dash_active),
                action = if (activeTasks.isNotEmpty()) {
                    { TextButton(onClick = { onNavigate("uploads") }) { Text(stringResource(R.string.view_all)) } }
                } else null
            )
        }

        if (activeTasks.isEmpty()) {
            item {
                EmptyBlock(
                    icon = Icons.Filled.CloudUpload,
                    title = stringResource(R.string.dash_idle),
                    body = stringResource(R.string.dash_idle_hint),
                    action = {
                        TextButton(onClick = onPickFiles) { Text(stringResource(R.string.pick_files)) }
                    }
                )
            }
        } else {
            items(activeTasks.take(3), key = { "active:${it.id}" }) { task ->
                TaskCard(
                    task = task,
                    live = progress[task.id],
                    parts = emptyList(),
                    onPause = { vm.pause(task.id) },
                    onResume = { vm.resume(task.id) },
                    onCancel = { vm.cancel(task.id) },
                    onRetry = { vm.retry(task.id) },
                    onRemove = { vm.cancel(task.id) },
                    compact = true
                )
            }
        }

        item { Spacer(Modifier.height(64.dp)) }
    }
}
