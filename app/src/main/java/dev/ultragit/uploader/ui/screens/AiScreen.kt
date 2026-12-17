package dev.ultragit.uploader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ai.AiProvider
import dev.ultragit.uploader.ai.EditAssistant
import dev.ultragit.uploader.ai.TextDiff
import dev.ultragit.uploader.ai.UploadAdvisor
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.ui.AiViewModel
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.aiFailureText
import dev.ultragit.uploader.ui.belongsToEditor
import dev.ultragit.uploader.ui.components.ChipFlow
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.IconBubble
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.strategyText
import dev.ultragit.uploader.ui.theme.Amber
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Layout
import dev.ultragit.uploader.ui.theme.Rose
import dev.ultragit.uploader.ui.theme.Space
import dev.ultragit.uploader.ui.theme.Sky

/**
 * Two jobs on one screen: ask a model how to upload a file, and ask it to rewrite a repository file.
 * Nothing is applied on its own — an advice fills the form only when the user taps apply, and an edit
 * is committed only when the user taps save.
 */
@Composable
fun AiScreen(
    appVm: AppViewModel,
    aiVm: AiViewModel,
    onApplyAdvice: (UploadAdvisor.Advice) -> Unit
) {
    val state by aiVm.state.collectAsStateWithLifecycle()
    val files by appVm.selectedFiles.collectAsStateWithLifecycle()
    val repos by appVm.repos.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(
            start = Layout.gutter,
            end = Layout.gutter,
            top = Layout.screenTop,
            bottom = Layout.screenBottom
        ),
        verticalArrangement = Arrangement.spacedBy(Space.md)
    ) {
        item {
            ScreenHeading(
                title = stringResource(R.string.ai_title),
                subtitle = stringResource(R.string.ai_subtitle)
            )
        }

        item { ProviderCard(aiVm, state) }

        item { SectionHeader(title = stringResource(R.string.ai_advice_title)) }

        item { AdviceCard(appVm, aiVm, state, files, repos, onApplyAdvice) }

        item { SectionHeader(title = stringResource(R.string.ai_edit_title)) }

        item { EditCard(aiVm, state, repos) }

        item {
            GlassCard(elevated = false) {
                Text(
                    text = stringResource(R.string.ai_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(aiVm: AiViewModel, state: AiViewModel.State) {
    var keyInput by remember(state.provider) { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }

    GlassCard(strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.AutoAwesome, Indigo)
            Spacer(Modifier.size(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.ai_provider),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.ai_provider_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.configured) {
                StatusPill(
                    text = stringResource(R.string.ai_ready),
                    color = Emerald
                )
            }
        }

        Spacer(Modifier.height(Space.sm))
        ChipFlow {
            AiProvider.entries.forEach { provider ->
                FilterChip(
                    selected = state.provider == provider,
                    onClick = { aiVm.selectProvider(provider) },
                    // Two lines so "Custom (OpenAI-compatible)" survives a 200% font scale instead
                    // of being clipped to "Custom", which hides what the option is.
                    label = { Text(provider.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    )
                )
            }
        }

        Spacer(Modifier.height(Space.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.model,
                onValueChange = aiVm::saveModel,
                label = { Text(stringResource(R.string.ai_model)) },
                placeholder = { Text(state.provider.defaultModel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (state.models.isNotEmpty()) {
                TextButton(onClick = { showModels = true }) {
                    Text(stringResource(R.string.ai_models_count, state.models.size))
                }
                DropdownMenu(expanded = showModels, onDismissRequest = { showModels = false }) {
                    state.models.forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                aiVm.saveModel(model)
                                showModels = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.sm))
        OutlinedTextField(
            value = state.baseUrl,
            onValueChange = aiVm::saveBaseUrl,
            label = { Text(stringResource(R.string.ai_base_url)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai-base-url")
        )

        Spacer(Modifier.height(Space.sm))
        if (state.hasKey) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Key, contentDescription = null, tint = Emerald)
                Spacer(Modifier.size(Space.xs))
                Text(
                    state.maskedKey ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = aiVm::clearKey) { Text(stringResource(R.string.ai_key_remove)) }
            }
            Spacer(Modifier.height(Space.xs))
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(stringResource(R.string.ai_key_replace)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(Space.xs))
            Button(
                onClick = {
                    aiVm.saveKey(keyInput)
                    keyInput = ""
                },
                enabled = keyInput.isNotBlank()
            ) { Text(stringResource(R.string.ai_key_save)) }
        } else {
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(stringResource(R.string.ai_key)) },
                placeholder = { Text(state.provider.keyHint) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("ai-key")
            )
            Spacer(Modifier.height(Space.xs))
            Text(
                stringResource(R.string.ai_key_where, state.provider.keyHint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Space.sm))
            Button(
                onClick = {
                    aiVm.saveKey(keyInput)
                    keyInput = ""
                },
                enabled = keyInput.isNotBlank() || state.provider == AiProvider.CUSTOM
            ) { Text(stringResource(R.string.ai_key_save)) }
        }

        Spacer(Modifier.height(Space.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = aiVm::testConnection,
                enabled = !state.busy
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(Space.xs))
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(Space.xs))
                }
                Text(stringResource(R.string.ai_test))
            }
            Spacer(Modifier.size(Space.sm))
            state.status?.let { status ->
                StatusPill(
                    text = when (status.code) {
                        "AI_OK" -> stringResource(R.string.ai_ok, status.detail?.toIntOrNull() ?: 0)
                        "AI_COMMITTED" -> stringResource(R.string.ai_committed_short)
                        else -> status.code
                    },
                    color = Emerald
                )
            }
        }

        // GitHub and file failures are rendered next to the editor buttons that caused them; this
        // banner stays for the provider, where the key and the model are chosen.
        state.failure?.takeUnless { it.belongsToEditor }?.let { failure ->
            Spacer(Modifier.height(Space.sm))
            GlassCard(elevated = false, contentPadding = PaddingValues(Space.sm)) {
                Text(
                    text = aiFailureText(failure),
                    style = MaterialTheme.typography.bodySmall,
                    color = Rose
                )
                state.error?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AdviceCard(
    appVm: AppViewModel,
    aiVm: AiViewModel,
    state: AiViewModel.State,
    files: List<dev.ultragit.uploader.core.SourceFile>,
    repos: List<GhRepo>,
    onApply: (UploadAdvisor.Advice) -> Unit
) {
    val repo by appVm.selectedRepo.collectAsStateWithLifecycle()
    val branch by appVm.selectedBranch.collectAsStateWithLifecycle()
    var chosen by remember(files) { mutableStateOf(0) }
    val file = files.getOrNull(chosen.coerceIn(0, (files.size - 1).coerceAtLeast(0)))

    GlassCard {
        Text(
            stringResource(R.string.ai_advice_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Space.sm))

        if (file == null) {
            Text(
                stringResource(R.string.ai_no_file),
                style = MaterialTheme.typography.bodyMedium,
                color = Amber
            )
        } else {
            if (files.size > 1) {
                ChipFlow {
                    files.forEachIndexed { index, candidate ->
                        FilterChip(
                            selected = chosen == index,
                            onClick = {
                                chosen = index
                                aiVm.dismissAdvice()
                            },
                            label = {
                                Text(candidate.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(Space.sm))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.Description, Sky, size = 32.dp)
                Spacer(Modifier.size(Space.sm))
                Column(Modifier.weight(1f)) {
                    Text(
                        file.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        Formatting.bytes(file.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(Space.sm))
            Button(
                onClick = { aiVm.advise(file, repo ?: repos.firstOrNull(), branch) },
                enabled = !state.busy && state.configured && file.size > 0
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(Space.xs))
                }
                Text(stringResource(R.string.ai_advise))
            }
        }

        state.advice?.let { advice ->
            Spacer(Modifier.height(Space.md))
            GlassCard(strong = true, contentPadding = PaddingValues(Space.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        strategyText(advice.strategy),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = stringResource(
                            if (advice.source == UploadAdvisor.Source.AI) R.string.ai_source_ai
                            else R.string.ai_source_local
                        ),
                        color = if (advice.source == UploadAdvisor.Source.AI) Indigo else Sky
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    advice.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(Space.sm))
                if (advice.partMiB > 0) {
                    Text(
                        stringResource(R.string.ai_part_size, advice.partMiB),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                advice.releaseTag?.let {
                    Text(
                        stringResource(R.string.ai_tag, it),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    stringResource(R.string.ai_commit_message, advice.commitMessage),
                    style = MaterialTheme.typography.bodySmall
                )
                advice.notes.forEach { note ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            when (note) {
                                UploadAdvisor.Note.STRATEGY_REJECTED_BY_LIMITS -> R.string.ai_note_strategy
                                UploadAdvisor.Note.PART_SIZE_CLAMPED -> R.string.ai_note_part
                                UploadAdvisor.Note.TAG_SANITIZED -> R.string.ai_note_tag
                                UploadAdvisor.Note.MESSAGE_TRUNCATED -> R.string.ai_note_message
                                UploadAdvisor.Note.REASON_EMPTY -> R.string.ai_note_reason
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Amber
                    )
                }
                Spacer(Modifier.height(Space.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Button(onClick = { onApply(advice) }) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.ai_apply))
                    }
                    TextButton(onClick = aiVm::dismissAdvice) { Text(stringResource(R.string.ai_dismiss)) }
                }
            }
        }
    }
}

@Composable
// Internal so a screenshot test can render it with a state a phone cannot reach without a conflict.
@OptIn(ExperimentalLayoutApi::class)
internal fun EditCard(aiVm: AiViewModel, state: AiViewModel.State, repos: List<GhRepo>) {
    var instruction by remember { mutableStateOf("") }
    var showRepos by remember { mutableStateOf(false) }
    var repo by remember(repos) { mutableStateOf<GhRepo?>(repos.firstOrNull()) }
    var branch by remember { mutableStateOf("main") }
    var message by remember(state.path) { mutableStateOf("") }

    GlassCard {
        Text(
            stringResource(R.string.ai_edit_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Space.sm))

        Row(verticalAlignment = Alignment.CenterVertically) {
            AssistChip(
                onClick = { showRepos = true },
                // Without a weight the chip takes its intrinsic width and squeezes the branch field
                // to a few pixels on a 320dp screen.
                modifier = Modifier.weight(1.4f),
                label = {
                    Text(
                        repo?.fullName ?: stringResource(R.string.ai_choose_repo),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
            DropdownMenu(expanded = showRepos, onDismissRequest = { showRepos = false }) {
                repos.forEach { candidate ->
                    DropdownMenuItem(
                        text = { Text(candidate.fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            repo = candidate
                            branch = candidate.defaultBranch
                            showRepos = false
                        }
                    )
                }
            }
            Spacer(Modifier.size(Space.xs))
            OutlinedTextField(
                value = branch,
                onValueChange = { branch = it },
                label = { Text(stringResource(R.string.choose_branch)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(Space.sm))
        OutlinedTextField(
            value = state.path,
            onValueChange = aiVm::setPath,
            label = { Text(stringResource(R.string.ai_path)) },
            placeholder = { Text("README.md") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai-path")
        )

        Spacer(Modifier.height(Space.sm))
        OutlinedButton(
            onClick = { repo?.let { aiVm.loadFile(it, branch) } },
            enabled = !state.busy && repo != null && state.path.isNotBlank()
        ) { Text(stringResource(R.string.ai_load)) }

        state.failure?.takeIf { it.belongsToEditor && state.diff == null }?.let { failure ->
            Spacer(Modifier.height(Space.xs))
            Text(
                text = aiFailureText(failure),
                style = MaterialTheme.typography.bodySmall,
                color = Rose
            )
        }

        // Only once the rewrite has left the card: right after the conflict it is still in the diff,
        // and two ways to re-apply it would be one too many.
        state.pendingEdit?.takeIf { state.original != null && state.edited == null }?.let {
            Spacer(Modifier.height(Space.sm))
            GlassCard(strong = true, contentPadding = PaddingValues(Space.sm)) {
                Text(
                    stringResource(R.string.ai_pending_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber
                )
                Spacer(Modifier.height(Space.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Button(onClick = aiVm::applyPendingEdit) {
                        Text(stringResource(R.string.ai_pending_use))
                    }
                    TextButton(onClick = aiVm::dropPendingEdit) {
                        Text(stringResource(R.string.ai_pending_drop))
                    }
                }
            }
        }

        state.original?.let { original ->
            Spacer(Modifier.height(Space.sm))
            val tokens = EditAssistant.estimateTokens(original.length)
            val big = tokens > EditAssistant.COMFORTABLE_TOKENS
            val size = remember(original) {
                Formatting.ltr(Formatting.bytes(original.toByteArray(Charsets.UTF_8).size.toLong()))
            }
            Text(
                stringResource(
                    R.string.ai_editor_size,
                    size,
                    Formatting.ltr(String.format(Locale.US, "%,d", tokens))
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (big) Amber else Emerald
            )
            if (big) {
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.ai_editor_big),
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber
                )
            }
            Spacer(Modifier.height(Space.sm))
            OutlinedTextField(
                value = instruction,
                onValueChange = { instruction = it },
                label = { Text(stringResource(R.string.ai_instruction)) },
                placeholder = { Text(stringResource(R.string.ai_instruction_hint)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("ai-instruction")
            )
            Spacer(Modifier.height(Space.sm))
            Button(
                onClick = { aiVm.edit(instruction) },
                enabled = !state.busy && instruction.isNotBlank()
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(Space.xs))
                }
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.ai_edit_run))
            }
        }

        state.diff?.let { diff ->
            Spacer(Modifier.height(Space.md))
            GlassCard(strong = true, contentPadding = PaddingValues(Space.md)) {
                if (diff.identical) {
                    Text(
                        stringResource(R.string.ai_diff_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Amber
                    )
                } else {
                    Text(
                        stringResource(R.string.ai_diff_summary, diff.added, diff.removed),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (diff.looksDestructive) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.ai_diff_shrink),
                            style = MaterialTheme.typography.bodySmall,
                            color = Rose
                        )
                    }
                    Spacer(Modifier.height(Space.xs))
                    diff.preview.forEach { line ->
                        Text(
                            text = when (line.kind) {
                                TextDiff.Kind.ADDED -> "+ ${line.text}"
                                TextDiff.Kind.REMOVED -> "− ${line.text}"
                                TextDiff.Kind.SAME -> "  ${line.text}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = when (line.kind) {
                                TextDiff.Kind.ADDED -> Emerald
                                TextDiff.Kind.REMOVED -> Rose
                                TextDiff.Kind.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.25f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(Space.sm))
                OutlinedTextField(
                    value = message.ifBlank { state.commitMessage },
                    onValueChange = {
                        message = it
                        aiVm.setCommitMessage(it)
                    },
                    label = { Text(stringResource(R.string.ai_commit_message_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Space.sm))
                // FlowRow, not Row: at 320dp "Commit to the repository" plus "Discard" does not fit
                // on one line, and a Row squeezed the second button into a single-character column.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                    verticalArrangement = Arrangement.spacedBy(Space.xs)
                ) {
                    Button(
                        onClick = { repo?.let { aiVm.commit(it, branch) } },
                        enabled = !state.busy && repo != null && !diff.identical
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.ai_commit))
                    }
                    TextButton(onClick = aiVm::discardEdit) { Text(stringResource(R.string.ai_dismiss)) }
                }
                state.failure?.takeIf { it.belongsToEditor }?.let { failure ->
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        text = aiFailureText(failure),
                        style = MaterialTheme.typography.bodySmall,
                        color = Rose
                    )
                    state.error?.let {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (state.committed) {
            Spacer(Modifier.height(Space.sm))
            Text(
                stringResource(R.string.ai_committed, state.status?.detail ?: state.path),
                style = MaterialTheme.typography.bodySmall,
                color = Emerald
            )
        }
    }
}
