package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.device.AynHardwareState
import dev.odindeck.launcher.core.device.DeviceCapabilities
import dev.odindeck.launcher.core.device.DeviceQuickControlState
import dev.odindeck.launcher.core.device.SystemRotationMode
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors
import kotlin.math.roundToInt

internal enum class QuickConsoleSection {
    ACTIVE_SCRAPE,
    QUICK_TOGGLES,
    XR_CONTROLS,
    MEDIA_NOW_PLAYING,
    PC_STREAMING,
    DISPLAYS,
    DISPLAY_AUDIO,
}

internal enum class QuickToggleId {
    WIFI,
    BLUETOOTH,
    VPN_OR_TAILSCALE,
    ROTATION,
    CAST,
    DND,
    AYN_PERF,
    AYN_FAN,
    AYN_BYPASS,
}

internal fun resolveQuickToggleGrid(aynSupported: Boolean): List<List<QuickToggleId>> =
    buildList {
        add(listOf(QuickToggleId.WIFI, QuickToggleId.BLUETOOTH, QuickToggleId.VPN_OR_TAILSCALE))
        add(listOf(QuickToggleId.ROTATION, QuickToggleId.CAST, QuickToggleId.DND))
        if (aynSupported) {
            add(listOf(QuickToggleId.AYN_PERF, QuickToggleId.AYN_FAN, QuickToggleId.AYN_BYPASS))
        }
    }

internal fun resolveVpnTileLabel(tailscaleInstalled: Boolean): String = if (tailscaleInstalled) "Tailscale" else "VPN"

internal fun buildTailscaleMarkIcon(): ImageVector =
    ImageVector
        .Builder(
            name = "TailscaleMark",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.White), fillAlpha = 1f) {
                dot(5.5f, 12f)
                dot(12f, 12f)
                dot(18.5f, 12f)
                dot(12f, 18.5f)
            }
            path(fill = SolidColor(Color.White), fillAlpha = 0.35f) {
                dot(5.5f, 5.5f)
                dot(12f, 5.5f)
                dot(18.5f, 5.5f)
                dot(5.5f, 18.5f)
                dot(18.5f, 18.5f)
            }
        }.build()

private fun PathBuilder.dot(
    cx: Float,
    cy: Float,
    r: Float = 2.2f,
) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
    close()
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
    val onOpenAudioOutput: () -> Unit = {},
    val onCycleRefreshRate: () -> Unit = {},
    val onTogglePerfHud: () -> Unit = {},
    val onOpenWifi: () -> Unit,
    val onOpenBluetooth: () -> Unit,
    val onToggleDnd: () -> Unit,
    val onCycleRotation: () -> Unit = {},
    val onOpenCast: () -> Unit = {},
    val onOpenVpn: () -> Unit = {},
    val onCycleAynPerf: () -> Unit,
    val onCycleAynFan: () -> Unit,
    val onToggleAynBypass: () -> Unit,
)

@Composable
internal fun QuickTogglesSectionCard(
    deviceState: DeviceQuickControlState,
    aynState: AynHardwareState,
    tailscaleConnected: Boolean,
    firstFocus: FocusRequester?,
    onFirstFocused: () -> Unit,
    actions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val tailscaleIcon = remember { buildTailscaleMarkIcon() }
    val grid = resolveQuickToggleGrid(aynState.isSupported)
    QuickDrawerSectionCard(stringResource(R.string.ui_quick_toggles)) {
        grid.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { toggleId ->
                    QuickToggleGridItem(
                        toggleId = toggleId,
                        deviceState = deviceState,
                        aynState = aynState,
                        tailscaleConnected = tailscaleConnected,
                        tailscaleIcon = tailscaleIcon,
                        firstFocus = if (toggleId == QuickToggleId.WIFI) firstFocus else null,
                        onFirstFocused = if (toggleId == QuickToggleId.WIFI) onFirstFocused else null,
                        actions = actions,
                        callbacks = callbacks,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (aynState.isSupported && !aynState.verified && !aynState.statusMessage.isNullOrBlank()) {
            Text(
                text = aynState.statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun QuickToggleGridItem(
    toggleId: QuickToggleId,
    deviceState: DeviceQuickControlState,
    aynState: AynHardwareState,
    tailscaleConnected: Boolean,
    tailscaleIcon: ImageVector,
    firstFocus: FocusRequester?,
    onFirstFocused: (() -> Unit)?,
    actions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
    modifier: Modifier = Modifier,
) {
    val tailscaleAccent = LocalOdinSemanticColors.current.statusCompleted
    when (toggleId) {
        QuickToggleId.WIFI ->
            QuickTileButton(
                Icons.Rounded.Wifi,
                stringResource(R.string.ui_wi_fi),
                deviceState.wifiConnected,
                actions.onOpenWifi,
                modifier,
                focusRequester = firstFocus,
                onFocused = onFirstFocused,
            )
        QuickToggleId.BLUETOOTH ->
            QuickTileButton(
                Icons.Rounded.Bluetooth,
                stringResource(R.string.ui_bluetooth),
                deviceState.bluetoothEnabled,
                actions.onOpenBluetooth,
                modifier,
            )
        QuickToggleId.VPN_OR_TAILSCALE ->
            if (deviceState.tailscaleInstalled) {
                QuickTileButton(
                    tailscaleIcon,
                    resolveVpnTileLabel(true),
                    tailscaleConnected,
                    { callbacks.onToggleTailscale(!tailscaleConnected) },
                    modifier,
                    activeColor = tailscaleAccent,
                )
            } else {
                QuickTileButton(
                    Icons.Rounded.VpnKey,
                    resolveVpnTileLabel(false),
                    deviceState.vpnActive,
                    actions.onOpenVpn,
                    modifier,
                    activeColor = tailscaleAccent,
                )
            }
        QuickToggleId.ROTATION ->
            QuickTileButton(
                Icons.Rounded.ScreenRotation,
                "Rot: ${deviceState.rotationMode.shortLabel}",
                deviceState.rotationMode != SystemRotationMode.AUTO,
                actions.onCycleRotation,
                modifier,
            )
        QuickToggleId.CAST ->
            QuickTileButton(Icons.Rounded.Cast, stringResource(R.string.ui_cast), deviceState.castActive, actions.onOpenCast, modifier)
        QuickToggleId.DND ->
            QuickTileButton(Icons.Rounded.DoNotDisturbOn, "DND", deviceState.dndEnabled, actions.onToggleDnd, modifier)
        QuickToggleId.AYN_PERF ->
            QuickTileButton(
                Icons.Rounded.Speed,
                "Perf: ${aynState.performanceMode.shortLabel}",
                aynState.performanceMode.sysValue > 0,
                actions.onCycleAynPerf,
                modifier,
            )
        QuickToggleId.AYN_FAN ->
            QuickTileButton(
                Icons.Rounded.Air,
                "Fan: ${aynState.fanMode.shortLabel}",
                aynState.fanMode.sysValue > 0,
                actions.onCycleAynFan,
                modifier,
            )
        QuickToggleId.AYN_BYPASS ->
            QuickTileButton(
                Icons.Rounded.BatteryChargingFull,
                if (aynState.chargingSeparation) "Bypass: On" else "Bypass: Off",
                aynState.chargingSeparation,
                actions.onToggleAynBypass,
                modifier,
            )
    }
}

@Composable
internal fun CollapsibleDisplayAudioCard(
    deviceState: DeviceQuickControlState,
    actions: DevicePaneActions,
    onLastFocused: () -> Unit,
    capabilities: DeviceCapabilities = DeviceCapabilities(),
    perfHudEnabled: Boolean = false,
) {
    var expanded by remember { mutableStateOf(true) }
    var headerFocused by remember { mutableStateOf(false) }
    val summary = "${(deviceState.brightness * 100f).roundToInt()}% · ${(deviceState.volume * 100f).roundToInt()}%"
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(10.dp),
                color = if (headerFocused) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                border = if (headerFocused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
                modifier =
                    Modifier.fillMaxWidth().onFocusChanged {
                        headerFocused = it.isFocused
                        if (it.isFocused) onLastFocused()
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ui_display_audio),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription =
                            if (expanded) {
                                stringResource(R.string.ui_collapse_display_audio)
                            } else {
                                stringResource(R.string.ui_expand_display_audio)
                            },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SteppedSliderRow(
                        icon = Icons.Rounded.Brightness6,
                        label = stringResource(R.string.ui_brightness),
                        value = deviceState.brightness,
                        badgeText = if (!deviceState.canWriteSystemSettings) "App" else null,
                        onBadgeClick = actions.onRequestWriteSettings,
                        onRowFocused = onLastFocused,
                        onStep = actions.onStepBrightness,
                    )
                    SteppedSliderRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        label = stringResource(R.string.ui_volume),
                        value = deviceState.volume,
                        badgeText = null,
                        onBadgeClick = null,
                        onRowFocused = onLastFocused,
                        onStep = actions.onStepVolume,
                    )
                    QuickDisplayUtilityPills(
                        capabilities = capabilities,
                        perfHudEnabled = perfHudEnabled,
                        actions = actions,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickDisplayUtilityPills(
    capabilities: DeviceCapabilities,
    perfHudEnabled: Boolean,
    actions: DevicePaneActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        ConsoleGlassPill(
            selected = false,
            onClick = actions.onOpenAudioOutput,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                stringResource(R.string.ui_audio_out),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (capabilities.supportsRefreshRateSwitch) {
            ConsoleGlassPill(
                selected = false,
                onClick = actions.onCycleRefreshRate,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                Text(
                    stringResource(R.string.ui_hz, capabilities.activeRefreshRateHz),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
        ConsoleGlassPill(
            selected = perfHudEnabled,
            onClick = actions.onTogglePerfHud,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                stringResource(R.string.ui_perf_hud),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
    onRowFocused: (() -> Unit)?,
    onStep: (Float) -> Unit,
) {
    var rowFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = { onStep((value + 0.1f).coerceIn(0f, 1f)) },
        shape = RoundedCornerShape(10.dp),
        color = if (rowFocused) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
        border = if (rowFocused) BorderStroke(2.dp, consoleFocusGradientBrush()) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    rowFocused = it.isFocused
                    if (it.isFocused) onRowFocused?.invoke()
                }.onPreviewKeyEvent { ev ->
                    val native = ev.nativeKeyEvent
                    if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            onStep((value - 0.1f).coerceIn(0f, 1f))
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            onStep((value + 0.1f).coerceIn(0f, 1f))
                            true
                        }
                        else -> false
                    }
                },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(4.dp)) {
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
                SliderStepButton("−", onRowFocused) { onStep((value - 0.1f).coerceIn(0f, 1f)) }
                LinearProgressIndicator(progress = { value.coerceIn(0f, 1f) }, modifier = Modifier.weight(1f).height(8.dp))
                SliderStepButton("+", onRowFocused) { onStep((value + 0.1f).coerceIn(0f, 1f)) }
            }
        }
    }
}

@Composable
private fun SliderStepButton(
    text: String,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        border = if (focused) BorderStroke(2.5.dp, consoleFocusGradientBrush()) else null,
        modifier =
            Modifier.minimumInteractiveComponentSize().size(28.dp).onFocusChanged {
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
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val focusBrush = consoleFocusGradientBrush()
    val bg =
        when {
            focused && active -> activeColor.copy(alpha = 0.34f)
            focused -> MaterialTheme.colorScheme.surfaceContainerHighest
            active -> activeColor.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val focusMod = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = bg,
        border =
            when {
                focused -> BorderStroke(2.5.dp, focusBrush)
                active -> BorderStroke(1.dp, activeColor.copy(alpha = 0.65f))
                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            },
        modifier =
            focusMod.height(48.dp).onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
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
