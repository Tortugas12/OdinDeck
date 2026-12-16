package dev.odindeck.launcher

import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.resolveLiveMediaPositionMs
import org.junit.Assert.assertEquals
import org.junit.Test

class Rev68LiveMediaProgressTest {
    private fun baseSession(
        isPlaying: Boolean = true,
        positionMs: Long = 30_000L,
        durationMs: Long = 180_000L,
        playbackSpeed: Float = 1f,
        positionUpdateTimeElapsedMs: Long = 100_000L,
    ): MediaTrackSession =
        MediaTrackSession(
            packageName = "com.spotify.music",
            appLabel = "Spotify",
            title = "Track",
            artist = "Artist",
            album = "Album",
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            canSeek = durationMs > 0L,
            playbackSpeed = playbackSpeed,
            positionUpdateTimeElapsedMs = positionUpdateTimeElapsedMs,
        )

    @Test
    fun `resolveLiveMediaPositionMs returns 0 for null session`() {
        assertEquals(0L, resolveLiveMediaPositionMs(session = null, nowElapsedMs = 500_000L))
    }

    @Test
    fun `resolveLiveMediaPositionMs returns frozen positionMs when paused`() {
        val paused = baseSession(isPlaying = false, positionMs = 45_000L, positionUpdateTimeElapsedMs = 100_000L)
        assertEquals(45_000L, resolveLiveMediaPositionMs(paused, nowElapsedMs = 120_000L))
    }

    @Test
    fun `resolveLiveMediaPositionMs extrapolates linearly at 1_0x and 1_5x playback speed`() {
        val normal = baseSession(isPlaying = true, positionMs = 30_000L, playbackSpeed = 1.0f, positionUpdateTimeElapsedMs = 100_000L)
        assertEquals(40_000L, resolveLiveMediaPositionMs(normal, nowElapsedMs = 110_000L))

        val fast = baseSession(isPlaying = true, positionMs = 30_000L, playbackSpeed = 1.5f, positionUpdateTimeElapsedMs = 100_000L)
        assertEquals(45_000L, resolveLiveMediaPositionMs(fast, nowElapsedMs = 110_000L))
    }

    @Test
    fun `resolveLiveMediaPositionMs clamps to durationMs and supports live streams with 0 duration`() {
        val finite = baseSession(isPlaying = true, positionMs = 175_000L, durationMs = 180_000L, positionUpdateTimeElapsedMs = 100_000L)
        assertEquals(180_000L, resolveLiveMediaPositionMs(finite, nowElapsedMs = 120_000L))

        val liveStream = baseSession(isPlaying = true, positionMs = 12_000L, durationMs = 0L, positionUpdateTimeElapsedMs = 100_000L)
        assertEquals(22_000L, resolveLiveMediaPositionMs(liveStream, nowElapsedMs = 110_000L))
    }

    @Test
    fun `resolveLiveMediaPositionMs handles zero update timestamp and clock skew without negative jumps`() {
        val noTimestamp = baseSession(isPlaying = true, positionMs = 25_000L, positionUpdateTimeElapsedMs = 0L)
        assertEquals(25_000L, resolveLiveMediaPositionMs(noTimestamp, nowElapsedMs = 150_000L))

        val skewed = baseSession(isPlaying = true, positionMs = 25_000L, positionUpdateTimeElapsedMs = 200_000L)
        assertEquals(25_000L, resolveLiveMediaPositionMs(skewed, nowElapsedMs = 150_000L))
    }
}
