package dev.odindeck.launcher.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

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
            label = "Download Offline on Wi-Fi Only",
            checked = prefs.jellyfinDownloadWifiOnly,
        ) { checked ->
            actions.onUpdatePrefs { it.copy(jellyfinDownloadWifiOnly = checked) }
        }
    }
    item(key = "jellyfin_movies_folder") {
        JellyfinSafFolderPickerRow(
            title = "Movies SAF Folder",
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
            title = "TV Shows SAF Folder",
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
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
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
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ConsoleTonalButton(onClick = { launcher.launch(null) }) {
                Text(if (folderUri.isNullOrBlank()) "Pick Folder" else "Change Folder")
            }
            if (!folderUri.isNullOrBlank()) {
                ConsoleOutlinedButton(onClick = { onFolderPicked(null) }) {
                    Text("Clear Folder")
                }
            }
        }
    }
}

private fun formatSafDisplayName(uri: String): String = uri.substringAfterLast("%3A").substringAfterLast(':').ifBlank { uri }
