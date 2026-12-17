package dev.odindeck.launcher.core.media

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.BuildConfig
import kotlin.math.roundToInt

private const val MAX_ARTWORK_DIM_PX = 256

@Immutable
data class PinnedMediaApp(
    val packageName: String,
    val label: String,
    val isInstalled: Boolean = true,
)

@Immutable
data class MediaTrackSession(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkBitmap: Bitmap? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val canSeek: Boolean = false,
    val isRemotePlayback: Boolean = false,
    val playbackSpeed: Float = 1f,
    val positionUpdateTimeElapsedMs: Long = 0L,
)

@Immutable
data class MediaSessionSnapshot(
    val hasNotificationAccess: Boolean = false,
    val activeSession: MediaTrackSession? = null,
    val availableSessions: List<MediaTrackSession> = emptyList(),
    val volumeFraction: Float = 0f,
    val isMuted: Boolean = false,
    val isRemoteVolume: Boolean = false,
    val headlessFallbackApp: PinnedMediaApp? = null,
    val pinnedApps: List<PinnedMediaApp> = emptyList(),
)

data class MediaControllerCandidate(
    val packageName: String,
    val isPlaying: Boolean,
)

enum class VolumeRoute {
    LOCAL_STREAM_MUSIC,
    REMOTE_MEDIA_CONTROLLER,
}

const val MEDIA_PROGRESS_TICK_MS = 500L

fun resolveLiveMediaPositionMs(
    session: MediaTrackSession?,
    nowElapsedMs: Long,
): Long {
    if (session == null) return 0L
    val maxPos = session.durationMs.coerceAtLeast(0L)
    val basePos = session.positionMs.coerceAtLeast(0L)
    if (!session.isPlaying || session.positionUpdateTimeElapsedMs <= 0L) {
        return if (maxPos > 0L) basePos.coerceIn(0L, maxPos) else basePos
    }
    val elapsedMs = (nowElapsedMs - session.positionUpdateTimeElapsedMs).coerceAtLeast(0L)
    val speed = session.playbackSpeed.takeIf { it > 0f } ?: 1f
    val computed = basePos + (elapsedMs * speed).toLong()
    return if (maxPos > 0L) computed.coerceIn(0L, maxPos) else computed
}

fun selectActiveMediaSessions(
    candidates: List<MediaControllerCandidate>,
    excludedEmulatorPackage: String?,
    preferredPackageName: String? = null,
    selfPackageName: String = BuildConfig.APPLICATION_ID,
): Pair<MediaControllerCandidate?, List<MediaControllerCandidate>> {
    val filtered =
        candidates
            .filter { candidate ->
                candidate.packageName.isNotBlank() &&
                    candidate.packageName != selfPackageName &&
                    (excludedEmulatorPackage.isNullOrBlank() || candidate.packageName != excludedEmulatorPackage)
            }.groupBy { it.packageName }
            .map { (_, group) -> group.firstOrNull { it.isPlaying } ?: group.first() }
            .sortedByDescending { it.isPlaying }
    val active =
        preferredPackageName?.let { preferred ->
            filtered.firstOrNull { it.packageName == preferred }
        } ?: filtered.firstOrNull()
    return active to filtered
}

fun resolveVolumeRoute(isRemotePlayback: Boolean): VolumeRoute =
    if (isRemotePlayback) VolumeRoute.REMOTE_MEDIA_CONTROLLER else VolumeRoute.LOCAL_STREAM_MUSIC

fun computeVolumeStep(
    fraction: Float,
    maxVolume: Int,
): Int {
    if (maxVolume <= 0) return 0
    return (fraction.coerceIn(0f, 1f) * maxVolume).roundToInt().coerceIn(0, maxVolume)
}

fun downscaleMediaArtwork(
    bitmap: Bitmap?,
    maxDimPx: Int = MAX_ARTWORK_DIM_PX,
): Bitmap? {
    bitmap ?: return null
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    if (width <= maxDimPx && height <= maxDimPx) return bitmap
    val scale = maxDimPx.toFloat() / maxOf(width, height).toFloat()
    val targetW = (width * scale).roundToInt().coerceAtLeast(1)
    val targetH = (height * scale).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
}
