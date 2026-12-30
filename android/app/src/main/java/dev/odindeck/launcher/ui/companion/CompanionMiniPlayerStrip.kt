package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession

internal fun shouldShowCompanionMiniPlayer(
    mode: CompanionMode,
    hasActiveSession: Boolean,
    isOnMediaTab: Boolean,
): Boolean =
    (mode == CompanionMode.IN_GAME || mode == CompanionMode.BROWSING) &&
        hasActiveSession &&
        !isOnMediaTab

@Composable
fun CompanionMiniPlayerStrip(
    snapshot: MediaSessionSnapshot,
    mediaController: CompanionMediaController?,
    onOpenFullMedia: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = snapshot.activeSession ?: return
    var collapsed by remember { mutableStateOf(false) }
    if (collapsed) {
        CollapsedMiniPlayerPill(
            session = session,
            onTogglePlay = { mediaController?.togglePlayPause() },
            onExpand = { collapsed = false },
            modifier = modifier,
        )
        return
    }
    ExpandedMiniPlayerBar(
        session = session,
        onOpenFullMedia = onOpenFullMedia,
        onPrev = { mediaController?.skipToPrevious() },
        onTogglePlay = { mediaController?.togglePlayPause() },
        onNext = { mediaController?.skipToNext() },
        onCollapse = { collapsed = true },
        modifier = modifier,
    )
}

@Composable
private fun ExpandedMiniPlayerBar(
    session: MediaTrackSession,
    onOpenFullMedia: () -> Unit,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bmp = remember(session.artworkBitmap) { session.artworkBitmap?.asImageBitmap() }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().focusProperties { canFocus = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .weight(1f)
                        .focusProperties { canFocus = false }
                        .pointerInput(onOpenFullMedia) { detectTapGestures { onOpenFullMedia() } },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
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
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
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
            TouchCircleIconButton(Icons.Rounded.SkipPrevious, stringResource(R.string.ui_previous), highlighted = false, onClick = onPrev)
            TouchCircleIconButton(
                icon = if (session.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                description = stringResource(if (session.isPlaying) R.string.ui_pause else R.string.ui_play),
                highlighted = true,
                onClick = onTogglePlay,
            )
            TouchCircleIconButton(Icons.Rounded.SkipNext, stringResource(R.string.ui_next), highlighted = false, onClick = onNext)
            TouchCircleIconButton(
                Icons.Rounded.KeyboardArrowDown,
                stringResource(R.string.ui_collapse_2),
                highlighted = false,
                onClick = onCollapse,
            )
        }
    }
}

@Composable
private fun CollapsedMiniPlayerPill(
    session: MediaTrackSession,
    onTogglePlay: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = modifier.focusProperties { canFocus = false },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(
                text = session.title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pointerInput(onExpand) { detectTapGestures { onExpand() } },
            )
            TouchCircleIconButton(
                icon = if (session.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                description = stringResource(if (session.isPlaying) R.string.ui_pause else R.string.ui_play),
                highlighted = true,
                onClick = onTogglePlay,
            )
            TouchCircleIconButton(
                Icons.Rounded.KeyboardArrowUp,
                stringResource(R.string.ui_expand_2),
                highlighted = false,
                onClick = onExpand,
            )
        }
    }
}
