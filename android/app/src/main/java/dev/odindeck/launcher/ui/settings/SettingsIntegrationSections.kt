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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.scraper.ScraperConnectionStatus
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.PcStreamingUiState
import dev.odindeck.launcher.ui.RommConnectionUiState
import dev.odindeck.launcher.ui.ScraperUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.rommSettingsItems(
    rommState: RommConnectionUiState,
    form: RommFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "romm_header") {
        SettingsSectionHeader(
            title = "RomM Server",
            subtitle = "Connect your RomM server to sync ROM catalogs, artwork, and BIOS firmware.",
        )
    }
    item(key = "romm_status") { RommStatusBanner(rommState) }
    item(key = "romm_url") {
        ConsoleTextField(
            fieldKey = "romm_url",
            value = form.url,
            onValueChange = { form.url = it },
            label = "Server Address or LAN IP",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_ts_url") {
        ConsoleTextField(
            fieldKey = "romm_tailscale_url",
            value = form.tailscaleUrl,
            onValueChange = { form.tailscaleUrl = it },
            label = "Tailscale Address (Optional)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_token") {
        ConsoleTextField(
            fieldKey = "romm_token",
            value = form.token,
            onValueChange = { form.token = it },
            label = if (rommState.isConnected) "API Token (saved — leave blank to keep)" else "Client API Token",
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
            label = "Or 8-Digit Pairing Code",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "romm_trust") {
        ConsoleToggleRow("Trust Self-Signed Local Certificates", form.trustSelfSigned) { form.trustSelfSigned = it }
    }
    item(key = "romm_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = { actions.onSaveRomm(form.url, form.token, form.trustSelfSigned, form.tailscaleUrl) },
            ) { Text("Save & Connect") }
            ConsoleTonalButton(
                onClick = { actions.onPairRommCode(form.url, form.pairingCode, form.trustSelfSigned, form.tailscaleUrl) },
            ) { Text("Pair with Code") }
            ConsoleTonalButton(onClick = actions.onOpenBiosManager) { Text("Open BIOS Manager") }
        }
    }
    if (rommState.isConnected) {
        item(key = "romm_connected_actions") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(onClick = actions.onSyncRommNow) { Text("Sync Now") }
                ConsoleTonalButton(onClick = actions.onTestRomm) { Text("Test Connection") }
                ConsoleOutlinedButton(onClick = actions.onDisconnectRomm) { Text("Disconnect") }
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
            if (rommState.lastSyncAt > 0L) {
                Text(
                    text = "Synced ${ParsingUtils.formatRelativeTime(rommState.lastSyncAt)}",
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
internal fun LazyListScope.pcStreamingSettingsItems(
    prefs: LauncherPreferences,
    pcState: PcStreamingUiState,
    form: PcStreamingFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "pc_header") {
        SettingsSectionHeader(
            title = "PC Streaming",
            subtitle = "Auto-discover your PC, pair with a 6-digit Playnite code, or configure Apollo & Tailscale manually.",
        )
    }
    pcQuickSetupItems(pcState, form, activeEditingFieldKey, onRequestTextEdit, firstControlFocus, actions)
    usbAnywhereSettingsItems(prefs, pcState, actions)
    pcManualConfigItems(pcState, form, activeEditingFieldKey, onRequestTextEdit, actions)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.usbAnywhereSettingsItems(
    prefs: LauncherPreferences,
    pcState: PcStreamingUiState,
    actions: SettingsActions,
) {
    item(key = "pc_usbanywhere_toggle") {
        ConsoleToggleRow(
            label = "USBAnywhere USB/IP Companion (USB OTG)",
            checked = prefs.usbAnywhereEnabled,
            onCheckedChange = { enabled ->
                actions.onUpdatePrefs { current ->
                    val nextServices =
                        if (enabled) {
                            current.enabledStreamingServiceIds +
                                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_USBANYWHERE
                        } else {
                            current.enabledStreamingServiceIds -
                                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_USBANYWHERE
                        }
                    val nextPlugins =
                        if (enabled) {
                            current.enabledPluginIds + dev.odindeck.launcher.core.plugin.PluginId.USB_ANYWHERE
                        } else {
                            current.enabledPluginIds - dev.odindeck.launcher.core.plugin.PluginId.USB_ANYWHERE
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
            val lanText = pcState.usbAnywhereLanIp?.let { "$it:3240" } ?: "No LAN IP"
            val tsText = pcState.usbAnywhereTailscaleIp?.let { "$it:3240" } ?: "Disconnected"
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "USB/IP Endpoints • LAN: $lanText • Tailscale: $tsText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ConsoleToggleRow(
                    label = "Auto-Handoff on Artemis Launch (Port ${prefs.usbAnywherePort})",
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
                        Text(if (pcState.usbAnywhereInstalled) "Open USBAnywhere" else "Download USBAnywhere APK")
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
    firstControlFocus: FocusRequester,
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
                focusRequester = firstControlFocus,
            ) { Text(if (pcState.isBusy) "Working..." else "Discover PC on LAN") }
            ConsoleTonalButton(
                onClick = actions.onTestPcConnection,
                enabled = !pcState.isBusy,
            ) { Text("Test PC Connection") }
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
                    ) { Text("Use ${host.hostName} (${host.lanIp})") }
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
                label = "6-Digit Playnite Pairing Code",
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
            ) { Text("Pair PC") }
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
    val apolloPassLabel = if (pcState.hasApolloPassword) "Apollo Password (saved)" else "Apollo Password"
    val bridgeTokenLabel =
        if (pcState.hasPlayniteToken) "Playnite Bridge Token (saved)" else "Playnite Bridge Token"

    item(key = "pc_host_ip") {
        ConsoleTextField(
            fieldKey = "pc_host_ip",
            value = form.hostIp,
            onValueChange = { form.hostIp = it },
            label = "PC LAN IP Address",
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
            label = "PC Tailscale IP or MagicDNS (Optional)",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "pc_apollo_creds") {
        SettingsDualFieldRow(
            leftKey = "pc_apollo_user",
            leftValue = form.apolloUser,
            onLeftChange = { form.apolloUser = it },
            leftLabel = "Apollo Username",
            rightKey = "pc_apollo_pass",
            rightValue = form.apolloPass,
            onRightChange = { form.apolloPass = it },
            rightLabel = apolloPassLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "pc_playnite_token") {
        ConsoleTextField(
            fieldKey = "pc_playnite_token",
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
            leftLabel = "PC MAC Address (Wake-on-LAN)",
            rightKey = "pc_steam_bp_uuid",
            rightValue = form.steamBpUuid,
            onRightChange = { form.steamBpUuid = it },
            rightLabel = "Steam Big Picture UUID (auto-detected)",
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
        ) { Text("Save PC Streaming Settings") }
    }
}

@Composable
private fun SettingsDualFieldRow(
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
            value = rightValue,
            onValueChange = onRightChange,
            label = rightLabel,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun LazyListScope.streamingServicesSettingsItems(
    prefs: LauncherPreferences,
    services: List<ResolvedStreamingService>,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    item(key = "svc_header") {
        SettingsSectionHeader(
            title = "Streaming Services",
            subtitle =
                "Choose which services appear on the Streaming tab. " +
                    "Apps only appear once installed, while Xbox Cloud also works on the web when enabled.",
        )
    }
    services.forEachIndexed { index, service ->
        val isEnabled = service.spec.id in prefs.enabledStreamingServiceIds
        item(key = "svc_toggle_${service.spec.id}") {
            ConsoleToggleRow(
                label = "${service.spec.displayName} • ${service.spec.subtitle}",
                checked = isEnabled,
                focusRequester = if (index == 0) firstControlFocus else null,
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
    val actionLabel =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> "Open ${service.spec.displayName}"
            StreamingLaunchMode.WEB_FALLBACK -> "Open Web App"
            StreamingLaunchMode.NOT_INSTALLED -> "Install on Google Play"
        }
    val statusText =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> "Installed"
            StreamingLaunchMode.WEB_FALLBACK -> "Web Ready"
            StreamingLaunchMode.NOT_INSTALLED -> "Not Installed"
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

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.tailscaleSettingsItems(
    prefs: LauncherPreferences,
    status: TailscaleStatus,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val activeMode = TailscaleRoutingMode.fromName(prefs.tailscaleRoutingMode)
    val statusText =
        when {
            status.isConnected -> "Connected (${status.tailscaleIp.orEmpty()})"
            status.isInstalled -> "Installed • Disconnected"
            else -> "Tailscale App Not Installed"
        }

    item(key = "ts_header") {
        SettingsSectionHeader(
            title = "Tailscale VPN",
            subtitle = "Automatically switch between home LAN and remote Tailscale connections.",
        )
    }
    item(key = "ts_status") {
        val statusColor = if (status.isConnected) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "VPN Status", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = statusText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = statusColor)
        }
    }
    item(key = "ts_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTonalButton(onClick = actions.onConnectTailscale, focusRequester = firstControlFocus) {
                Text("Connect Tailscale")
            }
            ConsoleOutlinedButton(onClick = actions.onDisconnectTailscale) { Text("Disconnect") }
            ConsoleTonalButton(onClick = actions.onOpenTailscaleApp) { Text("Open Tailscale App") }
        }
    }
    item(key = "ts_routing_label") {
        Text(
            text = "Connection Routing Mode",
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

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.scrapersSettingsItems(
    data: SettingsScreenData,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val prefs = data.prefs
    val scraperState = data.scraperState
    val toggleScraper: (String, Boolean) -> Unit = { id, enabled ->
        actions.onUpdatePrefs { current ->
            val next = if (enabled) current.enabledScraperIds + id else current.enabledScraperIds - id
            current.copy(enabledScraperIds = next)
        }
    }

    item(key = "scr_header") {
        SettingsSectionHeader(
            title = "Artwork Scrapers",
            subtitle = "Enable artwork sources, verify API keys live, and scrape covers/heroes across your library.",
        )
    }
    if (data.scraperConnectionStates.isNotEmpty()) {
        item(key = "scr_conn_badges") {
            ScraperConnectionBadgesRow(data.scraperConnectionStates)
        }
    }
    item(key = "scr_toggle_sgdb") {
        ConsoleToggleRow(
            label = "SteamGridDB (Covers & Heroes)",
            checked = "steamgriddb" in prefs.enabledScraperIds,
            focusRequester = firstControlFocus,
            onCheckedChange = { toggleScraper("steamgriddb", it) },
        )
    }
    item(key = "scr_sgdb_key") {
        ConsoleTextField(
            fieldKey = "sgdb_key",
            value = form.sgdbKey,
            onValueChange = { form.sgdbKey = it },
            label = if (scraperState.hasSgdbKey) "SteamGridDB API Key (saved)" else "SteamGridDB API Key",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    screenScraperCredentialItems(prefs, scraperState, form, activeEditingFieldKey, onRequestTextEdit, toggleScraper)
    igdbAndLibretroItems(prefs, scraperState, form, activeEditingFieldKey, onRequestTextEdit, toggleScraper, actions)
    libraryScrapeItems(data.libraryScrapeProgress, actions)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScraperConnectionBadgesRow(states: Map<String, ScraperConnectionStatus>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        states.values
            .filter { it.isConfigured }
            .forEach { st ->
                SettingsStatusPill(
                    text = "${st.provider}: ${st.detail}",
                    active = st.isConnected,
                )
            }
    }
}

private fun LazyListScope.screenScraperCredentialItems(
    prefs: LauncherPreferences,
    scraperState: ScraperUiState,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    toggleScraper: (String, Boolean) -> Unit,
) {
    item(key = "scr_toggle_ss") {
        ConsoleToggleRow(
            label = "ScreenScraper (Retro Box Art & Fanart)",
            checked = "screenscraper" in prefs.enabledScraperIds,
            onCheckedChange = { toggleScraper("screenscraper", it) },
        )
    }
    item(key = "scr_ss_user_row") {
        SettingsDualFieldRow(
            leftKey = "ss_user",
            leftValue = form.ssUser,
            onLeftChange = { form.ssUser = it },
            leftLabel = "ScreenScraper Username",
            rightKey = "ss_pass",
            rightValue = form.ssPass,
            onRightChange = { form.ssPass = it },
            rightLabel = if (scraperState.hasSsPassword) "ScreenScraper Password (saved)" else "ScreenScraper Password",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "scr_ss_dev_row") {
        SettingsDualFieldRow(
            leftKey = "ss_dev_id",
            leftValue = form.ssDevId,
            onLeftChange = { form.ssDevId = it },
            leftLabel = if (scraperState.hasSsDevId) "ScreenScraper Dev ID (saved)" else "ScreenScraper Dev ID",
            rightKey = "ss_dev_pass",
            rightValue = form.ssDevPass,
            onRightChange = { form.ssDevPass = it },
            rightLabel = if (scraperState.hasSsDevPassword) "ScreenScraper Dev Password (saved)" else "ScreenScraper Dev Password",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.igdbAndLibretroItems(
    prefs: LauncherPreferences,
    scraperState: ScraperUiState,
    form: ScraperFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    toggleScraper: (String, Boolean) -> Unit,
    actions: SettingsActions,
) {
    item(key = "scr_toggle_igdb") {
        ConsoleToggleRow(
            label = "IGDB (Twitch API Credentials)",
            checked = "igdb" in prefs.enabledScraperIds,
            onCheckedChange = { toggleScraper("igdb", it) },
        )
    }
    item(key = "scr_igdb_row") {
        SettingsDualFieldRow(
            leftKey = "igdb_client_id",
            leftValue = form.igdbClientId,
            onLeftChange = { form.igdbClientId = it },
            leftLabel = "Twitch / IGDB Client ID",
            rightKey = "igdb_client_secret",
            rightValue = form.igdbClientSecret,
            onRightChange = { form.igdbClientSecret = it },
            rightLabel = if (scraperState.hasIgdbClientSecret) "IGDB Client Secret (saved)" else "IGDB Client Secret",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestTextEdit = onRequestTextEdit,
        )
    }
    item(key = "scr_toggle_libretro") {
        ConsoleToggleRow(
            label = "Libretro Thumbnails (Built-in, No Key Needed)",
            checked = "libretro" in prefs.enabledScraperIds,
            onCheckedChange = { toggleScraper("libretro", it) },
        )
    }
    item(key = "scr_save") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = {
                    actions.onSaveScrapers(
                        form.sgdbKey,
                        form.ssUser,
                        form.ssPass,
                        form.ssDevId,
                        form.ssDevPass,
                        form.igdbClientId,
                        form.igdbClientSecret,
                    )
                },
            ) { Text("Save & Verify Keys") }
            ConsoleTonalButton(onClick = actions.onTestScraperConnections) {
                Text("Test Connections")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.libraryScrapeItems(
    progress: LibraryScrapeProgress,
    actions: SettingsActions,
) {
    item(key = "scr_library_header") {
        SettingsSectionHeader(
            title = "Library Artwork Scraper",
            subtitle = "Fetch missing covers and heroes for your entire library, or force a full re-scrape.",
        )
    }
    if (progress.isRunning) {
        item(key = "scr_library_progress") {
            val fraction =
                if (progress.total > 0) {
                    (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Text(
                        text = "Scraping ${progress.current} / ${progress.total} — ${progress.currentTitle}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${progress.updatedCount} updated • ${progress.failedCount} skipped/failed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item(key = "scr_library_actions") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(
                onClick = { actions.onStartLibraryScrape(false) },
                enabled = !progress.isRunning,
            ) { Text("Scrape Missing Artwork") }
            ConsoleOutlinedButton(
                onClick = { actions.onStartLibraryScrape(true) },
                enabled = !progress.isRunning,
            ) { Text("Re-Scrape Entire Library") }
            if (progress.isRunning) {
                ConsoleOutlinedButton(onClick = actions.onCancelLibraryScrape) {
                    Text("Cancel Scrape")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.retroAchievementsSettingsItems(
    data: SettingsScreenData,
    form: RaFormState,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
) {
    val prefs = data.prefs
    val raState = data.raState
    val liveRa = data.scraperConnectionStates["retroachievements"]

    item(key = "ra_header") {
        SettingsSectionHeader(
            title = "RetroAchievements",
            subtitle = "Track achievements across supported retro consoles and protect Hardcore sessions.",
        )
    }
    item(key = "ra_status") {
        val label =
            when {
                liveRa != null && liveRa.isConfigured -> liveRa.detail
                raState.isConfigured -> "Configured as ${raState.raUsername}"
                else -> "Not Configured"
            }
        val active = liveRa?.isConnected ?: raState.isConfigured
        SettingsStatusPill(text = label, active = active)
    }
    item(key = "ra_user") {
        ConsoleTextField(
            fieldKey = "ra_user",
            value = form.raUser,
            onValueChange = { form.raUser = it },
            label = "RetroAchievements Username",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            focusRequester = firstControlFocus,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "ra_key") {
        ConsoleTextField(
            fieldKey = "ra_key",
            value = form.raKey,
            onValueChange = { form.raKey = it },
            label = if (raState.hasRaKey) "Web API Key (saved)" else "Web API Key",
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    item(key = "ra_hardcore") {
        ConsoleToggleRow("Hardcore Save Guard", prefs.raHardcoreGuard) { v ->
            actions.onUpdatePrefs { it.copy(raHardcoreGuard = v) }
        }
    }
    item(key = "ra_save") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleButton(onClick = { actions.onSaveRa(form.raUser, form.raKey) }) {
                Text("Save & Verify Keys")
            }
            ConsoleTonalButton(onClick = actions.onTestScraperConnections) {
                Text("Test Connections")
            }
        }
    }
}
