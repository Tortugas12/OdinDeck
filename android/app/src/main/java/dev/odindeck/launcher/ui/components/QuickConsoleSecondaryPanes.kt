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
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks

internal fun resolveQuickConsoleSections(
    isScraping: Boolean,
    showPcStreaming: Boolean,
    showDisplays: Boolean,
    showMedia: Boolean = false,
    showXrControls: Boolean = false,
): List<QuickConsoleSection> =
    buildList {
        if (isScraping) add(QuickConsoleSection.ACTIVE_SCRAPE)
        add(QuickConsoleSection.QUICK_TOGGLES)
        if (showXrControls) add(QuickConsoleSection.XR_CONTROLS)
        if (showMedia) add(QuickConsoleSection.MEDIA_NOW_PLAYING)
        if (showPcStreaming) add(QuickConsoleSection.PC_STREAMING)
        if (showDisplays) add(QuickConsoleSection.DISPLAYS)
        add(QuickConsoleSection.DISPLAY_AUDIO)
    }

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
internal fun QuickConsolePcStreamingCard(
    showWakePc: Boolean,
    showUsbAnywhere: Boolean,
    callbacks: QuickConsoleDrawerCallbacks,
) {
    QuickDrawerSectionCard(stringResource(R.string.ui_pc_streaming)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            if (showWakePc) {
                ConsoleButton(
                    onClick = {
                        callbacks.onWakePc()
                        callbacks.onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ui_wake_pc), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (showUsbAnywhere) {
                ConsoleTonalButton(
                    onClick = {
                        callbacks.onDismiss()
                        callbacks.onOpenUsbAnywhere()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Usb, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ui_usbanywhere), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun QuickConsoleDisplaysCard(
    showHandheldToggle: Boolean,
    showCompanionBlackout: Boolean,
    handheldExternalMode: HandheldExternalMode,
    isCompanionBlackedOut: Boolean,
    callbacks: QuickConsoleDrawerCallbacks,
    isHandheldLockedBlack: Boolean = false,
) {
    QuickDrawerSectionCard(stringResource(R.string.ui_displays)) {
        if (showHandheldToggle) {
            ConsoleTonalButton(
                onClick = callbacks.onToggleHandheldScreen,
                enabled = !isHandheldLockedBlack,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        isHandheldLockedBlack -> stringResource(R.string.ui_handheld_screen_locked_black_3_display)
                        handheldExternalMode == HandheldExternalMode.OLED_BLACKOUT -> stringResource(R.string.ui_handheld_screen_oled_black)
                        else -> stringResource(R.string.ui_handheld_screen_companion)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showCompanionBlackout) {
            ConsoleTonalButton(
                onClick = callbacks.onToggleCompanionBlackout,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Brightness3, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(if (isCompanionBlackedOut) R.string.ui_wake_bottom else R.string.ui_blackout_bottom),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun QuickDrawerScrapeCard(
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
                Text(stringResource(R.string.ui_cancel_scrape), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
