package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.SettingsActions
import dev.odindeck.launcher.ui.companion.sbsDepthLabel
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleToggleRow
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrLiveImuSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

private val GlancePitchOptions = listOf(-15, -22, -30)
private val GlanceDebounceOptions = listOf(150, 250, 400)
private val SbsDepthOptions = listOf(0, 1, 2, 3)
private val HandheldOptions =
    listOf(
        "Pure OLED Black" to LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT,
        "Companion Deck" to LauncherPreferences.HANDHELD_MODE_COMPANION_DECK,
    )

/** External Monitor & XR settings section. */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.xrDisplaySettingsItems(
    prefs: LauncherPreferences,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    firstControlFocus: FocusRequester,
    actions: SettingsActions,
    xrState: XrDeviceStateDto? = null,
    liveImuFlow: StateFlow<XrLiveImuSample?>? = null,
) {
    item(key = "xr_header") {
        SettingsSectionHeader(
            title = stringResource(R.string.settings_category_xr_display),
            subtitle = stringResource(R.string.ui_route_games_to_usb_c_hdmi_monitors_tvs),
        )
    }
    item(key = "xr_auto_route") {
        ConsoleToggleRow(
            label = stringResource(R.string.ui_auto_route_to_external_display),
            checked = prefs.externalDisplayAutoRoute,
            focusRequester = firstControlFocus,
            onCheckedChange = { on -> actions.onUpdatePrefs { it.copy(externalDisplayAutoRoute = on) } },
        )
    }
    item(key = "xr_couch_mode") {
        ConsoleToggleRow(stringResource(R.string.ui_10_foot_couch_mode_tv_scaling), prefs.couchModeTvScaling) { on ->
            actions.onUpdatePrefs { it.copy(couchModeTvScaling = on) }
        }
    }
    item(key = "xr_handheld_mode") {
        XrHandheldModeSelector(prefs = prefs, actions = actions)
    }
    item(key = "xr_wear_and_sbs") {
        XrWearAndSbsSettingsControls(prefs = prefs, xrState = xrState, actions = actions)
    }
    item(key = "xr_ultrawide") {
        ConsoleToggleRow(stringResource(R.string.ui_ultrawide_32_9_mode), prefs.xrUltraWideModeEnabled) { on ->
            actions.onSetUltraWide(on)
        }
    }
    if (prefs.xrUltraWideModeEnabled) {
        item(key = "xr_apollo_uuid") {
            XrApolloUuidField(
                savedUuid = prefs.apolloUltraWideAppUuid,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestTextEdit,
                onUpdateUuid = { trimmed ->
                    actions.onUpdatePrefs { it.copy(apolloUltraWideAppUuid = trimmed) }
                },
            )
        }
    }
    item(key = "xr_glance_toggle") {
        ConsoleToggleRow(stringResource(R.string.ui_auto_transparency_glance_down), prefs.xrGlanceDownEnabled) { on ->
            actions.onUpdatePrefs { it.copy(xrGlanceDownEnabled = on) }
        }
    }
    item(key = "xr_glance_status") {
        XrGlanceStatusLine(xrState = xrState, liveImuFlow = liveImuFlow)
    }
    if (prefs.xrGlanceDownEnabled) {
        item(key = "xr_glance_pitch") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ui_trigger_pitch), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlancePitchOptions.forEach { deg ->
                        ConsoleSelectableButton(
                            selected = prefs.xrGlanceDownTriggerPitchDeg == deg,
                            onClick = { actions.onUpdatePrefs { it.copy(xrGlanceDownTriggerPitchDeg = deg) } },
                        ) { Text("$deg°") }
                    }
                }
            }
        }
        item(key = "xr_glance_debounce") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ui_debounce), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlanceDebounceOptions.forEach { ms ->
                        ConsoleSelectableButton(
                            selected = prefs.xrGlanceDownDebounceMs == ms,
                            onClick = { actions.onUpdatePrefs { it.copy(xrGlanceDownDebounceMs = ms) } },
                        ) { Text(stringResource(R.string.ui_ms, ms)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XrHandheldModeSelector(
    prefs: LauncherPreferences,
    actions: SettingsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ui_handheld_screen_mode_external_active), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HandheldOptions.forEach { (label, value) ->
                ConsoleSelectableButton(
                    selected = prefs.handheldExternalScreenMode == value,
                    onClick = { actions.onUpdatePrefs { it.copy(handheldExternalScreenMode = value) } },
                ) { Text(label) }
            }
        }
    }
}

@Composable
private fun XrApolloUuidField(
    savedUuid: String,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    onUpdateUuid: (String) -> Unit,
) {
    var uuidText by remember(savedUuid) { mutableStateOf(savedUuid) }
    ConsoleTextField(
        fieldKey = "xr_apollo_uuid",
        value = uuidText,
        onValueChange = { text ->
            uuidText = text
            onUpdateUuid(text.trim())
        },
        activeEditingFieldKey = activeEditingFieldKey,
        onRequestEdit = onRequestTextEdit,
        label = stringResource(R.string.ui_apollo_32_9_app_uuid),
        placeholder = stringResource(R.string.ui_auto_detect_when_blank),
    )
}

@Composable
private fun XrGlanceStatusLine(
    xrState: XrDeviceStateDto?,
    liveImuFlow: StateFlow<XrLiveImuSample?>?,
) {
    val imuFlow = remember(liveImuFlow) { liveImuFlow ?: MutableStateFlow(null) }
    val liveImu by imuFlow.collectAsStateWithLifecycle(initialValue = null)
    Text(
        text = formatGlanceStatusText(xrState = xrState, liveImu = liveImu),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XrWearAndSbsSettingsControls(
    prefs: LauncherPreferences,
    xrState: XrDeviceStateDto?,
    actions: SettingsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ConsoleToggleRow(stringResource(R.string.ui_auto_flip_to_handheld_when_glasses_removed), prefs.xrWearAutoFlipEnabled) { on ->
                actions.onUpdatePrefs { it.copy(xrWearAutoFlipEnabled = on) }
            }
            Text(
                text = formatWearStatusText(xrState),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ui_3d_sbs_launcher_depth), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SbsDepthOptions.forEach { step ->
                    ConsoleSelectableButton(
                        selected = prefs.xrSbsUiDepthStep == step,
                        onClick = { actions.onUpdatePrefs { it.copy(xrSbsUiDepthStep = step) } },
                    ) { Text(sbsDepthLabel(step)) }
                }
            }
        }
        if (xrState?.isConnected == true) {
            ConsoleToggleRow(stringResource(R.string.ui_3d_sbs_active_3840_1080), xrState.is3dSbsActive) { on ->
                actions.onSet3dSbsActive(on)
            }
        }
        ConsoleToggleRow(stringResource(R.string.ui_default_to_3d_sbs_on_glasses_connect), prefs.xrDefault3dSbsOnConnect) { on ->
            actions.onUpdatePrefs { it.copy(xrDefault3dSbsOnConnect = on) }
        }
        ConsoleToggleRow(stringResource(R.string.ui_spatial_3d_floating_layout_auto_in_3d_sbs), prefs.xrSpatial3dLayoutEnabled) { on ->
            actions.onUpdatePrefs { it.copy(xrSpatial3dLayoutEnabled = on) }
        }
    }
}

internal fun formatWearStatusText(xrState: XrDeviceStateDto?): String =
    when {
        xrState?.isConnected == true && xrState.wearStatusSupported && xrState.isWorn ->
            "Wear Detection: Active (Glasses worn)"
        xrState?.isConnected == true && xrState.wearStatusSupported ->
            "Wear Detection: Off-head (Routed to handheld)"
        xrState?.isConnected == true ->
            "Wear Detection: Requires Beast firmware & SDK update"
        else ->
            "Wear Detection: Flips launcher to handheld when glasses are removed (running games stay untouched)."
    }

internal fun formatGlanceStatusText(
    xrState: XrDeviceStateDto?,
    liveImu: XrLiveImuSample?,
): String =
    when {
        xrState?.isConnected == true && xrState.sdkBackingMode == "VITURE_SDK_NO_USB_PERM" ->
            "USB permission needed — unplug and replug glasses, then tap Always Allow."
        xrState?.isConnected == true && xrState.sdkBackingMode == "VITURE_SDK_OPEN_FAILED" ->
            "Beast SDK failed to open USB session — unplug and replug glasses."
        xrState?.isConnected == true && liveImu != null ->
            "Active in Anchor mode • Pitch: ${liveImu.pitchDegrees.toInt()}° " +
                "(center: ${xrState.anchorBaselinePitchDeg.toInt()}°) • " +
                "X: ${formatAxis(liveImu.accelX)} Y: ${formatAxis(liveImu.accelY)} Z: ${formatAxis(liveImu.accelZ)}"
        xrState?.isConnected == true ->
            "Active in Anchor mode • Waiting for Beast IMU sensor..."
        else ->
            "Active only in Anchor (3DoF) mode. Recenter with L3 + R3 or Menu."
    }

private fun formatAxis(value: Float): String = String.format(Locale.US, "%.2f", value)
