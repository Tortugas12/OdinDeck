package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev49PlayerLogicTest {
    private fun directPlayPlan(fallbackUrl: String? = "https://jf.local/Videos/m1/master.m3u8?api_key=tok") =
        JellyfinPlaybackPlan(
            itemId = "m1",
            mediaSourceId = "src-1",
            playSessionId = "sess-1",
            streamUrl = "https://jf.local/Videos/m1/stream?static=true&api_key=tok",
            isDirectPlay = true,
            isHls = false,
            resumePositionMs = 15_000L,
            hlsFallbackUrl = fallbackUrl,
        )

    private fun episode(
        id: String,
        season: Int,
        ep: Int,
    ) = JellyfinMediaItem(
        id = id,
        title = "S${season}E$ep",
        type = JellyfinMediaType.EPISODE,
        seriesId = "series-1",
        seriesName = "Andor",
        seasonNumber = season,
        episodeNumber = ep,
    )

    @Test
    fun `shouldFallbackToHls returns true only for direct play with fallback url and first failure`() {
        val plan = directPlayPlan()
        assertTrue(JellyfinPlayerLogic.shouldFallbackToHls(plan, hasAlreadyFallenBack = false))
        assertFalse(JellyfinPlayerLogic.shouldFallbackToHls(plan, hasAlreadyFallenBack = true))
        assertFalse(JellyfinPlayerLogic.shouldFallbackToHls(directPlayPlan(fallbackUrl = null), hasAlreadyFallenBack = false))
        assertFalse(JellyfinPlayerLogic.shouldFallbackToHls(directPlayPlan(fallbackUrl = "   "), hasAlreadyFallenBack = false))
        assertFalse(JellyfinPlayerLogic.shouldFallbackToHls(plan.copy(isDirectPlay = false, isHls = true), hasAlreadyFallenBack = false))
    }

    @Test
    fun `buildHlsFallbackPlan switches stream url and prevents second fallback`() {
        val initial = directPlayPlan()
        val fallback = JellyfinPlayerLogic.buildHlsFallbackPlan(initial, resumePositionMs = 42_500L)
        assertNotNull(fallback)
        assertEquals("https://jf.local/Videos/m1/master.m3u8?api_key=tok", fallback!!.streamUrl)
        assertFalse(fallback.isDirectPlay)
        assertTrue(fallback.isHls)
        assertEquals(42_500L, fallback.resumePositionMs)
        assertNull(fallback.hlsFallbackUrl)
        assertFalse(JellyfinPlayerLogic.shouldFallbackToHls(fallback, hasAlreadyFallenBack = false))
        assertNull(JellyfinPlayerLogic.buildHlsFallbackPlan(fallback, resumePositionMs = 42_500L))
    }

    @Test
    fun `clampSeekPosition clamps backward seek to zero and forward seek to duration`() {
        assertEquals(0L, JellyfinPlayerLogic.clampSeekPosition(5_000L, JellyfinPlayerLogic.SEEK_BACKWARD_MS, 120_000L))
        assertEquals(20_000L, JellyfinPlayerLogic.clampSeekPosition(30_000L, JellyfinPlayerLogic.SEEK_BACKWARD_MS, 120_000L))
        assertEquals(120_000L, JellyfinPlayerLogic.clampSeekPosition(100_000L, JellyfinPlayerLogic.SEEK_FORWARD_MS, 120_000L))
        assertEquals(60_000L, JellyfinPlayerLogic.clampSeekPosition(30_000L, JellyfinPlayerLogic.SEEK_FORWARD_MS, 120_000L))
        assertEquals(45_000L, JellyfinPlayerLogic.clampSeekPosition(15_000L, JellyfinPlayerLogic.SEEK_FORWARD_MS, durationMs = 0L))
        assertEquals(0L, JellyfinPlayerLogic.clampSeekPosition(5_000L, -10_000L, durationMs = 0L))
    }

    @Test
    fun `ticksToMs and msToTicks convert accurately and clamp negatives`() {
        assertEquals(0L, JellyfinPlayerLogic.ticksToMs(null))
        assertEquals(0L, JellyfinPlayerLogic.ticksToMs(-50_000L))
        assertEquals(125_000L, JellyfinPlayerLogic.ticksToMs(1_250_000_000L))
        assertEquals(1_250_000_000L, JellyfinPlayerLogic.msToTicks(125_000L))
        assertEquals(0L, JellyfinPlayerLogic.msToTicks(-500L))
    }

    @Test
    fun `resolveAdjacentEpisode sorts by season and episode and handles boundaries`() {
        val e1 = episode("e1", 1, 1)
        val e2 = episode("e2", 1, 2)
        val e3 = episode("e3", 2, 1)
        val unsorted = listOf(e3, e1, e2)

        assertNull(JellyfinPlayerLogic.resolveAdjacentEpisode(e1, unsorted, -1))
        assertEquals("e2", JellyfinPlayerLogic.resolveAdjacentEpisode(e1, unsorted, 1)?.id)
        assertEquals("e1", JellyfinPlayerLogic.resolveAdjacentEpisode(e2, unsorted, -1)?.id)
        assertEquals("e3", JellyfinPlayerLogic.resolveAdjacentEpisode(e2, unsorted, 1)?.id)
        assertEquals("e2", JellyfinPlayerLogic.resolveAdjacentEpisode(e3, unsorted, -1)?.id)
        assertNull(JellyfinPlayerLogic.resolveAdjacentEpisode(e3, unsorted, 1))
        assertNull(JellyfinPlayerLogic.resolveAdjacentEpisode(episode("missing", 1, 9), unsorted, 1))
        assertNull(JellyfinPlayerLogic.resolveAdjacentEpisode(null, unsorted, 1))
    }

    @Test
    fun `formatTimeMs renders mm ss under one hour and h mm ss at or above one hour`() {
        assertEquals("00:00", JellyfinPlayerLogic.formatTimeMs(-1_000L))
        assertEquals("00:45", JellyfinPlayerLogic.formatTimeMs(45_000L))
        assertEquals("12:05", JellyfinPlayerLogic.formatTimeMs(725_000L))
        assertEquals("1:02:03", JellyfinPlayerLogic.formatTimeMs(3_723_000L))
    }
}
