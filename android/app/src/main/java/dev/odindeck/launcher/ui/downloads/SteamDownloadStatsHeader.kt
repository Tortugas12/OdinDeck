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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.download.DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.download.MAX_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.MIN_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.rememberIsCompactWidth
import java.util.Locale

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024L
private const val BYTES_PER_GB = 1024L * 1024L * 1024L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
private const val MAX_DISPLAY_HOURS = 99L

internal fun formatDownloadSpeed(bytesPerSec: Long): String =
    when {
        bytesPerSec <= 0L -> "Idle"
        bytesPerSec < BYTES_PER_KB -> "$bytesPerSec B/s"
        bytesPerSec < BYTES_PER_MB -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / BYTES_PER_KB.toDouble())
        else -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / BYTES_PER_MB.toDouble())
    }

internal fun formatEtaSeconds(
    remainingBytes: Long,
    bytesPerSec: Long,
): String? {
    if (remainingBytes <= 0L || bytesPerSec <= 0L) return null
    val rawSeconds = kotlin.math.ceil(remainingBytes.toDouble() / bytesPerSec.toDouble())
    val seconds = rawSeconds.toLong().coerceAtLeast(1L)
    return when {
        seconds < SECONDS_PER_MINUTE -> "~${seconds}s"
        seconds < SECONDS_PER_HOUR -> "~${seconds / SECONDS_PER_MINUTE}m"
        seconds / SECONDS_PER_HOUR > MAX_DISPLAY_HOURS -> ">99h"
        else -> {
            val hours = seconds / SECONDS_PER_HOUR
            val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
            String.format(Locale.US, "~%dh %02dm", hours, minutes)
        }
    }
}

internal fun formatDownloadBytes(bytes: Long): String =
    when {
        bytes <= 0L -> "0 B"
        bytes < BYTES_PER_KB -> "$bytes B"
        bytes < BYTES_PER_MB -> String.format(Locale.US, "%.1f KB", bytes / BYTES_PER_KB.toDouble())
        bytes < BYTES_PER_GB -> String.format(Locale.US, "%.1f MB", bytes / BYTES_PER_MB.toDouble())
        else -> String.format(Locale.US, "%.2f GB", bytes / BYTES_PER_GB.toDouble())
    }

/** On a phone, four numbers next to each other only fit up to this text size. */
private const val MAX_FONT_SCALE_FOR_ONE_ROW = 1.1f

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
    maxConcurrentRommDownloads: Int = DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS,
    onMaxConcurrentRommDownloadsChange: ((Int) -> Unit)? = null,
) {
    val freeGb = freeStorageBytes / BYTES_PER_GB.toDouble()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_device_downloads),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onMaxConcurrentRommDownloadsChange != null &&
                    MAX_MAX_CONCURRENT_ROMM_DOWNLOADS > MIN_MAX_CONCURRENT_ROMM_DOWNLOADS
                ) {
                    MaxActiveDownloadsStepper(
                        value = maxConcurrentRommDownloads,
                        onValueChange = onMaxConcurrentRommDownloadsChange,
                        modifier = clearCompletedModifier,
                    )
                }
                if (hasFinishedTasks) {
                    ConsoleOutlinedButton(
                        onClick = onClearFinished,
                        focusRequester = clearCompletedFocus,
                        modifier = clearCompletedModifier,
                    ) {
                        Text(stringResource(R.string.ui_clear_completed))
                    }
                }
            }
        }
        val hasRoomForFour = !rememberIsCompactWidth() || LocalDensity.current.fontScale <= MAX_FONT_SCALE_FOR_ONE_ROW
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (hasRoomForFour) 4 else 2,
        ) {
            StatMetric(
                label = stringResource(R.string.ui_current),
                value = formatDownloadSpeed(telemetry.currentBytesPerSec),
                modifier = Modifier.weight(1f),
            )
            StatMetric(
                label = stringResource(R.string.ui_peak),
                value = if (telemetry.peakBytesPerSec > 0L) formatDownloadSpeed(telemetry.peakBytesPerSec) else "--",
                modifier = Modifier.weight(1f),
            )
            StatMetric(
                label = stringResource(R.string.ui_total),
                value = formatDownloadBytes(telemetry.sessionDownloadedBytes),
                modifier = Modifier.weight(1f),
            )
            StatMetric(
                label = stringResource(R.string.ui_free_storage),
                value = String.format(Locale.US, "%.1f GB", freeGb),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MaxActiveDownloadsStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.ui_max_active),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        ConsoleOutlinedButton(
            onClick = { onValueChange((value - 1).coerceAtLeast(MIN_MAX_CONCURRENT_ROMM_DOWNLOADS)) },
            enabled = value > MIN_MAX_CONCURRENT_ROMM_DOWNLOADS,
        ) { Text("-") }
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
        ConsoleOutlinedButton(
            onClick = { onValueChange((value + 1).coerceAtMost(MAX_MAX_CONCURRENT_ROMM_DOWNLOADS)) },
            enabled = value < MAX_MAX_CONCURRENT_ROMM_DOWNLOADS,
        ) { Text("+") }
    }
}
