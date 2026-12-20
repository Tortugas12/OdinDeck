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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    val onSave: (url: String, token: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onTest: () -> Unit,
    val onDisconnect: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.redumpImporterSettingsItems(
    state: RedumpImporterUiState,
    form: RedumpImporterFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    callbacks: RedumpSettingsCallbacks,
) {
    item(key = "redump_header") {
        SettingsSectionHeader(
            title = "Redump Importer (Optional)",
            subtitle =
                "Connect a self-hosted redump-importer server (v1.4.1+) to browse Redump mega-torrents, " +
                    "monitor qBittorrent, and manage Trash inside Downloads.",
        )
    }
    item(key = "redump_status") { RedumpImporterStatusBanner(state) }
    item(key = "redump_url") {
        ConsoleTextField(
            fieldKey = "redump_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = "LAN Server URL (e.g. http://192.168.1.50:8765)",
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
            label = "Tailscale URL (Optional, e.g. http://100.x.y.z:8765)",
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
            value = form.token,
            onValueChange = { form.token = it },
            label = tokenLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "redump_trust") {
        ConsoleToggleRow("Trust Self-Signed LAN Certs", form.trustSelfSigned) { form.trustSelfSigned = it }
    }
    item(key = "redump_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = {
                    callbacks.onSave(form.url, form.token, form.trustSelfSigned, form.tailscaleUrl)
                    form.token = ""
                },
                enabled = !state.isTestingConnection,
            ) { Text(if (state.isTestingConnection) "Testing..." else "Save & Test Connection") }
            if (state.isConfigured) {
                ConsoleTonalButton(
                    onClick = callbacks.onTest,
                    enabled = !state.isTestingConnection,
                ) { Text("Test Connection") }
                ConsoleOutlinedButton(
                    onClick = {
                        form.url = ""
                        form.tailscaleUrl = ""
                        form.token = ""
                        callbacks.onDisconnect()
                    },
                    enabled = !state.isTestingConnection,
                ) { Text("Disconnect") }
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
                    else -> "Not Configured (Downloads shows RomM queue only)"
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
