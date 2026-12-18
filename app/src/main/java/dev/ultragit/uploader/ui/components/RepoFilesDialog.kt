package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.net.GhContentEntry
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.glass

/** A folder the user asked to delete, with the exact paths that will go in one commit. */
data class FolderDeletion(val path: String, val count: Int, val paths: List<String> = emptyList())

/**
 * One directory of a branch, with a delete action per file.
 *
 * Pure state in, callbacks out: the same composable is driven by the view model in the app and by
 * fixed data in the screenshot and UI tests, so what the tests render is what ships.
 */
@Composable
fun RepoFilesDialog(
    repoName: String,
    branch: String,
    path: String,
    entries: List<GhContentEntry>,
    busy: Boolean,
    error: String?,
    onOpenFolder: (GhContentEntry) -> Unit,
    onUp: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: (GhContentEntry) -> Unit,
    onDismiss: () -> Unit,
    branches: List<String> = listOf(branch),
    onSelectBranch: (String) -> Unit = {},
    folderDeletion: FolderDeletion? = null,
    onDeleteFolder: (GhContentEntry) -> Unit = {},
    onConfirmFolderDelete: () -> Unit = {},
    onCancelFolderDelete: () -> Unit = {}
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        RepoFilesCard(
            repoName = repoName,
            branch = branch,
            path = path,
            entries = entries,
            busy = busy,
            error = error,
            onOpenFolder = onOpenFolder,
            onUp = onUp,
            onRefresh = onRefresh,
            onDelete = onDelete,
            onDismiss = onDismiss,
            branches = branches,
            onSelectBranch = onSelectBranch,
            folderDeletion = folderDeletion,
            onDeleteFolder = onDeleteFolder,
            onConfirmFolderDelete = onConfirmFolderDelete,
            onCancelFolderDelete = onCancelFolderDelete
        )
    }
}

/** The panel itself, without the dialog window, so a screenshot test can draw it. */
@Composable
fun RepoFilesCard(
    repoName: String,
    branch: String,
    path: String,
    entries: List<GhContentEntry>,
    busy: Boolean,
    error: String?,
    onOpenFolder: (GhContentEntry) -> Unit,
    onUp: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: (GhContentEntry) -> Unit,
    onDismiss: () -> Unit,
    branches: List<String> = listOf(branch),
    onSelectBranch: (String) -> Unit = {},
    folderDeletion: FolderDeletion? = null,
    onDeleteFolder: (GhContentEntry) -> Unit = {},
    onConfirmFolderDelete: () -> Unit = {},
    onCancelFolderDelete: () -> Unit = {}
) {
    var deleteTarget by remember { mutableStateOf<GhContentEntry?>(null) }
    var branchMenu by remember { mutableStateOf(false) }
    val branchPickerLabel = stringResource(R.string.switch_branch)

    folderDeletion?.let { pending ->
        ConfirmDialog(
            title = stringResource(R.string.delete_folder),
            text = stringResource(
                R.string.delete_folder_confirm,
                pending.count,
                pending.path,
                branch
            ),
            onConfirm = onConfirmFolderDelete,
            onDismiss = onCancelFolderDelete
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.delete_file),
            text = stringResource(R.string.delete_file_confirm, target.path, branch),
            onConfirm = {
                deleteTarget = null
                onDelete(target)
            },
            onDismiss = { deleteTarget = null }
        )
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 720.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = ltrValue(repoName),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // The subtitle is the branch picker: a second control would not fit at 320dp.
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = branches.size > 1) { branchMenu = true }
                                    .semantics {
                                        contentDescription = branchPickerLabel
                                        role = Role.Button
                                    }
                            ) {
                                Text(
                                    text = ltrValue(branch),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (branches.size > 1) {
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            DropdownMenu(expanded = branchMenu, onDismissRequest = { branchMenu = false }) {
                                branches.forEach { candidate ->
                                    DropdownMenuItem(
                                        text = { Text(ltrValue(candidate), maxLines = 1) },
                                        onClick = {
                                            branchMenu = false
                                            onSelectBranch(candidate)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !busy) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!error.isNullOrBlank()) {
                    Text(
                        text = errorText(error),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.repo_files),
                            style = MaterialTheme.typography.titleMedium
                        )
                        // The path gets its own line: sharing it with the branch hid it at 320dp.
                        if (path.isNotBlank()) {
                            Text(
                                text = ltrValue(path),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(onClick = onUp, enabled = path.isNotBlank() && !busy) {
                        Text(stringResource(R.string.folder_up), maxLines = 1)
                    }
                }
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (entries.isEmpty() && !busy) {
                        item {
                            Text(
                                stringResource(R.string.empty_folder_repo),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(entries, key = { it.path }) { entry ->
                        if (entry.isDirectory) {
                            FolderRow(
                                entry = entry,
                                enabled = !busy,
                                onOpen = { onOpenFolder(entry) },
                                onDelete = { onDeleteFolder(entry) }
                            )
                        } else {
                            FileRow(entry, enabled = !busy) { deleteTarget = entry }
                        }
                    }
                }
                if (entries.isEmpty()) Box(Modifier.fillMaxWidth())
            }
    }
}

@Composable
private fun FolderRow(
    entry: GhContentEntry,
    enabled: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Folder, contentDescription = null, tint = Sky, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = ltrValue(entry.name),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(Sizes.touch)) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.delete_folder),
                modifier = Modifier.size(18.dp)
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun FileRow(entry: GhContentEntry, enabled: Boolean, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = ltrValue(entry.name),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = ltrValue(Formatting.bytes(entry.size)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(Sizes.touch)) {
            if (!enabled) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.delete_file),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
