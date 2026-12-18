package dev.ultragit.uploader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.net.GhRelease
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.ItemKeys
import dev.ultragit.uploader.ui.components.ConfirmDialog
import dev.ultragit.uploader.ui.components.EmptyState
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.ltrValue
import dev.ultragit.uploader.ui.components.IconBubble
import dev.ultragit.uploader.ui.components.NewReleaseDialog
import dev.ultragit.uploader.ui.components.RepoFilesDialog
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.Violet
import dev.ultragit.uploader.ui.theme.glass

@Composable
fun ReposScreen(vm: AppViewModel, onRestoreRequest: (GhRelease) -> Unit, onSignIn: () -> Unit) {
    val auth by vm.auth.collectAsStateWithLifecycle()
    val repos by vm.repos.collectAsStateWithLifecycle()
    val loading by vm.loadingRepos.collectAsStateWithLifecycle()
    val error by vm.remoteError.collectAsStateWithLifecycle()
    val detail by vm.detailRepo.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    val filtered = repos.filter { it.fullName.contains(query, ignoreCase = true) }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = Layout.gutter)) {
        Spacer(Modifier.height(8.dp))
        ScreenHeading(
            title = stringResource(R.string.repos_title),
            subtitle = stringResource(R.string.repos_count, repos.size),
            trailing = {
                IconButton(onClick = { vm.refreshRepos() }, enabled = auth.isConnected) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.search_repos)) },
            singleLine = true,
            enabled = auth.isConnected,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!error.isNullOrBlank()) {
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = Layout.screenBottom, top = Space.xs),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty() && !loading) {
                item {
                    GlassCard {
                        EmptyState(
                            icon = Icons.Filled.CloudOff,
                            title = if (auth.isConnected) stringResource(R.string.no_repos)
                            else stringResource(R.string.not_connected_title),
                            subtitle = if (auth.isConnected) stringResource(R.string.no_repos_hint)
                            else stringResource(R.string.connect_github_hint),
                            action = if (auth.isConnected) null else {
                                {
                                    Button(
                                        onClick = onSignIn,
                                        modifier = Modifier.height(48.dp)
                                    ) { Text(stringResource(R.string.connect_github)) }
                                }
                            }
                        )
                    }
                }
            }
            items(filtered, key = { ItemKeys.repoRow(it.id) }) { repo ->
                RepoRow(repo) { vm.openRepoDetail(repo) }
            }
        }
    }

    detail?.let { repo ->
        RepoDetailDialog(vm = vm, repo = repo, onRestoreRequest = onRestoreRequest, onDismiss = { vm.detailRepo.value = null })
    }
}

@Composable
private fun RepoRow(repo: GhRepo, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(shape = RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBubble(if (repo.private) Icons.Filled.Lock else Icons.Filled.Public, if (repo.private) Violet else Sky, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = ltrValue(repo.fullName),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = repo.description?.takeIf { it.isNotBlank() } ?: repo.defaultBranch,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (repo.private) {
            StatusPill(stringResource(R.string.private_label), Violet)
        }
    }
}

@Composable
private fun RepoDetailDialog(
    vm: AppViewModel,
    repo: GhRepo,
    onRestoreRequest: (GhRelease) -> Unit,
    onDismiss: () -> Unit
) {
    val releases by vm.detailReleases.collectAsStateWithLifecycle()
    val assets by vm.detailAssets.collectAsStateWithLifecycle()
    val branches by vm.detailBranches.collectAsStateWithLifecycle()
    val busy by vm.detailBusy.collectAsStateWithLifecycle()
    val error by vm.detailError.collectAsStateWithLifecycle()
    val restore by vm.restoreState.collectAsStateWithLifecycle()
    val resumable by vm.resumableReleases.collectAsStateWithLifecycle()
    val filesRepo by vm.filesRepo.collectAsStateWithLifecycle()
    val filesBranch by vm.filesBranch.collectAsStateWithLifecycle()
    val filesPath by vm.filesPath.collectAsStateWithLifecycle()
    val filesEntries by vm.filesEntries.collectAsStateWithLifecycle()
    val filesBusy by vm.filesBusy.collectAsStateWithLifecycle()
    val filesBranches by vm.filesBranches.collectAsStateWithLifecycle()
    val folderDeletion by vm.folderDeletion.collectAsStateWithLifecycle()
    val selectionDeletion by vm.selectionDeletion.collectAsStateWithLifecycle()
    val filesError by vm.filesError.collectAsStateWithLifecycle()
    val detailMessage by vm.detailMessage.collectAsStateWithLifecycle()

    LaunchedEffect(repo.id) { vm.refreshResumable() }
    val verifyingId by vm.verifyingReleaseId.collectAsStateWithLifecycle()
    val verifiedId by vm.verifiedReleaseId.collectAsStateWithLifecycle()

    var showNewRelease by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<GhRelease?>(null) }
    var deleteAssetTarget by remember { mutableStateOf<Pair<GhRelease, dev.ultragit.uploader.net.GhAsset>?>(null) }

    if (showNewRelease) {
        NewReleaseDialog(
            busy = busy,
            onCreate = { tag, title, notes ->
                vm.createRelease(tag, title, notes)
                showNewRelease = false
            },
            onDismiss = { showNewRelease = false }
        )
    }
    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.delete_release),
            text = stringResource(R.string.delete_release_confirm),
            onConfirm = { vm.deleteRelease(target) },
            onDismiss = { deleteTarget = null }
        )
    }
    deleteAssetTarget?.let { (release, asset) ->
        ConfirmDialog(
            title = stringResource(R.string.delete_asset),
            text = stringResource(R.string.delete_asset_confirm),
            onConfirm = { vm.deleteAsset(release, asset) },
            onDismiss = { deleteAssetTarget = null }
        )
    }

    if (filesRepo != null) {
        RepoFilesDialog(
            repoName = filesRepo?.fullName ?: repo.fullName,
            branch = filesBranch,
            path = filesPath,
            entries = filesEntries,
            busy = filesBusy,
            error = filesError,
            onOpenFolder = { vm.browseTo(it.path) },
            onUp = { vm.browseTo(filesPath.substringBeforeLast('/', "")) },
            onRefresh = { vm.refreshFiles() },
            onDelete = { vm.deleteRepoFile(it) },
            onDismiss = { vm.closeRepoFiles() },
            branches = filesBranches,
            onSelectBranch = { vm.switchFilesBranch(it) },
            folderDeletion = folderDeletion,
            onDeleteFolder = { vm.requestFolderDelete(it) },
            onConfirmFolderDelete = { vm.confirmFolderDelete() },
            onCancelFolderDelete = { vm.cancelFolderDelete() },
            onRename = { entry, newPath -> vm.renameRepoEntry(entry, newPath) },
            onMoveSelection = { picked, folder -> vm.moveRepoEntries(picked, folder) },
            onDeleteSelection = { picked -> vm.requestSelectionDelete(picked) },
            selectionDeletion = selectionDeletion,
            onConfirmSelectionDelete = { vm.confirmSelectionDelete() },
            onCancelSelectionDelete = { vm.cancelSelectionDelete() }
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
                        Text(repo.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = repo.defaultBranch + " · " + stringResource(R.string.branches) + " " + branches.size,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { vm.openRepoFiles(repo) }) {
                        Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.repo_files))
                    }
                    IconButton(onClick = { vm.refreshReleases(repo) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!detailMessage.isNullOrBlank()) {
                    Text(
                        text = errorText(detailMessage),
                        style = MaterialTheme.typography.labelSmall,
                        color = Emerald,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                if (!error.isNullOrBlank()) {
                    Text(
                        text = errorText(error),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                if (restore.running) {
                    Spacer(Modifier.height(6.dp))
                    val fraction = if (restore.total > 0) (restore.done.toFloat() / restore.total) else 0f
                    LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${restore.phase} " + ltrValue("${Formatting.bytes(restore.done)} / ${Formatting.bytes(restore.total)}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { vm.cancelRestore() }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(title = stringResource(R.string.releases), modifier = Modifier.weight(1f))
                    Button(onClick = { showNewRelease = true }) { Text(stringResource(R.string.create_release)) }
                }

                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (releases.isEmpty() && !busy) {
                        item {
                            Text(
                                stringResource(R.string.no_releases),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(releases, key = { ItemKeys.releaseRow(it.id) }) { release ->
                        val releaseAssets = assets[release.id].orEmpty()
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .glass(shape = RoundedCornerShape(18.dp))
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = ltrValue(release.tagName.ifBlank { release.name ?: "" }),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.assets_count, releaseAssets.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (verifiedId == release.id) {
                                    StatusPill(stringResource(R.string.verify_ok_short), Emerald)
                                }
                                IconButton(onClick = { deleteTarget = release }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete_release), modifier = Modifier.size(18.dp))
                                }
                            }
                            releaseAssets.take(6).forEach { asset ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = ltrValue(asset.name),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = ltrValue(Formatting.bytes(asset.size)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    IconButton(
                                        onClick = { deleteAssetTarget = release to asset },
                                        modifier = Modifier.size(Sizes.touch)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete_asset), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (releaseAssets.size > 6) {
                                Text(
                                    text = "+${releaseAssets.size - 6}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { vm.verifyRelease(release) },
                                    enabled = verifyingId == null,
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    if (verifyingId == release.id) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.verify_release), maxLines = 1)
                                    }
                                }
                                if (release.id in resumable) {
                                    Button(
                                        onClick = { vm.resumeRestore(release.id) },
                                        enabled = !restore.running,
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.resume_restore), maxLines = 1)
                                    }
                                }
                                TextButton(onClick = { onRestoreRequest(release) }) {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.download_and_verify))
                                }
                            }
                        }
                    }
                }
                if (releases.isEmpty()) {
                    Box(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
