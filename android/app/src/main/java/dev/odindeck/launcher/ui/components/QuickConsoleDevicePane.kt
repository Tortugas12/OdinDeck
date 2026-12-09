package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.device.AynHardwareState
import dev.odindeck.launcher.core.device.DeviceQuickControlState
import dev.odindeck.launcher.core.device.SystemRotationMode
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import kotlin.math.roundToInt

internal fun nextXr3DofMode(current: Xr3DofMode): Xr3DofMode =
    when (current) {
        Xr3DofMode.ZERO_DOF -> Xr3DofMode.ANCHOR
        Xr3DofMode.ANCHOR -> Xr3DofMode.SMOOTH_FOLLOW
        Xr3DofMode.SMOOTH_FOLLOW, Xr3DofMode.ULTRAWIDE, Xr3DofMode.SIDE -> Xr3DofMode.ZERO_DOF
    }

internal fun xr3DofShortLabel(mode: Xr3DofMode): String =
    when (mode) {
        Xr3DofMode.ZERO_DOF -> "0DoF"
        Xr3DofMode.ANCHOR -> "Anchor"
        Xr3DofMode.SMOOTH_FOLLOW -> "Follow"
        Xr3DofMode.ULTRAWIDE -> "Ultra"
        Xr3DofMode.SIDE -> "Side"
    }

internal data class QuickPaneFocusHooks(
    val firstFocus: FocusRequester? = null,
    val onFirstFocused: () -> Unit = {},
    val onLastFocused: () -> Unit = {},
)

internal data class DevicePaneActions(
    val onStepBrightness: (Float) -> Unit,
    val onRequestWriteSettings: () -> Unit,
    val onStepVolume: (Float) -> Unit,
    val onOpenWifi: () -> Unit,
    val onOpenBluetooth: () -> Unit,
    val onToggleDnd: () -> Unit,
    val onCycleRotation: () -> Unit = {},
    val onCycleAynPerf: () -> Unit,
    val onCycleAynFan: () -> Unit,
    val onToggleAynBypass: () -> Unit,
)

@Composable
internal fun QuickConsoleDevicePane(
    deviceState: DeviceQuickControlState,
    aynState: AynHardwareState,
    showTailscale: Boolean,
    tailscaleConnected: Boolean,
    connectedXr: QuickConsoleXrUiState?,
    focusHooks: QuickPaneFocusHooks,
    actions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val quickTogglesIsLast = connectedXr == null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        QuickDrawerSectionCard("Display & Audio") {
            SteppedSliderRow(
                icon = Icons.Rounded.Brightness6,
                label = "Brightness",
                value = deviceState.brightness,
                badgeText = if (!deviceState.canWriteSystemSettings) "App" else null,
                onBadgeClick = actions.onRequestWriteSettings,
                firstFocus = focusHooks.firstFocus,
                onRowFocused = focusHooks.onFirstFocused,
                onStep = actions.onStepBrightness,
            )
            SteppedSliderRow(
                icon = Icons.Rounded.VolumeUp,
                label = "Volume",
                value = deviceState.volume,
                badgeText = null,
                onBadgeClick = null,
                firstFocus = null,
                onRowFocused = null,
                onStep = actions.onStepVolume,
            )
        }
        if (aynState.isSupported) {
            QuickDrawerSectionCard("AYN Hardware") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickTileButton(
                        icon = Icons.Rounded.Speed,
                        label = "Perf: ${aynState.performanceMode.shortLabel}",
                        active = aynState.performanceMode.sysValue > 0,
                        onClick = actions.onCycleAynPerf,
                        modifier = Modifier.weight(1f),
                    )
                    QuickTileButton(
                        icon = Icons.Rounded.Air,
                        label = "Fan: ${aynState.fanMode.shortLabel}",
                        active = aynState.fanMode.sysValue > 0,
                        onClick = actions.onCycleAynFan,
                        modifier = Modifier.weight(1f),
                    )
                    QuickTileButton(
                        icon = Icons.Rounded.BatteryChargingFull,
                        label = if (aynState.chargingSeparation) "Bypass: On" else "Bypass: Off",
                        active = aynState.chargingSeparation,
                        onClick = actions.onToggleAynBypass,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!aynState.verified && !aynState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = aynState.statusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        QuickTogglesSectionCard(
            deviceState = deviceState,
            showTailscale = showTailscale,
            tailscaleConnected = tailscaleConnected,
            onFocused = if (quickTogglesIsLast) focusHooks.onLastFocused else null,
            actions = actions,
            callbacks = callbacks,
        )
        if (connectedXr != null) {
            XrQuickTilesCard(xrUi = connectedXr, callbacks = callbacks, onFocused = focusHooks.onLastFocused)
        }
    }
}

@Composable
private fun QuickTogglesSectionCard(
    deviceState: DeviceQuickControlState,
    showTailscale: Boolean,
    tailscaleConnected: Boolean,
    onFocused: (() -> Unit)?,
    actions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    QuickDrawerSectionCard("Quick Toggles") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTileButton(
                Icons.Rounded.Wifi,
                "Wi-Fi",
                deviceState.wifiConnected,
                actions.onOpenWifi,
                Modifier.weight(1f),
                onFocused = onFocused,
            )
            QuickTileButton(
                Icons.Rounded.Bluetooth,
                "BT",
                deviceState.bluetoothEnabled,
                actions.onOpenBluetooth,
                Modifier.weight(1f),
                onFocused = onFocused,
            )
            QuickTileButton(
                Icons.Rounded.DoNotDisturbOn,
                "DND",
                deviceState.dndEnabled,
                actions.onToggleDnd,
                Modifier.weight(1f),
                onFocused = onFocused,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTileButton(
                icon = Icons.Rounded.ScreenRotation,
                label = "Rot: ${deviceState.rotationMode.shortLabel}",
                active = deviceState.rotationMode != SystemRotationMode.AUTO,
                onClick = actions.onCycleRotation,
                modifier = Modifier.weight(1f),
                onFocused = onFocused,
            )
            if (showTailscale) {
                QuickTileButton(
                    icon = Icons.Rounded.VpnKey,
                    label = "VPN",
                    active = tailscaleConnected,
                    onClick = { callbacks.onToggleTailscale(!tailscaleConnected) },
                    modifier = Modifier.weight(1f),
                    activeColor = Color(0xFF34D399),
                    onFocused = onFocused,
                )
            }
        }
    }
}

@Composable
private fun XrQuickTilesCard(
    xrUi: QuickConsoleXrUiState,
    callbacks: QuickConsoleDrawerCallbacks,
    onFocused: (() -> Unit)? = null,
) {
    val mode = xrUi.xrState.threeDofMode
    QuickDrawerSectionCard("XR Quick") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTileButton(
                icon = Icons.Rounded.ScreenRotation,
                label = "Mode: ${xr3DofShortLabel(mode)}",
                active = mode != Xr3DofMode.ZERO_DOF,
                onClick = {
                    val next = nextXr3DofMode(mode)
                    callbacks.onXrCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = next.name))
                },
                modifier = Modifier.weight(1f),
                onFocused = onFocused,
            )
            QuickTileButton(
                icon = Icons.Rounded.Visibility,
                label = "Transparent",
                active = xrUi.xrState.isManualTransparent,
                onClick = {
                    callbacks.onXrCommand(
                        XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = !xrUi.xrState.isManualTransparent),
                    )
                },
                modifier = Modifier.weight(1f),
                onFocused = onFocused,
            )
            QuickTileButton(
                icon = Icons.Rounded.AspectRatio,
                label = "Ultrawide",
                active = xrUi.ultraWideEnabled,
                onClick = { callbacks.onToggleUltraWide(!xrUi.ultraWideEnabled) },
                modifier = Modifier.weight(1f),
                onFocused = onFocused,
            )
        }
    }
}

@Composable
private fun SteppedSliderRow(
    icon: ImageVector,
    label: String,
    value: Float,
    badgeText: String?,
    onBadgeClick: (() -> Unit)?,
    firstFocus: FocusRequester?,
    onRowFocused: (() -> Unit)?,
    onStep: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (badgeText != null && onBadgeClick != null) {
                Surface(
                    onClick = onBadgeClick,
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.onFocusChanged { if (it.isFocused) onRowFocused?.invoke() },
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SliderStepButton(
                text = "−",
                focusRequester = firstFocus,
                onFocused = onRowFocused,
                onClick = { onStep((value - 0.1f).coerceIn(0f, 1f)) },
            )
            LinearProgressIndicator(
                progress = { value.coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f).height(8.dp),
            )
            SliderStepButton(
                text = "+",
                focusRequester = null,
                onFocused = onRowFocused,
                onClick = { onStep((value + 0.1f).coerceIn(0f, 1f)) },
            )
        }
    }
}

@Composable
private fun SliderStepButton(
    text: String,
    focusRequester: FocusRequester?,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val mod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        border = if (focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier =
            mod.size(28.dp).onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun QuickTileButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    onFocused: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val bg =
        when {
            active -> activeColor.copy(alpha = 0.22f)
            focused -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border =
            when {
                focused -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                active -> BorderStroke(1.dp, activeColor.copy(alpha = 0.65f))
                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            },
        modifier =
            modifier.onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
