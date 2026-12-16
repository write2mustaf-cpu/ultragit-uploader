package dev.ultragit.uploader.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import dev.ultragit.uploader.BuildConfig
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.errorText
import dev.ultragit.uploader.ui.components.GlassCard
import dev.ultragit.uploader.ui.components.ScreenHeading
import dev.ultragit.uploader.ui.components.IconBubble
import dev.ultragit.uploader.ui.components.KeyValueRow
import dev.ultragit.uploader.ui.components.SectionHeader
import dev.ultragit.uploader.ui.components.StatusPill
import dev.ultragit.uploader.ui.theme.Amber
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Violet

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onSignIn: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val auth by vm.auth.collectAsStateWithLifecycle()
    val shizukuAvailable by vm.shizukuAvailable.collectAsStateWithLifecycle()
    val shizukuGranted by vm.shizukuGranted.collectAsStateWithLifecycle()
    val rateLimit by vm.rateLimit.collectAsStateWithLifecycle()
    val selfTestSteps by vm.selfTestSteps.collectAsStateWithLifecycle()
    val selfTestRunning by vm.selfTestRunning.collectAsStateWithLifecycle()
    var oauthDraft by remember(settings.oauthClientId) { mutableStateOf(settings.oauthClientId) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeading(
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(R.string.settings_subtitle)
            )
        }

        item { SectionHeader(title = stringResource(R.string.account)) }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.AccountCircle, Sky, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = auth.login ?: stringResource(R.string.not_connected),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (auth.isConnected) stringResource(R.string.auth_ok) else stringResource(R.string.auth_required),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (auth.isConnected) {
                        TextButton(onClick = { vm.signOut() }) { Text(stringResource(R.string.sign_out)) }
                    } else {
                        Button(onClick = onSignIn) { Text(stringResource(R.string.sign_in)) }
                    }
                }
                if (auth.isConnected) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.token_label) + " · " + stringResource(R.string.oauth_device_flow))
                    }
                }
            }
        }

        item { SectionHeader(title = stringResource(R.string.theme)) }
        item {
            GlassCard {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Chip(stringResource(R.string.theme_system), settings.theme == "system") {
                        vm.updateSettings { it.copy(theme = "system") }
                    }
                    Chip(stringResource(R.string.theme_light), settings.theme == "light") {
                        vm.updateSettings { it.copy(theme = "light") }
                    }
                    Chip(stringResource(R.string.theme_dark), settings.theme == "dark") {
                        vm.updateSettings { it.copy(theme = "dark") }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.language),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Chip(stringResource(R.string.language_system), settings.language == "system") { vm.setLanguage("system") }
                    Chip(stringResource(R.string.language_en), settings.language == "en") { vm.setLanguage("en") }
                    Chip(stringResource(R.string.language_ar), settings.language == "ar") { vm.setLanguage("ar") }
                    Chip(stringResource(R.string.language_ru), settings.language == "ru") { vm.setLanguage("ru") }
                }
            }
        }

        item { SectionHeader(title = stringResource(R.string.transfers)) }
        item {
            GlassCard {
                Text(stringResource(R.string.chunk_size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 64, 128, 256, 512).forEach { value ->
                        Chip(
                            if (value == 0) stringResource(R.string.chunk_size_auto, "90 MiB")
                            else stringResource(R.string.part_size_label, value),
                            settings.partSizeMiB == value
                        ) { vm.updateSettings { it.copy(partSizeMiB = value) } }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.parallel_uploads), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 4).forEach { value ->
                        Chip(value.toString(), settings.parallelParts == value) {
                            vm.updateSettings { it.copy(parallelParts = value) }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.speed_limit), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 1024, 2048, 5120, 10240).forEach { value ->
                        Chip(
                            if (value == 0) stringResource(R.string.unlimited) else "$value KiB/s",
                            settings.speedLimitKBps == value
                        ) { vm.updateSettings { it.copy(speedLimitKBps = value) } }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.retry_count), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 5, 8, 10).forEach { value ->
                        Chip(value.toString(), settings.maxRetries == value) {
                            vm.updateSettings { it.copy(maxRetries = value) }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.wait_for_network), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 5, 10, 30, 60).forEach { value ->
                        Chip(
                            if (value == 0) stringResource(R.string.off) else stringResource(R.string.minutes_short, value),
                            settings.networkWaitMinutes == value
                        ) { vm.updateSettings { it.copy(networkWaitMinutes = value) } }
                    }
                }
                Text(
                    stringResource(R.string.wait_for_network_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GlassCard {
                SwitchRow(stringResource(R.string.verify_after_upload), settings.verifyAfterUpload) {
                    vm.updateSettings { s -> s.copy(verifyAfterUpload = it) }
                }
                SwitchRow(stringResource(R.string.use_lfs), settings.preferLfs) {
                    vm.updateSettings { s -> s.copy(preferLfs = it) }
                }
                SwitchRow(stringResource(R.string.unpack_archives), settings.unpackArchives) {
                    vm.updateSettings { s -> s.copy(unpackArchives = it) }
                }
                Text(
                    stringResource(R.string.unpack_archives_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SwitchRow(stringResource(R.string.auto_release), settings.autoRelease) {
                    vm.updateSettings { s -> s.copy(autoRelease = it) }
                }
                SwitchRow(stringResource(R.string.wifi_only), settings.wifiOnly) {
                    vm.updateSettings { s -> s.copy(wifiOnly = it) }
                }
                SwitchRow(stringResource(R.string.delete_chunks), settings.deleteChunks) {
                    vm.updateSettings { s -> s.copy(deleteChunks = it) }
                }
                SwitchRow(stringResource(R.string.foreground_service), settings.foregroundService) {
                    vm.updateSettings { s -> s.copy(foregroundService = it) }
                }
                Text(
                    stringResource(R.string.foreground_service_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { SectionHeader(title = stringResource(R.string.diagnostics)) }
        item {
            GlassCard {
                Text(
                    stringResource(R.string.selftest_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.runSelfTest() }, enabled = !selfTestRunning) {
                        Text(
                            if (selfTestRunning) stringResource(R.string.selftest_running)
                            else stringResource(R.string.selftest_run)
                        )
                    }
                    if (selfTestSteps != null) {
                        TextButton(onClick = { vm.dismissSelfTest() }) {
                            Text(stringResource(R.string.selftest_dismiss))
                        }
                    }
                }
                selfTestSteps?.forEach { step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (step.ok) "\u2713" else "\u2715",
                            color = if (step.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(step.key, style = MaterialTheme.typography.labelLarge)
                            if (step.detail.isNotBlank()) {
                                Text(
                                    // Failed steps carry CODE|detail; ok steps carry plain values.
                                    if (step.ok) step.detail else errorText(step.detail),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader(title = stringResource(R.string.shizuku)) }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.Terminal, Indigo, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when {
                                !shizukuAvailable -> stringResource(R.string.shizuku_status_unavailable)
                                shizukuGranted -> stringResource(R.string.shizuku_granted)
                                else -> stringResource(R.string.shizuku_grant)
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.shizuku_help),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (shizukuAvailable && !shizukuGranted) {
                        Button(onClick = { vm.requestShizuku() }) { Text(stringResource(R.string.shizuku_grant)) }
                    } else if (shizukuGranted) {
                        StatusPill(stringResource(R.string.shizuku_granted), Emerald)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.storage_permission_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { SectionHeader(title = stringResource(R.string.limits)) }
        item {
            GlassCard {
                KeyValueRow(stringResource(R.string.api_rate_limit), rateLimit?.let {
                    stringResource(R.string.rate_limit_remaining, it.remaining, it.limit)
                } ?: "—")
                KeyValueRow(stringResource(R.string.chunk_size), vm.limitsSummary())
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.limits_text),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { SectionHeader(title = stringResource(R.string.advanced)) }
        item {
            GlassCard {
                Text(
                    stringResource(R.string.oauth_client_id),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = oauthDraft,
                    onValueChange = {
                        oauthDraft = it
                        vm.updateSettings { s -> s.copy(oauthClientId = it.trim()) }
                    },
                    placeholder = { Text("Iv1.0123456789abcdef") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.oauth_client_id_help),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.Security, Amber, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.nav_logs), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.logs_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onOpenLogs) { Text(stringResource(R.string.nav_logs)) }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.Speed, Violet, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.version), style = MaterialTheme.typography.titleSmall)
                        Text(
                            BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.labelMedium)
                        Text(
                            stringResource(R.string.license_line),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        )
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
