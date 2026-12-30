package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import okhttp3.OkHttpClient
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.oemSecurityAndFleetItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "sys_fleet_tools_card") {
        FleetBackupAndDiagnosticsCard(prefs = prefs, actions = actions)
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
