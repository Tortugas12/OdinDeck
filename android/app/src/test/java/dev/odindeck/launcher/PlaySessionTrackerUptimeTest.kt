package dev.odindeck.launcher

import android.content.Context
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlaySessionDao
import dev.odindeck.launcher.data.db.PlaySessionEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.session.ActivePlaySession
import dev.odindeck.launcher.data.session.PlaySessionTracker
import dev.odindeck.launcher.ui.stats.aggregateDailyActivity
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

class PlaySessionTrackerUptimeTest {
    @Test
    fun `computeActiveSessionSeconds excludes sleep time when uptime delta is shorter than wall delta`() {
        val startWall = 1_000_000L
        val endWall = startWall + (8L * 3600L * 1000L) // 8 hours overnight wall clock
        val startUptime = 50_000L
        val endUptime = startUptime + (25L * 60L * 1000L) // 25 minutes actual awake playtime

        val activeSeconds =
            PlaySessionTracker.computeActiveSessionSeconds(
                startedAtMs = startWall,
                endedAtMs = endWall,
                startedUptimeMs = startUptime,
                endedUptimeMs = endUptime,
            )
        assertEquals(25L * 60L, activeSeconds)
    }

    @Test
    fun `computeActiveSessionSeconds falls back to wall clock when uptime resets across reboot`() {
        val startWall = 1_000_000L
        val endWall = startWall + (10L * 60L * 1000L)
        val activeSeconds =
            PlaySessionTracker.computeActiveSessionSeconds(
                startedAtMs = startWall,
                endedAtMs = endWall,
                startedUptimeMs = 500_000L,
                endedUptimeMs = 10_000L,
            )
        assertEquals(10L * 60L, activeSeconds)
    }

    @Test
    fun `finalizeSession persists PlaySessionEntity to PlaySessionDao`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)
            val saveSyncDao = mockk<SaveSyncDao>(relaxed = true)
            val saveSyncEngine = mockk<SaveSyncEngine>(relaxed = true)
            val playSessionDao = mockk<PlaySessionDao>(relaxed = true)

            val tracker = PlaySessionTracker(context, gameDao, saveSyncDao, saveSyncEngine, playSessionDao)
            val active =
                ActivePlaySession(
                    gameId = "local_snes_smw",
                    remoteId = "smw",
                    title = "Super Mario World",
                    platformSlug = "snes",
                    sourceType = SourceType.LOCAL,
                    startedAtMs = 1_700_000_000_000L,
                    startedUptimeMs = 10_000L,
                )

            val completed =
                tracker.finalizeSession(
                    active = active,
                    nowMs = 1_700_000_000_000L + 600_000L,
                    allowRoot = false,
                    allowShizuku = false,
                    isRaHardcoreActive = false,
                    nowUptimeMs = 10_000L + 120_000L,
                )

            assertEquals(120L, completed?.elapsedSeconds)
            coVerify(exactly = 1) {
                playSessionDao.insert(
                    match { it.gameId == "local_snes_smw" && it.activeDurationMs == 120_000L },
                )
            }
        }

    @Test
    fun `aggregateDailyActivity buckets sessions into 7 daily slots`() {
        val nowMs = 1_700_000_000_000L
        val sessions =
            listOf(
                PlaySessionEntity("s1", "g1", nowMs - 3600_000L, nowMs, 1800_000L, "LOCAL"),
                PlaySessionEntity("s2", "g1", nowMs - 86_400_000L, nowMs - 85_000_000L, 900_000L, "LOCAL"),
            )
        val buckets = aggregateDailyActivity(sessions, nowMs = nowMs, days = 7, zoneId = ZoneOffset.UTC)
        assertEquals(7, buckets.size)
        assertEquals(1800L, buckets.last().totalSeconds)
        assertEquals(900L, buckets[5].totalSeconds)
    }
}
