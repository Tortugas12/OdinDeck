package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession

internal fun shouldShowQuickConsoleMediaStrip(
    snapshot: MediaSessionSnapshot,
    enabled: Boolean = true,
): Boolean = enabled && (snapshot.activeSession != null || !snapshot.hasNotificationAccess || snapshot.hasNotificationAccess)

@Composable
internal fun QuickConsoleMediaStrip(
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    modifier: Modifier = Modifier,
) {
    val session = snapshot.activeSession
    val fallback = snapshot.headlessFallbackApp ?: snapshot.pinnedApps.firstOrNull()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        when {
            !snapshot.hasNotificationAccess ->
                PermissionQuickMediaRow(
                    onGrantAccess = { mediaController?.openNotificationListenerSettings() },
                    onOpenAppInfo = { mediaController?.openAppDetailsSettings() },
                )
            session != null ->
                ActiveQuickMediaRow(
                    session = session,
                    onPrev = { mediaController?.skipToPrevious() },
                    onTogglePlay = { mediaController?.togglePlayPause() },
                    onNext = { mediaController?.skipToNext() },
                )
            else ->
                IdleQuickMediaRow(
                    pinnedLabel = fallback?.label,
                    onResume = { mediaController?.playOrResumeHeadless() },
                    onLaunchPinned = { fallback?.let { mediaController?.launchPinnedApp(it.packageName) } },
                )
        }
    }
}

@Composable
private fun PermissionQuickMediaRow(
    onGrantAccess: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.ui_audio_controls),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleButton(onClick = onGrantAccess) {
                Text(stringResource(R.string.ui_grant_access), maxLines = 1)
            }
            ConsoleOutlinedButton(onClick = onOpenAppInfo) {
                Text(stringResource(R.string.ui_app_info), maxLines = 1)
            }
        }
    }
}

@Composable
private fun ActiveQuickMediaRow(
    session: MediaTrackSession,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    val bmp = remember(session.artworkBitmap) { session.artworkBitmap?.asImageBitmap() }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session.artist.isNotBlank()) {
                    Text(
                        text = session.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleTonalButton(onClick = onPrev) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.ui_previous), modifier = Modifier.size(16.dp))
            }
            ConsoleButton(onClick = onTogglePlay) {
                Icon(
                    imageVector = if (session.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (session.isPlaying) stringResource(R.string.ui_pause) else stringResource(R.string.ui_play),
                    modifier = Modifier.size(16.dp),
                )
            }
            ConsoleTonalButton(onClick = onNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.ui_next), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun IdleQuickMediaRow(
    pinnedLabel: String?,
    onResume: () -> Unit,
    onLaunchPinned: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(R.string.ui_media_idle),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ConsoleTonalButton(onClick = onResume) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.ui_resume), modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.ui_resume), maxLines = 1)
        }
        if (pinnedLabel != null) {
            ConsoleOutlinedButton(onClick = onLaunchPinned) {
                Text(pinnedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
