package dev.ultragit.uploader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.components.EmptyState
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.ChipFlow
import dev.ultragit.uploader.ui.components.ConfirmDialog
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.ltrValue
import dev.ultragit.uploader.ui.components.KeyValueRow
import dev.ultragit.uploader.ui.components.TaskCard
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.upload.UploadEngine
import dev.ultragit.uploader.ui.strategyText
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.glass

private enum class QueueFilter { All, Active, Done, Failed }

@Composable
fun QueueScreen(vm: AppViewModel, onPickFiles: () -> Unit) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val allParts by vm.allParts.collectAsStateWithLifecycle()
    // Grouped once per emission: filtering inside every item is quadratic on a 6000-part queue.
    val partsByTask = remember(allParts) { allParts.groupBy { it.taskId } }
    val running by vm.running.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(QueueFilter.All) }
    var expanded by remember { mutableStateOf<String?>(null) }
    // Cancelling a half-uploaded 50 GB file throws away its manifest, so it asks first — but only
    // when there is something to lose.
    var cancelTarget by remember { mutableStateOf<UploadTaskEntity?>(null) }
    var removeTarget by remember { mutableStateOf<UploadTaskEntity?>(null) }

    val filtered = when (filter) {
        QueueFilter.All -> tasks
        QueueFilter.Active -> tasks.filter { !TaskStatus.valueOf(it.status).isTerminal }
        QueueFilter.Done -> tasks.filter { it.status == TaskStatus.COMPLETED.name }
        QueueFilter.Failed -> tasks.filter { it.status == TaskStatus.FAILED.name || it.status == TaskStatus.CANCELED.name }
    }
    val queued = tasks.count { it.status == TaskStatus.QUEUED.name }
    val activeCount = tasks.count { TaskStatus.valueOf(it.status).isActive }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Layout.gutter,
            end = Layout.gutter,
            top = Layout.screenTop,
            bottom = Layout.screenBottom
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeading(
                title = stringResource(R.string.uploads_title),
                subtitle = stringResource(R.string.queue_summary, queued, activeCount) +
                    if (running) " · " + stringResource(R.string.active_upload) else ""
            )
        }

        item {
            ChipFlow {
                QueueChip(stringResource(R.string.all), filter == QueueFilter.All) { filter = QueueFilter.All }
                QueueChip(stringResource(R.string.active_transfers), filter == QueueFilter.Active) { filter = QueueFilter.Active }
                QueueChip(stringResource(R.string.status_completed), filter == QueueFilter.Done) { filter = QueueFilter.Done }
                QueueChip(stringResource(R.string.status_failed), filter == QueueFilter.Failed) { filter = QueueFilter.Failed }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard {
                    EmptyState(
                        icon = Icons.Filled.CloudQueue,
                        title = stringResource(R.string.empty_uploads),
                        subtitle = stringResource(R.string.queue_empty_hint),
                        action = {
                            Button(
                                onClick = onPickFiles,
                                modifier = Modifier.height(Sizes.touch)
                            ) { Text(stringResource(R.string.pick_files)) }
                        }
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { task ->
                val live = progress[task.id]
                Column {
                    TaskCard(
                        task = task,
                        live = live,
                        parts = partsByTask[task.id].orEmpty(),
                        onPause = { vm.pause(task.id) },
                        onResume = { vm.resume(task.id) },
                        onCancel = { if (task.uploadedBytes > 0) cancelTarget = task else vm.cancel(task.id) },
                        onRetry = { vm.retry(task.id) },
                        onRemove = { if (task.manifestJson != null) removeTarget = task else vm.removeTask(task.id) }
                    )
                    if (task.error == UploadEngine.ERROR_WAITING_CONNECTION) {
                        Text(
                            text = stringResource(R.string.waiting_connection),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded = if (expanded == task.id) null else task.id }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded == task.id) stringResource(R.string.hide_details) else stringResource(R.string.show_details),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            if (expanded == task.id) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        if (task.verified) {
                            StatusPill(stringResource(R.string.verified), dev.ultragit.uploader.ui.theme.Emerald)
                        }
                    }
                    if (expanded == task.id) {
                        GlassCard(contentPadding = PaddingValues(14.dp)) {
                            KeyValueRow(stringResource(R.string.details_strategy), strategyText(task.strategy))
                            KeyValueRow(stringResource(R.string.details_remote), ltrValue("${task.owner}/${task.repo} · ${task.branch}"))
                            KeyValueRow(stringResource(R.string.remote_path), ltrValue(task.remotePath.ifBlank { task.fileName }))
                            task.releaseTag?.let { KeyValueRow(stringResource(R.string.release_tag), ltrValue(it)) }
                            KeyValueRow(stringResource(R.string.details_parts), ltrValue("${task.completedParts}/${task.totalParts} · ${Formatting.bytes(task.partSize)}"))
                            task.fileSha256?.let {
                                KeyValueRow(
                                    stringResource(R.string.details_hash),
                                    ltrValue(it.take(20) + "…"),
                                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            KeyValueRow(stringResource(R.string.attempts), task.attempts.toString())
                            if (!task.error.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = errorText(task.error),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    cancelTarget?.let { task ->
        ConfirmDialog(
            title = stringResource(R.string.queue_cancel_title),
            text = stringResource(
                R.string.queue_cancel_body,
                task.fileName,
                task.completedParts,
                task.totalParts
            ),
            confirmLabel = stringResource(R.string.queue_cancel_action),
            onConfirm = { vm.cancel(task.id) },
            onDismiss = { cancelTarget = null }
        )
    }
    removeTarget?.let { task ->
        ConfirmDialog(
            title = stringResource(R.string.queue_remove_title),
            text = stringResource(R.string.queue_remove_body, task.fileName),
            confirmLabel = stringResource(R.string.queue_remove_action),
            onConfirm = { vm.removeTask(task.id) },
            onDismiss = { removeTarget = null }
        )
    }
}

@Composable
private fun QueueChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        )
    )
}
