package dev.odindeck.launcher.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MEDIA_PROGRESS_TICK_MS
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.defaultMediaAppLabel
import dev.odindeck.launcher.core.media.resolveLiveMediaPositionMs
import dev.odindeck.launcher.core.media.resolveSkipSeconds
import dev.odindeck.launcher.core.media.skipBySeconds
import dev.odindeck.launcher.core.media.switchMediaSource
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import kotlinx.coroutines.delay

private const val WAKE_BADGE_TIMEOUT_MS = 1_500L
private val PlayingBadgeGreen = Color(0xFF4ADE80)

@Immutable
internal data class MediaSourcePillItem(
    val packageName: String,
    val label: String,
    val isPlaying: Boolean,
    val isSelected: Boolean,
    val hasLiveSession: Boolean,
)

internal fun buildMediaSourcePills(
    snapshot: MediaSessionSnapshot,
    selectedPackageName: String?,
): List<MediaSourcePillItem> {
    val sessionsByPkg = snapshot.availableSessions.associateBy { it.packageName }
    val activePkg = selectedPackageName ?: snapshot.activeSession?.packageName ?: snapshot.pinnedApps.firstOrNull()?.packageName
    val orderedPackages =
        (
            snapshot.pinnedApps.map { it.packageName to it.label } +
                snapshot.availableSessions.map { it.packageName to it.appLabel }
        ).distinctBy { it.first }
    return orderedPackages.map { (pkg, label) ->
        val session = sessionsByPkg[pkg]
        MediaSourcePillItem(
            packageName = pkg,
            label = label.ifBlank { defaultMediaAppLabel(pkg) },
            isPlaying = session?.isPlaying == true,
            isSelected = pkg == activePkg,
            hasLiveSession = session != null,
        )
    }
}

internal fun formatMediaDuration(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

internal fun resolveMediaCardBadgeText(
    activeSession: MediaTrackSession?,
    wakingPackage: String?,
    wakingLabel: String?,
    wakeTimedOutForPackage: String?,
    targetLabel: String,
): String =
    when {
        wakingPackage != null && activeSession?.packageName != wakingPackage ->
            "Waking ${wakingLabel ?: defaultMediaAppLabel(wakingPackage)}…"
        activeSession?.isPlaying == true -> "Playing"
        activeSession != null -> "Paused"
        wakeTimedOutForPackage != null -> "Tap Open $targetLabel"
        else -> "Ready"
    }

internal fun resolveSkipIcons(skipSeconds: Int): Pair<ImageVector, ImageVector> =
    when (skipSeconds) {
        10 -> Icons.Rounded.Replay10 to Icons.Rounded.Forward10
        30 -> Icons.Rounded.Replay30 to Icons.Rounded.Forward30
        else -> Icons.Rounded.Replay to Icons.Rounded.Refresh
    }

internal fun dispatchMediaTransportOrWake(
    hasSession: Boolean,
    onSessionAction: () -> Unit,
    onWakeFallback: () -> Unit,
) {
    if (hasSession) onSessionAction() else onWakeFallback()
}

@Composable
fun BoxScope.MediaOverlayCard(
    visible: Boolean,
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    skipIntervalsByPackage: Map<String, Int>,
    onEditSources: () -> Unit,
    onLaunchSource: (String) -> Unit,
    modifier: Modifier = Modifier,
    isActiveDrawer: Boolean = visible,
) {
    val sbsStereoActive = dev.odindeck.launcher.ui.companion.LocalSbsStereoActive.current
    val horizontalPadding = resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive, 12).dp
    val startPadding = resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive, 16).dp
    val rightDrawerMaxWidth = if (sbsStereoActive) 304.dp else 360.dp
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(260)) { it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(200)) { it } + fadeOut(tween(160)),
        modifier =
            modifier
                .align(Alignment.CenterEnd)
                .padding(top = 12.dp, bottom = 12.dp, start = startPadding, end = horizontalPadding)
                .fillMaxHeight()
                .widthIn(max = rightDrawerMaxWidth)
                .fillMaxWidth(if (sbsStereoActive) 0.78f else 0.88f),
    ) {
        MediaOverlayCardBody(
            visible = visible,
            isActiveDrawer = isActiveDrawer,
            snapshot = snapshot,
            mediaController = mediaController,
            skipIntervalsByPackage = skipIntervalsByPackage,
            onEditSources = onEditSources,
            onLaunchSource = onLaunchSource,
        )
    }
}

private data class MediaCardContentModel(
    val snapshot: MediaSessionSnapshot,
    val sourcePills: List<MediaSourcePillItem>,
    val activeSession: MediaTrackSession?,
    val selectedPkg: String?,
    val activeLabel: String,
    val badgeText: String,
    val isWaking: Boolean,
    val skipSeconds: Int,
    val sourceRowFocus: FocusRequester,
    val editSourcesFocus: FocusRequester,
    val playPauseFocus: FocusRequester,
    val openSourceFocus: FocusRequester,
    val mediaController: CompanionMediaController?,
    val onSelectSource: (MediaSourcePillItem) -> Unit,
    val onEditSources: () -> Unit,
    val onPlayPause: () -> Unit,
    val onOpenSource: () -> Unit,
)

@Composable
private fun MediaOverlayCardBody(
    visible: Boolean,
    isActiveDrawer: Boolean,
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    skipIntervalsByPackage: Map<String, Int>,
    onEditSources: () -> Unit,
    onLaunchSource: (String) -> Unit,
) {
    val context = LocalContext.current
    val sourceRowFocus = remember { FocusRequester() }
    val editSourcesFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val openSourceFocus = remember { FocusRequester() }
    var cardHasFocus by remember { mutableStateOf(false) }
    var restoreToEditButton by remember { mutableStateOf(false) }
    var wakingPackage by remember { mutableStateOf<String?>(null) }
    var wakeTimedOutPackage by remember { mutableStateOf<String?>(null) }

    val activeSession = snapshot.activeSession
    val selectedPkg = activeSession?.packageName ?: wakingPackage ?: snapshot.pinnedApps.firstOrNull()?.packageName
    val sourcePills = remember(snapshot, selectedPkg) { buildMediaSourcePills(snapshot, selectedPkg) }
    val activeLabel =
        sourcePills.firstOrNull { it.packageName == selectedPkg }?.label
            ?: activeSession?.appLabel
            ?: selectedPkg?.let(::defaultMediaAppLabel)
            ?: "Audio"
    val skipSeconds = remember(selectedPkg, skipIntervalsByPackage) { resolveSkipSeconds(selectedPkg, skipIntervalsByPackage) }

    MediaOverlayFocusEffects(
        visible = visible,
        isActiveDrawer = isActiveDrawer,
        cardHasFocus = cardHasFocus,
        restoreToEditButton = restoreToEditButton,
        onClearRestoreToEditButton = { restoreToEditButton = false },
        playPauseFocus = playPauseFocus,
        editSourcesFocus = editSourcesFocus,
        wakingPackage = wakingPackage,
        activeSessionPackage = activeSession?.packageName,
        onClearWaking = {
            wakingPackage = null
            wakeTimedOutPackage = null
        },
        onWakeTimedOut = { target ->
            wakingPackage = null
            wakeTimedOutPackage = target
        },
    )

    val wakingLabel = wakingPackage?.let { pkg -> sourcePills.firstOrNull { it.packageName == pkg }?.label }
    val badgeText = resolveMediaCardBadgeText(activeSession, wakingPackage, wakingLabel, wakeTimedOutPackage, activeLabel)
    val model =
        MediaCardContentModel(
            snapshot = snapshot,
            sourcePills = sourcePills,
            activeSession = activeSession,
            selectedPkg = selectedPkg,
            activeLabel = activeLabel,
            badgeText = badgeText,
            isWaking = wakingPackage != null,
            skipSeconds = skipSeconds,
            sourceRowFocus = sourceRowFocus,
            editSourcesFocus = editSourcesFocus,
            playPauseFocus = playPauseFocus,
            openSourceFocus = openSourceFocus,
            mediaController = mediaController,
            onSelectSource = { pill ->
                wakeTimedOutPackage = null
                if (!pill.hasLiveSession) wakingPackage = pill.packageName
                mediaController?.switchMediaSource(context, pill.packageName)
            },
            onEditSources = { restoreToEditButton = true.also { onEditSources() } },
            onPlayPause = {
                if (activeSession != null) {
                    mediaController?.togglePlayPause()
                } else if (selectedPkg != null) {
                    wakingPackage = selectedPkg
                    mediaController?.switchMediaSource(context, selectedPkg)
                } else {
                    mediaController?.playOrResumeHeadless()
                }
            },
            onOpenSource = { selectedPkg?.let(onLaunchSource) },
        )

    ConsoleGlassOverlayCard(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .onFocusChanged { cardHasFocus = it.hasFocus }
                .topmostFocusClamp(isActiveDrawer)
                .pointerInput(Unit) { detectTapGestures { } },
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            MediaOverlayCardColumn(model)
        }
    }
}

@Composable
private fun MediaOverlayFocusEffects(
    visible: Boolean,
    isActiveDrawer: Boolean,
    cardHasFocus: Boolean,
    restoreToEditButton: Boolean,
    onClearRestoreToEditButton: () -> Unit,
    playPauseFocus: FocusRequester,
    editSourcesFocus: FocusRequester,
    wakingPackage: String?,
    activeSessionPackage: String?,
    onClearWaking: () -> Unit,
    onWakeTimedOut: (String) -> Unit,
) {
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    LaunchedEffect(visible, isActiveDrawer) {
        if (visible && isActiveDrawer) {
            val target = if (restoreToEditButton) editSourcesFocus else playPauseFocus
            if (restoreToEditButton) onClearRestoreToEditButton()
            acquireFocusWithRetry(target, inputModeManager)
        }
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (shouldRecoverOverlayFocus(visible, isActiveDrawer, overlayRecoveryEpoch, cardHasFocus)) {
            acquireFocusWithRetry(playPauseFocus, inputModeManager)
        }
    }
    LaunchedEffect(wakingPackage, activeSessionPackage) {
        val target = wakingPackage ?: return@LaunchedEffect
        if (activeSessionPackage == target) {
            onClearWaking()
        } else {
            delay(WAKE_BADGE_TIMEOUT_MS)
            if (wakingPackage == target) {
                onWakeTimedOut(target)
            }
        }
    }
}

@Composable
private fun MediaOverlayCardColumn(model: MediaCardContentModel) {
    val mediaController = model.mediaController
    MediaSourceSelectorRow(
        pills = model.sourcePills,
        sourceRowFocus = model.sourceRowFocus,
        editSourcesFocus = model.editSourcesFocus,
        playPauseFocus = model.playPauseFocus,
        onSelectSource = model.onSelectSource,
        onEditSources = model.onEditSources,
    )
    if (!model.snapshot.hasNotificationAccess) {
        Spacer(Modifier.height(10.dp))
        NotificationAccessBanner(onGrantAccess = { mediaController?.openNotificationListenerSettings() })
    }
    Spacer(Modifier.height(12.dp))
    MediaHeroSection(
        activeSession = model.activeSession,
        activeLabel = model.activeLabel,
        badgeText = model.badgeText,
        isWaking = model.isWaking,
        skipSeconds = model.skipSeconds,
    )
    Spacer(Modifier.height(10.dp))
    MediaSeekSliderRow(activeSession = model.activeSession, onSeekTo = { pos -> mediaController?.seekTo(pos) })
    Spacer(Modifier.height(8.dp))
    MediaTransportRow(
        isPlaying = model.activeSession?.isPlaying == true,
        hasSession = model.activeSession != null,
        skipSeconds = model.skipSeconds,
        sourceRowFocus = model.sourceRowFocus,
        playPauseFocusRequester = model.playPauseFocus,
        openSourceFocus = model.openSourceFocus,
        onPrev = { mediaController?.skipToPrevious() },
        onSkipBack = { mediaController?.skipBySeconds(-model.skipSeconds) },
        onPlayPause = model.onPlayPause,
        onSkipForward = { mediaController?.skipBySeconds(model.skipSeconds) },
        onNext = { mediaController?.skipToNext() },
    )
    Spacer(Modifier.height(10.dp))
    MediaFooterRow(
        activeLabel = model.activeLabel,
        canLaunch = model.selectedPkg != null,
        openSourceFocus = model.openSourceFocus,
        playPauseFocus = model.playPauseFocus,
        onOpenSource = model.onOpenSource,
    )
}

@Composable
private fun MediaSourceSelectorRow(
    pills: List<MediaSourcePillItem>,
    sourceRowFocus: FocusRequester,
    editSourcesFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    onSelectSource: (MediaSourcePillItem) -> Unit,
    onEditSources: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(pills, key = { _, item -> item.packageName }) { index, pill ->
                ConsoleGlassPill(
                    selected = pill.isSelected,
                    onClick = { onSelectSource(pill) },
                    focusRequester = if (index == 0) sourceRowFocus else null,
                    modifier = Modifier.focusProperties { down = playPauseFocus },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    val dotColor =
                        when {
                            pill.isPlaying -> PlayingBadgeGreen
                            pill.isSelected -> ConsoleGlassTokens.primaryAccent()
                            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        }
                    Box(
                        modifier =
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                    )
                    Text(
                        text = pill.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (pill.isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        ConsoleGlassPill(
            selected = false,
            onClick = onEditSources,
            focusRequester = editSourcesFocus,
            modifier = Modifier.focusProperties { down = playPauseFocus },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(14.dp), tint = ConsoleGlassTokens.primaryAccent())
            Text(stringResource(R.string.ui_edit), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun NotificationAccessBanner(onGrantAccess: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ConsoleGlassTokens.primaryAccent().copy(alpha = 0.12f),
        border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.36f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_notification_access_needed_for_live_track),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ConsoleGlassPill(
                selected = true,
                onClick = onGrantAccess,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.ui_grant_access),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun MediaHeroSection(
    activeSession: MediaTrackSession?,
    activeLabel: String,
    badgeText: String,
    isWaking: Boolean,
    skipSeconds: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MediaArtworkBox(activeSession = activeSession)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val badgeColor =
                    when {
                        isWaking -> ConsoleGlassTokens.secondaryAccent()
                        activeSession?.isPlaying == true -> PlayingBadgeGreen
                        else -> ConsoleGlassTokens.primaryAccent()
                    }
                Surface(
                    shape = ConsoleGlassTokens.PillShape,
                    color = badgeColor.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Surface(
                    shape = ConsoleGlassTokens.PillShape,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                ) {
                    Text(
                        text = stringResource(R.string.ui_skip_s, skipSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = activeSession?.title ?: stringResource(R.string.ui_ready, activeLabel),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle =
                listOfNotNull(
                    activeSession?.artist?.takeIf { it.isNotBlank() },
                    activeSession?.album?.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank {
                    if (activeSession == null) "Select a source or press Play to wake" else activeLabel
                }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MediaArtworkBox(activeSession: MediaTrackSession?) {
    val bmp = remember(activeSession?.artworkBitmap) { activeSession?.artworkBitmap?.asImageBitmap() }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(92.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            ConsoleGlassTokens.primaryAccent().copy(alpha = 0.22f),
                            ConsoleGlassTokens.secondaryAccent().copy(alpha = 0.22f),
                        ),
                    ),
                ),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = activeSession?.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = ConsoleGlassTokens.primaryAccent(),
                modifier = Modifier.size(38.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaSeekSliderRow(
    activeSession: MediaTrackSession?,
    onSeekTo: (Long) -> Unit,
) {
    val durationMs = activeSession?.durationMs?.coerceAtLeast(0L) ?: 0L
    var livePosMs by remember(activeSession?.packageName, activeSession?.title) {
        mutableLongStateOf(resolveLiveMediaPositionMs(activeSession, SystemClock.elapsedRealtime()))
    }
    LaunchedEffect(
        activeSession?.isPlaying,
        activeSession?.positionMs,
        activeSession?.positionUpdateTimeElapsedMs,
        activeSession?.playbackSpeed,
        activeSession?.durationMs,
    ) {
        livePosMs = resolveLiveMediaPositionMs(activeSession, SystemClock.elapsedRealtime())
        while (activeSession?.isPlaying == true) {
            delay(MEDIA_PROGRESS_TICK_MS)
            livePosMs = resolveLiveMediaPositionMs(activeSession, SystemClock.elapsedRealtime())
        }
    }
    val clampedLivePosMs = if (durationMs > 0L) livePosMs.coerceIn(0L, durationMs) else livePosMs.coerceAtLeast(0L)
    val maxRange = durationMs.coerceAtLeast(1L).toFloat()
    val sliderState =
        remember(maxRange) {
            SliderState(
                value = clampedLivePosMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                trackRange = 0f..maxRange,
            )
        }
    LaunchedEffect(clampedLivePosMs, sliderState.isDragging) {
        if (!sliderState.isDragging) {
            sliderState.value = clampedLivePosMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat()
        }
    }
    val displayPosMs =
        if (sliderState.isDragging) {
            sliderState.value.toLong().coerceIn(0L, durationMs.coerceAtLeast(1L))
        } else {
            clampedLivePosMs
        }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            state = sliderState,
            onValueChange = { value -> sliderState.value = value },
            onValueChangeFinished = { onSeekTo(sliderState.value.toLong()) },
            enabled = activeSession?.canSeek == true && durationMs > 0L,
            colors =
                SliderDefaults.colors(
                    thumbColor = ConsoleGlassTokens.primaryAccent(),
                    activeTrackColor = ConsoleGlassTokens.primaryAccent(),
                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
            modifier = Modifier.fillMaxWidth().height(28.dp).focusProperties { canFocus = false },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatMediaDuration(displayPosMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (durationMs > 0L) formatMediaDuration(durationMs) else "--:--",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediaTransportRow(
    isPlaying: Boolean,
    hasSession: Boolean,
    skipSeconds: Int,
    sourceRowFocus: FocusRequester,
    playPauseFocusRequester: FocusRequester,
    openSourceFocus: FocusRequester,
    onPrev: () -> Unit,
    onSkipBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipForward: () -> Unit,
    onNext: () -> Unit,
) {
    val (replayIcon, forwardIcon) = remember(skipSeconds) { resolveSkipIcons(skipSeconds) }
    var playPauseFocused by remember { mutableStateOf(false) }
    val prevFocus = remember { FocusRequester() }
    val skipBackFocus = remember { FocusRequester() }
    val skipForwardFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val idleAlpha = if (hasSession) 1f else 0.55f

    fun navMod(
        leftTarget: FocusRequester? = null,
        rightTarget: FocusRequester? = null,
    ): Modifier =
        Modifier.size(48.dp).focusProperties {
            up = sourceRowFocus
            down = openSourceFocus
            if (leftTarget != null) left = leftTarget
            if (rightTarget != null) right = rightTarget
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConsoleGlassPill(
            selected = false,
            onClick = { dispatchMediaTransportOrWake(hasSession, onPrev, onPlayPause) },
            focusRequester = prevFocus,
            modifier = navMod(rightTarget = skipBackFocus),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.ui_previous_track),
                modifier = Modifier.size(22.dp).alpha(idleAlpha),
            )
        }
        ConsoleGlassPill(
            selected = false,
            onClick = { dispatchMediaTransportOrWake(hasSession, onSkipBack, onPlayPause) },
            focusRequester = skipBackFocus,
            modifier = navMod(leftTarget = prevFocus, rightTarget = playPauseFocusRequester),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                replayIcon,
                contentDescription = stringResource(R.string.ui_skip_back_seconds, skipSeconds),
                modifier = Modifier.size(22.dp).alpha(idleAlpha),
            )
        }
        ConsoleGlassPill(
            selected = false,
            onClick = onPlayPause,
            focusRequester = playPauseFocusRequester,
            modifier =
                Modifier
                    .size(52.dp)
                    .focusProperties {
                        up = sourceRowFocus
                        down = openSourceFocus
                        left = skipBackFocus
                        right = skipForwardFocus
                    }.onFocusChanged { playPauseFocused = it.isFocused },
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) stringResource(R.string.ui_pause) else stringResource(R.string.ui_play),
                tint = if (playPauseFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
        ConsoleGlassPill(
            selected = false,
            onClick = { dispatchMediaTransportOrWake(hasSession, onSkipForward, onPlayPause) },
            focusRequester = skipForwardFocus,
            modifier = navMod(leftTarget = playPauseFocusRequester, rightTarget = nextFocus),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                forwardIcon,
                contentDescription = stringResource(R.string.ui_skip_forward_seconds, skipSeconds),
                modifier = Modifier.size(22.dp).alpha(idleAlpha),
            )
        }
        ConsoleGlassPill(
            selected = false,
            onClick = { dispatchMediaTransportOrWake(hasSession, onNext, onPlayPause) },
            focusRequester = nextFocus,
            modifier = navMod(leftTarget = skipForwardFocus),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.ui_next_track),
                modifier = Modifier.size(22.dp).alpha(idleAlpha),
            )
        }
    }
}

@Composable
private fun MediaFooterRow(
    activeLabel: String,
    canLaunch: Boolean,
    openSourceFocus: FocusRequester,
    playPauseFocus: FocusRequester,
    onOpenSource: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ConsoleGlassPill(
            selected = false,
            onClick = onOpenSource,
            enabled = canLaunch,
            focusRequester = openSourceFocus,
            modifier = Modifier.focusProperties { up = playPauseFocus },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(stringResource(R.string.ui_open, activeLabel), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
        val confirmGlyph = resolveHintButtonLabel("CONFIRM", swapNintendo)
        val backGlyph = resolveHintButtonLabel("BACK", swapNintendo)
        Text(
            text = stringResource(R.string.ui_l1_r1_track_play_pause_r3_close, confirmGlyph, backGlyph),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
