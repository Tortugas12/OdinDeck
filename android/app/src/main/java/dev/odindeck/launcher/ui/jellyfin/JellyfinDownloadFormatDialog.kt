package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.estimateTranscodedBytes
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.downloads.formatRedumpBytes
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import kotlinx.coroutines.launch

/**
 * Stereo-safe per-download quality picker dialog using ConsoleAlertDialog.
 */
@Composable
fun JellyfinDownloadFormatDialog(
    title: String,
    onSelectFormat: (JellyfinDownloadFormat) -> Unit,
    onDismiss: () -> Unit,
    sizeBytes: Long? = null,
    runtimeMs: Long = 0L,
) {
    val swapButtons = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester(key = title)
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(title) {
        scrollState.scrollTo(0)
    }

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendoButtons = swapButtons, onDismiss = onDismiss),
        title = {
            Text(
                text = stringResource(R.string.ui_download_offline),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(scrollState),
            ) {
                Text(
                    text = stringResource(R.string.ui_choose_format_for, title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                JellyfinDownloadFormat.entries.forEachIndexed { index, format ->
                    val isFirst = index == 0
                    val sizeLabel = resolveFormatSizeLabel(format = format, sizeBytes = sizeBytes, runtimeMs = runtimeMs)
                    DownloadFormatOptionCard(
                        format = format,
                        sizeLabel = sizeLabel,
                        buttonModifier =
                            if (isFirst) {
                                Modifier
                                    .focusRequester(initialFocus)
                                    .onFocusChanged { focusState ->
                                        if (shouldScrollFormatDialogToTop(isFirstOption = true, isFocused = focusState.isFocused)) {
                                            coroutineScope.launch { scrollState.animateScrollTo(0) }
                                        }
                                    }
                            } else {
                                Modifier
                            },
                        onSelect = {
                            onSelectFormat(format)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.ui_cancel))
            }
        },
    )
}

internal fun resolveFormatSizeLabel(
    format: JellyfinDownloadFormat,
    sizeBytes: Long?,
    runtimeMs: Long,
): String? =
    when (format) {
        JellyfinDownloadFormat.ORIGINAL ->
            sizeBytes?.takeIf { it > 0L }?.let { formatRedumpBytes(it) }
        JellyfinDownloadFormat.MP4_1080P,
        JellyfinDownloadFormat.MP4_720P,
        ->
            estimateTranscodedBytes(runtimeMs, format)
                .takeIf { it > 0L }
                ?.let { "~${formatRedumpBytes(it)} est." }
    }

internal fun shouldScrollFormatDialogToTop(
    isFirstOption: Boolean,
    isFocused: Boolean,
): Boolean = isFirstOption && isFocused

@Composable
private fun DownloadFormatOptionCard(
    format: JellyfinDownloadFormat,
    sizeLabel: String?,
    buttonModifier: Modifier,
    onSelect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = format.displayLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (sizeLabel != null) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = format.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ConsoleTonalButton(onClick = onSelect, modifier = buttonModifier) {
                Text(stringResource(R.string.ui_download_2, format.displayLabel))
            }
        }
    }
}
