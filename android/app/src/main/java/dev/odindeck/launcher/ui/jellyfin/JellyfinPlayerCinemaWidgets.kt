@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.jellyfin

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegment
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegmentType
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(UnstableApi::class)
enum class PlayerAspectMode(
    val label: String,
    val resizeMode: Int,
) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    ;

    fun next(): PlayerAspectMode =
        when (this) {
            FIT -> FILL
            FILL -> ZOOM
            ZOOM -> FIT
        }
}

object JellyfinCinemaLogic {
    val SPEED_PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    const val UP_NEXT_COUNTDOWN_SECONDS = 10
    const val SEGMENT_END_GUARD_MS = 500L
    const val FALLBACK_CREDITS_WINDOW_MS = 15_000L
    const val MIN_DURATION_FOR_FALLBACK_CREDITS_MS = 60_000L

    fun nextPlaybackSpeed(current: Float): Float {
        val idx = SPEED_PRESETS.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        return if (idx < 0) 1.0f else SPEED_PRESETS[(idx + 1) % SPEED_PRESETS.size]
    }

    fun formatPlaybackSpeed(speed: Float): String {
        val rounded = (speed * 100f).toInt()
        return if (rounded % 100 == 0) {
            "${rounded / 100}x"
        } else if (rounded % 10 == 0) {
            String.format(Locale.US, "%.1fx", speed)
        } else {
            String.format(Locale.US, "%.2fx", speed)
        }
    }

    fun findActiveSkippableSegment(
        segments: List<JellyfinMediaSegment>,
        positionMs: Long,
    ): JellyfinMediaSegment? {
        if (segments.isEmpty() || positionMs < 0L) return null
        return segments.firstOrNull { seg ->
            seg.type.isSkippable &&
                positionMs >= seg.startMs &&
                positionMs < (seg.endMs - SEGMENT_END_GUARD_MS).coerceAtLeast(seg.startMs)
        }
    }

    fun shouldShowUpNext(
        isPlaybackEnded: Boolean,
        hasNextEpisode: Boolean,
        positionMs: Long,
        durationMs: Long,
        segments: List<JellyfinMediaSegment>,
        dismissedItemId: String?,
        currentItemId: String?,
    ): Boolean {
        if (!hasNextEpisode) return false
        if (currentItemId != null && currentItemId == dismissedItemId) return false
        if (isPlaybackEnded) return true
        val outro = segments.firstOrNull { it.type == JellyfinMediaSegmentType.OUTRO }
        if (outro != null && positionMs >= outro.startMs) return true
        val nearEnd =
            durationMs >= MIN_DURATION_FOR_FALLBACK_CREDITS_MS &&
                positionMs >= (durationMs - FALLBACK_CREDITS_WINDOW_MS)
        return nearEnd
    }
}

@Composable
fun SkipSegmentPill(
    segment: JellyfinMediaSegment,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
        modifier = modifier,
    ) {
        ConsoleButton(
            onClick = onSkip,
            modifier = Modifier.padding(4.dp),
        ) {
            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(segment.type.skipButtonLabel, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun UpNextOverlayCard(
    nextEpisode: JellyfinMediaItem,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    countdownSeconds: Int = JellyfinCinemaLogic.UP_NEXT_COUNTDOWN_SECONDS,
) {
    var remaining by remember(nextEpisode.id) { mutableIntStateOf(countdownSeconds.coerceAtLeast(1)) }
    val playNowFocus = remember(nextEpisode.id) { FocusRequester() }
    RequestInitialFocus(focusRequester = playNowFocus, key = "up_next_${nextEpisode.id}")

    LaunchedEffect(nextEpisode.id) {
        while (remaining > 0) {
            delay(1_000L)
            remaining -= 1
        }
        onPlayNow()
    }

    val epCode =
        if (nextEpisode.seasonNumber != null && nextEpisode.episodeNumber != null) {
            String.format(Locale.US, "S%02dE%02d", nextEpisode.seasonNumber, nextEpisode.episodeNumber)
        } else {
            null
        }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        modifier = modifier.widthIn(min = 280.dp, max = 380.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_up_next_in_s, remaining),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!epCode.isNullOrBlank()) {
                    Text(
                        text = listOfNotNull(nextEpisode.seriesName, epCode).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = nextEpisode.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConsoleButton(onClick = onPlayNow, focusRequester = playNowFocus) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.ui_play_now))
                }
                ConsoleOutlinedButton(onClick = onCancel) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        }
    }
}
