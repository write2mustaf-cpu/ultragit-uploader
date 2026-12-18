package dev.ultragit.uploader.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.data.db.LogEntity
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.components.ConfirmDialog
import dev.ultragit.uploader.ui.components.AppCard
import dev.ultragit.uploader.ui.components.AppChip
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.util.CrashReporter
import dev.ultragit.uploader.ui.theme.Amber
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.card
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
fun LogScreen(vm: AppViewModel) {
    val logs by vm.logs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var crash by remember { mutableStateOf(CrashReporter.last(context)) }
    var filter by remember { mutableStateOf("all") }
    val visible = remember(logs, filter) { visibleLogs(logs, filter) }
    val errorCount = remember(logs) { logs.count { it.level == "ERROR" } }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_logs),
            text = stringResource(R.string.clear_logs_confirm),
            onConfirm = { vm.clearLogs() },
            onDismiss = { confirmClear = false }
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = Layout.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            ScreenHeading(
                title = stringResource(R.string.logs_title),
                subtitle = stringResource(R.string.logs_count, logs.size),
                modifier = Modifier.weight(1f)
            )
            if (errorCount > 0) {
                IconButton(onClick = {
                    scope.launch {
                        val text = visible.joinToString("\n") { "${it.level}/${it.tag}: ${it.message}" }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.errors_subject))
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_errors)))
                    }
                }) {
                    BadgedBox(badge = { Badge { Text(errorCount.toString()) } }) {
                        Icon(Icons.Filled.BugReport, contentDescription = stringResource(R.string.share_errors))
                    }
                }
            }
            IconButton(onClick = {
                scope.launch {
                    val text = vm.exportLogs()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.log_export_subject))
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_log)))
                }
            }) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.export_logs))
            }
            IconButton(onClick = { confirmClear = true }) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.clear_logs))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppChip(
                label = stringResource(R.string.filter_all),
                selected = filter == "all",
                onClick = { filter = "all" }
            )
            AppChip(
                label = stringResource(R.string.filter_warnings),
                selected = filter == "warnings",
                onClick = { filter = "warnings" }
            )
            AppChip(
                label = stringResource(R.string.filter_errors) + if (errorCount > 0) " · $errorCount" else "",
                selected = filter == "errors",
                onClick = { filter = "errors" }
            )
        }
        Spacer(Modifier.padding(top = 8.dp))
        if (crash != null) {
            AppCard {
                Text(stringResource(R.string.crash_title), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.padding(top = 4.dp))
                Text(
                    text = crash!!.lines().take(8).joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    TextButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.crash_title))
                            putExtra(Intent.EXTRA_TEXT, crash)
                        }
                        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_log)))
                    }) { Text(stringResource(R.string.crash_share)) }
                    TextButton(onClick = {
                        CrashReporter.clear(context)
                        crash = null
                    }) { Text(stringResource(R.string.crash_dismiss)) }
                }
            }
            Spacer(Modifier.padding(top = 8.dp))
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = Layout.screenBottom, top = Space.sm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visible.isEmpty()) {
                item {
                    AppCard {
                        Text(
                            stringResource(R.string.empty_logs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(visible, key = { it.id }) { entry ->
                val color = when (entry.level) {
                    "ERROR" -> MaterialTheme.colorScheme.error
                    "WARN" -> Amber
                    else -> Sky
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .card(shape = RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    StatusPill(entry.level, color)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.ts)) + " · " + entry.tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Filter shared by the chips and the tests: errors only, warnings plus errors, or everything. */
internal fun visibleLogs(logs: List<LogEntity>, filter: String): List<LogEntity> = when (filter) {
    "errors" -> logs.filter { it.level == "ERROR" }
    "warnings" -> logs.filter { it.level == "WARN" || it.level == "ERROR" }
    else -> logs
}
