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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession

internal fun shouldShowQuickConsoleMediaStrip(snapshot: MediaSessionSnapshot): Boolean =
    snapshot.activeSession != null ||
        snapshot.headlessFallbackApp != null ||
        (snapshot.hasNotificationAccess && snapshot.pinnedApps.isNotEmpty())

@Composable
internal fun QuickConsoleMediaStrip(
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    modifier: Modifier = Modifier,
) {
    val session = snapshot.activeSession
    val fallback = snapshot.headlessFallbackApp
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (session != null) {
            ActiveQuickMediaRow(
                session = session,
                onPrev = { mediaController?.skipToPrevious() },
                onTogglePlay = { mediaController?.togglePlayPause() },
                onNext = { mediaController?.skipToNext() },
            )
        } else {
            IdleQuickMediaRow(
                fallbackLabel = fallback?.label,
                onResume = { mediaController?.playOrResumeHeadless() },
                onLaunchFallback = { fallback?.let { mediaController?.launchPinnedApp(it.packageName) } },
            )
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
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
        ConsoleTonalButton(onClick = onPrev) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(16.dp))
        }
        ConsoleButton(onClick = onTogglePlay) {
            Icon(
                imageVector = if (session.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (session.isPlaying) "Pause" else "Play",
                modifier = Modifier.size(16.dp),
            )
        }
        ConsoleTonalButton(onClick = onNext) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun IdleQuickMediaRow(
    fallbackLabel: String?,
    onResume: () -> Unit,
    onLaunchFallback: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
            text = if (fallbackLabel != null) "No active session" else "Media Idle",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (fallbackLabel != null) {
            ConsoleButton(onClick = onLaunchFallback) {
                Text("Open $fallbackLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            ConsoleTonalButton(onClick = onResume) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", modifier = Modifier.size(16.dp))
                Text("Resume", maxLines = 1)
            }
        }
    }
}
