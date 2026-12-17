package dev.ultragit.uploader.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.ItemKeys
import dev.ultragit.uploader.ui.components.Banner
import dev.ultragit.uploader.ui.components.BranchPickerDialog
import dev.ultragit.uploader.ui.components.EmptyState
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.ChipFlow
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.ltrValue
import dev.ultragit.uploader.ui.components.IconBubble
import dev.ultragit.uploader.ui.components.NewRepoDialog
import dev.ultragit.uploader.ui.components.RepoPickerDialog
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.reasonText
import dev.ultragit.uploader.ui.strategyText
import dev.ultragit.uploader.ui.strategyTint
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.Teal
import dev.ultragit.uploader.ui.theme.Violet
import dev.ultragit.uploader.ui.theme.glass

@Composable
fun FilesScreen(
    vm: AppViewModel,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onQueued: () -> Unit,
    onOpenAssistant: () -> Unit
) {
    val files by vm.selectedFiles.collectAsStateWithLifecycle()
    val plans by vm.planPreviews.collectAsStateWithLifecycle()
    val repo by vm.selectedRepo.collectAsStateWithLifecycle()
    val branches by vm.branches.collectAsStateWithLifecycle()
    val branch by vm.selectedBranch.collectAsStateWithLifecycle()
    val tag by vm.releaseTag.collectAsStateWithLifecycle()
    val path by vm.remotePath.collectAsStateWithLifecycle()
    val strategy by vm.strategyChoice.collectAsStateWithLifecycle()
    val partMiB by vm.manualPartMiB.collectAsStateWithLifecycle()
    val repos by vm.repos.collectAsStateWithLifecycle()
    val loadingRepos by vm.loadingRepos.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val hashes by vm.fileHashes.collectAsStateWithLifecycle()
    val hashing by vm.hashingUris.collectAsStateWithLifecycle()

    var showRepoPicker by remember { mutableStateOf(false) }
    var showBranchPicker by remember { mutableStateOf(false) }
    var showNewRepo by remember { mutableStateOf(false) }

    if (showRepoPicker) {
        RepoPickerDialog(
            repos = repos,
            loading = loadingRepos,
            onSelect = {
                vm.chooseRepo(it)
                showRepoPicker = false
            },
            onCreate = {
                showRepoPicker = false
                showNewRepo = true
            },
            onRefresh = { vm.refreshRepos() },
            onDismiss = { showRepoPicker = false }
        )
    }
    if (showBranchPicker) {
        BranchPickerDialog(
            branches = branches,
            onSelect = {
                vm.selectedBranch.value = it
                showBranchPicker = false
            },
            onDismiss = { showBranchPicker = false }
        )
    }
    if (showNewRepo) {
        NewRepoDialog(
            busy = busy,
            onCreate = { name, description, private ->
                vm.createRepo(name, description, private) { created ->
                    vm.chooseRepo(created)
                    showNewRepo = false
                }
            },
            onDismiss = { showNewRepo = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(
            start = Layout.gutter,
            end = Layout.gutter,
            top = Layout.screenTop,
            bottom = Layout.screenBottom
        ),
        verticalArrangement = Arrangement.spacedBy(Layout.sectionGap)
    ) {
        item {
            ScreenHeading(
                title = stringResource(R.string.files_title),
                subtitle = if (files.isEmpty()) stringResource(R.string.dash_pick_files_hint)
                else stringResource(R.string.files_selected_count, files.size),
                trailing = if (files.isNotEmpty()) {
                    { TextButton(onClick = { vm.clearFiles() }) { Text(stringResource(R.string.clear_selection)) } }
                } else null
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPickFiles,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.add_files), maxLines = 1)
                }
                Button(
                    onClick = onPickFolder,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                        contentColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.add_folder), maxLines = 1)
                }
            }
        }

        if (scanning) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.scanning_folder), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (files.isEmpty()) {
            item {
                GlassCard {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.InsertDriveFile,
                        title = stringResource(R.string.no_files),
                        subtitle = stringResource(R.string.storage_permission_note)
                    )
                }
            }
        } else {
            items(files, key = { ItemKeys.fileRow(it.uri) }) { file ->
                val hash = hashes[file.uri]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBubble(iconFor(file.displayName, file.mimeType), Teal, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = ltrValue(file.displayName),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(ltrValue(Formatting.bytes(file.size)))
                                if (hash != null) append(" · ").append(hash.take(12)).append("…")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (hashing.contains(file.uri)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else if (hash == null) {
                        IconButton(onClick = { vm.hashFile(file) }, modifier = Modifier.size(Sizes.touch)) {
                            Icon(
                                Icons.Filled.Fingerprint,
                                contentDescription = stringResource(R.string.file_hash),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = { vm.removeFile(file.uri) }, modifier = Modifier.size(Sizes.touch)) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove_file), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        item { SectionHeader(title = stringResource(R.string.destination)) }

        if (repo?.canPush == false) {
            item {
                Banner(
                    text = stringResource(R.string.repo_read_only_hint),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }

        item {
            GlassCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showRepoPicker = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBubble(Icons.Filled.Folder, Sky, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.choose_repo), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = repo?.fullName ?: stringResource(R.string.select_repo),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = branch,
                        onValueChange = { vm.selectedBranch.value = it },
                        label = { Text(stringResource(R.string.choose_branch)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        trailingIcon = {
                            IconButton(onClick = { showBranchPicker = true }) {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                        }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = tag,
                    onValueChange = { vm.setReleaseTag(it) },
                    label = { Text(stringResource(R.string.release_tag)) },
                    placeholder = { Text(stringResource(R.string.release_tag_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = path,
                    onValueChange = { vm.remotePath.value = it },
                    label = { Text(stringResource(R.string.remote_path)) },
                    placeholder = { Text(stringResource(R.string.remote_path_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                val commitDraft by vm.commitMessage.collectAsStateWithLifecycle()
                OutlinedTextField(
                    value = commitDraft,
                    onValueChange = { vm.commitMessage.value = it },
                    label = { Text(stringResource(R.string.ai_commit_message_label)) },
                    placeholder = { Text(stringResource(R.string.commit_message_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.upload_strategy),
                action = {
                    TextButton(onClick = onOpenAssistant) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ai_advise_short))
                    }
                }
            )
        }

        item {
            ChipFlow {
                StrategyChip(UploadStrategy.AUTO, strategy) { vm.setStrategy(it) }
                StrategyChip(UploadStrategy.REPO_COMMIT, strategy) { vm.setStrategy(it) }
                StrategyChip(UploadStrategy.RELEASE_ASSET, strategy) { vm.setStrategy(it) }
                StrategyChip(UploadStrategy.CHUNKED_RELEASE, strategy) { vm.setStrategy(it) }
                StrategyChip(UploadStrategy.LFS, strategy) { vm.setStrategy(it) }
                StrategyChip(UploadStrategy.REPO_TREE, strategy) { vm.setStrategy(it) }
            }
        }

        item {
            GlassCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = stringResource(R.string.lfs_pointer_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.chunks_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (strategy == UploadStrategy.CHUNKED_RELEASE || plans.any { it.partCount > 1 }) {
            item {
                Column {
                    Text(
                        text = stringResource(R.string.chunk_size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 64, 128, 256, 512).forEach { value ->
                            FilterChip(
                                selected = partMiB == value,
                                onClick = { vm.setManualPartMiB(value) },
                                label = {
                                    Text(
                                        if (value == 0) stringResource(R.string.chunk_size_auto, "90 MiB")
                                        else stringResource(R.string.part_size_label, value)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                )
                            )
                        }
                    }
                }
            }
        }

        if (plans.isNotEmpty()) {
            item { SectionHeader(title = stringResource(R.string.strategy_label)) }
            items(plans, key = { ItemKeys.planRow(it.file.uri) }) { plan ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // The pill yields width to the file name: a long strategy label used to
                            // wrap into a vertical column of letters and squeeze the name out.
                            StatusPill(
                                strategyText(plan.strategy),
                                strategyTint(plan.strategy),
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = ltrValue(plan.file.displayName),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = reasonText(plan.reason),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (plan.partCount > 1) {
                            Text(
                                text = stringResource(
                                    R.string.parts_summary,
                                    plan.partCount,
                                    ltrValue(Formatting.bytes(plan.partSize))
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    vm.startUpload()
                    onQueued()
                },
                enabled = files.isNotEmpty() && repo != null && !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.start_upload),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun StrategyChip(strategy: UploadStrategy, selected: UploadStrategy, onSelect: (UploadStrategy) -> Unit) {
    FilterChip(
        selected = selected == strategy,
        onClick = { onSelect(strategy) },
        label = { Text(strategyText(strategy)) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = strategyTint(strategy).copy(alpha = 0.22f)
        )
    )
}

private fun iconFor(name: String, mime: String?) = when {
    name.endsWith(".apk", true) || name.endsWith(".xapk", true) || name.endsWith(".apks", true) || name.endsWith(".aab", true) ->
        Icons.Filled.Android
    name.endsWith(".zip", true) || name.endsWith(".7z", true) || name.endsWith(".rar", true) ||
        name.endsWith(".tar", true) || name.endsWith(".gz", true) -> Icons.Filled.Archive
    mime?.startsWith("image") == true -> Icons.Filled.Image
    mime?.startsWith("video") == true -> Icons.Filled.Movie
    mime?.startsWith("audio") == true -> Icons.Filled.MusicNote
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}
