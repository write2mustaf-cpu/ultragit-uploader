package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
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

/** What a batch delete will drop, counted after the folders were expanded into their files. */
data class SelectionDeletion(val count: Int, val paths: List<String> = emptyList())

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
    onRename: (GhContentEntry, String) -> Unit = { _, _ -> },
    onMoveSelection: (List<GhContentEntry>, String) -> Unit = { _, _ -> },
    onDeleteSelection: (List<GhContentEntry>) -> Unit = {},
    selectionDeletion: SelectionDeletion? = null,
    onConfirmSelectionDelete: () -> Unit = {},
    onCancelSelectionDelete: () -> Unit = {},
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
            onCancelFolderDelete = onCancelFolderDelete,
            onRename = onRename,
            onMoveSelection = onMoveSelection,
            onDeleteSelection = onDeleteSelection,
            selectionDeletion = selectionDeletion,
            onConfirmSelectionDelete = onConfirmSelectionDelete,
            onCancelSelectionDelete = onCancelSelectionDelete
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
    onCancelFolderDelete: () -> Unit = {},
    onRename: (GhContentEntry, String) -> Unit = { _, _ -> },
    onMoveSelection: (List<GhContentEntry>, String) -> Unit = { _, _ -> },
    onDeleteSelection: (List<GhContentEntry>) -> Unit = {},
    selectionDeletion: SelectionDeletion? = null,
    onConfirmSelectionDelete: () -> Unit = {},
    onCancelSelectionDelete: () -> Unit = {}
) {
    var deleteTarget by remember { mutableStateOf<GhContentEntry?>(null) }
    var renameTarget by remember { mutableStateOf<GhContentEntry?>(null) }
    var branchMenu by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var moveOpen by remember { mutableStateOf(false) }
    val chosen = entries.filter { it.path in selected }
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

    renameTarget?.let { target ->
        InputDialog(
            title = stringResource(R.string.rename_move),
            label = stringResource(R.string.new_path),
            initial = target.path,
            confirmLabel = stringResource(R.string.rename),
            onConfirm = { newPath -> onRename(target, newPath) },
            onDismiss = { renameTarget = null }
        )
    }

    selectionDeletion?.let { pending ->
        ConfirmDialog(
            title = stringResource(R.string.delete_selection, pending.count),
            text = stringResource(R.string.delete_selection_confirm, pending.count, branch),
            onConfirm = onConfirmSelectionDelete,
            onDismiss = onCancelSelectionDelete
        )
    }

    if (moveOpen) {
        InputDialog(
            title = stringResource(R.string.move_items_title, chosen.size),
            label = stringResource(R.string.destination_folder),
            initial = path,
            confirmLabel = stringResource(R.string.rename),
            onConfirm = { folder ->
                selecting = false
                selected = emptySet()
                onMoveSelection(chosen, folder)
            },
            onDismiss = { moveOpen = false }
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
                    IconButton(
                        onClick = {
                            selecting = !selecting
                            selected = emptySet()
                        },
                        enabled = entries.isNotEmpty() && !busy
                    ) {
                        if (selecting) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel_selection))
                        } else {
                            Icon(Icons.Filled.Checklist, contentDescription = stringResource(R.string.select_files))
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
                        val picked = entry.path in selected
                        val toggle = {
                            selected = if (picked) selected - entry.path else selected + entry.path
                        }
                        if (entry.isDirectory) {
                            FolderRow(
                                entry = entry,
                                enabled = !busy,
                                selecting = selecting,
                                picked = picked,
                                onOpen = { if (selecting) toggle() else onOpenFolder(entry) },
                                onToggle = toggle,
                                onDelete = { onDeleteFolder(entry) },
                                onRename = { renameTarget = entry }
                            )
                        } else {
                            FileRow(
                                entry = entry,
                                enabled = !busy,
                                selecting = selecting,
                                picked = picked,
                                onToggle = toggle,
                                onDelete = { deleteTarget = entry },
                                onRename = { renameTarget = entry }
                            )
                        }
                    }
                }
                if (selecting && chosen.isNotEmpty()) {
                    // The header's ✕ is the cancel affordance, so the label can step aside when the
                    // bar would otherwise clip "Move" on a 320dp phone.
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        val roomForCancel = maxWidth >= 360.dp
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (roomForCancel) {
                                TextButton(onClick = { selecting = false; selected = emptySet() }) {
                                    Text(stringResource(R.string.cancel_selection), maxLines = 1)
                                }
                            }
                            TextButton(onClick = { onDeleteSelection(chosen) }, enabled = !busy) {
                                Text(
                                    stringResource(R.string.delete_selection, chosen.size),
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1
                                )
                            }
                            TextButton(onClick = { moveOpen = true }, enabled = !busy) {
                                Icon(Icons.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.move_selected, chosen.size), maxLines = 1)
                            }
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
    selecting: Boolean,
    picked: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            PickBox(entry, picked, enabled, onToggle)
        } else {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = Sky, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = ltrValue(entry.name),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!selecting) {
            RowActions(enabled, R.string.delete_folder, onRename, onDelete)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * One affordance per row instead of a trash can plus a second icon: at 320dp a row cannot hold a
 * name, two buttons and a chevron without squeezing the name.
 */
@Composable
private fun RowActions(
    enabled: Boolean,
    deleteLabel: Int,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.size(Sizes.touch)) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.row_actions),
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.rename_move)) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    open = false
                    onRename()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(deleteLabel)) },
                leadingIcon = {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}

@Composable
private fun FileRow(
    entry: GhContentEntry,
    enabled: Boolean,
    selecting: Boolean,
    picked: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            PickBox(entry, picked, enabled, onToggle)
        } else {
            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(20.dp))
        }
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
        if (!selecting) {
            RowActions(enabled, R.string.delete_file, onRename, onDelete)
        }
    }
}

/** The tap target that picks a row, labelled per entry so a test (and TalkBack) can name it. */
@Composable
private fun PickBox(
    entry: GhContentEntry,
    picked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    IconButton(onClick = onToggle, enabled = enabled, modifier = Modifier.size(Sizes.touch)) {
        Icon(
            if (picked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            contentDescription = stringResource(R.string.select_entry, entry.name),
            tint = if (picked) Sky else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
