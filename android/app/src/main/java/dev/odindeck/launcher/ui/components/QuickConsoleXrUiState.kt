package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto

/** Everything the contextual XR card needs; null in the drawer means "no XR glasses connected". */
data class QuickConsoleXrUiState(
    val xrState: XrDeviceStateDto,
    val ultraWideEnabled: Boolean,
    val handheldMode: HandheldExternalMode,
)

private const val SIZE_MIN = 70
private const val SIZE_MAX = 120
private const val SIZE_STEP = 5
private const val DISTANCE_MIN = 1
private const val DISTANCE_MAX = 9
private const val DIMMING_MIN = 0
private const val DIMMING_MAX = 9

internal fun nextThreeDofMode(current: Xr3DofMode): Xr3DofMode = Xr3DofMode.entries[(current.ordinal + 1) % Xr3DofMode.entries.size]

internal fun threeDofLabel(mode: Xr3DofMode): String =
    when (mode) {
        Xr3DofMode.ZERO_DOF -> "0DoF"
        Xr3DofMode.ANCHOR -> "Anchor"
        Xr3DofMode.SMOOTH_FOLLOW -> "Smooth Follow"
        Xr3DofMode.ULTRAWIDE -> "UltraWide"
        Xr3DofMode.SIDE -> "Side"
    }

/** Contextual XR Controls card; rendered by [QuickConsoleDrawer] only when XR glasses are connected. */
@Composable
fun QuickConsoleXrSection(
    ui: QuickConsoleXrUiState,
    onCommand: (XrCommandDto) -> Unit,
    onToggleUltraWide: (Boolean) -> Unit,
    onToggleHandheldScreen: () -> Unit,
    firstFocus: FocusRequester? = null,
) {
    val state = ui.xrState
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = state.deviceName.ifBlank { "XR Glasses" } + " Controls",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        ConsoleTonalButton(
            onClick = {
                onCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = nextThreeDofMode(state.threeDofMode).name))
            },
            focusRequester = firstFocus,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("3DoF Mode: ${threeDofLabel(state.threeDofMode)}")
        }
        ConsoleToggleRow(
            label = "3D SBS (3840×1080)",
            checked = state.is3dSbsActive,
            onCheckedChange = { onCommand(XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = it)) },
        )
        ConsoleToggleRow(
            label = "UltraWide 32:9",
            checked = ui.ultraWideEnabled,
            onCheckedChange = onToggleUltraWide,
        )
        StepperRow(
            label = "Display Size",
            value = "${state.displaySizePercent}%",
            onMinus = {
                onCommand(
                    XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = (state.displaySizePercent - SIZE_STEP).coerceAtLeast(SIZE_MIN)),
                )
            },
            onPlus = {
                onCommand(
                    XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = (state.displaySizePercent + SIZE_STEP).coerceAtMost(SIZE_MAX)),
                )
            },
        )
        StepperRow(
            label = "Distance",
            value = "${state.displayDistanceLevel}",
            onMinus = {
                val level = (state.displayDistanceLevel - 1).coerceAtLeast(DISTANCE_MIN)
                onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = level))
            },
            onPlus = {
                val level = (state.displayDistanceLevel + 1).coerceAtMost(DISTANCE_MAX)
                onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = level))
            },
        )
        StepperRow(
            label = if (state.isAutoTransparent) "Dimming (Auto-Transparent)" else "Dimming",
            value = "${state.dimmingLevel}",
            onMinus = {
                onCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = (state.dimmingLevel - 1).coerceAtLeast(DIMMING_MIN)))
            },
            onPlus = {
                onCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = (state.dimmingLevel + 1).coerceAtMost(DIMMING_MAX)))
            },
        )
        ConsoleTonalButton(onClick = onToggleHandheldScreen, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (ui.handheldMode == HandheldExternalMode.OLED_BLACKOUT) {
                    "Handheld Screen: Pure OLED Black"
                } else {
                    "Handheld Screen: Companion Deck"
                },
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        ConsoleTonalButton(onClick = onMinus) { Text("−") }
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
        ConsoleTonalButton(onClick = onPlus) { Text("+") }
    }
}
