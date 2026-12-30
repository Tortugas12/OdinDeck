package dev.odindeck.launcher.ui.components

import android.content.Context
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.device.AynHardwareController
import dev.odindeck.launcher.core.device.AynHardwareState
import dev.odindeck.launcher.core.device.DeviceCapabilities
import dev.odindeck.launcher.core.device.DeviceCapabilityDetector
import dev.odindeck.launcher.core.device.DeviceQuickControlHelper
import dev.odindeck.launcher.core.device.DeviceQuickControlState
import dev.odindeck.launcher.core.device.openCastSettings
import dev.odindeck.launcher.core.device.openVpnSettings
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginQuickActionId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.companion.LocalSbsStereoActive
import dev.odindeck.launcher.ui.input.LocalExternalPresentationHost
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

private const val SBS_DRAWER_MIN_HORIZONTAL_PADDING_DP = 28

internal fun resolveDrawerStereoHorizontalPaddingDp(
    sbsStereoActive: Boolean,
    defaultDp: Int,
): Int = if (sbsStereoActive) maxOf(defaultDp, SBS_DRAWER_MIN_HORIZONTAL_PADDING_DP) else defaultDp

internal fun resolveQuickDrawerMaxWidthDp(sbsStereoActive: Boolean): Int = if (sbsStereoActive) 304 else 340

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
    xrUiState: QuickConsoleXrUiState? = null,
    allowRootHardware: Boolean = false,
    allowShizuku: Boolean = false,
    perfHudEnabled: Boolean = false,
    telemetry: DeviceTelemetrySnapshot? = null,
    showMediaStrip: Boolean = false,
    mediaSnapshot: dev.odindeck.launcher.core.media.MediaSessionSnapshot =
        dev.odindeck.launcher.core.media
            .MediaSessionSnapshot(),
    mediaController: dev.odindeck.launcher.core.media.CompanionMediaController? = null,
) {
    val sbsStereoActive = LocalSbsStereoActive.current
    val endPadding = resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive, 12).dp
    val startPadding = resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive, 16).dp
    val maxDrawerWidth = resolveQuickDrawerMaxWidthDp(sbsStereoActive).dp
    val topDrawerMaxWidth = if (sbsStereoActive) maxDrawerWidth else 580.dp
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(180)) { -it } + fadeOut(tween(150)),
        modifier =
            modifier
                .align(Alignment.TopCenter)
                .padding(top = 66.dp, bottom = 16.dp, start = startPadding, end = endPadding)
                .heightIn(max = 520.dp)
                .fillMaxWidth(if (sbsStereoActive) 0.82f else 0.92f)
                .widthIn(max = topDrawerMaxWidth),
    ) {
        val firstFocus = remember { FocusRequester() }
        val inputModeManager = LocalInputModeManager.current
        val windowInfo = LocalWindowInfo.current
        val isExternalPresentation = LocalExternalPresentationHost.current
        val effectiveWindowFocused = windowInfo.isWindowFocused || isExternalPresentation
        val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
        var drawerHasFocus by remember { mutableStateOf(false) }
        val canReceiveFocus = visible && isActiveDrawer
        LaunchedEffect(canReceiveFocus, effectiveWindowFocused) {
            if (canReceiveFocus && effectiveWindowFocused) {
                acquireFocusWithRetry(
                    focusRequester = firstFocus,
                    inputModeManager = inputModeManager,
                    isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
                )
            }
        }
        LaunchedEffect(overlayRecoveryEpoch, effectiveWindowFocused) {
            if (effectiveWindowFocused &&
                shouldRecoverOverlayFocus(visible, isActiveDrawer, overlayRecoveryEpoch, drawerHasFocus)
            ) {
                acquireFocusWithRetry(
                    focusRequester = firstFocus,
                    inputModeManager = inputModeManager,
                    isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
                )
            }
        }
        ConsoleGlassOverlayCard(
            contentPadding = PaddingValues(0.dp),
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
                        xrUiState = xrUiState,
                        allowRootHardware = allowRootHardware,
                        allowShizuku = allowShizuku,
                        perfHudEnabled = perfHudEnabled,
                        telemetry = telemetry,
                        showMediaStrip = showMediaStrip,
                        mediaSnapshot = mediaSnapshot,
                        mediaController = mediaController,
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
    val xrUiState: QuickConsoleXrUiState? = null,
    val allowRootHardware: Boolean,
    val allowShizuku: Boolean = false,
    val perfHudEnabled: Boolean = false,
    val telemetry: DeviceTelemetrySnapshot?,
    val showMediaStrip: Boolean = false,
    val mediaSnapshot: dev.odindeck.launcher.core.media.MediaSessionSnapshot =
        dev.odindeck.launcher.core.media
            .MediaSessionSnapshot(),
    val mediaController: dev.odindeck.launcher.core.media.CompanionMediaController? = null,
)

@Composable
private fun QuickDrawerShellContent(
    ui: QuickDrawerShellInputs,
    firstFocus: FocusRequester,
    onDrawerFocusChanged: (Boolean) -> Unit,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val context = LocalContext.current
    var deviceState by remember { mutableStateOf(DeviceQuickControlState()) }
    var aynState by remember { mutableStateOf(AynHardwareState()) }
    var capabilities by remember { mutableStateOf(DeviceCapabilities()) }
    var showPowerMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(ui.allowRootHardware, ui.allowShizuku) {
        deviceState = withContext(Dispatchers.IO) { DeviceQuickControlHelper.readState(context) }
        aynState = withContext(Dispatchers.IO) { AynHardwareController.readState(ui.allowRootHardware) }
        capabilities = withContext(Dispatchers.IO) { DeviceCapabilityDetector.detect(context, ui.allowRootHardware, ui.allowShizuku) }
    }

    val deviceActions =
        rememberDevicePaneActions(
            context = context,
            allowRootHardware = ui.allowRootHardware,
            capabilitiesProvider = { capabilities },
            aynStateProvider = { aynState },
            onDeviceState = { deviceState = it },
            onAynState = { aynState = it },
            onCapabilities = { capabilities = it },
            onTogglePerfHud = callbacks.onTogglePerformanceHud,
            onStatusBanner = callbacks.onStatusBanner,
        )

    if (showPowerMenu) {
        PowerMenuDialog(
            capabilities = capabilities,
            onExecuteAction = { action ->
                showPowerMenu = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) { DeviceCapabilityDetector.executePowerAction(action, capabilities) }
                    callbacks.onStatusBanner(result.getOrElse { it.message ?: "Power action failed" })
                }
            },
            onDismiss = { showPowerMenu = false },
        )
    }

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
        QuickDrawerHeaderBar(
            context = context,
            telemetry = ui.telemetry,
            onOpenSettings = callbacks.onOpenSettings,
            onDismiss = callbacks.onDismiss,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        QuickDrawerSinglePane(
            ui = ui,
            deviceState = deviceState,
            aynState = aynState,
            capabilities = capabilities,
            firstFocus = firstFocus,
            deviceActions = deviceActions,
            callbacks = callbacks,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        QuickDrawerIconFooter(
            activeDownloadCount = ui.activeDownloadCount,
            onOpenPowerMenu = { showPowerMenu = true },
            callbacks = callbacks,
        )
    }
}

@Composable
private fun QuickDrawerSinglePane(
    ui: QuickDrawerShellInputs,
    deviceState: DeviceQuickControlState,
    aynState: AynHardwareState,
    capabilities: DeviceCapabilities,
    firstFocus: FocusRequester,
    deviceActions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
    modifier: Modifier = Modifier,
) {
    val effectiveScrape = ui.scrapeProgressFlow?.collectAsStateWithLifecycle()?.value ?: ui.scrapeProgress
    val showWakePc = PluginQuickActionId.WAKE_PC in ui.quickActions
    val showUsbAnywhere = PluginQuickActionId.OPEN_USB_ANYWHERE in ui.quickActions
    val showHandheldToggle = ui.hasExternalDisplay
    val showCompanionBlackout = PluginQuickActionId.COMPANION_BLACKOUT in ui.quickActions && ui.hasCompanionDisplay
    val showPcStreaming = showWakePc || showUsbAnywhere
    val showDisplays = showHandheldToggle || showCompanionBlackout
    val sections =
        resolveQuickConsoleSections(
            isScraping = effectiveScrape.isRunning,
            showXrControls = ui.xrUiState != null,
            showMedia = ui.showMediaStrip,
            showPcStreaming = showPcStreaming,
            showDisplays = showDisplays,
        )

    val contentScrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val onFirstFocused: () -> Unit = {
        scrollScope.launch { contentScrollState.animateScrollTo(0) }
    }
    val onLastFocused: () -> Unit = {
        scrollScope.launch { contentScrollState.animateScrollTo(contentScrollState.maxValue) }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .verticalScroll(contentScrollState)
                .padding(10.dp),
    ) {
        sections.forEach { section ->
            QuickDrawerSectionItem(
                section = section,
                ui = ui,
                effectiveScrape = effectiveScrape,
                deviceState = deviceState,
                aynState = aynState,
                capabilities = capabilities,
                firstFocus = firstFocus,
                onFirstFocused = onFirstFocused,
                onLastFocused = onLastFocused,
                deviceActions = deviceActions,
                callbacks = callbacks,
            )
        }
    }
}

@Composable
private fun QuickDrawerSectionItem(
    section: QuickConsoleSection,
    ui: QuickDrawerShellInputs,
    effectiveScrape: LibraryScrapeProgress,
    deviceState: DeviceQuickControlState,
    aynState: AynHardwareState,
    capabilities: DeviceCapabilities,
    firstFocus: FocusRequester,
    onFirstFocused: () -> Unit,
    onLastFocused: () -> Unit,
    deviceActions: DevicePaneActions,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val showWakePc = PluginQuickActionId.WAKE_PC in ui.quickActions
    val showUsbAnywhere = PluginQuickActionId.OPEN_USB_ANYWHERE in ui.quickActions
    val showHandheldToggle = ui.hasExternalDisplay
    val showCompanionBlackout = PluginQuickActionId.COMPANION_BLACKOUT in ui.quickActions && ui.hasCompanionDisplay
    when (section) {
        QuickConsoleSection.ACTIVE_SCRAPE ->
            QuickDrawerScrapeCard(
                scrapeProgress = effectiveScrape,
                focusRequester = firstFocus,
                onFocused = onFirstFocused,
                onCancel = callbacks.onCancelScrape,
            )
        QuickConsoleSection.QUICK_TOGGLES ->
            QuickTogglesSectionCard(
                deviceState = deviceState,
                aynState = aynState,
                tailscaleConnected = ui.tailscaleConnected,
                firstFocus = if (!effectiveScrape.isRunning) firstFocus else null,
                onFirstFocused = onFirstFocused,
                actions = deviceActions,
                callbacks = callbacks,
            )
        QuickConsoleSection.XR_CONTROLS ->
            ui.xrUiState?.let { xrUi ->
                QuickConsoleXrSection(
                    ui = xrUi,
                    onCommand = callbacks.onXrCommand,
                    onToggleUltraWide = callbacks.onToggleUltraWide,
                    onToggleGlanceDown = callbacks.onToggleGlanceDown,
                    onSetSbsDepthStep = callbacks.onSetSbsDepthStep,
                )
            }
        QuickConsoleSection.PC_STREAMING ->
            QuickConsolePcStreamingCard(
                showWakePc = showWakePc,
                showUsbAnywhere = showUsbAnywhere,
                callbacks = callbacks,
            )
        QuickConsoleSection.DISPLAYS ->
            QuickConsoleDisplaysCard(
                showHandheldToggle = showHandheldToggle,
                showCompanionBlackout = showCompanionBlackout,
                handheldExternalMode = ui.handheldExternalMode,
                isCompanionBlackedOut = ui.isCompanionBlackedOut,
                isHandheldLockedBlack = ui.hasExternalDisplay && ui.hasCompanionDisplay,
                callbacks = callbacks,
            )
        QuickConsoleSection.DISPLAY_AUDIO ->
            CollapsibleDisplayAudioCard(
                deviceState = deviceState,
                actions = deviceActions,
                onLastFocused = onLastFocused,
                capabilities = capabilities,
                perfHudEnabled = ui.perfHudEnabled,
            )
        QuickConsoleSection.MEDIA_NOW_PLAYING ->
            if (ui.showMediaStrip) {
                QuickConsoleMediaStrip(
                    snapshot = ui.mediaSnapshot,
                    mediaController = ui.mediaController,
                )
            }
    }
}

@Composable
private fun rememberDevicePaneActions(
    context: Context,
    allowRootHardware: Boolean,
    capabilitiesProvider: () -> DeviceCapabilities,
    aynStateProvider: () -> AynHardwareState,
    onDeviceState: (DeviceQuickControlState) -> Unit,
    onAynState: (AynHardwareState) -> Unit,
    onCapabilities: (DeviceCapabilities) -> Unit,
    onTogglePerfHud: () -> Unit,
    onStatusBanner: (String) -> Unit,
): DevicePaneActions {
    val scope = rememberCoroutineScope()
    return DevicePaneActions(
        onStepBrightness = { onDeviceState(DeviceQuickControlHelper.setBrightness(context, it)) },
        onRequestWriteSettings = { DeviceQuickControlHelper.openWriteSettingsGrant(context) },
        onStepVolume = { onDeviceState(DeviceQuickControlHelper.setMediaVolume(context, it)) },
        onOpenAudioOutput = { DeviceCapabilityDetector.openAudioOutputSwitcher(context) },
        onCycleRefreshRate = {
            val caps = capabilitiesProvider()
            val nextHz = DeviceCapabilityDetector.resolveNextRefreshRateHz(caps.supportedRefreshRatesHz, caps.activeRefreshRateHz)
            if (nextHz != null && DeviceCapabilityDetector.setPreferredRefreshRate(context, nextHz)) {
                onCapabilities(caps.copy(activeRefreshRateHz = nextHz))
                onStatusBanner("Display refresh rate set to $nextHz Hz")
            }
        },
        onTogglePerfHud = onTogglePerfHud,
        onOpenWifi = { DeviceQuickControlHelper.openWifiPanel(context) },
        onOpenBluetooth = { DeviceQuickControlHelper.openBluetoothSettings(context) },
        onToggleDnd = { onDeviceState(DeviceQuickControlHelper.toggleDnd(context)) },
        onCycleRotation = {
            val (updated, hint) = DeviceQuickControlHelper.cycleSystemRotation(context)
            onDeviceState(updated)
            hint?.let(onStatusBanner)
        },
        onOpenCast = { openCastSettings(context) },
        onOpenVpn = { openVpnSettings(context) },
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
    onOpenSettings: () -> Unit,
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
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.ui_menu), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "$clock · ${batteryPct?.let { "$it%" } ?: "--%"}$extraMeta",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ConsoleGlassPill(
                selected = false,
                onClick = onOpenSettings,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = ConsoleGlassTokens.primaryAccent(),
                )
                Text(stringResource(R.string.ui_settings), style = MaterialTheme.typography.labelSmall)
            }
            ConsoleTextButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_close_menu), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun QuickDrawerIconFooter(
    activeDownloadCount: Int,
    onOpenPowerMenu: () -> Unit,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FooterIconButton(
            icon = Icons.Rounded.CloudDownload,
            label = stringResource(R.string.ui_downloads),
            badgeCount = activeDownloadCount,
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenDownloads()
            },
        )
        FooterIconButton(
            icon = Icons.Rounded.BarChart,
            label = stringResource(R.string.ui_stats),
            onClick = {
                callbacks.onDismiss()
                callbacks.onOpenStats()
            },
        )
        FooterIconButton(
            icon = Icons.Rounded.PowerSettingsNew,
            label = stringResource(R.string.ui_power_menu),
            onClick = onOpenPowerMenu,
        )
        FooterIconButton(
            icon = Icons.Rounded.Android,
            label = stringResource(R.string.ui_android_device_settings),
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
        color = if (focused) ConsoleGlassTokens.selectedPillSurfaceColor() else ConsoleGlassTokens.pillSurfaceColor(),
        border =
            if (focused) {
                BorderStroke(2.5.dp, consoleFocusGradientBrush())
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            },
        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp).onFocusChanged { focused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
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
