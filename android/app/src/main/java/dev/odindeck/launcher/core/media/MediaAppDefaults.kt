package dev.odindeck.launcher.core.media

import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val CURATED_MEDIA_APPS: List<Pair<String, String>> =
    listOf(
        "com.spotify.music" to "Spotify",
        "com.google.android.apps.youtube.music" to "YouTube Music",
        "tv.plex.labs.plexamp" to "Plexamp",
        "com.apple.android.music" to "Apple Music",
        "com.aspiro.tidal" to "TIDAL",
        "au.com.shiftyjelly.pocketcasts" to "Pocket Casts",
        "com.audible.application" to "Audible",
        "com.overdrive.mobile.android.libby" to "Libby",
        "org.jellyfin.mobile" to "Jellyfin",
        "com.soundcloud.android" to "SoundCloud",
        "com.amazon.mp3" to "Amazon Music",
        "app.symfonik.music.player" to "Symfonium",
        "in.krosbits.musicolet" to "Musicolet",
        "com.maxmpz.audioplayer" to "Poweramp",
    )

private val CURATED_MEDIA_LABELS: Map<String, String> = CURATED_MEDIA_APPS.toMap()

fun defaultMediaAppLabel(packageName: String): String = CURATED_MEDIA_LABELS[packageName] ?: packageName

fun resolvePinnedMediaPackages(
    storedPackages: List<String>?,
    installedPackages: Set<String>,
): List<String> =
    if (storedPackages == null) {
        CURATED_MEDIA_APPS.map { it.first }.filter { it in installedPackages }
    } else {
        storedPackages.filter { it.isNotBlank() && it in installedPackages }.distinct()
    }

fun resolvePinnedMediaApps(
    storedPackages: List<String>?,
    installedLabels: Map<String, String>,
): List<PinnedMediaApp> =
    resolvePinnedMediaPackages(storedPackages, installedLabels.keys).map { pkg ->
        PinnedMediaApp(
            packageName = pkg,
            label = installedLabels[pkg] ?: defaultMediaAppLabel(pkg),
            isInstalled = true,
        )
    }

internal fun resolveInstalledMediaLabels(
    context: Context,
    storedPackages: List<String>?,
): Map<String, String> {
    val pm = context.packageManager
    val packagesToCheck = (CURATED_MEDIA_APPS.map { it.first } + storedPackages.orEmpty()).distinct()
    return buildMap {
        packagesToCheck.forEach { pkg ->
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@forEach
            val label = pm.getApplicationLabel(appInfo).toString().ifBlank { defaultMediaAppLabel(pkg) }
            put(pkg, label)
        }
    }
}

internal suspend fun extractMediaTrackSession(
    context: Context,
    controller: MediaController,
): MediaTrackSession {
    val pkg = controller.packageName
    val meta = controller.metadata
    val playback = controller.playbackState
    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().ifBlank { "Unknown Track" }
    val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
    val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
    val rawBitmap =
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    val artwork = withContext(Dispatchers.Default) { downscaleMediaArtwork(rawBitmap) }
    val appLabel =
        runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(defaultMediaAppLabel(pkg))
    val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
    val actions = playback?.actions ?: 0L
    return MediaTrackSession(
        packageName = pkg,
        appLabel = appLabel,
        title = title,
        artist = artist,
        album = album,
        artworkBitmap = artwork,
        isPlaying = playback?.state == PlaybackState.STATE_PLAYING,
        positionMs = playback?.position?.coerceAtLeast(0L) ?: 0L,
        durationMs = durationMs,
        canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L && durationMs > 0L,
        isRemotePlayback = controller.playbackInfo.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE,
        playbackSpeed = playback?.playbackSpeed ?: 1f,
        positionUpdateTimeElapsedMs = playback?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime(),
    )
}

internal fun startMediaSettingsActivity(
    context: Context,
    action: String,
    packageUri: Uri? = null,
) {
    val intent =
        Intent(action).apply {
            if (packageUri != null) data = packageUri
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    runCatching { context.startActivity(intent) }
}

internal fun readVolumeSnapshot(
    activeController: MediaController?,
    audioManager: android.media.AudioManager?,
): Triple<Float, Boolean, Boolean> {
    val info = activeController?.playbackInfo
    val isRemote = info?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
    return if (resolveVolumeRoute(isRemote) == VolumeRoute.REMOTE_MEDIA_CONTROLLER && info != null && info.maxVolume > 0) {
        Triple((info.currentVolume.toFloat() / info.maxVolume.toFloat()).coerceIn(0f, 1f), info.currentVolume <= 0, true)
    } else {
        val max = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
        val cur = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
        val fraction = if (max > 0) (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0f
        val muted = audioManager?.isStreamMute(android.media.AudioManager.STREAM_MUSIC) == true || cur <= 0
        Triple(fraction, muted, isRemote)
    }
}
