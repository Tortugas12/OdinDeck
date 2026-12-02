package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons

@Composable
fun QuickConsoleDrawer(
    tailscaleConnected: Boolean,
    scrapeProgress: LibraryScrapeProgress,
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    callbacks: QuickConsoleDrawerCallbacks,
    modifier: Modifier = Modifier,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val firstFocus = rememberDialogInitialFocusRequester("quick_console_drawer")
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = callbacks.onDismiss,
                ).consoleDialogKeys(swapNintendo, callbacks.onDismiss),
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(340.dp)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
        ) {
            QuickDrawerContent(
                tailscaleConnected = tailscaleConnected,
                scrapeProgress = scrapeProgress,
                activeDownloadCount = activeDownloadCount,
                freeStorageBytes = freeStorageBytes,
                firstFocus = firstFocus,
                callbacks = callbacks,
            )
        }
    }
}

@Composable
private fun QuickDrawerContent(
    tailscaleConnected: Boolean,
    scrapeProgress: LibraryScrapeProgress,
    activeDownloadCount: Int,
    freeStorageBytes: Long,
    firstFocus: FocusRequester,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Quick Console", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ConsoleTextButton(onClick = callbacks.onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Quick Drawer", modifier = Modifier.size(18.dp))
            }
        }
        ConsoleToggleRow(
            label = "Tailscale VPN",
            checked = tailscaleConnected,
            focusRequester = firstFocus,
            onCheckedChange = { checked -> callbacks.onToggleTailscale(checked) },
        )
        ConsoleButton(
            onClick = {
                callbacks.onWakePc()
                callbacks.onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Wake Gaming PC")
        }
        if (scrapeProgress.isRunning) {
            QuickDrawerScrapeCard(scrapeProgress = scrapeProgress, onCancel = callbacks.onCancelScrape)
        }
        QuickDrawerStorageAndDownloads(
            activeDownloadCount = activeDownloadCount,
            freeStorageBytes = freeStorageBytes,
            onOpenDownloads = {
                callbacks.onDismiss()
                callbacks.onOpenDownloads()
            },
        )
        QuickDrawerShortcuts(callbacks = callbacks)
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
    ConsoleTonalButton(onClick = onOpenDownloads, modifier = Modifier.fillMaxWidth()) {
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
        Text("OdinDeck Settings")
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
