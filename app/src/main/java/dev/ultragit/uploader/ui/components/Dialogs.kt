package dev.ultragit.uploader.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import dev.ultragit.uploader.core.TokenReport
import dev.ultragit.uploader.core.TokenInspector
import dev.ultragit.uploader.core.ScopeRow
import androidx.compose.material.icons.filled.Login
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Tokens
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.ui.ItemKeys
import dev.ultragit.uploader.ui.theme.card
import dev.ultragit.uploader.ui.components.AppTextField
import dev.ultragit.uploader.ui.components.PrimaryButton
import dev.ultragit.uploader.ui.components.AppAlertDialog
import dev.ultragit.uploader.ui.theme.Radius
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = stringResource(R.string.confirm_delete),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun InputDialog(
    title: String,
    label: String,
    initial: String = "",
    confirmLabel: String = stringResource(R.string.ok),
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            AppTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(value)
                onDismiss()
            }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun RepoPickerDialog(
    repos: List<GhRepo>,
    loading: Boolean,
    onSelect: (GhRepo) -> Unit,
    onCreate: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = repos.filter { it.fullName.contains(query, ignoreCase = true) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(Radius.sheet),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            // Dialogs get their own window; the keyboard can still cover the fields inside it.
            modifier = Modifier.fillMaxWidth().imePadding()
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.select_repo),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRefresh) { Text(stringResource(R.string.refresh)) }
                }
                AppTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    label = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                if (loading) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(filtered, key = { ItemKeys.repoRow(it.id) }) { repo ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(repo) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (repo.private) Icons.Filled.Lock else Icons.Filled.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        repo.fullName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (repo.canPush) repo.defaultBranch
                                        else "${repo.defaultBranch} · " + stringResource(R.string.repo_read_only),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (repo.canPush) MaterialTheme.colorScheme.onSurfaceVariant
                                        else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                PrimaryButton(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.new_repo))
                }
            }
        }
    }
}

@Composable
fun BranchPickerDialog(
    branches: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(Radius.sheet),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier.imePadding()
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.select_branch), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (branches.isEmpty()) {
                    Text(
                        stringResource(R.string.no_branches),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(branches) { branch ->
                            Text(
                                text = branch,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(branch) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NewRepoDialog(
    busy: Boolean,
    onCreate: (name: String, description: String, private: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(true) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(Radius.sheet),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier.imePadding()
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.new_repo), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                AppTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.repo_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.description_optional)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.private_repo), modifier = Modifier.weight(1f))
                    Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    onClick = { if (name.isNotBlank()) onCreate(name, description, isPrivate) },
                    enabled = name.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text(stringResource(R.string.create_repo))
                }
            }
        }
    }
}

@Composable
fun NewReleaseDialog(
    busy: Boolean,
    onCreate: (tag: String, title: String, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    var tag by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(Radius.sheet),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier.imePadding()
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.create_release), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.create_release_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                AppTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    label = { Text(stringResource(R.string.tag_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.release_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.release_notes)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    onClick = { if (tag.isNotBlank()) onCreate(tag, title, notes) },
                    enabled = tag.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text(stringResource(R.string.create_release))
                }
            }
        }
    }
}

@Composable
fun SignInDialog(
    busy: Boolean,
    clientId: String,
    report: TokenReport?,
    onContinue: (clientId: String) -> Unit,
    onSignIn: (String) -> Unit,
    onOpenTokens: () -> Unit,
    onOpenOAuthApps: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        SignInSheet(
            busy = busy,
            clientId = clientId,
            report = report,
            onContinue = onContinue,
            onSignIn = onSignIn,
            onOpenTokens = onOpenTokens,
            onOpenOAuthApps = onOpenOAuthApps
        )
    }
}

/** The sheet itself, without the dialog window, so a screenshot can render it like any screen. */
@Composable
fun SignInSheet(
    busy: Boolean,
    clientId: String,
    report: TokenReport?,
    onContinue: (clientId: String) -> Unit,
    onSignIn: (String) -> Unit,
    onOpenTokens: () -> Unit,
    onOpenOAuthApps: () -> Unit
) {
    var id by remember(clientId) { mutableStateOf(clientId) }
    var token by remember { mutableStateOf("") }
    var showPat by remember { mutableStateOf(false) }
    val rows = report?.rows ?: TokenInspector.requested.map {
        ScopeRow(it, required = it == TokenInspector.REPO, granted = null)
    }

    Surface(
        shape = RoundedCornerShape(Radius.sheet),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        // Capped so the sheet never grows past the screen: the body scrolls instead.
        modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 620.dp)
    ) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.sign_in_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.sign_in_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                onClick = { onContinue(id.trim()) },
                enabled = !busy && id.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                } else {
                    Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.continue_with_github))
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.permissions_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            rows.forEach { row ->
                PermissionRow(
                    title = stringResource(
                        if (row.name == TokenInspector.REPO) R.string.permission_repo_title
                        else R.string.permission_workflow_title
                    ),
                    body = stringResource(
                        if (row.name == TokenInspector.REPO) R.string.permission_repo_body
                        else R.string.permission_workflow_body
                    ),
                    required = row.required,
                    granted = row.granted,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
            if (report != null && report.header == null) {
                Text(
                    stringResource(R.string.permission_unknown),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (clientId.isBlank()) {
                Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth().card().padding(12.dp)) {
                    Text(stringResource(R.string.oauth_setup_title), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.oauth_device_flow_enable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    AppTextField(
                        value = id,
                        onValueChange = { id = it },
                        label = { Text(stringResource(R.string.oauth_client_id)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = onOpenOAuthApps) { Text(stringResource(R.string.oauth_create_app)) }
                }
            }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { showPat = !showPat }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.use_personal_token))
            }
            if (showPat) {
                AppTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.token_label)) },
                    placeholder = { Text(stringResource(R.string.token_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.token_scope_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (token.isNotBlank() && !Tokens.looksValid(Tokens.normalize(token))) {
                    Text(
                        stringResource(R.string.token_looks_odd),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    onClick = { onSignIn(token) },
                    enabled = token.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.sign_in)) }
                TextButton(onClick = onOpenTokens, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.token_open_page))
                }
            }
        }
    }
}

@Composable
fun DeviceCodeDialog(
    code: String,
    verificationUri: String,
    waiting: Boolean,
    expiresInSeconds: Int = 0,
    onCopy: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        DeviceCodeSheet(code, verificationUri, waiting, expiresInSeconds, onCopy, onOpenBrowser, onDismiss)
    }
}

/** The sheet on its own, so it can be measured and photographed without a dialog window. */
@Composable
fun DeviceCodeSheet(
    code: String,
    verificationUri: String,
    waiting: Boolean,
    expiresInSeconds: Int = 0,
    onCopy: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(Radius.sheet),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.imePadding()
    ) {
        Column(
            Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.device_code_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            // Body copy stays start-aligned: centred paragraphs are hard to read at this width.
            Text(
                stringResource(R.string.device_code_instructions),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.device_code_auto),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            if (expiresInSeconds > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.device_code_expires, expiresInSeconds / 60),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .card(shape = RoundedCornerShape(16.dp))
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = verificationUri,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenBrowser)
                    .padding(vertical = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(onClick = onCopy) { Text(stringResource(R.string.copy_code)) }
                PrimaryButton(onClick = onOpenBrowser) { Text(stringResource(R.string.open_browser)) }
            }
            if (waiting) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.waiting), style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    }
}
