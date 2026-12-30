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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.pc.PcClientResolution
import dev.odindeck.launcher.data.pc.PcStreamingClientRegistry
import dev.odindeck.launcher.data.pc.PcStreamingClientUiState
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.PcStreamingUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.pcStreamingSettingsItems(
    prefs: LauncherPreferences,
    pcState: PcStreamingUiState,
    pcClientState: PcStreamingClientUiState = PcStreamingClientUiState(),
    form: PcStreamingFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester? = null,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.PC_STREAMING)
    item(key = "pc_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.ui_pc_streaming),
            subtitle = stringResource(R.string.ui_auto_discover_your_pc_pair_with_a_6),
        )
    }
    item(key = "pc_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_pc_streaming),
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.PC_STREAMING, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "pc_disabled_notice") {
            PluginDisabledNoticeCard(
                description = stringResource(R.string.ui_pc_streaming_is_disabled_your_apollo_playnite_bridge),
            )
        }
        return
    }
    pcClientSelectorItem(pcClientState = pcClientState, actions = actions)
    pcQuickSetupItems(pcState, form, activeEditingFieldKey, onRequestTextEdit, actions)
    usbAnywhereSettingsItems(prefs, pcState, actions)
    pcManualConfigItems(pcState, form, activeEditingFieldKey, onRequestTextEdit, actions)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.pcClientSelectorItem(
    pcClientState: PcStreamingClientUiState,
    actions: SettingsActions,
) {
    item(key = "pc_streaming_client_selector") {
        val isAutoSelected = pcClientState.selectedClientId == PcStreamingClientRegistry.CLIENT_AUTO
        val autoResolvedClient = pcClientState.installedClients.firstOrNull()
        val autoLabel =
            if (autoResolvedClient != null) {
                stringResource(
                    R.string.pc_streaming_client_auto_resolved,
                    pcClientDisplayName(autoResolvedClient.spec.id, autoResolvedClient.spec.displayName),
                )
            } else {
                stringResource(R.string.pc_streaming_client_auto)
            }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.pc_streaming_client_selector_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.pc_streaming_client_selector_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isAutoSelected) {
                        ConsoleButton(
                            onClick = { actions.onSelectPcStreamingClient(PcStreamingClientRegistry.CLIENT_AUTO) },
                        ) { Text(autoLabel) }
                    } else {
                        ConsoleTonalButton(
                            onClick = { actions.onSelectPcStreamingClient(PcStreamingClientRegistry.CLIENT_AUTO) },
                        ) { Text(autoLabel) }
                    }
                    pcClientState.installedClients.forEach { installed ->
                        val isSelected = pcClientState.selectedClientId == installed.spec.id
                        val label = pcClientDisplayName(installed.spec.id, installed.spec.displayName)
                        if (isSelected) {
                            ConsoleButton(
                                onClick = { actions.onSelectPcStreamingClient(installed.spec.id) },
                            ) { Text(label) }
                        } else {
                            ConsoleTonalButton(
                                onClick = { actions.onSelectPcStreamingClient(installed.spec.id) },
                            ) { Text(label) }
                        }
                    }
                }
                PcClientResolutionBanner(resolution = pcClientState.resolution)
            }
        }
    }
}

@Composable
private fun PcClientResolutionBanner(resolution: PcClientResolution) {
    when (resolution) {
        is PcClientResolution.SelectedMissing -> {
            SettingsStatusPill(
                text =
                    stringResource(
                        R.string.pc_streaming_client_missing_warning,
                        pcClientDisplayName(resolution.clientId, resolution.displayName),
                    ),
                active = false,
            )
        }
        PcClientResolution.NoneInstalled -> {
            SettingsStatusPill(
                text = stringResource(R.string.pc_streaming_client_none_installed),
                active = false,
            )
        }
        is PcClientResolution.Resolved -> {
            val activeName = pcClientDisplayName(resolution.client.spec.id, resolution.client.spec.displayName)
            Text(
                text = stringResource(R.string.pc_streaming_client_active_subtitle, activeName),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun pcClientDisplayName(
    clientId: String,
    fallback: String,
): String =
    when (clientId) {
        PcStreamingClientRegistry.CLIENT_ARTEMIS -> stringResource(R.string.pc_streaming_client_artemis)
        PcStreamingClientRegistry.CLIENT_ARTEMIS_DUAL_SCREEN -> stringResource(R.string.pc_streaming_client_artemis_ds)
        PcStreamingClientRegistry.CLIENT_ARTEMIDE -> stringResource(R.string.pc_streaming_client_artemide)
        PcStreamingClientRegistry.CLIENT_NIGHTJAR -> stringResource(R.string.pc_streaming_client_nightjar)
        PcStreamingClientRegistry.CLIENT_DELOS -> stringResource(R.string.pc_streaming_client_delos)
        PcStreamingClientRegistry.CLIENT_MOONLIGHT -> stringResource(R.string.pc_streaming_client_moonlight)
        PcStreamingClientRegistry.CLIENT_STARWIRE -> stringResource(R.string.pc_streaming_client_starwire)
        else -> fallback
    }

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.usbAnywhereSettingsItems(
    prefs: LauncherPreferences,
    pcState: PcStreamingUiState,
    actions: SettingsActions,
) {
    item(key = "pc_usbanywhere_toggle") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_usbanywhere_usb_ip_companion_usb_otg),
            checked = prefs.usbAnywhereEnabled,
            onCheckedChange = { enabled ->
                actions.onUpdatePrefs { current ->
                    val nextServices =
                        if (enabled) {
                            current.enabledStreamingServiceIds + StreamingServicesRegistry.SERVICE_USBANYWHERE
                        } else {
                            current.enabledStreamingServiceIds - StreamingServicesRegistry.SERVICE_USBANYWHERE
                        }
                    val nextPlugins =
                        if (enabled) {
                            current.enabledPluginIds + PluginId.USB_ANYWHERE
                        } else {
                            current.enabledPluginIds - PluginId.USB_ANYWHERE
                        }
                    current.copy(
                        usbAnywhereEnabled = enabled,
                        enabledPluginIds = nextPlugins,
                        enabledStreamingServiceIds = nextServices,
                    )
                }
            },
        )
    }
    if (prefs.usbAnywhereEnabled) {
        item(key = "pc_usbanywhere_details") {
            val lanText =
                pcState.usbAnywhereLanIp?.let { "$it:3240" }
                    ?: stringResource(R.string.pc_streaming_usbanywhere_no_lan_ip)
            val tsText =
                pcState.usbAnywhereTailscaleIp?.let { "$it:3240" }
                    ?: stringResource(R.string.pc_streaming_usbanywhere_disconnected)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.ui_usb_ip_endpoints_lan_tailscale, lanText, tsText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ConsoleToggleRow(
                    label = stringResource(R.string.pc_streaming_usbanywhere_handoff, prefs.usbAnywherePort),
                    checked = prefs.usbAnywhereAutoHandoff,
                    onCheckedChange = { handoff ->
                        actions.onUpdatePrefs { it.copy(usbAnywhereAutoHandoff = handoff) }
                    },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ConsoleTonalButton(onClick = actions.onOpenUsbAnywhere) {
                        Text(
                            if (pcState.usbAnywhereInstalled) {
                                stringResource(R.string.ui_open_usbanywhere)
                            } else {
                                stringResource(R.string.ui_download_usbanywhere_apk)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.pcQuickSetupItems(
    pcState: PcStreamingUiState,
    form: PcStreamingFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
) {
    if (!pcState.playniteStatus.isNullOrBlank() || !pcState.apolloStatus.isNullOrBlank()) {
        item(key = "pc_diag_badges") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                pcState.playniteStatus?.let { status ->
                    SettingsStatusPill(text = status, active = pcState.playniteConnected)
                }
                pcState.apolloStatus?.let { status ->
                    SettingsStatusPill(text = status, active = pcState.apolloConnected)
                }
            }
        }
    }
    item(key = "pc_quick_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = actions.onDiscoverPc,
                enabled = !pcState.isBusy,
            ) { Text(stringResource(if (pcState.isBusy) R.string.ui_working else R.string.ui_discover_pc_on_lan)) }
            ConsoleTonalButton(
                onClick = actions.onTestPcConnection,
                enabled = !pcState.isBusy,
            ) { Text(stringResource(R.string.ui_test_pc_connection)) }
        }
    }
    if (pcState.discoveredHosts.isNotEmpty()) {
        item(key = "pc_discovered_hosts") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pcState.discoveredHosts.forEach { host ->
                    ConsoleTonalButton(
                        onClick = {
                            if (host.lanIp.isNotBlank()) form.hostIp = host.lanIp
                            if (host.tailscaleIp.isNotBlank()) form.tailscaleHost = host.tailscaleIp
                        },
                    ) { Text(stringResource(R.string.ui_use, host.hostName, host.lanIp)) }
                }
            }
        }
    }
    item(key = "pc_pair_row") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            ConsoleTextField(
                fieldKey = "pc_pairing_code",
                value = form.pairingCode,
                onValueChange = { form.pairingCode = it },
                label = stringResource(R.string.ui_6_digit_playnite_pairing_code),
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestTextEdit,
                modifier = Modifier.weight(1f),
            )
            ConsoleTonalButton(
                onClick = {
                    val targetHost = form.hostIp.ifBlank { form.tailscaleHost }
                    actions.onPairPcCode(targetHost, form.pairingCode)
                },
                enabled = !pcState.isBusy,
            ) { Text(stringResource(R.string.ui_pair_pc)) }
        }
    }
}

private fun LazyListScope.pcManualConfigItems(
    pcState: PcStreamingUiState,
    form: PcStreamingFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    actions: SettingsActions,
) {
    item(key = "pc_host_ip") {
        ConsoleTextField(
            fieldKey = "pc_host_ip",
            value = form.hostIp,
            onValueChange = { form.hostIp = it },
            label = stringResource(R.string.ui_pc_lan_ip_address),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "pc_ts_host") {
        ConsoleTextField(
            fieldKey = "pc_tailscale_host",
            value = form.tailscaleHost,
            onValueChange = { form.tailscaleHost = it },
            label = stringResource(R.string.ui_pc_tailscale_ip_or_magicdns_optional),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "pc_apollo_creds") {
        val apolloPassLabel =
            stringResource(
                if (pcState.hasApolloPassword) R.string.pc_streaming_apollo_password_saved else R.string.pc_streaming_apollo_password,
            )
        SettingsDualFieldRow(
            leftKey = "pc_apollo_user",
            leftValue = form.apolloUser,
            onLeftChange = { form.apolloUser = it },
            leftLabel = stringResource(R.string.ui_apollo_username),
            rightKey = "pc_apollo_pass",
            isRightSecret = true,
            rightValue = form.apolloPass,
            onRightChange = { form.apolloPass = it },
            rightLabel = apolloPassLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "pc_playnite_token") {
        val bridgeTokenLabel =
            stringResource(
                if (pcState.hasPlayniteToken) R.string.pc_streaming_playnite_token_saved else R.string.pc_streaming_playnite_token,
            )
        ConsoleTextField(
            fieldKey = "pc_playnite_token",
            isSecret = true,
            value = form.playniteToken,
            onValueChange = { form.playniteToken = it },
            label = bridgeTokenLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "pc_wol_uuid") {
        SettingsDualFieldRow(
            leftKey = "pc_mac",
            leftValue = form.mac,
            onLeftChange = { form.mac = it },
            leftLabel = stringResource(R.string.ui_pc_mac_address_wake_on_lan),
            rightKey = "pc_steam_bp_uuid",
            rightValue = form.steamBpUuid,
            onRightChange = { form.steamBpUuid = it },
            rightLabel = stringResource(R.string.ui_steam_big_picture_uuid_auto_detected),
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "pc_save") {
        ConsoleButton(
            onClick = {
                actions.onSavePcStreaming(
                    form.hostIp,
                    form.tailscaleHost,
                    form.apolloUser,
                    form.apolloPass,
                    form.mac,
                    form.playniteToken,
                    form.steamBpUuid,
                )
            },
        ) { Text(stringResource(R.string.ui_save_pc_streaming_settings)) }
    }
}

internal fun LazyListScope.streamingServicesSettingsItems(
    prefs: LauncherPreferences,
    services: List<ResolvedStreamingService>,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val isEnabled = prefs.isPluginEnabled(PluginId.STREAMING_HUB)
    item(key = "svc_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.settings_category_streaming_services),
            subtitle =
                stringResource(R.string.ui_choose_which_installed_apps_appear_on_the_remote),
        )
    }
    item(key = "svc_plugin_enable") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_enable_remote_play),
            checked = isEnabled,
            focusRequester = firstControlFocus,
            onCheckedChange = { enabled -> actions.onTogglePlugin(PluginId.STREAMING_HUB, enabled) },
        )
    }
    if (!isEnabled) {
        item(key = "svc_disabled_notice") {
            PluginDisabledNoticeCard(
                description = stringResource(R.string.ui_remote_play_and_pc_streaming_are_disabled_your),
            )
        }
        return
    }
    services.forEach { service ->
        val serviceEnabled = service.spec.id in prefs.enabledStreamingServiceIds
        item(key = "svc_toggle_${service.spec.id}") {
            val primaryLabel =
                if (service.spec.id == StreamingServicesRegistry.SERVICE_ARTEMIS) {
                    stringResource(R.string.pc_streaming_label_generic)
                } else {
                    service.spec.displayName
                }
            ConsoleToggleRow(
                label = "$primaryLabel • ${service.spec.subtitle}",
                checked = serviceEnabled,
                onCheckedChange = { enabled ->
                    actions.onUpdatePrefs { current ->
                        val next =
                            if (enabled) {
                                current.enabledStreamingServiceIds + service.spec.id
                            } else {
                                current.enabledStreamingServiceIds - service.spec.id
                            }
                        current.copy(enabledStreamingServiceIds = next)
                    }
                },
            )
        }
        item(key = "svc_status_${service.spec.id}") {
            StreamingServiceActionRow(
                service = service,
                onAction = { actions.onLaunchStreamingService(service) },
            )
        }
    }
}

@Composable
private fun StreamingServiceActionRow(
    service: ResolvedStreamingService,
    onAction: () -> Unit,
) {
    val displayTitle =
        if (service.spec.id == StreamingServicesRegistry.SERVICE_ARTEMIS) {
            stringResource(R.string.pc_streaming_label_generic)
        } else {
            service.spec.displayName
        }
    val actionLabel =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> stringResource(R.string.pc_streaming_service_open, displayTitle)
            StreamingLaunchMode.WEB_FALLBACK -> stringResource(R.string.pc_streaming_service_open_web)
            StreamingLaunchMode.NOT_INSTALLED -> stringResource(R.string.pc_streaming_service_install_play)
        }
    val statusText =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> stringResource(R.string.pc_streaming_service_status_installed)
            StreamingLaunchMode.WEB_FALLBACK -> stringResource(R.string.pc_streaming_service_status_web_ready)
            StreamingLaunchMode.NOT_INSTALLED -> stringResource(R.string.pc_streaming_service_status_not_installed)
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsStatusPill(
                text = statusText,
                active = service.launchMode != StreamingLaunchMode.NOT_INSTALLED,
            )
            ConsoleTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
