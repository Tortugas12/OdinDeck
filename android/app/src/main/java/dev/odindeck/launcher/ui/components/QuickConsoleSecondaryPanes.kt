package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun QuickDrawerSectionCard(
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
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
internal fun QuickConsoleNetworkPcPane(
    tailscaleConnected: Boolean,
    showTailscale: Boolean,
    showWakePc: Boolean,
    showUsbAnywhere: Boolean,
    focusHooks: QuickPaneFocusHooks,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    var assignedFirst = false
    val nextFirstRequester: () -> FocusRequester? = {
        if (!assignedFirst) {
            assignedFirst = true
            focusHooks.firstFocus
        } else {
            null
        }
    }
    QuickDrawerSectionCard("Connectivity & PC") {
        if (showWakePc) {
            ConsoleButton(
                onClick = {
                    callbacks.onWakePc()
                    callbacks.onDismiss()
                },
                focusRequester = nextFirstRequester(),
                onFocused = focusHooks.onFirstFocused,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Wake Gaming PC")
            }
        }
        if (showTailscale) {
            val isFirst = !assignedFirst
            ConsoleToggleRow(
                label = "Tailscale VPN",
                checked = tailscaleConnected,
                focusRequester = nextFirstRequester(),
                onCheckedChange = { checked -> callbacks.onToggleTailscale(checked) },
                modifier =
                    Modifier.onFocusChanged { state ->
                        if (state.isFocused) {
                            if (isFirst) focusHooks.onFirstFocused()
                            if (!showUsbAnywhere) focusHooks.onLastFocused()
                        }
                    },
            )
        }
        if (showUsbAnywhere) {
            val isFirst = !assignedFirst
            ConsoleTonalButton(
                onClick = {
                    callbacks.onDismiss()
                    callbacks.onOpenUsbAnywhere()
                },
                focusRequester = nextFirstRequester(),
                onFocused = {
                    if (isFirst) focusHooks.onFirstFocused()
                    focusHooks.onLastFocused()
                },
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
internal fun QuickConsoleXrDisplaysPane(
    connectedXr: QuickConsoleXrUiState?,
    showHandheldToggle: Boolean,
    showCompanionBlackout: Boolean,
    handheldExternalMode: HandheldExternalMode,
    isCompanionBlackedOut: Boolean,
    focusHooks: QuickPaneFocusHooks,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        if (connectedXr != null) {
            QuickDrawerSectionCard("XR Glasses") {
                QuickConsoleXrSection(
                    ui = connectedXr,
                    firstFocus = focusHooks.firstFocus,
                    onCommand = callbacks.onXrCommand,
                    onToggleUltraWide = callbacks.onToggleUltraWide,
                    onToggleGlanceDown = callbacks.onToggleGlanceDown,
                    onSetSbsDepthStep = callbacks.onSetSbsDepthStep,
                )
            }
        }
        if (showHandheldToggle || showCompanionBlackout) {
            QuickDrawerSectionCard("Displays") {
                if (showHandheldToggle) {
                    HandheldScreenModeButton(
                        mode = handheldExternalMode,
                        focusRequester = if (connectedXr == null) focusHooks.firstFocus else null,
                        onFocused = {
                            if (connectedXr == null) focusHooks.onFirstFocused()
                            if (!showCompanionBlackout) focusHooks.onLastFocused()
                        },
                        onClick = callbacks.onToggleHandheldScreen,
                    )
                }
                if (showCompanionBlackout) {
                    ConsoleTonalButton(
                        onClick = callbacks.onToggleCompanionBlackout,
                        focusRequester = if (connectedXr == null && !showHandheldToggle) focusHooks.firstFocus else null,
                        onFocused = {
                            if (connectedXr == null && !showHandheldToggle) focusHooks.onFirstFocused()
                            focusHooks.onLastFocused()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Brightness3, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isCompanionBlackedOut) "Wake Bottom Screen" else "Blackout Bottom Screen")
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuickConsoleSystemPane(
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    scrapeProgress: LibraryScrapeProgress,
    scrapeProgressFlow: StateFlow<LibraryScrapeProgress>?,
    focusHooks: QuickPaneFocusHooks,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    val effectiveScrape = scrapeProgressFlow?.collectAsStateWithLifecycle()?.value ?: scrapeProgress
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        if (effectiveScrape.isRunning) {
            QuickDrawerScrapeCard(
                scrapeProgress = effectiveScrape,
                focusRequester = focusHooks.firstFocus,
                onFocused = focusHooks.onFirstFocused,
                onCancel = callbacks.onCancelScrape,
            )
        }
        QuickDrawerSectionCard("Storage & Queue") {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Storage, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Free Storage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (freeStorageBytes > 0L) ParsingUtils.formatByteSize(freeStorageBytes) else "Calculating...",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            ConsoleTonalButton(
                onClick = {
                    callbacks.onDismiss()
                    callbacks.onOpenDownloads()
                },
                focusRequester = if (!effectiveScrape.isRunning) focusHooks.firstFocus else null,
                onFocused = {
                    if (!effectiveScrape.isRunning) focusHooks.onFirstFocused()
                    focusHooks.onLastFocused()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (activeDownloadCount > 0) "Active Downloads ($activeDownloadCount)" else "Download Queue")
            }
        }
    }
}

@Composable
private fun HandheldScreenModeButton(
    mode: HandheldExternalMode,
    focusRequester: FocusRequester?,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    ConsoleTonalButton(
        onClick = onClick,
        focusRequester = focusRequester,
        onFocused = onFocused,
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
private fun QuickDrawerScrapeCard(
    scrapeProgress: LibraryScrapeProgress,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Scraping ${scrapeProgress.scopeLabel.ifBlank { "Library" }} (${scrapeProgress.current}/${scrapeProgress.total})",
                style = MaterialTheme.typography.labelMedium,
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
            ConsoleOutlinedButton(
                onClick = onCancel,
                focusRequester = focusRequester,
                onFocused = onFocused,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel Scrape", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
