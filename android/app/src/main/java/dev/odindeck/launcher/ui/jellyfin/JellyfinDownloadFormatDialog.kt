package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

/**
 * Stereo-safe per-download quality picker dialog using ConsoleAlertDialog.
 */
@Composable
fun JellyfinDownloadFormatDialog(
    title: String,
    onSelectFormat: (JellyfinDownloadFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    val swapButtons = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester(key = title)

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendoButtons = swapButtons, onDismiss = onDismiss),
        title = {
            Text(
                text = "Download Offline",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose format for \"$title\":",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                JellyfinDownloadFormat.entries.forEachIndexed { index, format ->
                    val isFirst = index == 0
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = format.displayLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = format.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ConsoleTonalButton(
                                onClick = {
                                    onSelectFormat(format)
                                    onDismiss()
                                },
                                modifier = if (isFirst) Modifier.focusRequester(initialFocus) else Modifier,
                            ) {
                                Text("Download ${format.displayLabel}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
