package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState

internal class RedumpImporterFormState(
    initialUrl: String,
    initialTailscaleUrl: String,
    initialTrustSelfSigned: Boolean,
) {
    var url by mutableStateOf(initialUrl)
    var tailscaleUrl by mutableStateOf(initialTailscaleUrl)
    var token by mutableStateOf("")
    var trustSelfSigned by mutableStateOf(initialTrustSelfSigned)
}

internal data class RedumpSettingsCallbacks(
    val onToggleEnabled: (Boolean) -> Unit,
    val onSave: (url: String, token: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onSetTrust: (Boolean) -> Unit,
    val onTest: () -> Unit,
    val onDisconnect: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.redumpImporterSettingsItems(
    prefs: LauncherPreferences,
    state: RedumpImporterUiState,
    form: RedumpImporterFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    callbacks: RedumpSettingsCallbacks,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.REDUMP_IMPORTER)
    item(key = "redump_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.ui_redump_importer_rom_discovery),
            subtitle =
                stringResource(R.string.ui_connect_a_self_hosted_redump_importer_server_v1),
        )
    }
    item(key = "redump_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_redump_importer_roms),
            checked = isEnabled,
            onCheckedChange = callbacks.onToggleEnabled,
        )
    }
    if (!isEnabled) {
        item(key = "redump_disabled_notice") {
            PluginDisabledNoticeCard(
                description =
                    stringResource(R.string.ui_redump_importer_is_disabled_stored_server_urls_and),
            )
        }
        return
    }
    redumpImporterFormItems(state, form, activeEditingFieldKey, onRequestTextEdit, callbacks)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.redumpImporterFormItems(
    state: RedumpImporterUiState,
    form: RedumpImporterFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    callbacks: RedumpSettingsCallbacks,
) {
    item(key = "redump_status") { RedumpImporterStatusBanner(state) }
    item(key = "redump_url") {
        ConsoleTextField(
            fieldKey = "redump_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = stringResource(R.string.ui_lan_server_url_e_g_http_192_168_2),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "redump_tailscale_url") {
        ConsoleTextField(
            fieldKey = "redump_tailscale_url",
            value = form.tailscaleUrl,
            onValueChange = { form.tailscaleUrl = it },
            label = stringResource(R.string.ui_tailscale_url_optional_e_g_http_100_x_2),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "redump_token") {
        val tokenLabel =
            if (state.hasStoredToken) {
                "API Token (saved — enter new ri_... token to replace)"
            } else {
                "API Token (Bearer ri_...)"
            }
        ConsoleTextField(
            fieldKey = "redump_token",
            isSecret = true,
            value = form.token,
            onValueChange = { form.token = it },
            label = tokenLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "redump_trust") {
        ConsoleToggleRow(stringResource(R.string.ui_trust_self_signed_lan_certs), form.trustSelfSigned) {
            form.trustSelfSigned = it
            callbacks.onSetTrust(it)
        }
    }
    item(key = "redump_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = {
                    if (!state.isTestingConnection) {
                        callbacks.onSave(form.url, form.token, form.trustSelfSigned, form.tailscaleUrl)
                        form.token = ""
                    }
                },
            ) {
                Text(
                    if (state.isTestingConnection) {
                        stringResource(R.string.ui_testing)
                    } else {
                        stringResource(R.string.ui_save_test_connection)
                    },
                )
            }
            if (state.isConfigured) {
                ConsoleTonalButton(
                    onClick = { if (!state.isTestingConnection) callbacks.onTest() },
                ) { Text(stringResource(R.string.ui_test_connection)) }
                ConsoleOutlinedButton(
                    onClick = {
                        if (!state.isTestingConnection) {
                            form.url = ""
                            form.tailscaleUrl = ""
                            form.token = ""
                            callbacks.onDisconnect()
                        }
                    },
                ) { Text(stringResource(R.string.ui_disconnect)) }
            }
        }
    }
}

@Composable
private fun RedumpImporterStatusBanner(state: RedumpImporterUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColor =
                when {
                    state.isConnected -> Color(0xFF34D399)
                    state.isUnauthorized -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            val statusText =
                when {
                    state.isTestingConnection -> "Testing Redump Importer connection..."
                    state.isConnected ->
                        buildString {
                            append("Connected")
                            if (state.username.isNotBlank()) append(" as ${state.username}")
                            if (state.role.isNotBlank()) append(" (${state.role})")
                        }
                    state.isConfigured -> "Configured (Not Verified)"
                    else -> "Not Configured (Discover → ROMs hidden)"
                }
            Text(text = statusText, color = statusColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        state.connectionStatusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isUnauthorized) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
