package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.device.DeviceCapabilities
import dev.odindeck.launcher.core.device.DeviceCapabilityDetector
import dev.odindeck.launcher.core.device.PowerAction
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import java.util.Locale

internal fun formatPerformanceHudLine(snapshot: DeviceTelemetrySnapshot): String {
    val parts = mutableListOf<String>()
    snapshot.fps?.takeIf { it > 0.5f }?.let { parts += String.format(Locale.US, "%.0f FPS", it) }
    if (snapshot.batteryPercent > 0) parts += "${snapshot.batteryPercent}%"
    if (snapshot.watts > 0.05) parts += String.format(Locale.US, "%.1fW", snapshot.watts)
    if (snapshot.batteryTempC > 0f) parts += String.format(Locale.US, "%.0f°C", snapshot.batteryTempC)
    if (snapshot.ramTotalMb > 0L) {
        val usedGb = snapshot.ramUsedMb / 1024f
        val totalGb = snapshot.ramTotalMb / 1024f
        parts += String.format(Locale.US, "RAM %.1f/%.0fG", usedGb, totalGb)
    }
    return parts.joinToString(" · ").ifBlank { "Telemetry…" }
}

@Composable
fun PerformanceHudPill(
    snapshot: DeviceTelemetrySnapshot,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatPerformanceHudLine(snapshot),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun PowerMenuDialog(
    capabilities: DeviceCapabilities,
    onExecuteAction: (PowerAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val availableActions = DeviceCapabilityDetector.resolveAvailablePowerActions(capabilities)
    val firstFocus = rememberDialogInitialFocusRequester("power_menu")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_power_menu)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (availableActions.isEmpty()) {
                    Text(
                        text =
                            "Direct Sleep, Reboot, and Power Off require Root or Shizuku permissions. " +
                                "Enable Root or Shizuku in Settings → Root & Shizuku to unlock hardware power controls.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    availableActions.forEachIndexed { idx, action ->
                        ConsoleTonalButton(
                            onClick = { onExecuteAction(action) },
                            focusRequester = if (idx == 0) firstFocus else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("${action.label} — ${action.description}")
                        }
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(
                onClick = onDismiss,
                focusRequester = if (availableActions.isEmpty()) firstFocus else null,
            ) {
                Text(stringResource(R.string.ui_close))
            }
        },
    )
}
