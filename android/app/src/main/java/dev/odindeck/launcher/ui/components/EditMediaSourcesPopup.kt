@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.ALLOWED_SKIP_INTERVALS
import dev.odindeck.launcher.core.media.CURATED_MEDIA_APPS
import dev.odindeck.launcher.core.media.defaultMediaAppLabel
import dev.odindeck.launcher.core.media.resolveInstalledMediaLabels
import dev.odindeck.launcher.core.media.resolvePinnedMediaPackages
import dev.odindeck.launcher.core.media.resolveSkipSeconds
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import kotlinx.coroutines.delay

@Immutable
internal data class EditableMediaSourceRow(
    val packageName: String,
    val label: String,
    val isEnabled: Boolean,
    val skipSeconds: Int,
)

internal fun buildEditableMediaSources(
    storedPinnedPackages: List<String>?,
    installedLabels: Map<String, String>,
    skipIntervalsByPackage: Map<String, Int>,
): List<EditableMediaSourceRow> {
    val enabledPackages = resolvePinnedMediaPackages(storedPinnedPackages, installedLabels.keys)
    val enabledSet = enabledPackages.toSet()
    val candidatePackages =
        (enabledPackages + installedLabels.keys + CURATED_MEDIA_APPS.map { it.first })
            .filter { it in installedLabels || it in enabledSet }
            .distinct()
    return candidatePackages.map { pkg ->
        EditableMediaSourceRow(
            packageName = pkg,
            label = installedLabels[pkg] ?: defaultMediaAppLabel(pkg),
            isEnabled = pkg in enabledSet,
            skipSeconds = resolveSkipSeconds(pkg, skipIntervalsByPackage),
        )
    }
}

internal fun moveMediaSourceOrder(
    enabledPackages: List<String>,
    packageName: String,
    delta: Int,
): List<String> {
    val index = enabledPackages.indexOf(packageName)
    if (index < 0) return enabledPackages
    val targetIndex = (index + delta).coerceIn(0, enabledPackages.lastIndex)
    if (targetIndex == index) return enabledPackages
    val mutable = enabledPackages.toMutableList()
    val item = mutable.removeAt(index)
    mutable.add(targetIndex, item)
    return mutable
}

internal fun toggleMediaSourceEnabled(
    enabledPackages: List<String>,
    packageName: String,
    enable: Boolean,
): Pair<List<String>, Boolean> {
    if (enable) {
        return (enabledPackages + packageName).distinct() to false
    }
    if (packageName in enabledPackages && enabledPackages.size <= 1) {
        return enabledPackages to true
    }
    return enabledPackages.filterNot { it == packageName } to false
}

@Composable
fun BoxScope.EditMediaSourcesPopup(
    visible: Boolean,
    storedPinnedPackages: List<String>?,
    skipIntervalsByPackage: Map<String, Int>,
    activePackageName: String?,
    onUpdatePinnedPackages: (List<String>) -> Unit,
    onUpdateSkipInterval: (String, Int) -> Unit,
    onSelectFallbackSource: (String) -> Unit,
    onShowLastSourceGuardBanner: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(ConsoleGlassTokens.ScrimColor)
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                    .focusProperties { canFocus = false },
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(tween(200), initialScale = 0.94f) + fadeIn(tween(180)),
        exit = scaleOut(tween(160), targetScale = 0.94f) + fadeOut(tween(140)),
        modifier =
            modifier
                .align(Alignment.Center)
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.92f),
    ) {
        EditMediaSourcesPopupBody(
            visible = visible,
            storedPinnedPackages = storedPinnedPackages,
            skipIntervalsByPackage = skipIntervalsByPackage,
            activePackageName = activePackageName,
            onUpdatePinnedPackages = onUpdatePinnedPackages,
            onUpdateSkipInterval = onUpdateSkipInterval,
            onSelectFallbackSource = onSelectFallbackSource,
            onShowLastSourceGuardBanner = onShowLastSourceGuardBanner,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun EditMediaSourcesPopupBody(
    visible: Boolean,
    storedPinnedPackages: List<String>?,
    skipIntervalsByPackage: Map<String, Int>,
    activePackageName: String?,
    onUpdatePinnedPackages: (List<String>) -> Unit,
    onUpdateSkipInterval: (String, Int) -> Unit,
    onSelectFallbackSource: (String) -> Unit,
    onShowLastSourceGuardBanner: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val closeFocus = remember { FocusRequester() }
    var popupHasFocus by remember { mutableStateOf(false) }
    val installedLabels = remember(context, storedPinnedPackages) { resolveInstalledMediaLabels(context, storedPinnedPackages) }
    val enabledPackages =
        remember(storedPinnedPackages, installedLabels) {
            resolvePinnedMediaPackages(storedPinnedPackages, installedLabels.keys)
        }
    val rows =
        remember(storedPinnedPackages, installedLabels, skipIntervalsByPackage) {
            buildEditableMediaSources(storedPinnedPackages, installedLabels, skipIntervalsByPackage)
        }
    var lastSourceGuardHintVisible by remember(visible) { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) acquireFocusWithRetry(closeFocus, inputModeManager)
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (shouldRecoverOverlayFocus(visible, isActiveLayer = true, overlayRecoveryEpoch, popupHasFocus)) {
            acquireFocusWithRetry(closeFocus, inputModeManager)
        }
    }
    LaunchedEffect(lastSourceGuardHintVisible) {
        if (lastSourceGuardHintVisible) {
            delay(2_500L)
            lastSourceGuardHintVisible = false
        }
    }

    ConsoleGlassOverlayCard(
        elevated = true,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .onFocusChanged { popupHasFocus = it.hasFocus }
                .topmostFocusClamp(true)
                .pointerInput(Unit) { detectTapGestures { } },
        contentPadding = PaddingValues(18.dp),
    ) {
        EditMediaSourcesPopupHeader(closeFocus = closeFocus, onDismiss = onDismiss)
        Spacer(Modifier.height(12.dp))
        LastSourceGuardHintBanner(visible = lastSourceGuardHintVisible)
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_no_supported_media_apps_detected_on_this),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(rows, key = { _, item -> item.packageName }) { _, row ->
                    val enabledIndex = enabledPackages.indexOf(row.packageName)
                    EditableMediaSourceItemCard(
                        row = row,
                        canMoveUp = row.isEnabled && enabledIndex > 0,
                        canMoveDown = row.isEnabled && enabledIndex in 0 until enabledPackages.lastIndex,
                        onMoveUp = { onUpdatePinnedPackages(moveMediaSourceOrder(enabledPackages, row.packageName, -1)) },
                        onMoveDown = { onUpdatePinnedPackages(moveMediaSourceOrder(enabledPackages, row.packageName, 1)) },
                        onSelectSkip = { sec -> onUpdateSkipInterval(row.packageName, sec) },
                        onToggleEnabled = { enable ->
                            val (updated, blocked) = toggleMediaSourceEnabled(enabledPackages, row.packageName, enable)
                            if (blocked) {
                                lastSourceGuardHintVisible = true
                                onShowLastSourceGuardBanner()
                            } else {
                                onUpdatePinnedPackages(updated)
                                if (!enable && row.packageName == activePackageName) {
                                    updated.firstOrNull()?.let(onSelectFallbackSource)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableMediaSourceItemCard(
    row: EditableMediaSourceRow,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSelectSkip: (Int) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.05f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = row.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.ui_move_up),
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(
                        Icons.Rounded.ArrowDownward,
                        contentDescription = stringResource(R.string.ui_move_down),
                        modifier = Modifier.size(16.dp),
                    )
                }
                Switch(
                    checked = row.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.semantics { contentDescription = row.label },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ui_skip),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ALLOWED_SKIP_INTERVALS.forEach { sec ->
                    ConsoleGlassPill(
                        selected = row.skipSeconds == sec,
                        onClick = { onSelectSkip(sec) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("${sec}s", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditMediaSourcesPopupHeader(
    closeFocus: FocusRequester,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.ui_edit_media_sources),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.ui_reorder_sources_customize_skip_intervals_or),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.focusRequester(closeFocus)) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_close))
        }
    }
}

@Composable
private fun LastSourceGuardHintBanner(visible: Boolean) {
    AnimatedVisibility(visible = visible) {
        val amber = Color(0xFFF59E0B)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = amber.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_keep_at_least_one_media_source_enabled),
                style = MaterialTheme.typography.labelMedium,
                color = amber,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}
