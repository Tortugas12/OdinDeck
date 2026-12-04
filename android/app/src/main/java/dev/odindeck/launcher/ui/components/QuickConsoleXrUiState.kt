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
    val glanceDownEnabled: Boolean = true,
)

private const val DISTANCE_MIN = 1
private const val DISTANCE_MAX = 10
private const val DIMMING_MIN = 0
private const val DIMMING_MAX = 8

internal val CYCLABLE_3DOF_MODES: List<Xr3DofMode> =
    listOf(Xr3DofMode.ZERO_DOF, Xr3DofMode.ANCHOR, Xr3DofMode.SMOOTH_FOLLOW)

internal val DISPLAY_SIZE_PRESET_PERCENTS: List<Int> = listOf(75, 85, 100, 110, 120)

internal fun nextThreeDofMode(current: Xr3DofMode): Xr3DofMode {
    val idx = CYCLABLE_3DOF_MODES.indexOf(current)
    return if (idx < 0) Xr3DofMode.ZERO_DOF else CYCLABLE_3DOF_MODES[(idx + 1) % CYCLABLE_3DOF_MODES.size]
}

internal fun stepDisplaySizePercent(
    currentPercent: Int,
    delta: Int,
): Int {
    val currentIdx =
        DISPLAY_SIZE_PRESET_PERCENTS
            .indexOfFirst { currentPercent <= it }
            .let { if (it < 0) DISPLAY_SIZE_PRESET_PERCENTS.lastIndex else it }
    return DISPLAY_SIZE_PRESET_PERCENTS[(currentIdx + delta).coerceIn(0, DISPLAY_SIZE_PRESET_PERCENTS.lastIndex)]
}

internal fun displaySizeLabel(percent: Int): String =
    when {
        percent <= 75 -> "Small"
        percent <= 85 -> "Medium"
        percent <= 100 -> "Large"
        percent <= 110 -> "Extra"
        else -> "Ultra"
    }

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
    onToggleGlanceDown: (Boolean) -> Unit,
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
        XrDisplaySteppers(state = state, ui = ui, onCommand = onCommand, onToggleGlanceDown = onToggleGlanceDown)
    }
}

@Composable
private fun XrDisplaySteppers(
    state: XrDeviceStateDto,
    ui: QuickConsoleXrUiState,
    onCommand: (XrCommandDto) -> Unit,
    onToggleGlanceDown: (Boolean) -> Unit,
) {
    StepperRow(
        label = "Display Size",
        value = displaySizeLabel(state.displaySizePercent),
        onMinus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = stepDisplaySizePercent(state.displaySizePercent, -1)))
        },
        onPlus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = stepDisplaySizePercent(state.displaySizePercent, 1)))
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
    ConsoleToggleRow(
        label = "Auto-Transparency (Glance-Down)",
        checked = ui.glanceDownEnabled,
        onCheckedChange = onToggleGlanceDown,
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
