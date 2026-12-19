package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import java.util.Locale

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024L
private const val BYTES_PER_GB = 1024L * 1024L * 1024L

internal fun formatDownloadSpeed(bytesPerSec: Long): String =
    when {
        bytesPerSec <= 0L -> "Idle"
        bytesPerSec < BYTES_PER_KB -> "$bytesPerSec B/s"
        bytesPerSec < BYTES_PER_MB -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / BYTES_PER_KB.toDouble())
        else -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / BYTES_PER_MB.toDouble())
    }

internal fun formatDownloadBytes(bytes: Long): String =
    when {
        bytes <= 0L -> "0 B"
        bytes < BYTES_PER_KB -> "$bytes B"
        bytes < BYTES_PER_MB -> String.format(Locale.US, "%.1f KB", bytes / BYTES_PER_KB.toDouble())
        bytes < BYTES_PER_GB -> String.format(Locale.US, "%.1f MB", bytes / BYTES_PER_MB.toDouble())
        else -> String.format(Locale.US, "%.2f GB", bytes / BYTES_PER_GB.toDouble())
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SteamDownloadStatsHeader(
    telemetry: DownloadTelemetrySnapshot,
    freeStorageBytes: Long,
    hasFinishedTasks: Boolean,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
    clearCompletedFocus: FocusRequester? = null,
    clearCompletedModifier: Modifier = Modifier,
) {
    val freeGb = freeStorageBytes / BYTES_PER_GB.toDouble()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Device Downloads",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (hasFinishedTasks) {
                ConsoleOutlinedButton(
                    onClick = onClearFinished,
                    focusRequester = clearCompletedFocus,
                    modifier = clearCompletedModifier,
                ) {
                    Text("Clear Completed")
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatMetric(label = "Current", value = formatDownloadSpeed(telemetry.currentBytesPerSec))
            StatMetric(
                label = "Peak",
                value = if (telemetry.peakBytesPerSec > 0L) formatDownloadSpeed(telemetry.peakBytesPerSec) else "--",
            )
            StatMetric(label = "Total", value = formatDownloadBytes(telemetry.sessionDownloadedBytes))
            StatMetric(label = "Free Storage", value = String.format(Locale.US, "%.1f GB", freeGb))
        }
    }
}

@Composable
private fun StatMetric(
    label: String,
    value: String,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
