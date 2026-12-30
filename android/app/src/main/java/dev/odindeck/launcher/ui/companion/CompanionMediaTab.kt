package dev.odindeck.launcher.ui.companion

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MEDIA_PROGRESS_TICK_MS
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.PinnedMediaApp
import dev.odindeck.launcher.core.media.resolveLiveMediaPositionMs
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun CompanionMediaTab(
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    installedApps: List<InstalledAppItem> = emptyList(),
    modifier: Modifier = Modifier,
) {
    var customizingPins by remember { mutableStateOf(false) }
    val session = snapshot.activeSession
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxSize().focusProperties { canFocus = false },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            MediaArtBackdrop(session = session)
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!snapshot.hasNotificationAccess) {
                    NotificationAccessPromptCard(
                        onGrantAccess = { mediaController?.openNotificationListenerSettings() },
                        onOpenAppInfo = { mediaController?.openAppDetailsSettings() },
                    )
                } else {
                    if (snapshot.availableSessions.size > 1) {
                        SessionSourceSwitcherRow(
                            sessions = snapshot.availableSessions,
                            activePackage = session?.packageName,
                            onSelectSession = { mediaController?.selectSession(it) },
                        )
                    }
                    if (session != null) {
                        ActiveMediaNowPlayingCard(
                            session = session,
                            onPrev = { mediaController?.skipToPrevious() },
                            onTogglePlay = { mediaController?.togglePlayPause() },
                            onNext = { mediaController?.skipToNext() },
                            onSeek = { mediaController?.seekTo(it) },
                        )
                    } else {
                        IdleMediaCard(onResumeHeadless = { mediaController?.playOrResumeHeadless() })
                    }
                    MediaVolumeRow(
                        fraction = snapshot.volumeFraction,
                        isMuted = snapshot.isMuted,
                        isRemote = snapshot.isRemoteVolume,
                        onSetVolume = { mediaController?.setVolumeFraction(it) },
                        onToggleMute = { mediaController?.toggleMute() },
                    )
                }
                PinnedMediaAppsSection(
                    pinnedApps = snapshot.pinnedApps,
                    installedApps = installedApps,
                    customizingPins = customizingPins,
                    onToggleCustomize = { customizingPins = !customizingPins },
                    onLaunchApp = { mediaController?.launchPinnedApp(it) },
                    onPinApp = { mediaController?.pinMediaApp(it) },
                    onUnpinApp = { mediaController?.unpinMediaApp(it) },
                )
            }
        }
    }
}

@Composable
private fun MediaArtBackdrop(session: MediaTrackSession?) {
    val bmp = remember(session?.artworkBitmap) { session?.artworkBitmap?.asImageBitmap() }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.18f),
        )
    }
    Box(
        modifier =
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x99000000), Color(0xE605080E))),
            ),
    )
}

@Composable
private fun NotificationAccessPromptCard(
    onGrantAccess: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false },
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.ui_enable_notification_access_to_control),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.ui_on_sideloaded_android_13_15_builds_allow),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TouchPillButton(label = stringResource(R.string.ui_grant_notification_access), primary = true, onClick = onGrantAccess)
                TouchPillButton(label = stringResource(R.string.ui_app_info_restricted_settings), primary = false, onClick = onOpenAppInfo)
            }
        }
    }
}

@Composable
private fun SessionSourceSwitcherRow(
    sessions: List<MediaTrackSession>,
    activePackage: String?,
    onSelectSession: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        sessions.forEach { item ->
            TouchPillButton(
                label = item.appLabel,
                primary = item.packageName == activePackage,
                onClick = { onSelectSession(item.packageName) },
            )
        }
    }
}

@Composable
private fun ActiveMediaNowPlayingCard(
    session: MediaTrackSession,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val previous = stringResource(R.string.ui_previous)
    val bmp = remember(session.artworkBitmap) { session.artworkBitmap?.asImageBitmap() }
    var livePosMs by remember(session.packageName, session.title) {
        mutableLongStateOf(resolveLiveMediaPositionMs(session, SystemClock.elapsedRealtime()))
    }
    LaunchedEffect(
        session.isPlaying,
        session.positionMs,
        session.positionUpdateTimeElapsedMs,
        session.playbackSpeed,
        session.durationMs,
    ) {
        livePosMs = resolveLiveMediaPositionMs(session, SystemClock.elapsedRealtime())
        while (session.isPlaying) {
            delay(MEDIA_PROGRESS_TICK_MS)
            livePosMs = resolveLiveMediaPositionMs(session, SystemClock.elapsedRealtime())
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF182234)),
            ) {
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    session.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session.artist.isNotBlank()) {
                    Text(
                        session.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(session.appLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TouchCircleIconButton(Icons.Rounded.SkipPrevious, previous, highlighted = false, onClick = onPrev)
                TouchCircleIconButton(
                    icon = if (session.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    description = stringResource(if (session.isPlaying) R.string.ui_pause else R.string.ui_play),
                    highlighted = true,
                    onClick = onTogglePlay,
                )
                TouchCircleIconButton(Icons.Rounded.SkipNext, stringResource(R.string.ui_next), highlighted = false, onClick = onNext)
            }
        }
        if (session.durationMs > 0L) {
            val fraction = (livePosMs.toFloat() / session.durationMs.toFloat()).coerceIn(0f, 1f)
            TouchDragProgressBar(
                fraction = fraction,
                enabled = session.canSeek,
                onFractionChange = { f ->
                    val targetMs = (f * session.durationMs).toLong().coerceIn(0L, session.durationMs)
                    livePosMs = targetMs
                    onSeek(targetMs)
                },
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    formatMediaTime(livePosMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatMediaTime(session.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun IdleMediaCard(onResumeHeadless: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF121826))
                .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.ui_nothing_playing), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.ui_tap_resume_or_launch_a_pinned_music_app),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        TouchPillButton(label = stringResource(R.string.ui_resume), primary = true, onClick = onResumeHeadless)
    }
}

@Composable
private fun MediaVolumeRow(
    fraction: Float,
    isMuted: Boolean,
    isRemote: Boolean,
    onSetVolume: (Float) -> Unit,
    onToggleMute: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        TouchCircleIconButton(
            icon =
                if (isMuted) {
                    Icons.AutoMirrored.Rounded.VolumeOff
                } else if (isRemote) {
                    Icons.Rounded.Cast
                } else {
                    Icons.AutoMirrored.Rounded.VolumeUp
                },
            description = stringResource(if (isMuted) R.string.ui_unmute else R.string.ui_mute),
            highlighted = false,
            onClick = onToggleMute,
        )
        Box(modifier = Modifier.weight(1f)) {
            TouchDragProgressBar(fraction = if (isMuted) 0f else fraction, enabled = true, onFractionChange = onSetVolume)
        }
        Text(
            text = if (isRemote) stringResource(R.string.ui_cast) else "${(fraction * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinnedMediaAppsSection(
    pinnedApps: List<PinnedMediaApp>,
    installedApps: List<InstalledAppItem>,
    customizingPins: Boolean,
    onToggleCustomize: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onPinApp: (String) -> Unit,
    onUnpinApp: (String) -> Unit,
) {
    val pinnedSet = remember(pinnedApps) { pinnedApps.map { it.packageName }.toSet() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.ui_pinned_music_apps),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            TouchPillButton(
                label = stringResource(if (customizingPins) R.string.ui_done else R.string.ui_customize_pins),
                primary = customizingPins,
                onClick = onToggleCustomize,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pinnedApps.forEach { app ->
                TouchPillButton(
                    label = if (customizingPins) "${app.label} ✕" else app.label,
                    primary = false,
                    onClick = { if (customizingPins) onUnpinApp(app.packageName) else onLaunchApp(app.packageName) },
                )
            }
            if (customizingPins) {
                installedApps
                    .filter { it.packageName !in pinnedSet && !it.isHidden }
                    .take(12)
                    .forEach { app ->
                        TouchPillButton(label = "+ ${app.label}", primary = false, onClick = { onPinApp(app.packageName) })
                    }
            }
        }
    }
}

@Composable
internal fun TouchDragProgressBar(
    fraction: Float,
    enabled: Boolean,
    onFractionChange: (Float) -> Unit,
) {
    var widthPx by remember { mutableStateOf(1f) }
    val currentOnFractionChange by rememberUpdatedState(onFractionChange)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .focusProperties { canFocus = false }
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
                .pointerInput(enabled, widthPx) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset -> currentOnFractionChange((offset.x / widthPx).coerceIn(0f, 1f)) }
                }.pointerInput(enabled, widthPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        currentOnFractionChange((change.position.x / widthPx).coerceIn(0f, 1f))
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
internal fun TouchCircleIconButton(
    icon: ImageVector,
    description: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .size(if (highlighted) 42.dp else 36.dp)
                .clip(CircleShape)
                .background(if (highlighted) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f))
                .focusProperties { canFocus = false }
                .pointerInput(onClick) { detectTapGestures { onClick() } },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(if (highlighted) 22.dp else 18.dp),
        )
    }
}

@Composable
private fun TouchPillButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (primary) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.10f),
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .focusProperties { canFocus = false }
                .pointerInput(label, onClick) { detectTapGestures { onClick() } },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

private fun formatMediaTime(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
}
