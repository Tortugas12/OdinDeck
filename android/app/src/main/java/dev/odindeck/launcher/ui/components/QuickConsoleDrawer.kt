package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginQuickActionId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import kotlinx.coroutines.flow.StateFlow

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
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(220)) { it } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(150)),
        modifier =
            modifier
                .align(Alignment.CenterEnd)
                .padding(top = 16.dp, bottom = 16.dp, end = 16.dp)
                .fillMaxHeight()
                .width(316.dp),
    ) {
        val firstFocus = remember { FocusRequester() }
        val inputModeManager = LocalInputModeManager.current
        LaunchedEffect(visible, isActiveDrawer) {
            if (visible && isActiveDrawer) {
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
            QuickDrawerContent(
                tailscaleConnected = tailscaleConnected,
                quickActions = quickActions,
                scrapeProgress = scrapeProgress,
                scrapeProgressFlow = scrapeProgressFlow,
                activeDownloadCount = activeDownloadCount,
                freeStorageBytes = freeStorageBytes,
                firstFocus = firstFocus,
                isActiveDrawer = isActiveDrawer,
                displayUi =
                    QuickDrawerDisplayUi(
                        hasCompanionDisplay = hasCompanionDisplay,
                        isCompanionBlackedOut = isCompanionBlackedOut,
                        hasExternalDisplay = hasExternalDisplay,
                        handheldExternalMode = handheldExternalMode,
                        xrUi = xrUi,
                    ),
                callbacks = callbacks,
            )
        }
    }
}

private data class QuickDrawerDisplayUi(
    val hasCompanionDisplay: Boolean,
    val isCompanionBlackedOut: Boolean,
    val hasExternalDisplay: Boolean,
    val handheldExternalMode: HandheldExternalMode,
    val xrUi: QuickConsoleXrUiState?,
)

@Composable
private fun QuickDrawerContent(
    tailscaleConnected: Boolean,
    quickActions: Set<PluginQuickActionId>,
    scrapeProgress: LibraryScrapeProgress,
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    firstFocus: FocusRequester,
    isActiveDrawer: Boolean,
    displayUi: QuickDrawerDisplayUi,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val showTailscale = PluginQuickActionId.TAILSCALE_TOGGLE in quickActions
    val showWakePc = PluginQuickActionId.WAKE_PC in quickActions
    val showUsbAnywhere = PluginQuickActionId.OPEN_USB_ANYWHERE in quickActions
    val showConnectivity = showTailscale || showWakePc || showUsbAnywhere
    val connectedXr = displayUi.xrUi?.takeIf { it.xrState.isConnected }
    val showHandheldToggle = displayUi.hasExternalDisplay || connectedXr != null
    val showCompanionBlackout = PluginQuickActionId.COMPANION_BLACKOUT in quickActions && displayUi.hasCompanionDisplay
    val showDisplays = showHandheldToggle || showCompanionBlackout
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .focusProperties {
                    canFocus = false
                    onExit = {
                        if (isActiveDrawer) {
                            cancelFocusChange()
                        }
                    }
                }.focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        QuickDrawerHeader(onDismiss = callbacks.onDismiss)
        if (showConnectivity) {
            QuickDrawerConnectivityCard(
                tailscaleConnected = tailscaleConnected,
                showTailscale = showTailscale,
                showWakePc = showWakePc,
                showUsbAnywhere = showUsbAnywhere,
                firstFocus = firstFocus,
                callbacks = callbacks,
            )
        }
        if (connectedXr != null) {
            QuickDrawerSectionCard("XR Glasses") {
                QuickConsoleXrSection(
                    ui = connectedXr,
                    firstFocus = if (!showConnectivity) firstFocus else null,
                    onCommand = callbacks.onXrCommand,
                    onToggleUltraWide = callbacks.onToggleUltraWide,
                    onToggleGlanceDown = callbacks.onToggleGlanceDown,
                    onSetSbsDepthStep = callbacks.onSetSbsDepthStep,
                )
            }
        }
        if (showDisplays) {
            QuickDrawerDisplaysCard(
                showHandheldToggle = showHandheldToggle,
                showCompanionBlackout = showCompanionBlackout,
                displayUi = displayUi,
                firstFocus = if (!showConnectivity && connectedXr == null) firstFocus else null,
                callbacks = callbacks,
            )
        }
        QuickDrawerScrapeSlot(
            scrapeProgress = scrapeProgress,
            scrapeProgressFlow = scrapeProgressFlow,
            onCancel = callbacks.onCancelScrape,
        )
        QuickDrawerSectionCard("System & Shortcuts") {
            QuickDrawerStorageAndDownloads(
                activeDownloadCount = activeDownloadCount,
                freeStorageBytes = freeStorageBytes,
                downloadsFocusRequester = if (!showConnectivity && connectedXr == null && !showDisplays) firstFocus else null,
                onOpenDownloads = {
                    callbacks.onDismiss()
                    callbacks.onOpenDownloads()
                },
            )
            QuickDrawerShortcuts(callbacks = callbacks)
        }
    }
}

@Composable
private fun QuickDrawerHeader(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Quick Console", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        ConsoleTextButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close Quick Drawer", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun QuickDrawerSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun HandheldScreenModeButton(
    mode: HandheldExternalMode,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    ConsoleTonalButton(
        onClick = onClick,
        focusRequester = focusRequester,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            if (mode == HandheldExternalMode.OLED_BLACKOUT) {
                "Handheld Screen: Pure OLED Black"
            } else {
                "Handheld Screen: Companion Deck"
            },
        )
    }
}

@Composable
private fun QuickDrawerConnectivityCard(
    tailscaleConnected: Boolean,
    showTailscale: Boolean,
    showWakePc: Boolean,
    showUsbAnywhere: Boolean,
    firstFocus: FocusRequester,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val firstAction =
        when {
            showTailscale -> PluginQuickActionId.TAILSCALE_TOGGLE
            showWakePc -> PluginQuickActionId.WAKE_PC
            showUsbAnywhere -> PluginQuickActionId.OPEN_USB_ANYWHERE
            else -> null
        }
    QuickDrawerSectionCard("Connectivity & PC") {
        if (showTailscale) {
            ConsoleToggleRow(
                label = "Tailscale VPN",
                checked = tailscaleConnected,
                focusRequester = if (firstAction == PluginQuickActionId.TAILSCALE_TOGGLE) firstFocus else null,
                onCheckedChange = { checked -> callbacks.onToggleTailscale(checked) },
            )
        }
        if (showWakePc) {
            ConsoleButton(
                onClick = {
                    callbacks.onWakePc()
                    callbacks.onDismiss()
                },
                focusRequester = if (firstAction == PluginQuickActionId.WAKE_PC) firstFocus else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Wake Gaming PC")
            }
        }
        if (showUsbAnywhere) {
            ConsoleTonalButton(
                onClick = {
                    callbacks.onDismiss()
                    callbacks.onOpenUsbAnywhere()
                },
                focusRequester = if (firstAction == PluginQuickActionId.OPEN_USB_ANYWHERE) firstFocus else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Usb, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open USBAnywhere")
            }
        }
    }
}

@Composable
private fun QuickDrawerDisplaysCard(
    showHandheldToggle: Boolean,
    showCompanionBlackout: Boolean,
    displayUi: QuickDrawerDisplayUi,
    firstFocus: FocusRequester?,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    QuickDrawerSectionCard("Displays") {
        if (showHandheldToggle) {
            HandheldScreenModeButton(
                mode = displayUi.handheldExternalMode,
                focusRequester = firstFocus,
                onClick = callbacks.onToggleHandheldScreen,
            )
        }
        if (showCompanionBlackout) {
            ConsoleTonalButton(
                onClick = callbacks.onToggleCompanionBlackout,
                focusRequester = if (!showHandheldToggle) firstFocus else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Brightness3, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (displayUi.isCompanionBlackedOut) "Wake Bottom Screen" else "Blackout Bottom Screen")
            }
        }
    }
}

@Composable
private fun QuickDrawerScrapeSlot(
    scrapeProgress: LibraryScrapeProgress,
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    onCancel: () -> Unit,
) {
    val effectiveScrape =
        scrapeProgressFlow?.collectAsStateWithLifecycle()?.value ?: scrapeProgress
    if (effectiveScrape.isRunning) {
        QuickDrawerScrapeCard(scrapeProgress = effectiveScrape, onCancel = onCancel)
    }
}

@Composable
private fun QuickDrawerScrapeCard(
    scrapeProgress: LibraryScrapeProgress,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Scraping ${scrapeProgress.scopeLabel.ifBlank { "Library" }} (${scrapeProgress.current}/${scrapeProgress.total})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            if (scrapeProgress.total > 0) {
                LinearProgressIndicator(
                    progress = { (scrapeProgress.current.toFloat() / scrapeProgress.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            ConsoleOutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel Scrape", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun QuickDrawerStorageAndDownloads(
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    downloadsFocusRequester: FocusRequester?,
    onOpenDownloads: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Storage, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Free Storage", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = if (freeStorageBytes > 0L) ParsingUtils.formatByteSize(freeStorageBytes) else "Calculating...",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
    ConsoleTonalButton(
        onClick = onOpenDownloads,
        focusRequester = downloadsFocusRequester,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (activeDownloadCount > 0) "Active Downloads ($activeDownloadCount)" else "Download Queue")
    }
}

@Composable
private fun QuickDrawerShortcuts(callbacks: QuickConsoleDrawerCallbacks) {
    ConsoleTonalButton(
        onClick = {
            callbacks.onDismiss()
            callbacks.onOpenStats()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.BarChart, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Stats & Achievements")
    }
    ConsoleTonalButton(
        onClick = {
            callbacks.onDismiss()
            callbacks.onOpenSettings()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("${BrandConfig.appName} Settings")
    }
    ConsoleOutlinedButton(
        onClick = {
            callbacks.onDismiss()
            callbacks.onOpenDeviceSettings()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Android Device Settings")
    }
}
