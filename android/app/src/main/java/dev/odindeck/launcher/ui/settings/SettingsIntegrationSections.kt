package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.RommConnectionUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@Composable
internal fun PluginDisabledNoticeCard(description: String) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
internal fun SettingsDualFieldRow(
    leftKey: String,
    leftValue: String,
    onLeftChange: (String) -> Unit,
    leftLabel: String,
    rightKey: String,
    rightValue: String,
    onRightChange: (String) -> Unit,
    rightLabel: String,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    isRightSecret: Boolean = false,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ConsoleTextField(
            fieldKey = leftKey,
            value = leftValue,
            onValueChange = onLeftChange,
            label = leftLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.weight(1f),
        )
        ConsoleTextField(
            fieldKey = rightKey,
            isSecret = isRightSecret,
            value = rightValue,
            onValueChange = onRightChange,
            label = rightLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.rommSettingsItems(
    prefs: LauncherPreferences,
    rommState: RommConnectionUiState,
    form: RommFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.ROMM)
    item(key = "romm_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.settings_category_romm),
            subtitle = stringResource(R.string.ui_connect_your_romm_server_to_sync_rom_catalogs),
        )
    }
    item(key = "romm_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_romm_server),
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.ROMM, enabled) },
        )
    }
    item(key = "romm_download_wifi_only") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_download_roms_on_wi_fi_only),
            checked = prefs.romDownloadWifiOnly,
            onCheckedChange = { checked -> actions.onUpdatePrefs { it.copy(romDownloadWifiOnly = checked) } },
        )
    }
    if (!isEnabled) {
        item(key = "romm_disabled_notice") {
            PluginDisabledNoticeCard(
                description = stringResource(R.string.ui_romm_server_is_disabled_your_server_address_api),
            )
        }
        return
    }
    rommEnabledFields(rommState, form, activeEditingFieldKey, onRequestTextEdit, actions)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.rommEnabledFields(
    rommState: RommConnectionUiState,
    form: RommFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
) {
    item(key = "romm_status") { RommStatusBanner(rommState) }
    item(key = "romm_url") {
        ConsoleTextField(
            fieldKey = "romm_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = stringResource(R.string.ui_server_address_or_lan_ip),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_ts_url") {
        ConsoleTextField(
            fieldKey = "romm_tailscale_url",
            value = form.tailscaleUrl,
            onValueChange = { form.tailscaleUrl = it },
            label = stringResource(R.string.ui_tailscale_address_optional),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_token") {
        ConsoleTextField(
            fieldKey = "romm_token",
            isSecret = true,
            value = form.token,
            onValueChange = { form.token = it },
            label =
                if (rommState.isConnected) {
                    stringResource(
                        R.string.ui_api_token_saved_leave_blank_to_keep,
                    )
                } else {
                    stringResource(R.string.ui_client_api_token)
                },
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_pairing") {
        ConsoleTextField(
            fieldKey = "romm_pairing_code",
            value = form.pairingCode,
            onValueChange = { form.pairingCode = it },
            label = stringResource(R.string.ui_or_8_digit_pairing_code),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_trust") {
        ConsoleToggleRow(stringResource(R.string.ui_trust_self_signed_local_certificates), form.trustSelfSigned) {
            form.trustSelfSigned = it
            actions.onSetServerTrust(RommAuthManager.CONFIG_KEY_ROMM, it)
        }
    }
    item(key = "romm_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = { actions.onSaveRomm(form.url, form.token, form.trustSelfSigned, form.tailscaleUrl) },
            ) { Text(stringResource(R.string.ui_save_connect)) }
            ConsoleTonalButton(
                onClick = { actions.onPairRommCode(form.url, form.pairingCode, form.trustSelfSigned, form.tailscaleUrl) },
            ) { Text(stringResource(R.string.ui_pair_with_code)) }
            ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text(stringResource(R.string.ui_open_bios_manager)) }
        }
    }
    if (rommState.isConnected) {
        item(key = "romm_connected_actions") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(onClick = actions.onSyncRommNow) { Text(stringResource(R.string.ui_sync_now)) }
                ConsoleTonalButton(onClick = actions.onTestRomm) { Text(stringResource(R.string.ui_test_connection)) }
                ConsoleOutlinedButton(onClick = actions.onDisconnectRomm) { Text(stringResource(R.string.ui_disconnect)) }
            }
        }
    }
}

@Composable
private fun RommStatusBanner(rommState: RommConnectionUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColor = if (rommState.isConnected) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
            val statusText =
                when {
                    rommState.isChecking -> "Connecting..."
                    rommState.isConnected ->
                        if (rommState.username.isNotBlank()) "Connected as ${rommState.username}" else "Connected"
                    else -> "Not Connected"
                }
            Text(text = statusText, color = statusColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            if (rommState.isSyncing || rommState.lastSyncAt > 0L) {
                Text(
                    text =
                        if (rommState.isSyncing) {
                            "Syncing…"
                        } else {
                            "Synced ${ParsingUtils.formatRelativeTime(rommState.lastSyncAt)}"
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        rommState.statusError?.takeIf { it.isNotBlank() }?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.tailscaleSettingsItems(
    prefs: LauncherPreferences,
    status: TailscaleStatus,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.TAILSCALE)
    item(key = "ts_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.settings_category_tailscale),
            subtitle = stringResource(R.string.ui_automatically_switch_between_home_lan_and_remote_tailscale),
        )
    }
    item(key = "ts_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_tailscale_vpn),
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.TAILSCALE, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "ts_disabled_notice") {
            PluginDisabledNoticeCard(
                description = stringResource(R.string.ui_tailscale_vpn_is_disabled_your_routing_mode_preference),
            )
        }
        return
    }
    val activeMode = TailscaleRoutingMode.fromName(prefs.tailscaleRoutingMode)
    val statusText =
        when {
            status.isConnected -> "Connected (${status.tailscaleIp.orEmpty()})"
            status.isInstalled -> "Installed • Disconnected"
            else -> "Tailscale App Not Installed"
        }
    item(key = "ts_status") {
        val statusColor = if (status.isConnected) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_vpn_status),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = statusText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = statusColor)
        }
    }
    item(key = "ts_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTonalButton(onClick = actions.onConnectTailscale) {
                Text(stringResource(R.string.ui_connect_tailscale))
            }
            ConsoleOutlinedButton(onClick = actions.onDisconnectTailscale) { Text(stringResource(R.string.ui_disconnect)) }
            ConsoleTonalButton(onClick = actions.onOpenTailscaleApp) { Text(stringResource(R.string.ui_open_tailscale_app)) }
        }
    }
    item(key = "ts_routing_label") {
        Text(
            text = stringResource(R.string.ui_connection_routing_mode),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
    item(key = "ts_routing_modes") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TailscaleRoutingMode.entries.forEach { mode ->
                ConsoleSelectableButton(
                    selected = mode == activeMode,
                    onClick = { actions.onUpdatePrefs { it.copy(tailscaleRoutingMode = mode.name) } },
                ) { Text(mode.displayName) }
            }
        }
    }
}
