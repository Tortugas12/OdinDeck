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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.diagnostics.CrashLogManager
import dev.odindeck.launcher.data.backup.LauncherBackupManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.update.AppUpdateChecker
import dev.odindeck.launcher.data.update.UpdateCheckResult
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.security.MessageDigest

enum class RemappableButton(
    val label: String,
    val defaultAction: RemappableAction,
) {
    BUTTON_X("X", RemappableAction.QUICK_ACTIONS),
    BUTTON_Y("Y", RemappableAction.GLOBAL_SEARCH),
    BUTTON_L3("L3", RemappableAction.TOGGLE_PERF_HUD),
    BUTTON_R3("R3", RemappableAction.OPEN_MEDIA_DRAWER),
    BUTTON_START("Start", RemappableAction.OPEN_QUICK_CONSOLE),
    BUTTON_SELECT("Select", RemappableAction.OPEN_SETTINGS),
    CHORD_L1_R1("L1+R1", RemappableAction.OPEN_APPS_DRAWER),
}

enum class RemappableAction(
    val label: String,
) {
    QUICK_ACTIONS("Quick Actions"),
    GLOBAL_SEARCH("Global Search"),
    OPEN_QUICK_CONSOLE("Quick Console"),
    OPEN_SETTINGS("Settings Drawer"),
    OPEN_APPS_DRAWER("Apps Drawer"),
    OPEN_MEDIA_DRAWER("Media Drawer"),
    TOGGLE_PERF_HUD("Toggle Perf HUD"),
    DISABLED("Disabled"),
}

object KioskPinPolicy {
    fun isValidPinFormat(pin: String): Boolean = pin.length == 4 && pin.all { it.isDigit() }

    fun hashPin(pin: String): String {
        require(isValidPinFormat(pin)) { "PIN must be exactly 4 digits" }
        val bytes = MessageDigest.getInstance("SHA-256").digest("odindeck_kiosk:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(
        pin: String,
        storedHash: String?,
    ): Boolean {
        if (storedHash.isNullOrBlank() || !isValidPinFormat(pin)) return false
        return hashPin(pin).equals(storedHash, ignoreCase = true)
    }
}

object ButtonRemapCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(rawJson: String?): Map<RemappableButton, RemappableAction> {
        val defaults = RemappableButton.entries.associateWith { it.defaultAction }.toMutableMap()
        if (rawJson.isNullOrBlank()) return defaults
        val parsed = runCatching { json.decodeFromString<Map<String, String>>(rawJson) }.getOrNull() ?: return defaults
        parsed.forEach { (k, v) ->
            val btn = RemappableButton.entries.firstOrNull { it.name == k } ?: return@forEach
            val act = RemappableAction.entries.firstOrNull { it.name == v } ?: return@forEach
            defaults[btn] = act
        }
        return defaults
    }

    fun encode(mapping: Map<RemappableButton, RemappableAction>): String =
        json.encodeToString(mapping.entries.associate { (k, v) -> k.name to v.name })

    fun nextAction(current: RemappableAction): RemappableAction {
        val entries = RemappableAction.entries
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.oemSecurityAndFleetItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "sys_kiosk_card") {
        KioskPinCard(prefs = prefs, actions = actions)
    }
    item(key = "sys_button_remap_card") {
        ControllerRemapCard(prefs = prefs, actions = actions)
    }
    item(key = "sys_fleet_tools_card") {
        FleetBackupAndDiagnosticsCard(prefs = prefs, actions = actions)
    }
}

@Composable
private fun KioskPinCard(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    val isLocked = !prefs.kioskPinHash.isNullOrBlank()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Kiosk / Guest PIN Lock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text =
                    if (isLocked) {
                        "4-digit Kiosk PIN is active. Settings, Delete/Offload, and Apps Drawer are guarded."
                    } else {
                        "Protect Settings and destructive actions with a 4-digit gamepad PIN (default demo PIN: 0000)."
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isLocked) {
                    ConsoleOutlinedButton(onClick = { actions.onUpdatePrefs { it.copy(kioskPinHash = null) } }) {
                        Text("Disable Kiosk PIN")
                    }
                } else {
                    ConsoleTonalButton(
                        onClick = {
                            val hash = KioskPinPolicy.hashPin("0000")
                            actions.onUpdatePrefs { it.copy(kioskPinHash = hash) }
                        },
                    ) {
                        Text("Enable 4-Digit Kiosk PIN")
                    }
                }
            }
        }
    }
}

@Composable
private fun ControllerRemapCard(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    val mapping = remember(prefs.buttonRemapJson) { ButtonRemapCodec.decode(prefs.buttonRemapJson) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Controller Button Remapping", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                ConsoleOutlinedButton(onClick = { actions.onUpdatePrefs { it.copy(buttonRemapJson = null) } }) {
                    Text("Reset")
                }
            }
            RemappableButton.entries.forEach { button ->
                val currentAction = mapping[button] ?: button.defaultAction
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(button.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    ConsoleTonalButton(
                        onClick = {
                            val updated = mapping.toMutableMap().apply { put(button, ButtonRemapCodec.nextAction(currentAction)) }
                            actions.onUpdatePrefs { it.copy(buttonRemapJson = ButtonRemapCodec.encode(updated)) }
                        },
                    ) {
                        Text(currentAction.label)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FleetBackupAndDiagnosticsCard(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Backup, Diagnostics & Updates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(
                    onClick = {
                        scope.launch {
                            val path =
                                withContext(Dispatchers.IO) {
                                    val dir = File(context.filesDir, "backups").apply { mkdirs() }
                                    val out = File(dir, "odindeck_config_backup.json")
                                    out.writeText(LauncherBackupManager.exportToJson(prefs))
                                    out.name
                                }
                            statusMessage = "Config exported (secrets excluded): $path"
                        }
                    },
                ) {
                    Text("Export Config JSON")
                }
                ConsoleTonalButton(
                    onClick = {
                        scope.launch {
                            val reportName =
                                withContext(Dispatchers.IO) {
                                    val dir = CrashLogManager.diagnosticsDir(context)
                                    val bundle =
                                        CrashLogManager.buildDiagnosticBundle(
                                            diagnosticsDir = dir,
                                            appVersion = BuildConfig.VERSION_NAME,
                                            enabledPlugins = prefs.enabledPluginIds,
                                        )
                                    val out = File(dir, "diagnostic_bundle.txt")
                                    out.writeText(bundle)
                                    out.name
                                }
                            statusMessage = "Diagnostic bundle saved: $reportName"
                        }
                    },
                ) {
                    Text("Export Diagnostics")
                }
                ConsoleOutlinedButton(
                    onClick = {
                        statusMessage = "Checking GitHub Releases…"
                        scope.launch {
                            val result =
                                AppUpdateChecker.checkLatestRelease(
                                    client = OkHttpClient(),
                                    currentVersion = BuildConfig.VERSION_NAME,
                                    owner = BuildConfig.GITHUB_OWNER,
                                    repo = "OdinDeck",
                                )
                            statusMessage =
                                when (result) {
                                    is UpdateCheckResult.UpToDate -> "Up to date (v${result.currentVersion})"
                                    is UpdateCheckResult.UpdateAvailable -> "Update available: ${result.latestTag}"
                                    is UpdateCheckResult.Error -> "Update check: ${result.message}"
                                }
                        }
                    },
                ) {
                    Text("Check for Updates")
                }
                ConsoleOutlinedButton(
                    onClick = { actions.onUpdatePrefs { it.copy(onboardingCompleted = false) } },
                ) {
                    Text("Run Setup Wizard Again")
                }
            }
            statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
