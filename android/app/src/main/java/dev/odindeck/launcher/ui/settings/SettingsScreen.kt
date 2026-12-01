package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.RommConnectionUiState
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

private enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
) {
    ROMM_BIOS("RomM & BIOS", Icons.Rounded.Cloud),
    STORAGE("Storage & Folders", Icons.Rounded.Folder),
    APPEARANCE("Appearance & Audio", Icons.Rounded.Palette),
    PC_STREAMING("PC Streaming", Icons.Rounded.Computer),
    EMULATORS("Emulators", Icons.Rounded.Memory),
    SCRAPERS_RA("Scrapers & RA", Icons.Rounded.Star),
    SYSTEM("System & Home", Icons.Rounded.Gamepad),
}

@Composable
fun SettingsScreen(
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    rommState: RommConnectionUiState = RommConnectionUiState(),
    initialSection: String? = null,
    onSelectSection: ((String) -> Unit)? = null,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val resolvedInitial =
        remember(initialSection) {
            SettingsCategory.entries.firstOrNull { it.name.equals(initialSection, ignoreCase = true) }
                ?: SettingsCategory.ROMM_BIOS
        }
    var selectedCategory by remember(resolvedInitial) { mutableStateOf(resolvedInitial) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "Settings",
            subtitle = "${selectedCategory.title} • Press L1 / R1 to switch categories",
            onBack = actions.onBack,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SettingsCategoryRail(
                selected = selectedCategory,
                onSelect = { cat ->
                    selectedCategory = cat
                    onSelectSection?.invoke(cat.name)
                },
                modifier = Modifier.width(220.dp).fillMaxHeight(),
            )
            LazyColumn(
                contentPadding = ConsoleScreenChrome.ListBottomPadding,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                item(key = selectedCategory.name) {
                    SettingsDetailPane(
                        category = selectedCategory,
                        prefs = prefs,
                        availableThemes = availableThemes,
                        emulators = emulators,
                        diagnostics = diagnostics,
                        rommState = rommState,
                        actions = actions,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryRail(
    selected: SettingsCategory,
    onSelect: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = activeFocus, key = "settings_rail")

    LazyColumn(
        modifier = modifier,
        contentPadding = ConsoleScreenChrome.ListBottomPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SettingsCategory.entries, key = { it.name }) { category ->
            val isSelected = category == selected
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            Surface(
                shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
                color =
                    if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                border =
                    if (!focused && !isSelected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    } else {
                        null
                    },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .consoleFocusRing(
                            isFocused = focused,
                            cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                            primaryColor = MaterialTheme.colorScheme.primary,
                            secondaryColor = MaterialTheme.colorScheme.secondary,
                        ).consoleClickable(
                            interactionSource = interactionSource,
                            onClick = { onSelect(category) },
                            focusRequester = if (isSelected) activeFocus else null,
                        ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = null,
                        tint =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDetailPane(
    category: SettingsCategory,
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    rommState: RommConnectionUiState,
    actions: SettingsActions,
) {
    when (category) {
        SettingsCategory.ROMM_BIOS ->
            RommSettingsCard(
                rommState = rommState,
                actions = actions,
            )
        SettingsCategory.STORAGE ->
            StorageAndSavesCard(
                prefs = prefs,
                diagnostics = diagnostics,
                actions = actions,
            )
        SettingsCategory.APPEARANCE ->
            AppearanceAndAudioCard(
                prefs = prefs,
                themes = availableThemes,
                actions = actions,
            )
        SettingsCategory.PC_STREAMING -> PcStreamingSettingsCard(actions.onSavePcStreaming)
        SettingsCategory.EMULATORS -> EmulatorSummaryCard(emulators)
        SettingsCategory.SCRAPERS_RA -> ScrapersAndRaCard(prefs, actions.onSaveScraperRa, actions.onUpdatePrefs)
        SettingsCategory.SYSTEM -> SystemAndHomeCard(prefs, actions.onUpdatePrefs, actions.onRequestHomeRole)
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun RommSettingsCard(
    rommState: RommConnectionUiState,
    actions: SettingsActions,
) {
    var url by remember(rommState.baseUrl) { mutableStateOf(rommState.baseUrl) }
    var token by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var trustSelfSigned by remember(rommState.trustSelfSigned) { mutableStateOf(rommState.trustSelfSigned) }

    SettingsCard("RomM Server & BIOS Manager") {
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
                        buildString {
                            append("Connected")
                            if (rommState.username.isNotBlank()) append(" (${rommState.username})")
                        }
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
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Server URL or LAN IP") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Client API Token (rmm_...)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = pairingCode,
            onValueChange = { pairingCode = it },
            label = { Text("Or 8-digit Pairing Code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SettingToggleRow("Trust Self-Signed LAN Certs", trustSelfSigned) { trustSelfSigned = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { actions.onSaveRomm(url, token, trustSelfSigned) }) { Text("Save Token") }
            FilledTonalButton(onClick = { actions.onPairRommCode(url, pairingCode, trustSelfSigned) }) { Text("Pair Code") }
            FilledTonalButton(onClick = actions.onOpenBiosManager) { Text("Open BIOS Manager") }
        }
        if (rommState.isConnected) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = actions.onSyncRommNow) { Text("Sync Now") }
                FilledTonalButton(onClick = actions.onTestRomm) { Text("Test Connection") }
                OutlinedButton(onClick = actions.onDisconnectRomm) { Text("Disconnect") }
            }
        }
    }
}

@Composable
private fun StorageAndSavesCard(
    prefs: LauncherPreferences,
    diagnostics: SaveStorageDiagnostics,
    actions: SettingsActions,
) {
    SettingsCard("Least-Privilege SAF Folders & Android 15 Save Bridge") {
        Text(
            text = "OdinDeck uses Android SAF folder permissions only — no All Files Access required.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Base ROM Folder: ${prefs.baseRomDisplayName.ifBlank { "Not selected" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        Text(
            text = "Base BIOS Folder: ${prefs.baseBiosDisplayName.ifBlank { "Not selected" }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = actions.onPickRomFolder) { Text("Pick ROM Folder") }
            FilledTonalButton(onClick = actions.onPickBiosFolder) { Text("Pick BIOS Folder") }
            FilledTonalButton(onClick = actions.onPickThemesFolder) { Text("Themes Folder") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = actions.onScanLocalRoms) { Text("Scan Local ROMs") }
            FilledTonalButton(onClick = actions.onOpenBiosManager) { Text("Browse RomM BIOS") }
        }
        SettingToggleRow("Flat BIOS Folder Layout (no platform subfolder)", prefs.biosFlatLayout) { v ->
            actions.onUpdatePrefs { it.copy(biosFlatLayout = v) }
        }
        SettingToggleRow("Enable Root (libsu) for Android/data Saves", prefs.allowRootSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowRootSaves = v) }
        }
        SettingToggleRow("Enable Shizuku Fallback for Android/data Saves", prefs.allowShizukuSaves) { v ->
            actions.onUpdatePrefs { it.copy(allowShizukuSaves = v) }
        }
        Text(
            text =
                "Active Locked-Save Tier: ${diagnostics.activeLockedTier.name} " +
                    "(Root: ${diagnostics.rootGranted}, Shizuku: ${diagnostics.shizukuAvailable})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AppearanceAndAudioCard(
    prefs: LauncherPreferences,
    themes: List<ThemePack>,
    actions: SettingsActions,
) {
    SettingsCard("Theme Pack, Motion & Console Audio") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            themes.forEach { pack ->
                if (prefs.activeThemeId == pack.id) {
                    Button(onClick = { actions.onSelectTheme(pack) }) { Text(pack.name) }
                } else {
                    FilledTonalButton(onClick = { actions.onSelectTheme(pack) }) { Text(pack.name) }
                }
            }
        }
        GamepadStepperRow(
            label = "Hero Blur Radius: ${prefs.heroBlurDp.toInt()} dp",
            fraction = (prefs.heroBlurDp / 32f).coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp - 2f).coerceAtLeast(0f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp + 2f).coerceAtMost(32f)) } },
        )
        GamepadStepperRow(
            label = "Hero Dimming: ${(prefs.heroDimAlpha * 100).toInt()}%",
            fraction = prefs.heroDimAlpha.coerceIn(0f, 1f),
            onDecrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha - 0.05f).coerceAtLeast(0.25f)) } },
            onIncrement = { actions.onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha + 0.05f).coerceAtMost(0.92f)) } },
        )
        SettingToggleRow("Haptic Feedback", prefs.hapticsEnabled) { v ->
            actions.onUpdatePrefs { it.copy(hapticsEnabled = v) }
        }
        SettingToggleRow("Procedural UI Sound Effects", prefs.sfxEnabled) { v ->
            actions.onUpdatePrefs { it.copy(sfxEnabled = v) }
        }
    }
}

@Composable
private fun PcStreamingSettingsCard(onSavePcStreaming: (String, String, String, String, String, String) -> Unit) {
    var hostIp by remember { mutableStateOf("") }
    var apolloUser by remember { mutableStateOf("") }
    var apolloPass by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("") }
    var playniteToken by remember { mutableStateOf("") }
    var steamBpUuid by remember { mutableStateOf("") }

    SettingsCard("PC Streaming (Apollo + Artemis + Playnite Bridge)") {
        OutlinedTextField(
            hostIp,
            { hostIp = it },
            label = { Text("PC LAN IP Address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                apolloUser,
                { apolloUser = it },
                label = { Text("Apollo Username") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                apolloPass,
                { apolloPass = it },
                label = { Text("Apollo Password") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = playniteToken,
            onValueChange = { playniteToken = it },
            label = { Text("Playnite Bridge Bearer Token (Port 47995)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                mac,
                { mac = it },
                label = { Text("PC MAC (Wake-on-LAN)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                steamBpUuid,
                { steamBpUuid = it },
                label = { Text("Steam Big Picture AppUUID") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Button(onClick = { onSavePcStreaming(hostIp, apolloUser, apolloPass, mac, playniteToken, steamBpUuid) }) {
            Text("Save PC Streaming Config")
        }
    }
}

@Composable
private fun ScrapersAndRaCard(
    prefs: LauncherPreferences,
    onSaveScraperRa: (String, String, String) -> Unit,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
) {
    var sgdbKey by remember { mutableStateOf("") }
    var raUser by remember { mutableStateOf("") }
    var raKey by remember { mutableStateOf("") }

    SettingsCard("Artwork Scrapers & RetroAchievements") {
        OutlinedTextField(
            sgdbKey,
            { sgdbKey = it },
            label = { Text("SteamGridDB API v2 Key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(raUser, { raUser = it }, label = { Text("RA Username") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(raKey, { raKey = it }, label = { Text("RA Web API Key") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        SettingToggleRow("RetroAchievements Hardcore Save Guard", prefs.raHardcoreGuard) { v ->
            onUpdatePrefs { it.copy(raHardcoreGuard = v) }
        }
        Button(onClick = { onSaveScraperRa(sgdbKey, raUser, raKey) }) { Text("Save Keys") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemAndHomeCard(
    prefs: LauncherPreferences,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onRequestHomeRole: () -> Unit,
) {
    SettingsCard("Gamepad Layout, Startup Tab & Default Home App") {
        SettingToggleRow("Nintendo A/B Button Swap", prefs.swapNintendoButtons) { v ->
            onUpdatePrefs { it.copy(swapNintendoButtons = v) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Default Startup Tab",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTab.entries.forEach { tab ->
                    val isSelected = prefs.defaultStartupTab.equals(tab.name, ignoreCase = true)
                    if (isSelected) {
                        Button(onClick = { onUpdatePrefs { it.copy(defaultStartupTab = tab.name) } }) {
                            Text(tab.label)
                        }
                    } else {
                        FilledTonalButton(onClick = { onUpdatePrefs { it.copy(defaultStartupTab = tab.name) } }) {
                            Text(tab.label)
                        }
                    }
                }
            }
        }
        FilledTonalButton(onClick = onRequestHomeRole) { Text("Set OdinDeck as Default Home App") }
    }
}

@Composable
private fun EmulatorSummaryCard(emulators: List<ResolvedEmulator>) {
    val installedCount = emulators.count { it.isInstalled }
    SettingsCard("Detected Emulators ($installedCount / ${emulators.size} installed)") {
        emulators.forEach { item ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.spec.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = if (item.isInstalled) "Installed" else "Not installed",
                    style = MaterialTheme.typography.labelMedium,
                    color =
                        if (item.isInstalled) {
                            Color(0xFF34D399)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
    }
}

@Composable
private fun GamepadStepperRow(
    label: String,
    fraction: Float,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onDecrement) { Text("-") }
                FilledTonalButton(onClick = onIncrement) { Text("+") }
            }
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
