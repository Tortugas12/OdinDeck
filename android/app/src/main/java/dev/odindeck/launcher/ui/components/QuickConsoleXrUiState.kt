package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.companion.sbsDepthLabel
import dev.odindeck.launcher.ui.companion.stepSbsDepth
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto

/** Everything the contextual XR card needs; null in the drawer means "no XR glasses connected". */
@Immutable
data class QuickConsoleXrUiState(
    val xrState: XrDeviceStateDto,
    val ultraWideEnabled: Boolean,
    val handheldMode: HandheldExternalMode,
    val glanceDownEnabled: Boolean = true,
    val sbsDepthStep: Int = LauncherPreferences.DEFAULT_SBS_UI_DEPTH_STEP,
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
    onSetSbsDepthStep: (Int) -> Unit = {},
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
        XrBeastControlsList(
            state = state,
            ultraWideEnabled = ui.ultraWideEnabled,
            glanceDownEnabled = ui.glanceDownEnabled,
            onCommand = onCommand,
            onToggleUltraWide = onToggleUltraWide,
            onToggleGlanceDown = onToggleGlanceDown,
            sbsDepthStep = ui.sbsDepthStep,
            onSetSbsDepthStep = onSetSbsDepthStep,
            firstFocus = firstFocus,
            touchOnly = false,
        )
    }
}

@Composable
internal fun XrBeastControlsList(
    state: XrDeviceStateDto,
    ultraWideEnabled: Boolean,
    glanceDownEnabled: Boolean,
    onCommand: (XrCommandDto) -> Unit,
    onToggleUltraWide: (Boolean) -> Unit,
    onToggleGlanceDown: (Boolean) -> Unit,
    sbsDepthStep: Int = LauncherPreferences.DEFAULT_SBS_UI_DEPTH_STEP,
    onSetSbsDepthStep: (Int) -> Unit = {},
    firstFocus: FocusRequester? = null,
    touchOnly: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        XrSubGroupCaption("Tracking & Modes")
        XrThreeDofSelectorRow(
            currentMode = state.threeDofMode,
            onSelectMode = { mode -> onCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = mode.name)) },
            touchOnly = touchOnly,
            firstFocus = firstFocus,
        )
        if (state.threeDofMode == Xr3DofMode.ANCHOR) {
            // Only the main screen gives feedback of its own; the companion screen just sends the command.
            val onRecenterXrAnchor = LocalXrAnchorRecenter.current ?: { onCommand(XrCommandDto(XrCommandDto.RECENTER_DOF)) }
            XrControlButton(
                label = stringResource(R.string.ui_recenter_anchor),
                onClick = { onRecenterXrAnchor() },
                touchOnly = touchOnly,
            )
        }
        XrControlToggle(
            label = "3D SBS (3840×1080)",
            checked = state.is3dSbsActive,
            onCheckedChange = { onCommand(XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = it)) },
            touchOnly = touchOnly,
        )
        if (state.is3dSbsActive) {
            StepperRow(
                label = stringResource(R.string.ui_3d_sbs_depth),
                value = sbsDepthLabel(sbsDepthStep),
                onMinus = { onSetSbsDepthStep(stepSbsDepth(sbsDepthStep, -1)) },
                onPlus = { onSetSbsDepthStep(stepSbsDepth(sbsDepthStep, 1)) },
                touchOnly = touchOnly,
            )
        }
        XrControlToggle(
            label = stringResource(R.string.ui_ultrawide_32_9),
            checked = ultraWideEnabled,
            onCheckedChange = onToggleUltraWide,
            touchOnly = touchOnly,
        )
        XrSubGroupCaption("Screen Size")
        XrScreenSizeControls(state = state, onCommand = onCommand, touchOnly = touchOnly)
        XrSubGroupCaption("Lens Tint")
        XrLensTintControls(
            state = state,
            glanceDownEnabled = glanceDownEnabled,
            onCommand = onCommand,
            onToggleGlanceDown = onToggleGlanceDown,
            touchOnly = touchOnly,
        )
    }
}

@Composable
private fun XrSubGroupCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun XrThreeDofSelectorRow(
    currentMode: Xr3DofMode,
    onSelectMode: (Xr3DofMode) -> Unit,
    touchOnly: Boolean,
    firstFocus: FocusRequester?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.ui_3dof_mode),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CYCLABLE_3DOF_MODES.forEachIndexed { index, mode ->
                val pillLabel =
                    when (mode) {
                        Xr3DofMode.ZERO_DOF -> "0DoF"
                        Xr3DofMode.ANCHOR -> "Anchor"
                        else -> "Follow"
                    }
                val selected = currentMode == mode
                if (!touchOnly) {
                    FocusableSelectablePill(
                        label = pillLabel,
                        selected = selected,
                        onClick = { onSelectMode(mode) },
                        focusRequester = if (index == 0) firstFocus else null,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TouchSelectablePill(
                        label = pillLabel,
                        selected = selected,
                        onClick = { onSelectMode(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusableSelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier =
            modifier
                .consoleFocusRing(
                    isFocused = isFocused,
                    cornerRadius = 14.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(
                    cornerRadius = 14.dp,
                    interactionSource = interactionSource,
                    onClick = onClick,
                    focusRequester = focusRequester,
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TouchSelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.touchOnlyButton { currentOnClick() }.semantics { this.selected = selected },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun XrScreenSizeControls(
    state: XrDeviceStateDto,
    onCommand: (XrCommandDto) -> Unit,
    touchOnly: Boolean,
) {
    StepperRow(
        label = stringResource(R.string.ui_display_size),
        value = displaySizeLabel(state.displaySizePercent),
        onMinus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = stepDisplaySizePercent(state.displaySizePercent, -1)))
        },
        onPlus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = stepDisplaySizePercent(state.displaySizePercent, 1)))
        },
        touchOnly = touchOnly,
    )
    StepperRow(
        label = stringResource(R.string.ui_distance),
        value = "${state.displayDistanceLevel}",
        onMinus = {
            val level = (state.displayDistanceLevel - 1).coerceAtLeast(DISTANCE_MIN)
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = level))
        },
        onPlus = {
            val level = (state.displayDistanceLevel + 1).coerceAtMost(DISTANCE_MAX)
            onCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = level))
        },
        touchOnly = touchOnly,
    )
}

@Composable
private fun XrLensTintControls(
    state: XrDeviceStateDto,
    glanceDownEnabled: Boolean,
    onCommand: (XrCommandDto) -> Unit,
    onToggleGlanceDown: (Boolean) -> Unit,
    touchOnly: Boolean,
) {
    XrControlToggle(
        label = stringResource(R.string.ui_auto_transparency_glance_down),
        checked = glanceDownEnabled,
        onCheckedChange = onToggleGlanceDown,
        touchOnly = touchOnly,
    )
    XrControlButton(
        label =
            if (state.isManualTransparent) {
                stringResource(
                    R.string.ui_restore_lens_tint,
                )
            } else {
                stringResource(R.string.ui_instant_clear_lenses)
            },
        onClick = { onCommand(XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = !state.isManualTransparent)) },
        touchOnly = touchOnly,
    )
    val dimmingLabel =
        when {
            state.isManualTransparent -> "Dimming (Cleared)"
            state.isAutoTransparent -> "Dimming (Auto-Transparent)"
            else -> "Dimming"
        }
    StepperRow(
        label = dimmingLabel,
        value = "${state.dimmingLevel}",
        onMinus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = (state.dimmingLevel - 1).coerceAtLeast(DIMMING_MIN)))
        },
        onPlus = {
            onCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = (state.dimmingLevel + 1).coerceAtMost(DIMMING_MAX)))
        },
        touchOnly = touchOnly,
    )
}

@Composable
private fun XrControlButton(
    label: String,
    onClick: () -> Unit,
    touchOnly: Boolean,
    focusRequester: FocusRequester? = null,
) {
    if (!touchOnly) {
        ConsoleTonalButton(
            onClick = onClick,
            focusRequester = focusRequester,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(label)
        }
    } else {
        val currentOnClick by rememberUpdatedState(onClick)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .touchOnlyButton { currentOnClick() },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun XrControlToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    touchOnly: Boolean,
    focusRequester: FocusRequester? = null,
) {
    if (!touchOnly) {
        ConsoleToggleRow(
            label = label,
            checked = checked,
            onCheckedChange = onCheckedChange,
            focusRequester = focusRequester,
        )
    } else {
        val currentChecked by rememberUpdatedState(checked)
        val currentOnToggle by rememberUpdatedState(onCheckedChange)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .switchSemantics(checked)
                    .semantics(mergeDescendants = true) {
                        onClick {
                            currentOnToggle(!currentChecked)
                            true
                        }
                    }.pointerInput(Unit) { detectTapGestures { currentOnToggle(!currentChecked) } },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Switch(checked = checked, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    touchOnly: Boolean,
) {
    val decrease = stringResource(R.string.ui_decrease, label)
    val increase = stringResource(R.string.ui_increase, label)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (!touchOnly) {
            ConsoleTonalButton(onClick = onMinus) { StepperSymbol("−", decrease) }
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
            ConsoleTonalButton(onClick = onPlus) { StepperSymbol("+", increase) }
        } else {
            TouchStepperPill("−", decrease, onMinus)
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
            TouchStepperPill("+", increase, onPlus)
        }
    }
}

/** A button for the companion screen, which must not take focus from the main screen. */
private fun Modifier.touchOnlyButton(
    label: String? = null,
    onClick: () -> Unit,
): Modifier =
    sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (label != null) contentDescription = label
            onClick {
                onClick()
                true
            }
        }.pointerInput(Unit) { detectTapGestures { onClick() } }

@Composable
private fun TouchStepperPill(
    symbol: String,
    label: String,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.touchOnlyButton(label) { currentOnClick() },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}
