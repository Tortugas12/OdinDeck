package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.SettingsActions

@Composable
fun SettingsScreen(
    prefs: LauncherPreferences,
    availableThemes: List<ThemePack>,
    emulators: List<ResolvedEmulator>,
    diagnostics: SaveStorageDiagnostics,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalIconButton(onClick = actions.onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxSize()) {
            item { RommSettingsCard(actions.onSaveRomm, actions.onPairRommCode) }
            item { PcStreamingSettingsCard(actions.onSavePcStreaming) }
            item { ScrapersAndRaCard(actions.onSaveScraperRa) }
            item { ThemeSettingsCard(prefs, availableThemes, actions.onSelectTheme, actions.onUpdatePrefs) }
            item {
                GamepadAndSystemCard(
                    prefs = prefs,
                    diagnostics = diagnostics,
                    onUpdatePrefs = actions.onUpdatePrefs,
                    onRequestHomeRole = actions.onRequestHomeRole,
                    onRequestStoragePermission = actions.onRequestStoragePermission,
                )
            }
            item { EmulatorSummaryCard(emulators) }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun RommSettingsCard(
    onSaveRomm: (String, String, Boolean) -> Unit,
    onPairRommCode: (String, String, Boolean) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var trustSelfSigned by remember { mutableStateOf(true) }

    SettingsCard("RomM Server (v5.4+ / v4.8+)") {
        OutlinedTextField(
            url,
            { url = it },
            label = { Text("Server URL or LAN IP") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(token, {
            token = it
        }, label = { Text("Client API Token (rmm_...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pairingCode, {
            pairingCode = it
        }, label = { Text("Or 8-digit Pairing Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SettingToggleRow("Trust Self-Signed LAN Certs", trustSelfSigned) { trustSelfSigned = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { onSaveRomm(url, token, trustSelfSigned) }) { Text("Save Token") }
            FilledTonalButton(onClick = { onPairRommCode(url, pairingCode, trustSelfSigned) }) { Text("Pair Code") }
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
            OutlinedTextField(steamBpUuid, {
                steamBpUuid = it
            }, label = { Text("Steam Big Picture AppUUID") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Button(onClick = { onSavePcStreaming(hostIp, apolloUser, apolloPass, mac, playniteToken, steamBpUuid) }) {
            Text("Save PC Streaming Config")
        }
    }
}

@Composable
private fun ScrapersAndRaCard(onSaveScraperRa: (String, String, String) -> Unit) {
    var sgdbKey by remember { mutableStateOf("") }
    var raUser by remember { mutableStateOf("") }
    var raKey by remember { mutableStateOf("") }

    SettingsCard("Artwork Scrapers & RetroAchievements") {
        OutlinedTextField(sgdbKey, {
            sgdbKey = it
        }, label = { Text("SteamGridDB API v2 Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(raUser, { raUser = it }, label = { Text("RA Username") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(raKey, { raKey = it }, label = { Text("RA Web API Key") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Button(onClick = { onSaveScraperRa(sgdbKey, raUser, raKey) }) { Text("Save Keys") }
    }
}

@Composable
private fun ThemeSettingsCard(
    prefs: LauncherPreferences,
    themes: List<ThemePack>,
    onSelectTheme: (ThemePack) -> Unit,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
) {
    SettingsCard("Theme Pack & Visuals") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            themes.forEach { pack ->
                if (prefs.activeThemeId == pack.id) {
                    Button(onClick = { onSelectTheme(pack) }) { Text(pack.name) }
                } else {
                    FilledTonalButton(onClick = { onSelectTheme(pack) }) { Text(pack.name) }
                }
            }
        }
        GamepadStepperRow(
            label = "Hero Blur Radius: ${prefs.heroBlurDp.toInt()} dp",
            fraction = (prefs.heroBlurDp / 32f).coerceIn(0f, 1f),
            onDecrement = { onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp - 2f).coerceAtLeast(0f)) } },
            onIncrement = { onUpdatePrefs { it.copy(heroBlurDp = (it.heroBlurDp + 2f).coerceAtMost(32f)) } },
        )
        GamepadStepperRow(
            label = "Hero Dimming: ${(prefs.heroDimAlpha * 100).toInt()}%",
            fraction = prefs.heroDimAlpha.coerceIn(0f, 1f),
            onDecrement = { onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha - 0.05f).coerceAtLeast(0.25f)) } },
            onIncrement = { onUpdatePrefs { it.copy(heroDimAlpha = (it.heroDimAlpha + 0.05f).coerceAtMost(0.92f)) } },
        )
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
private fun GamepadAndSystemCard(
    prefs: LauncherPreferences,
    diagnostics: SaveStorageDiagnostics,
    onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    onRequestHomeRole: () -> Unit,
    onRequestStoragePermission: () -> Unit,
) {
    SettingsCard("Gamepad, Storage & Android 15 Save Bridge") {
        SettingToggleRow("Nintendo A/B Button Swap", prefs.swapNintendoButtons) { v ->
            onUpdatePrefs { it.copy(swapNintendoButtons = v) }
        }
        SettingToggleRow("Haptic Feedback", prefs.hapticsEnabled) { v ->
            onUpdatePrefs { it.copy(hapticsEnabled = v) }
        }
        SettingToggleRow("Enable Root (libsu) for Android/data Saves", prefs.allowRootSaves) { v ->
            onUpdatePrefs { it.copy(allowRootSaves = v) }
        }
        SettingToggleRow("Enable Shizuku Fallback for Android/data Saves", prefs.allowShizukuSaves) { v ->
            onUpdatePrefs { it.copy(allowShizukuSaves = v) }
        }
        SettingToggleRow("RetroAchievements Hardcore Save Guard", prefs.raHardcoreGuard) { v ->
            onUpdatePrefs { it.copy(raHardcoreGuard = v) }
        }
        Text(
            text =
                "Active Locked-Save Tier: ${diagnostics.activeLockedTier.name} " +
                    "(Root: ${diagnostics.rootGranted}, Shizuku: ${diagnostics.shizukuAvailable})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onRequestHomeRole) { Text("Set Default Home App") }
            FilledTonalButton(onClick = onRequestStoragePermission) { Text("Grant All Files Access") }
        }
    }
}

@Composable
private fun EmulatorSummaryCard(emulators: List<ResolvedEmulator>) {
    val installedCount = emulators.count { it.isInstalled }
    SettingsCard("Detected Emulators ($installedCount / ${emulators.size} installed)") {
        emulators.forEach { item ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.spec.displayName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = item.installedPackage ?: "Not installed",
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        if (item.isInstalled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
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
