package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegment
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegmentType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JellyfinAutoNextAndSkipIntroTest {
    @Test
    fun `findActiveSkippableSegment detects intro and outro windows with end guard`() {
        val segments =
            listOf(
                JellyfinMediaSegment("1", JellyfinMediaSegmentType.INTRO, startMs = 30_000L, endMs = 90_000L),
                JellyfinMediaSegment("2", JellyfinMediaSegmentType.OUTRO, startMs = 1_200_000L, endMs = 1_260_000L),
            )

        assertNull(JellyfinCinemaLogic.findActiveSkippableSegment(segments, 10_000L))
        val intro = JellyfinCinemaLogic.findActiveSkippableSegment(segments, 45_000L)
        assertNotNull(intro)
        assertEquals(JellyfinMediaSegmentType.INTRO, intro?.type)
        assertEquals("Skip Intro", intro?.type?.skipButtonLabel)

        // Within 500ms end guard -> no longer shown
        assertNull(JellyfinCinemaLogic.findActiveSkippableSegment(segments, 89_800L))

        val outro = JellyfinCinemaLogic.findActiveSkippableSegment(segments, 1_210_000L)
        assertEquals(JellyfinMediaSegmentType.OUTRO, outro?.type)
        assertEquals("Skip Credits", outro?.type?.skipButtonLabel)
    }

    @Test
    fun `shouldShowUpNext triggers on playback ended or outro and respects dismissal`() {
        val outroSeg = listOf(JellyfinMediaSegment("o1", JellyfinMediaSegmentType.OUTRO, 1_200_000L, 1_260_000L))

        assertTrue(
            JellyfinCinemaLogic.shouldShowUpNext(
                isPlaybackEnded = true,
                hasNextEpisode = true,
                positionMs = 1_260_000L,
                durationMs = 1_260_000L,
                segments = emptyList(),
                dismissedItemId = null,
                currentItemId = "ep1",
            ),
        )
        assertTrue(
            JellyfinCinemaLogic.shouldShowUpNext(
                isPlaybackEnded = false,
                hasNextEpisode = true,
                positionMs = 1_205_000L,
                durationMs = 1_260_000L,
                segments = outroSeg,
                dismissedItemId = null,
                currentItemId = "ep1",
            ),
        )
        assertFalse(
            JellyfinCinemaLogic.shouldShowUpNext(
                isPlaybackEnded = true,
                hasNextEpisode = true,
                positionMs = 1_260_000L,
                durationMs = 1_260_000L,
                segments = outroSeg,
                dismissedItemId = "ep1",
                currentItemId = "ep1",
            ),
        )
        assertFalse(
            JellyfinCinemaLogic.shouldShowUpNext(
                isPlaybackEnded = true,
                hasNextEpisode = false,
                positionMs = 1_260_000L,
                durationMs = 1_260_000L,
                segments = emptyList(),
                dismissedItemId = null,
                currentItemId = "ep1",
            ),
        )
    }

    @Test
    fun `playback speed and aspect ratio cycle cleanly`() {
        assertEquals(1.25f, JellyfinCinemaLogic.nextPlaybackSpeed(1.0f))
        assertEquals(1.5f, JellyfinCinemaLogic.nextPlaybackSpeed(1.25f))
        assertEquals(2.0f, JellyfinCinemaLogic.nextPlaybackSpeed(1.5f))
        assertEquals(0.75f, JellyfinCinemaLogic.nextPlaybackSpeed(2.0f))
        assertEquals(1.0f, JellyfinCinemaLogic.nextPlaybackSpeed(0.75f))

        assertEquals("1x", JellyfinCinemaLogic.formatPlaybackSpeed(1.0f))
        assertEquals("1.25x", JellyfinCinemaLogic.formatPlaybackSpeed(1.25f))
        assertEquals("1.5x", JellyfinCinemaLogic.formatPlaybackSpeed(1.5f))

        assertEquals(PlayerAspectMode.FILL, PlayerAspectMode.FIT.next())
        assertEquals(PlayerAspectMode.ZOOM, PlayerAspectMode.FILL.next())
        assertEquals(PlayerAspectMode.FIT, PlayerAspectMode.ZOOM.next())
    }
}
