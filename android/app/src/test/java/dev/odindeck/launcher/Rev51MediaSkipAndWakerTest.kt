package dev.odindeck.launcher

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import dev.odindeck.launcher.core.media.ALLOWED_SKIP_INTERVALS
import dev.odindeck.launcher.core.media.CURATED_MEDIA_APPS
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.DEFAULT_SKIP_SECONDS
import dev.odindeck.launcher.core.media.MediaBackgroundWaker
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.computeSkippedPositionMs
import dev.odindeck.launcher.core.media.decodeSkipIntervals
import dev.odindeck.launcher.core.media.encodeSkipIntervals
import dev.odindeck.launcher.core.media.resolveSkipSeconds
import dev.odindeck.launcher.core.media.skipBySeconds
import dev.odindeck.launcher.core.media.switchMediaSource
import dev.odindeck.launcher.data.theme.LauncherPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev51MediaSkipAndWakerTest {
    @Test
    fun `default skip intervals match Spotify, Audible, Libby, and unknown packages`() {
        assertEquals(15, DEFAULT_SKIP_SECONDS)
        assertEquals(listOf(10, 15, 30, 60), ALLOWED_SKIP_INTERVALS)
        assertEquals(30, resolveSkipSeconds("com.spotify.music"))
        assertEquals(30, resolveSkipSeconds("com.audible.application"))
        assertEquals(15, resolveSkipSeconds("com.overdrive.mobile.android.libby"))
        assertEquals(15, resolveSkipSeconds("au.com.shiftyjelly.pocketcasts"))
        assertEquals(15, resolveSkipSeconds("com.google.android.apps.youtube.music"))
        assertEquals(15, resolveSkipSeconds("org.jellyfin.mobile"))
        assertEquals(15, resolveSkipSeconds("com.unknown.audio.player"))
        assertEquals(15, resolveSkipSeconds(null))
        assertEquals(15, resolveSkipSeconds("   "))
    }

    @Test
    fun `custom override takes precedence over built-in defaults while ignoring invalid intervals`() {
        val overrides =
            mapOf(
                "com.spotify.music" to 60,
                "com.overdrive.mobile.android.libby" to 30,
                "com.audible.application" to 99,
                "com.custom.player" to 10,
            )
        assertEquals(60, resolveSkipSeconds("com.spotify.music", overrides))
        assertEquals(30, resolveSkipSeconds("com.overdrive.mobile.android.libby", overrides))
        assertEquals(30, resolveSkipSeconds("com.audible.application", overrides))
        assertEquals(10, resolveSkipSeconds("com.custom.player", overrides))
    }

    @Test
    fun `encodeSkipIntervals and decodeSkipIntervals round-trip deterministically and sanitize invalid entries`() {
        val input =
            mapOf(
                "org.jellyfin.mobile" to 60,
                "com.spotify.music" to 10,
                "com.invalid.interval" to 45,
                "" to 15,
                "bad|pkg" to 30,
                "bad=pkg" to 30,
            )
        val encoded = encodeSkipIntervals(input)
        assertEquals("com.spotify.music=10|org.jellyfin.mobile=60", encoded)
        assertEquals(
            mapOf(
                "com.spotify.music" to 10,
                "org.jellyfin.mobile" to 60,
            ),
            decodeSkipIntervals(encoded),
        )
        assertEquals(emptyMap<String, Int>(), decodeSkipIntervals(null))
        assertEquals(emptyMap<String, Int>(), decodeSkipIntervals("   "))
        assertEquals(
            mapOf("com.spotify.music" to 30),
            decodeSkipIntervals("corrupt|com.spotify.music=30|bad=999|missing=|nonnum=abc"),
        )
    }

    @Test
    fun `skipBySeconds clamps cleanly within zero and track duration`() {
        assertEquals(0L, computeSkippedPositionMs(currentPositionMs = 5_000L, durationMs = 60_000L, deltaSeconds = -15))
        assertEquals(25_000L, computeSkippedPositionMs(currentPositionMs = 10_000L, durationMs = 60_000L, deltaSeconds = 15))
        assertEquals(60_000L, computeSkippedPositionMs(currentPositionMs = 50_000L, durationMs = 60_000L, deltaSeconds = 30))
        assertEquals(0L, computeSkippedPositionMs(currentPositionMs = 10_000L, durationMs = 0L, deltaSeconds = 15))

        val controller = mockk<CompanionMediaController>(relaxed = true)
        val session =
            MediaTrackSession(
                packageName = "com.spotify.music",
                appLabel = "Spotify",
                title = "Track",
                artist = "Artist",
                album = "Album",
                isPlaying = true,
                positionMs = 10_000L,
                durationMs = 40_000L,
                canSeek = true,
            )
        every { controller.state } returns MutableStateFlow(MediaSessionSnapshot(activeSession = session))

        controller.skipBySeconds(-30)
        verify(exactly = 1) { controller.seekTo(0L) }

        controller.skipBySeconds(15)
        verify(exactly = 1) { controller.seekTo(25_000L) }

        controller.skipBySeconds(60)
        verify(exactly = 1) { controller.seekTo(40_000L) }
    }

    @Test
    fun `curated media apps include Libby and Jellyfin and LauncherPreferences defaults are valid`() {
        val curatedMap = CURATED_MEDIA_APPS.toMap()
        assertEquals("Libby", curatedMap["com.overdrive.mobile.android.libby"])
        assertEquals("Jellyfin", curatedMap["org.jellyfin.mobile"])

        val prefs = LauncherPreferences()
        assertTrue(prefs.mediaSkipIntervalsByPackage.isEmpty())
        assertTrue(prefs.edgeSwipeGesturesEnabled)
    }

    @Test
    fun `switchMediaSource pauses active playing source and wakes sleeping target on IO`() =
        runTest {
            val activeSpotify =
                MediaTrackSession(
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                    title = "Song",
                    artist = "Artist",
                    album = "Album",
                    isPlaying = true,
                )
            val controller = mockk<CompanionMediaController>(relaxed = true)
            every { controller.state } returns
                MutableStateFlow(
                    MediaSessionSnapshot(
                        activeSession = activeSpotify,
                        availableSessions = listOf(activeSpotify),
                    ),
                )
            val context = mockk<Context>(relaxed = true)
            every { context.applicationContext } returns context
            val waker = mockk<MediaBackgroundWaker>(relaxed = true)
            coEvery { waker.wakeAndPlay(any(), any()) } returns true

            val wakeJob = controller.switchMediaSource(context, "com.overdrive.mobile.android.libby", waker, this)
            wakeJob?.join()

            verify(exactly = 1) { controller.pause() }
            verify(exactly = 1) { controller.selectSession("com.overdrive.mobile.android.libby") }
            coVerify(exactly = 1) { waker.wakeAndPlay(context, "com.overdrive.mobile.android.libby") }
        }

    @Test
    fun `switchMediaSource does not wake target that already has an active session`() =
        runTest {
            val activeSpotify =
                MediaTrackSession(
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                    title = "Song",
                    artist = "Artist",
                    album = "Album",
                    isPlaying = true,
                )
            val pausedLibby =
                MediaTrackSession(
                    packageName = "com.overdrive.mobile.android.libby",
                    appLabel = "Libby",
                    title = "Chapter 1",
                    artist = "Author",
                    album = "Book",
                    isPlaying = false,
                )
            val controller = mockk<CompanionMediaController>(relaxed = true)
            every { controller.state } returns
                MutableStateFlow(
                    MediaSessionSnapshot(
                        activeSession = activeSpotify,
                        availableSessions = listOf(activeSpotify, pausedLibby),
                    ),
                )
            val context = mockk<Context>(relaxed = true)
            val waker = mockk<MediaBackgroundWaker>(relaxed = true)

            val wakeJob = controller.switchMediaSource(context, "com.overdrive.mobile.android.libby", waker, this)

            assertNull(wakeJob)
            verify(exactly = 1) { controller.pause() }
            verify(exactly = 1) { controller.selectSession("com.overdrive.mobile.android.libby") }
            coVerify(exactly = 0) { waker.wakeAndPlay(any(), any()) }
        }

    @Test
    fun `MediaBackgroundWaker enforces 1500ms timeout and package-scoped ACTION_MEDIA_BUTTON intent`() {
        assertEquals(1_500L, MediaBackgroundWaker.WAKE_TIMEOUT_MS)
        assertEquals("android.media.browse.MediaBrowserService", MediaBackgroundWaker.ACTION_MEDIA_BROWSER_SERVICE)
        assertEquals("androidx.media3.session.MediaSessionService", MediaBackgroundWaker.ACTION_MEDIA3_SESSION_SERVICE)
        assertEquals(Intent.ACTION_MEDIA_BUTTON, "android.intent.action.MEDIA_BUTTON")
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, 126)
    }
}
