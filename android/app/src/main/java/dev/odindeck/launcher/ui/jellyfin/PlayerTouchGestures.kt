package dev.odindeck.launcher.ui.jellyfin

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal const val PLAYER_EDGE_EXCLUSION_DP = 40f
internal const val PLAYER_DOUBLE_TAP_SEEK_MS = 10_000L
internal const val PLAYER_SWIPE_SENSITIVITY_FACTOR = 1.25f
internal const val PLAYER_GESTURE_PILL_TIMEOUT_MS = 1_100L

enum class PlayerDoubleTapZone {
    LEFT_SEEK,
    CENTER_TOGGLE,
    RIGHT_SEEK,
}

enum class PlayerVerticalSwipeZone {
    BRIGHTNESS,
    VOLUME,
}

internal fun classifyPlayerDoubleTapZone(
    tapX: Float,
    widthPx: Float,
    edgeExclusionPx: Float = 0f,
): PlayerDoubleTapZone? {
    if (widthPx <= 0f) return null
    if (edgeExclusionPx > 0f && (tapX < edgeExclusionPx || tapX > widthPx - edgeExclusionPx)) {
        return null
    }
    val fraction = tapX / widthPx
    return when {
        fraction < 0.35f -> PlayerDoubleTapZone.LEFT_SEEK
        fraction > 0.65f -> PlayerDoubleTapZone.RIGHT_SEEK
        else -> PlayerDoubleTapZone.CENTER_TOGGLE
    }
}

/**
 * Classifies whether a vertical drag started inside the safe center-left (brightness)
 * or center-right (volume) zone, strictly excluding Android system edge insets.
 */
internal fun classifyPlayerVerticalSwipeZone(
    startX: Float,
    startY: Float,
    widthPx: Float,
    heightPx: Float,
    edgeExclusionPx: Float,
): PlayerVerticalSwipeZone? {
    if (widthPx <= 0f || heightPx <= 0f) return null
    val safeMargin = edgeExclusionPx.coerceAtLeast(0f)
    val inHorizontalEdges = startX < safeMargin || startX > widthPx - safeMargin
    val inVerticalEdges = startY < safeMargin || startY > heightPx - safeMargin
    if (inHorizontalEdges || inVerticalEdges) return null
    return if (startX < widthPx / 2f) {
        PlayerVerticalSwipeZone.BRIGHTNESS
    } else {
        PlayerVerticalSwipeZone.VOLUME
    }
}

internal fun computeAdjustedNormalizedLevel(
    startLevel: Float,
    dragDeltaY: Float,
    heightPx: Float,
): Float {
    if (heightPx <= 0f) return startLevel.coerceIn(0f, 1f)
    val deltaFraction = (-dragDeltaY / heightPx) * PLAYER_SWIPE_SENSITIVITY_FACTOR
    return (startLevel + deltaFraction).coerceIn(0f, 1f)
}

internal fun formatGesturePercentLabel(
    zone: PlayerVerticalSwipeZone,
    level: Float,
): String {
    val pct = (level.coerceIn(0f, 1f) * 100f).roundToInt()
    val prefix =
        when (zone) {
            PlayerVerticalSwipeZone.BRIGHTNESS -> "Brightness"
            PlayerVerticalSwipeZone.VOLUME -> "Volume"
        }
    return "$prefix $pct%"
}

internal fun readCurrentBrightnessLevel(activity: Activity?): Float {
    val attr = activity?.window?.attributes?.screenBrightness ?: -1f
    if (attr in 0f..1f) return attr
    val resolver = activity?.contentResolver ?: return 0.5f
    val systemLevel = runCatching { Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
    return systemLevel?.let { (it / 255f).coerceIn(0.01f, 1f) } ?: 0.5f
}

internal fun applyBrightnessLevel(
    activity: Activity?,
    level: Float,
) {
    val window = activity?.window ?: return
    val clamped = level.coerceIn(0.01f, 1f)
    val params = window.attributes
    params.screenBrightness = clamped
    window.attributes = params
}

internal fun readCurrentVolumeLevel(context: Context): Float {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.5f
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
}

internal fun applyVolumeLevel(
    context: Context,
    level: Float,
) {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val target = (level.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
    audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
}

@Composable
internal fun PlayerGestureIndicatorPill(
    zone: PlayerVerticalSwipeZone?,
    level: Float,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = zone != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val activeZone = zone ?: return@AnimatedVisibility
        val icon =
            when (activeZone) {
                PlayerVerticalSwipeZone.BRIGHTNESS -> Icons.Rounded.BrightnessHigh
                PlayerVerticalSwipeZone.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
            }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = activeZone.name,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
                LinearProgressIndicator(
                    progress = { level.coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier.width(120.dp).height(6.dp),
                )
                Text(
                    text = formatGesturePercentLabel(activeZone, level),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}
