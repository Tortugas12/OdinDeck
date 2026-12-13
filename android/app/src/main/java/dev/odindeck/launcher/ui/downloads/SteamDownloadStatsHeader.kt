package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import java.util.Locale

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024L
private const val BYTES_PER_GB = 1024L * 1024L * 1024L
private const val SPARKLINE_MAX_SAMPLES = 60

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
) {
    val freeGb = freeStorageBytes / BYTES_PER_GB.toDouble()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (hasFinishedTasks) {
                ConsoleOutlinedButton(onClick = onClearFinished) {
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
        SteamSpeedSparkline(
            samples = telemetry.speedHistoryBytesPerSec,
            peakBytesPerSec = telemetry.peakBytesPerSec,
        )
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

@Composable
private fun SteamSpeedSparkline(
    samples: List<Long>,
    peakBytesPerSec: Long,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val barColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    val strokeColor = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            val gridFractions = listOf(0.25f, 0.50f, 0.75f)
            gridFractions.forEach { frac ->
                val y = size.height * frac
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            if (samples.isEmpty()) return@Canvas
            val maxScale = maxOf(peakBytesPerSec, samples.maxOrNull() ?: 1L, 1L).toFloat()
            val visible = samples.takeLast(SPARKLINE_MAX_SAMPLES)
            val step = size.width / SPARKLINE_MAX_SAMPLES.toFloat()
            val startSlot = SPARKLINE_MAX_SAMPLES - visible.size
            val strokePath = Path()
            visible.forEachIndexed { idx, sample ->
                val slotX = (startSlot + idx) * step
                val norm = (sample.toFloat() / maxScale).coerceIn(0f, 1f)
                val barHeight = (norm * size.height).coerceAtLeast(if (sample > 0L) 2.dp.toPx() else 0f)
                val topY = size.height - barHeight
                drawRect(
                    color = barColor,
                    topLeft = Offset(slotX, topY),
                    size = Size((step * 0.75f).coerceAtLeast(1f), barHeight),
                )
                val centerX = slotX + (step * 0.375f)
                if (idx == 0) {
                    strokePath.moveTo(centerX, topY)
                } else {
                    strokePath.lineTo(centerX, topY)
                }
            }
            if (visible.size > 1) {
                drawPath(
                    path = strokePath,
                    color = strokeColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
    Spacer(Modifier.height(2.dp))
}
