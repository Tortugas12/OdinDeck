package dev.odindeck.launcher.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.diagnostics.CrashLogManager
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.backup.LauncherBackupManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.update.AppUpdateChecker
import dev.odindeck.launcher.data.update.UpdateCheckResult
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberDocumentPickerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.ByteArrayOutputStream
import java.io.InputStream

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.oemSecurityAndFleetItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "sys_fleet_tools_card") {
        FleetBackupAndDiagnosticsCard(prefs = prefs, actions = actions)
    }
}

private fun describeUpdate(result: UpdateCheckResult): String =
    when (result) {
        is UpdateCheckResult.UpToDate -> "Up to date (v${result.currentVersion})"
        is UpdateCheckResult.UpdateAvailable -> "Update available: ${result.latestTag}"
        is UpdateCheckResult.Error -> "Update check: ${result.message}"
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

    fun save(
        uri: Uri?,
        done: String,
        content: () -> String,
    ) {
        if (uri == null) return
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatchingCancellable { context.writeDocument(uri, content()) } }
            statusMessage = if (result.isSuccess) done else "The file couldn't be written. Try another folder."
        }
    }
    val pickerController = rememberDocumentPickerController("settings_document")
    val unavailableText = stringResource(R.string.picker_error_unavailable)

    val saveSettings =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(LauncherBackupManager.MIME_TYPE)) { uri ->
            pickerController.recordResult("export_settings", uri != null)
            save(uri, "Settings exported. Passwords, tokens, and folder choices are not included.") {
                LauncherBackupManager.exportToJson(prefs)
            }
        }
    val saveDiagnostics =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            pickerController.recordResult("export_diagnostics", uri != null)
            save(uri, "Diagnostics exported.") {
                CrashLogManager.buildDiagnosticBundle(
                    diagnosticsDir = CrashLogManager.diagnosticsDir(context),
                    appVersion = BuildConfig.VERSION_NAME,
                    enabledPlugins = prefs.enabledPluginIds,
                )
            }
        }
    val openSettings =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            pickerController.recordResult("import_settings", uri != null)
            if (uri != null) {
                scope.launch {
                    val raw = withContext(Dispatchers.IO) { runCatchingCancellable { context.readDocument(uri) }.getOrDefault("") }
                    val isBackup = LauncherBackupManager.importFromJson(raw, prefs).isSuccess
                    if (isBackup) actions.onUpdatePrefs { LauncherBackupManager.importFromJson(raw, it).getOrDefault(it) }
                    statusMessage = if (isBackup) "Settings imported." else "This file is not an OdinDeck settings backup."
                }
            }
        }

    fun pick(
        tag: String,
        open: () -> Unit,
    ) {
        pickerController.launch(
            tag = tag,
            onBeforeLaunch = { statusMessage = null },
            onUnavailable = { statusMessage = unavailableText },
            open = open,
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.ui_backup_diagnostics_updates),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConsoleTonalButton(onClick = { pick("export_settings") { saveSettings.launch(LauncherBackupManager.FILE_NAME) } }) {
                    Text(stringResource(R.string.ui_export_settings))
                }
                ConsoleTonalButton(onClick = { pick("import_settings") { openSettings.launch(arrayOf("*/*")) } }) {
                    Text(stringResource(R.string.ui_import_settings))
                }
                ConsoleTonalButton(onClick = { pick("export_diagnostics") { saveDiagnostics.launch("odindeck_diagnostics.txt") } }) {
                    Text(stringResource(R.string.ui_export_diagnostics))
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
                            statusMessage = describeUpdate(result)
                        }
                    },
                ) {
                    Text(stringResource(R.string.ui_check_for_updates))
                }
                ConsoleOutlinedButton(
                    onClick = { actions.onUpdatePrefs { it.copy(onboardingCompleted = false) } },
                ) {
                    Text(stringResource(R.string.ui_run_setup_wizard_again))
                }
            }
            statusMessage?.let { BackupResultText(it) }
        }
    }
}

/** Scrolls itself into view: the card is often taller than the screen, and this line is its last. */
@Composable
private fun BackupResultText(message: String) {
    val intoView = remember { BringIntoViewRequester() }
    LaunchedEffect(message) {
        withFrameNanos { }
        intoView.bringIntoView()
    }
    Text(
        message,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.bringIntoViewRequester(intoView).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private fun Context.writeDocument(
    uri: Uri,
    text: String,
) = checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }

private fun Context.readDocument(uri: Uri): String {
    val limit = LauncherBackupManager.MAX_FILE_BYTES
    val bytes = checkNotNull(contentResolver.openInputStream(uri)).use { it.buffered().readAtMost(limit + 1) }
    return if (bytes.size > limit) "" else bytes.decodeToString()
}

private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
