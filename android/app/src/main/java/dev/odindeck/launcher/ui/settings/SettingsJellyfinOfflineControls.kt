package dev.odindeck.launcher.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineManifest
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineStore
import dev.odindeck.launcher.data.jellyfin.offline.OFFLINE_STORAGE_CAP_GB_OPTIONS
import dev.odindeck.launcher.data.jellyfin.offline.OfflineMediaStorageGroup
import dev.odindeck.launcher.data.jellyfin.offline.computeOfflineStorageBreakdown
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberDocumentPickerController
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/**
 * Isolated offline-storage settings helper for SettingsCategory.JELLYFIN so SettingsViewModel
 * remains untouched (below Detekt TooManyFunctions cap).
 */
internal fun LazyListScope.jellyfinOfflineSettingsItems(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    item(key = "jellyfin_wifi_only") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_download_offline_on_wi_fi_only),
            checked = prefs.jellyfinDownloadWifiOnly,
        ) { checked ->
            actions.onUpdatePrefs { it.copy(jellyfinDownloadWifiOnly = checked) }
        }
    }
    item(key = "jellyfin_auto_delete_watched") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_auto_delete_watched_offline_episodes),
            checked = prefs.jellyfinAutoDeleteWatchedEpisodes,
        ) { checked ->
            actions.onUpdatePrefs { it.copy(jellyfinAutoDeleteWatchedEpisodes = checked) }
        }
    }
    item(key = "jellyfin_offline_storage_cap") {
        JellyfinOfflineStorageCapRow(
            selectedCapGb = prefs.jellyfinOfflineStorageCapGb,
            onSelectCapGb = { cap ->
                actions.onUpdatePrefs { it.copy(jellyfinOfflineStorageCapGb = cap) }
            },
        )
    }
    item(key = "jellyfin_offline_breakdown") {
        JellyfinOfflineStorageBreakdownCard(capGb = prefs.jellyfinOfflineStorageCapGb)
    }
    item(key = "jellyfin_movies_folder") {
        JellyfinSafFolderPickerRow(
            title = stringResource(R.string.ui_movies_saf_folder),
            emptyHint = "Not selected — pick a folder for offline movie downloads and manual local movies.",
            folderUri = prefs.jellyfinMoviesFolderUri,
            legacyFallbackUri = prefs.jellyfinLocalFolderUri,
            onFolderPicked = { uri ->
                actions.onUpdatePrefs { it.copy(jellyfinMoviesFolderUri = uri) }
            },
        )
    }
    item(key = "jellyfin_tv_folder") {
        JellyfinSafFolderPickerRow(
            title = stringResource(R.string.ui_tv_shows_saf_folder),
            emptyHint = "Not selected — pick a folder for offline episodes and Show Name / SxxExx TV files.",
            folderUri = prefs.jellyfinTvFolderUri,
            legacyFallbackUri = prefs.jellyfinLocalFolderUri,
            onFolderPicked = { uri ->
                actions.onUpdatePrefs { it.copy(jellyfinTvFolderUri = uri) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JellyfinSafFolderPickerRow(
    title: String,
    emptyHint: String,
    folderUri: String?,
    legacyFallbackUri: String?,
    onFolderPicked: (String?) -> Unit,
) {
    val context = LocalContext.current
    val pickerController = rememberDocumentPickerController("jellyfin_saf_folder")
    var pickerError by remember { mutableStateOf<String?>(null) }
    val unavailableText = stringResource(R.string.picker_error_unavailable)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            pickerController.recordResult("jellyfin_saf_folder", uri != null)
            if (uri != null) {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatchingCancellable {
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                }
                onFolderPicked(uri.toString())
            }
        }
    val displayText =
        when {
            !folderUri.isNullOrBlank() -> "Configured: ${formatSafDisplayName(folderUri)}"
            !legacyFallbackUri.isNullOrBlank() ->
                "Using legacy folder: ${formatSafDisplayName(legacyFallbackUri)} — pick a dedicated folder to separate Movies & TV."
            else -> emptyHint
        }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        pickerError?.let { errorMsg ->
            Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ConsoleTonalButton(
                onClick = {
                    pickerController.launch(
                        tag = "jellyfin_saf_folder",
                        onBeforeLaunch = { pickerError = null },
                        onUnavailable = { pickerError = unavailableText },
                        open = { launcher.launch(null) },
                    )
                },
            ) {
                Text(stringResource(if (folderUri.isNullOrBlank()) R.string.ui_pick_folder else R.string.ui_change_folder))
            }
            if (!folderUri.isNullOrBlank()) {
                ConsoleOutlinedButton(onClick = { onFolderPicked(null) }) {
                    Text(stringResource(R.string.ui_clear_folder))
                }
            }
        }
    }
}

private fun formatSafDisplayName(uri: String): String = uri.substringAfterLast("%3A").substringAfterLast(':').ifBlank { uri }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JellyfinOfflineStorageCapRow(
    selectedCapGb: Int,
    onSelectCapGb: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.ui_offline_media_storage_cap),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(R.string.ui_automatically_prunes_oldest_offline),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OFFLINE_STORAGE_CAP_GB_OPTIONS.forEach { capGb ->
                val label = if (capGb == 0) "Unlimited" else "$capGb GB"
                if (selectedCapGb == capGb) {
                    ConsoleButton(onClick = { onSelectCapGb(capGb) }) { Text(label) }
                } else {
                    ConsoleOutlinedButton(onClick = { onSelectCapGb(capGb) }) { Text(label) }
                }
            }
        }
    }
}

@Composable
private fun JellyfinOfflineStorageBreakdownCard(capGb: Int) {
    val context = LocalContext.current
    val groups: List<OfflineMediaStorageGroup> =
        remember(context) {
            runCatchingCancellable {
                val indexFile =
                    File(
                        File(context.filesDir, JellyfinOfflineStore.DEFAULT_DIR_NAME),
                        JellyfinOfflineStore.INDEX_FILE_NAME,
                    )
                if (!indexFile.exists()) return@runCatchingCancellable emptyList()
                val manifest = Json { ignoreUnknownKeys = true }.decodeFromString<JellyfinOfflineManifest>(indexFile.readText())
                computeOfflineStorageBreakdown(manifest.downloads)
            }.getOrDefault(emptyList())
        }
    val totalBytes = groups.sumOf { it.totalBytes }
    val capLabel = if (capGb > 0) " / $capGb GB cap" else " (Unlimited)"
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_offline_storage_usage, formatOfflineBytes(totalBytes), capLabel),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.ui_no_completed_offline_media_downloads_yet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                groups.take(6).forEach { group ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val suffix = if (group.isTvSeries) " (${group.itemCount} ep)" else ""
                        Text(
                            text = "${group.label}$suffix",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatOfflineBytes(group.totalBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

private fun formatOfflineBytes(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
