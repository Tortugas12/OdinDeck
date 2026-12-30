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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.seerr.SeerrExtraConfig
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.discover.SeerrUiState

internal class SeerrFormState(
    initialUrl: String,
    initialTailscaleUrl: String,
    initialConnectionMode: String,
    initialTrustSelfSigned: Boolean,
) {
    var url by mutableStateOf(initialUrl)
    var tailscaleUrl by mutableStateOf(initialTailscaleUrl)
    var connectionMode by mutableStateOf(initialConnectionMode)
    var apiKey by mutableStateOf("")
    var trustSelfSigned by mutableStateOf(initialTrustSelfSigned)
}

internal data class SeerrSettingsCallbacks(
    val onToggleEnabled: (Boolean) -> Unit,
    val onSave: (url: String, apiKey: String, trustSelfSigned: Boolean, tailscaleUrl: String, connectionMode: String) -> Unit,
    val onSetTrust: (Boolean) -> Unit,
    val onTest: () -> Unit,
    val onDisconnect: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.seerrSettingsItems(
    prefs: LauncherPreferences,
    state: SeerrUiState,
    form: SeerrFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester? = null,
    callbacks: SeerrSettingsCallbacks,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.SEERR)
    item(key = "seerr_header") {
        SettingsSectionHeader(
            title = "Seerr — Movies & TV Discovery",
            subtitle =
                "Connect a self-hosted Seerr (Jellyseerr / Overseerr) server to browse, search, and request " +
                    "Movies & TV in Discover and monitor active downloads in Downloads → qBittorrent.",
        )
    }
    item(key = "seerr_plugin_enable") {
        ConsoleToggleRow(
            label = "Enable Seerr (Movies/TV)",
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = callbacks.onToggleEnabled,
        )
    }
    if (!isEnabled) {
        item(key = "seerr_disabled_notice") {
            PluginDisabledNoticeCard(
                description =
                    "Seerr is disabled. Stored server URLs and API key are preserved — " +
                        "enable it anytime to show Discover → Movies/TV.",
            )
        }
        return
    }
    seerrFormItems(state, form, activeEditingFieldKey, onRequestTextEdit, callbacks)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.seerrFormItems(
    state: SeerrUiState,
    form: SeerrFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    callbacks: SeerrSettingsCallbacks,
) {
    item(key = "seerr_status") { SeerrStatusBanner(state) }
    item(key = "seerr_url") {
        ConsoleTextField(
            fieldKey = "seerr_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = "LAN Server URL (e.g. http://192.168.1.50:5055)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "seerr_tailscale_url") {
        ConsoleTextField(
            fieldKey = "seerr_tailscale_url",
            value = form.tailscaleUrl,
            onValueChange = { form.tailscaleUrl = it },
            label = "Tailscale URL (Optional, e.g. http://100.x.y.z:5055)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "seerr_connection_mode") {
        SeerrConnectionModeRow(
            selectedMode = form.connectionMode,
            onSelectMode = { form.connectionMode = it },
        )
    }
    item(key = "seerr_api_key") {
        val keyLabel =
            if (state.hasStoredApiKey) {
                "API Key (saved — enter new X-Api-Key to replace)"
            } else {
                "API Key (Seerr Settings → General → API Key)"
            }
        ConsoleTextField(
            fieldKey = "seerr_api_key",
            isSecret = true,
            value = form.apiKey,
            onValueChange = { form.apiKey = it },
            label = keyLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "seerr_trust") {
        ConsoleToggleRow("Trust Self-Signed LAN Certs", form.trustSelfSigned) {
            form.trustSelfSigned = it
            callbacks.onSetTrust(it)
        }
    }
    item(key = "seerr_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = {
                    if (!state.isTestingConnection) {
                        callbacks.onSave(form.url, form.apiKey, form.trustSelfSigned, form.tailscaleUrl, form.connectionMode)
                        form.apiKey = ""
                    }
                },
            ) {
                Text(stringResource(if (state.isTestingConnection) R.string.ui_testing else R.string.ui_save_test_connection))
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
                            form.apiKey = ""
                            callbacks.onDisconnect()
                        }
                    },
                ) { Text(stringResource(R.string.ui_disconnect)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeerrConnectionModeRow(
    selectedMode: String,
    onSelectMode: (String) -> Unit,
) {
    val options =
        listOf(
            SeerrExtraConfig.CONNECTION_MODE_AUTO to "Auto",
            SeerrExtraConfig.CONNECTION_MODE_LAN to "LAN",
            SeerrExtraConfig.CONNECTION_MODE_TAILSCALE to "Tailscale",
        )
    val normalized = SeerrExtraConfig.normalizeConnectionMode(selectedMode)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ui_connection_mode),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (mode, label) ->
                if (normalized == mode) {
                    ConsoleButton(onClick = { onSelectMode(mode) }) { Text(label) }
                } else {
                    ConsoleOutlinedButton(onClick = { onSelectMode(mode) }) { Text(label) }
                }
            }
        }
    }
}

@Composable
private fun SeerrStatusBanner(state: SeerrUiState) {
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
                    state.isTestingConnection -> "Testing Seerr connection..."
                    state.isConnected ->
                        buildString {
                            append("Connected")
                            if (state.username.isNotBlank()) append(" as ${state.username}")
                            if (state.serverVersion.isNotBlank()) append(" (v${state.serverVersion})")
                        }
                    state.isConfigured -> "Configured (Not Verified)"
                    else -> "Not Configured (Discover → Movies/TV hidden)"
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
