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
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinExtraConfig
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.jellyfin.JellyfinConnectionUiState

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.jellyfinSettingsItems(
    prefs: LauncherPreferences,
    jellyfinState: JellyfinConnectionUiState,
    form: JellyfinFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.JELLYFIN)
    item(key = "jellyfin_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.settings_category_jellyfin),
            subtitle = stringResource(R.string.ui_connect_your_self_hosted_jellyfin_server_via_quick),
        )
    }
    item(key = "jellyfin_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_jellyfin_media),
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.JELLYFIN, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "jellyfin_disabled_notice") {
            PluginDisabledNoticeCard(
                description = stringResource(R.string.ui_jellyfin_media_is_disabled_sign_in_or_enable),
            )
        }
        jellyfinOfflineSettingsItems(prefs, actions)
        return
    }
    jellyfinEnabledItems(prefs, jellyfinState, form, activeEditingFieldKey, onRequestTextEdit, actions)
    jellyfinOfflineSettingsItems(prefs, actions)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.jellyfinEnabledItems(
    prefs: LauncherPreferences,
    jellyfinState: JellyfinConnectionUiState,
    form: JellyfinFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
) {
    item(key = "jellyfin_status") { JellyfinStatusBanner(jellyfinState) }
    jellyfinEndpointItems(form, activeEditingFieldKey, onRequestTextEdit)
    item(key = "jellyfin_credentials") {
        SettingsDualFieldRow(
            leftKey = "jellyfin_username",
            leftValue = form.username,
            onLeftChange = { form.username = it },
            leftLabel = stringResource(R.string.ui_username),
            rightKey = "jellyfin_password",
            isRightSecret = true,
            rightValue = form.password,
            onRightChange = { form.password = it },
            rightLabel = stringResource(R.string.ui_password),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "jellyfin_trust") {
        ConsoleToggleRow(stringResource(R.string.ui_trust_self_signed_lan_certs), form.trustSelfSigned) {
            form.trustSelfSigned = it
            actions.onSetServerTrust(JellyfinAuthManager.CONFIG_KEY_JELLYFIN, it)
        }
    }
    item(key = "jellyfin_home_cw") {
        ConsoleToggleRow(stringResource(R.string.ui_show_continue_watching_on_home), prefs.jellyfinShowContinueWatchingOnHome) { checked ->
            actions.onUpdatePrefs { it.copy(jellyfinShowContinueWatchingOnHome = checked) }
        }
    }
    item(key = "jellyfin_external_player") {
        ConsoleToggleRow(
            stringResource(R.string.ui_external_player_fallback_mpv_vlc_findroid),
            prefs.jellyfinUseExternalPlayer,
        ) { checked ->
            actions.onUpdatePrefs { it.copy(jellyfinUseExternalPlayer = checked) }
        }
    }
    jellyfinActionItems(jellyfinState, form, actions)
}

private fun LazyListScope.jellyfinEndpointItems(
    form: JellyfinFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
) {
    item(key = "jellyfin_url") {
        ConsoleTextField(
            fieldKey = "jellyfin_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = stringResource(R.string.ui_lan_server_url_e_g_http_192_168),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "jellyfin_tailscale_url") {
        ConsoleTextField(
            fieldKey = "jellyfin_tailscale_url",
            value = form.tailscaleUrl,
            onValueChange = { form.tailscaleUrl = it },
            label = stringResource(R.string.ui_tailscale_url_optional_e_g_http_100_x),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "jellyfin_connection_mode") {
        JellyfinConnectionModeRow(
            selectedMode = form.connectionMode,
            onSelectMode = { form.connectionMode = it },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.jellyfinActionItems(
    jellyfinState: JellyfinConnectionUiState,
    form: JellyfinFormState,
    actions: SettingsActions,
) {
    item(key = "jellyfin_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (jellyfinState.quickConnectCode == null) {
                ConsoleButton(
                    onClick = {
                        actions.onStartJellyfinQuickConnect(form.url, form.trustSelfSigned, form.tailscaleUrl, form.connectionMode)
                    },
                ) { Text(stringResource(R.string.ui_quick_connect_6_digit_code)) }
            } else {
                ConsoleOutlinedButton(
                    onClick = actions.onCancelJellyfinQuickConnect,
                ) { Text(stringResource(R.string.ui_cancel_quick_connect)) }
            }
            ConsoleTonalButton(
                onClick = {
                    actions.onConnectJellyfin(
                        form.url,
                        form.username,
                        form.password,
                        form.trustSelfSigned,
                        form.tailscaleUrl,
                        form.connectionMode,
                    )
                },
            ) { Text(stringResource(R.string.ui_sign_in_with_password)) }
        }
    }
    // Next to the button that asked for it, where the user is looking.
    jellyfinState.quickConnectCode?.let { code ->
        item(key = "jellyfin_qc_card") { JellyfinQuickConnectCodeCard(code = code) }
    }
    if (jellyfinState.isConnected) {
        item(key = "jellyfin_connected_actions") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(onClick = actions.onTestJellyfin) { Text(stringResource(R.string.ui_test_connection)) }
                ConsoleOutlinedButton(onClick = actions.onDisconnectJellyfin) { Text(stringResource(R.string.ui_disconnect)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JellyfinConnectionModeRow(
    selectedMode: String,
    onSelectMode: (String) -> Unit,
) {
    val options =
        listOf(
            JellyfinExtraConfig.CONNECTION_MODE_AUTO to "Auto",
            JellyfinExtraConfig.CONNECTION_MODE_LAN to "LAN",
            JellyfinExtraConfig.CONNECTION_MODE_TAILSCALE to "Tailscale",
        )
    val normalized = JellyfinExtraConfig.normalizeConnectionMode(selectedMode)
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
private fun JellyfinStatusBanner(state: JellyfinConnectionUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColor = if (state.isConnected) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
            val statusText =
                when {
                    state.isBusy -> state.statusMessage ?: "Connecting..."
                    state.isConnected ->
                        buildString {
                            append("Connected")
                            if (state.serverName.isNotBlank()) append(" to ${state.serverName}")
                            if (state.username.isNotBlank()) append(" (${state.username})")
                        }
                    else -> "Not Connected"
                }
            Text(text = statusText, color = statusColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        state.statusMessage?.takeIf { !state.isBusy && it.isNotBlank() }?.let { msg ->
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun JellyfinQuickConnectCodeCard(code: String) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_quick_connect_code),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = code,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.ui_approve_this_code_in_your_jellyfin_web),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
