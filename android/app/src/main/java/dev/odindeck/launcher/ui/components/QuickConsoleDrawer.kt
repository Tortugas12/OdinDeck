package dev.odindeck.launcher.ui.components

import android.content.Context
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.device.AynHardwareController
import dev.odindeck.launcher.core.device.AynHardwareState
import dev.odindeck.launcher.core.device.DeviceQuickControlHelper
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginQuickActionId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

enum class QuickDrawerTab(
    val label: String,
) {
    DEVICE("Device"),
    NETWORK_PC("Network & PC"),
    XR_DISPLAYS("XR & Displays"),
    SYSTEM("System"),
}

internal enum class QuickDrawerScrollExitAction {
    SCROLL_UP,
    SCROLL_DOWN,
    ALLOW_EXIT,
}

internal fun resolveQuickDrawerScrollExitAction(
    directionUp: Boolean,
    directionDown: Boolean,
    scrollValue: Int,
    maxScrollValue: Int,
): QuickDrawerScrollExitAction =
    when {
        directionUp && scrollValue > 0 -> QuickDrawerScrollExitAction.SCROLL_UP
        directionDown && scrollValue < maxScrollValue -> QuickDrawerScrollExitAction.SCROLL_DOWN
        else -> QuickDrawerScrollExitAction.ALLOW_EXIT
    }

internal fun resolveVisibleQuickDrawerTabs(
    showConnectivity: Boolean,
    hasXrOrDisplays: Boolean,
): List<QuickDrawerTab> =
    buildList {
        add(QuickDrawerTab.DEVICE)
        if (showConnectivity) add(QuickDrawerTab.NETWORK_PC)
        if (hasXrOrDisplays) add(QuickDrawerTab.XR_DISPLAYS)
        add(QuickDrawerTab.SYSTEM)
    }

@Composable
fun BoxScope.QuickConsoleDrawer(
    visible: Boolean,
    tailscaleConnected: Boolean,
    quickActions: Set<PluginQuickActionId> = PluginRegistry.resolveQuickActions(PluginId.DEFAULT_UPGRADE_ENABLED),
    scrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    callbacks: QuickConsoleDrawerCallbacks,
    modifier: Modifier = Modifier,
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>? = null,
    isActiveDrawer: Boolean = visible,
    hasCompanionDisplay: Boolean = false,
    isCompanionBlackedOut: Boolean = false,
    hasExternalDisplay: Boolean = false,
    handheldExternalMode: HandheldExternalMode = HandheldExternalMode.COMPANION_DECK,
    xrUi: QuickConsoleXrUiState? = null,
    allowRootHardware: Boolean = false,
    telemetry: DeviceTelemetrySnapshot? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(220)) { it } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(150)),
        modifier =
            modifier
                .align(Alignment.CenterEnd)
                .padding(top = 12.dp, bottom = 12.dp, end = 12.dp)
                .fillMaxHeight()
                .width(340.dp),
    ) {
        val firstFocus = remember { FocusRequester() }
        val inputModeManager = LocalInputModeManager.current
        val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
        var drawerHasFocus by remember { mutableStateOf(false) }
        val canReceiveFocus = visible && isActiveDrawer
        LaunchedEffect(canReceiveFocus) {
            if (canReceiveFocus) acquireFocusWithRetry(firstFocus, inputModeManager)
        }
        LaunchedEffect(overlayRecoveryEpoch) {
            if (canReceiveFocus && overlayRecoveryEpoch > 0 && !drawerHasFocus) {
                acquireFocusWithRetry(firstFocus, inputModeManager)
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { } }
                    .focusProperties { canFocus = false },
        ) {
            QuickDrawerShellContent(
                ui =
                    QuickDrawerShellInputs(
                        tailscaleConnected = tailscaleConnected,
                        quickActions = quickActions,
                        scrapeProgress = scrapeProgress,
                        scrapeProgressFlow = scrapeProgressFlow,
                        activeDownloadCount = activeDownloadCount,
                        freeStorageBytes = freeStorageBytes,
                        isActiveDrawer = isActiveDrawer,
                        hasCompanionDisplay = hasCompanionDisplay,
                        isCompanionBlackedOut = isCompanionBlackedOut,
                        hasExternalDisplay = hasExternalDisplay,
                        handheldExternalMode = handheldExternalMode,
                        xrUi = xrUi,
                        allowRootHardware = allowRootHardware,
                        telemetry = telemetry,
                    ),
                firstFocus = firstFocus,
                onDrawerFocusChanged = { drawerHasFocus = it },
                callbacks = callbacks,
            )
        }
    }
}

internal data class QuickDrawerShellInputs(
    val tailscaleConnected: Boolean,
    val quickActions: Set<PluginQuickActionId>,
    val scrapeProgress: LibraryScrapeProgress,
    val scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    val activeDownloadCount: Int,
    val freeStorageBytes: Long,
    val isActiveDrawer: Boolean,
    val hasCompanionDisplay: Boolean,
    val isCompanionBlackedOut: Boolean,
    val hasExternalDisplay: Boolean,
    val handheldExternalMode: HandheldExternalMode,
    val xrUi: QuickConsoleXrUiState?,
    val allowRootHardware: Boolean,
    val telemetry: DeviceTelemetrySnapshot?,
)

@Composable
private fun QuickDrawerShellContent(
    ui: QuickDrawerShellInputs,
    firstFocus: FocusRequester,
    onDrawerFocusChanged: (Boolean) -> Unit,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val context = LocalContext.current
    val showTailscale = PluginQuickActionId.TAILSCALE_TOGGLE in ui.quickActions
    val showWakePc = PluginQuickActionId.WAKE_PC in ui.quickActions
    val showUsbAnywhere = PluginQuickActionId.OPEN_USB_ANYWHERE in ui.quickActions
    val showConnectivity = showTailscale || showWakePc || showUsbAnywhere
    val connectedXr = ui.xrUi?.takeIf { it.xrState.isConnected }
    val showHandheldToggle = ui.hasExternalDisplay || connectedXr != null
    val showCompanionBlackout = PluginQuickActionId.COMPANION_BLACKOUT in ui.quickActions && ui.hasCompanionDisplay
    val visibleTabs = resolveVisibleQuickDrawerTabs(showConnectivity, connectedXr != null || showHandheldToggle || showCompanionBlackout)

    var selectedTab by remember { mutableStateOf(QuickDrawerTab.DEVICE) }
    if (selectedTab !in visibleTabs) selectedTab = QuickDrawerTab.DEVICE

    var deviceState by remember { mutableStateOf(DeviceQuickControlHelper.readState(context)) }
    var aynState by remember { mutableStateOf(AynHardwareState()) }
    LaunchedEffect(ui.allowRootHardware) {
        deviceState = DeviceQuickControlHelper.readState(context)
        aynState = AynHardwareController.readState(ui.allowRootHardware)
    }

    val deviceActions =
        rememberDevicePaneActions(
            context = context,
            allowRootHardware = ui.allowRootHardware,
            aynStateProvider = { aynState },
            onDeviceState = { deviceState = it },
            onAynState = { aynState = it },
            onStatusBanner = callbacks.onStatusBanner,
        )

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .onFocusChanged { onDrawerFocusChanged(it.hasFocus) }
                .focusProperties {
                    canFocus = false
                    onExit = { if (ui.isActiveDrawer) cancelFocusChange() }
                }.focusGroup(),
    ) {
        QuickDrawerHeaderBar(context = context, telemetry = ui.telemetry, onDismiss = callbacks.onDismiss)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            QuickDrawerIconRail(tabs = visibleTabs, selected = selectedTab, onSelect = { selectedTab = it })
            QuickDrawerScrollablePane(
                selectedTab = selectedTab,
                ui = ui,
                deviceState = deviceState,
                aynState = aynState,
                connectedXr = connectedXr,
                firstFocus = firstFocus,
                deviceActions = deviceActions,
                callbacks = callbacks,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        QuickDrawerIconFooter(activeDownloadCount = ui.activeDownloadCount, callbacks = callbacks)
    }
}

@Composable
private fun QuickDrawerScrollablePane(
    selectedTab: QuickDrawerTab,
    ui: QuickDrawerShellInputs,
    deviceState: dev.odindeck.launcher.core.device.DeviceQuickControlState,
    aynState: AynHardwareState,
    connectedXr: QuickConsoleXrUiState?,
    firstFocus: FocusRequester,
    deviceActions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
    modifier: Modifier = Modifier,
) {
    val showTailscale = PluginQuickActionId.TAILSCALE_TOGGLE in ui.quickActions
    val showWakePc = PluginQuickActionId.WAKE_PC in ui.quickActions
    val showUsbAnywhere = PluginQuickActionId.OPEN_USB_ANYWHERE in ui.quickActions
    val showHandheldToggle = ui.hasExternalDisplay || connectedXr != null
    val showCompanionBlackout = PluginQuickActionId.COMPANION_BLACKOUT in ui.quickActions && ui.hasCompanionDisplay
    val contentScrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { QUICK_DRAWER_SCROLL_STEP_DP.dp.toPx() }
    LaunchedEffect(selectedTab) { contentScrollState.scrollTo(0) }
    val paneFocusHooks =
        QuickPaneFocusHooks(
            firstFocus = firstFocus,
            onFirstFocused = { scrollScope.launch { contentScrollState.animateScrollTo(0) } },
            onLastFocused = { scrollScope.launch { contentScrollState.animateScrollTo(contentScrollState.maxValue) } },
        )

    Column(
        modifier =
            modifier
                .focusProperties {
                    canFocus = false
                    onExit = {
                        when (
                            resolveQuickDrawerScrollExitAction(
                                directionUp = requestedFocusDirection == FocusDirection.Up,
                                directionDown = requestedFocusDirection == FocusDirection.Down,
                                scrollValue = contentScrollState.value,
                                maxScrollValue = contentScrollState.maxValue,
                            )
                        ) {
                            QuickDrawerScrollExitAction.SCROLL_UP -> {
                                cancelFocusChange()
                                scrollScope.launch { contentScrollState.animateScrollBy(-scrollStepPx) }
                            }
                            QuickDrawerScrollExitAction.SCROLL_DOWN -> {
                                cancelFocusChange()
                                scrollScope.launch { contentScrollState.animateScrollBy(scrollStepPx) }
                            }
                            QuickDrawerScrollExitAction.ALLOW_EXIT -> Unit
                        }
                    }
                }.focusGroup()
                .verticalScroll(contentScrollState)
                .padding(10.dp),
    ) {
        when (selectedTab) {
            QuickDrawerTab.DEVICE ->
                QuickConsoleDevicePane(
                    deviceState,
                    aynState,
                    showTailscale,
                    ui.tailscaleConnected,
                    connectedXr,
                    paneFocusHooks,
                    deviceActions,
                    callbacks,
                )
            QuickDrawerTab.NETWORK_PC ->
                QuickConsoleNetworkPcPane(
                    ui.tailscaleConnected,
                    showTailscale,
                    showWakePc,
                    showUsbAnywhere,
                    paneFocusHooks,
                    callbacks,
                )
            QuickDrawerTab.XR_DISPLAYS ->
                QuickConsoleXrDisplaysPane(
                    connectedXr,
                    showHandheldToggle,
                    showCompanionBlackout,
                    ui.handheldExternalMode,
                    ui.isCompanionBlackedOut,
                    paneFocusHooks,
                    callbacks,
                )
            QuickDrawerTab.SYSTEM ->
                QuickConsoleSystemPane(
                    activeDownloadCount = ui.activeDownloadCount,
                    freeStorageBytes = ui.freeStorageBytes,
                    scrapeProgress = ui.scrapeProgress,
                    scrapeProgressFlow = ui.scrapeProgressFlow,
                    focusHooks = paneFocusHooks,
                    callbacks = callbacks,
                )
        }
    }
}

@Composable
private fun rememberDevicePaneActions(
    context: Context,
    allowRootHardware: Boolean,
    aynStateProvider: () -> AynHardwareState,
    onDeviceState: (dev.odindeck.launcher.core.device.DeviceQuickControlState) -> Unit,
    onAynState: (AynHardwareState) -> Unit,
    onStatusBanner: (String) -> Unit,
): DevicePaneActions {
    val scope = rememberCoroutineScope()
    return DevicePaneActions(
        onStepBrightness = { onDeviceState(DeviceQuickControlHelper.setBrightness(context, it)) },
        onRequestWriteSettings = { DeviceQuickControlHelper.openWriteSettingsGrant(context) },
        onStepVolume = { onDeviceState(DeviceQuickControlHelper.setMediaVolume(context, it)) },
        onOpenWifi = { DeviceQuickControlHelper.openWifiPanel(context) },
        onOpenBluetooth = { DeviceQuickControlHelper.openBluetoothSettings(context) },
        onToggleDnd = { onDeviceState(DeviceQuickControlHelper.toggleDnd(context)) },
        onCycleRotation = {
            val (updated, hint) = DeviceQuickControlHelper.cycleSystemRotation(context)
            onDeviceState(updated)
            hint?.let(onStatusBanner)
        },
        onCycleAynPerf = {
            scope.launch {
                val cur = aynStateProvider()
                val updated = AynHardwareController.setPerformanceMode(cur, cur.performanceMode.next(), allowRootHardware)
                onAynState(updated)
                if (!updated.verified) updated.statusMessage?.let(onStatusBanner)
            }
        },
        onCycleAynFan = {
            scope.launch {
                val cur = aynStateProvider()
                val nextFan = AynHardwareController.nextFanMode(cur.performanceMode, cur.fanMode)
                val updated = AynHardwareController.setFanMode(cur, nextFan, allowRootHardware)
                onAynState(updated)
                if (!updated.verified) updated.statusMessage?.let(onStatusBanner)
            }
        },
        onToggleAynBypass = {
            scope.launch {
                val cur = aynStateProvider()
                val updated = AynHardwareController.setChargingSeparation(cur, !cur.chargingSeparation, allowRootHardware)
                onAynState(updated)
                if (!updated.verified) updated.statusMessage?.let(onStatusBanner)
            }
        },
    )
}

@Composable
private fun QuickDrawerHeaderBar(
    context: Context,
    telemetry: DeviceTelemetrySnapshot?,
    onDismiss: () -> Unit,
) {
    val clock = remember { runCatching { DateFormat.getTimeFormat(context).format(Date()) }.getOrDefault("--:--") }
    val batteryPct =
        remember(telemetry) {
            telemetry?.batteryPercent?.takeIf { it > 0 }
                ?: runCatching {
                    context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                }.getOrNull()?.takeIf { it in 0..100 }
        }
    val extraMeta =
        telemetry
            ?.takeIf { it.batteryTempC > 0f || it.watts > 0.05 }
            ?.let {
                String.format(Locale.US, " · %.0f°C · %.1fW", it.batteryTempC, it.watts)
            }.orEmpty()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("Quick Console", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "$clock · ${batteryPct?.let { "$it%" } ?: "--%"}$extraMeta",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ConsoleTextButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close Quick Drawer", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun QuickDrawerIconRail(
    tabs: List<QuickDrawerTab>,
    selected: QuickDrawerTab,
    onSelect: (QuickDrawerTab) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(48.dp).fillMaxHeight().padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        tabs.forEach { tab ->
            val icon =
                when (tab) {
                    QuickDrawerTab.DEVICE -> Icons.Rounded.Tune
                    QuickDrawerTab.NETWORK_PC -> Icons.Rounded.WifiTethering
                    QuickDrawerTab.XR_DISPLAYS -> Icons.Rounded.Visibility
                    QuickDrawerTab.SYSTEM -> Icons.Rounded.SettingsApplications
                }
            RailIconButton(icon = icon, label = tab.label, selected = tab == selected, onClick = { onSelect(tab) })
        }
    }
}

@Composable
private fun RailIconButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color =
            when {
                selected -> MaterialTheme.colorScheme.primaryContainer
                focused -> MaterialTheme.colorScheme.surfaceContainerHighest
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
        border = if (focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.size(38.dp).onFocusChanged { focused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun QuickDrawerIconFooter(
    activeDownloadCount: Int,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FooterIconButton(
            icon = Icons.Rounded.CloudDownload,
            label = "Downloads",
            badgeCount = activeDownloadCount,
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenDownloads()
            },
        )
        FooterIconButton(
            icon = Icons.Rounded.BarChart,
            label = "Stats",
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenStats()
            },
        )
        FooterIconButton(
            icon = Icons.Rounded.Tune,
            label = "Settings",
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenSettings()
            },
        )
        FooterIconButton(
            icon = Icons.Rounded.Settings,
            label = "Android Device Settings",
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenDeviceSettings()
            },
        )
    }
}

@Composable
private fun FooterIconButton(
    icon: ImageVector,
    label: String,
    badgeCount: Int = 0,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = if (focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.size(36.dp).onFocusChanged { focused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
            if (badgeCount > 0) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 3.dp),
                    )
                }
            }
        }
    }
}

private const val QUICK_DRAWER_SCROLL_STEP_DP = 120
