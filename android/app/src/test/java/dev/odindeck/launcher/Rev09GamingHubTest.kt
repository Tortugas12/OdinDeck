package dev.odindeck.launcher

import androidx.compose.ui.graphics.Color
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionEvaluator
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.streaming.streamingServiceColors
import dev.odindeck.launcher.ui.systems.SystemIconPack
import dev.odindeck.launcher.ui.systems.resolveBundledIconAssetUri
import dev.odindeck.launcher.ui.theme.parseHexColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev09GamingHubTest {
    private fun samplePlatform(
        slug: String,
        name: String,
    ): PlatformItem =
        PlatformItem(
            id = "p_$slug",
            slug = slug,
            fsSlug = slug,
            name = name,
            abbreviation = slug.uppercase(),
            sourceType = SourceType.ROMM,
            romCount = 1,
            installedCount = 1,
            totalSizeBytes = 0L,
        )

    private fun sampleGame(
        id: String,
        title: String = "Game $id",
        slug: String = "ps2",
        installed: Boolean = true,
        sourceType: SourceType = SourceType.ROMM,
        playtimeSeconds: Long = 0L,
        playCount: Int = 0,
        fileSizeBytes: Long = 0L,
        addedAt: Long = 0L,
        status: CompletionStatus = CompletionStatus.NONE,
        raEarned: Int = 0,
        raTotal: Int = 0,
        isHidden: Boolean = false,
    ): GameItem =
        GameItem(
            id = id,
            remoteId = id,
            platformId = "plat_$slug",
            platformSlug = slug,
            sourceType = sourceType,
            title = title,
            sortTitle = title.lowercase(),
            isInstalled = installed,
            playtimeSeconds = playtimeSeconds,
            playCount = playCount,
            fileSizeBytes = fileSizeBytes,
            addedAt = addedAt,
            completionStatus = status,
            raEarnedCount = raEarned,
            raTotalCount = raTotal,
            isHidden = isHidden,
        )

    @Test
    fun `oled black theme constant, true black color parse, and oled_neon icon pack resolve properly`() {
        assertEquals("odindeck_oled", LauncherPreferences.BUILTIN_OLED_ID)
        assertEquals(Color.Black, parseHexColor("#000000", Color.DarkGray))
        assertTrue("OLED_NEON" in LauncherPreferences.ALLOWED_SYSTEM_ICON_PACKS)
        assertEquals(4, SystemIconPack.entries.size)
        assertEquals(SystemIconPack.OLED_NEON, SystemIconPack.fromId("OLED_NEON"))
        assertEquals(SystemIconPack.OLED_NEON, SystemIconPack.fromId("oled_neon"))
        assertEquals("OLED Pure Neon", SystemIconPack.OLED_NEON.label)
        assertEquals(
            "file:///android_asset/icon_packs/oled_neon/ps2.webp",
            resolveBundledIconAssetUri(SystemIconPack.OLED_NEON, "ps2"),
        )
    }

    @Test
    fun `usbAnywhere defaults to disabled with port 3242 and APPS startup tab is replaced by HOME`() {
        val prefs = LauncherPreferences()
        assertFalse(prefs.usbAnywhereEnabled)
        assertFalse(prefs.usbAnywhereAutoHandoff)
        assertEquals(3242, prefs.usbAnywherePort)
        assertEquals("HOME", LauncherPreferences.DEFAULT_STARTUP_TAB)
    }

    @Test
    fun `completion status cycles cleanly and filters games accurately`() {
        assertEquals(CompletionStatus.PLAYING, CompletionStatus.NONE.next())
        assertEquals(CompletionStatus.NONE, CompletionStatus.DROPPED.next())
        assertEquals(CompletionStatus.COMPLETED_100, CompletionStatus.fromName("completed_100"))
        assertEquals(CompletionStatus.NONE, CompletionStatus.fromName("invalid"))

        val games =
            listOf(
                sampleGame("g1", title = "Metroid Prime", status = CompletionStatus.PLAYING),
                sampleGame("g2", title = "Chrono Trigger", status = CompletionStatus.BEATEN),
                sampleGame("g3", title = "Zelda Minish Cap", status = CompletionStatus.BACKLOG),
            )
        val filtered = ParsingUtils.applyFilterAndSort(games, FilterState(completionFilter = CompletionStatus.BACKLOG))
        assertEquals(listOf("g3"), filtered.map { it.id })
    }

    @Test
    fun `smart collection evaluator handles all 5 smart collections and custom collections`() {
        val games =
            listOf(
                sampleGame("unplayed", playtimeSeconds = 0L, playCount = 0, addedAt = 100L),
                sampleGame("playing", playtimeSeconds = 1200L, playCount = 2, addedAt = 300L, status = CompletionStatus.PLAYING),
                sampleGame("backlog", addedAt = 200L, status = CompletionStatus.BACKLOG),
                sampleGame("ra_chase", playtimeSeconds = 600L, playCount = 1, raEarned = 9, raTotal = 10),
                sampleGame("hidden_unplayed", playtimeSeconds = 0L, playCount = 0, isHidden = true),
            )
        val custom = GameCollection(id = "col_favs", name = "Travel Picks", gameIds = setOf("playing", "ra_chase"))

        assertEquals(
            setOf("unplayed", "backlog"),
            SmartCollectionEvaluator.filterGames(SmartCollectionType.UNPLAYED, games).map { it.id }.toSet(),
        )
        assertEquals(listOf("playing"), SmartCollectionEvaluator.filterGames(SmartCollectionType.PLAYING, games).map { it.id })
        assertEquals(listOf("backlog"), SmartCollectionEvaluator.filterGames(SmartCollectionType.BACKLOG, games).map { it.id })
        assertEquals(listOf("ra_chase"), SmartCollectionEvaluator.filterGames(SmartCollectionType.RA_ACTIVE, games).map { it.id })
        assertEquals(
            listOf("playing", "backlog", "unplayed"),
            SmartCollectionEvaluator.filterGames(SmartCollectionType.RECENTLY_ADDED, games).map { it.id },
        )
        assertEquals(
            listOf("playing", "ra_chase"),
            SmartCollectionEvaluator.resolveCollectionGames("col_favs", games, listOf(custom)).map { it.id },
        )
    }

    @Test
    fun `buildStorageBreakdown aggregates installed sizes by canonical console and excludes android apps`() {
        val platforms = listOf(samplePlatform("ps2", "PlayStation 2"), samplePlatform("gba", "Game Boy Advance"))
        val games =
            listOf(
                sampleGame("1", slug = "ps2", installed = true, fileSizeBytes = 2_000_000_000L),
                sampleGame("2", slug = "ps2", installed = true, fileSizeBytes = 1_500_000_000L),
                sampleGame("3", slug = "gba", installed = true, fileSizeBytes = 16_000_000L),
                sampleGame("4", slug = "gba", installed = false, fileSizeBytes = 32_000_000L),
                sampleGame("5", slug = "android", installed = true, sourceType = SourceType.ANDROID_APP, fileSizeBytes = 9_999_999_999L),
            )
        val breakdown = SmartCollectionEvaluator.buildStorageBreakdown(games, platforms)
        assertEquals(2, breakdown.size)
        assertEquals("ps2", breakdown[0].canonicalSlug)
        assertEquals(2, breakdown[0].installedCount)
        assertEquals(3_500_000_000L, breakdown[0].totalBytes)
        assertEquals("gba", breakdown[1].canonicalSlug)
        assertEquals(1, breakdown[1].installedCount)
    }

    @Test
    fun `buildStatsSnapshot computes playtime breakdown and selects highest percentage next achievement`() {
        val platforms = listOf(samplePlatform("ps2", "PlayStation 2"), samplePlatform("snes", "SNES"))
        val games =
            listOf(
                sampleGame(
                    "a",
                    title = "Shadow of the Colossus",
                    slug = "ps2",
                    playtimeSeconds = 7200L,
                    status = CompletionStatus.BEATEN,
                    raEarned = 18,
                    raTotal = 20,
                ),
                sampleGame(
                    "b",
                    title = "Super Metroid",
                    slug = "snes",
                    playtimeSeconds = 1800L,
                    status = CompletionStatus.BACKLOG,
                    raEarned = 5,
                    raTotal = 25,
                ),
                sampleGame(
                    "c",
                    title = "Persona 4",
                    slug = "ps2",
                    playtimeSeconds = 3600L,
                    status = CompletionStatus.PLAYING,
                    raEarned = 10,
                    raTotal = 10,
                ),
            )
        val snapshot = SmartCollectionEvaluator.buildStatsSnapshot(games, platforms)
        assertEquals(3, snapshot.totalGames)
        assertEquals(12_600L, snapshot.totalPlaytimeSeconds)
        assertEquals(1, snapshot.completedGames)
        assertEquals(1, snapshot.backlogCount)
        assertEquals(1, snapshot.playingCount)
        assertEquals(33, snapshot.totalRaEarned)
        assertEquals(55, snapshot.totalRaPossible)
        assertEquals("ps2", snapshot.systemPlaytime.first().canonicalSlug)
        assertEquals(10_800L, snapshot.systemPlaytime.first().playtimeSeconds)
        assertNotNull(snapshot.nextAchievementTarget)
        assertEquals("a", snapshot.nextAchievementTarget?.game?.id)
        assertEquals(2, snapshot.nextAchievementTarget?.remaining)
        assertEquals(90, snapshot.nextAchievementTarget?.completionPercent)
    }

    @Test
    fun `all 6 streaming services resolve across all 4 system icon packs`() {
        val services = StreamingServicesRegistry.BUILTIN_SERVICES
        assertEquals(6, services.size)
        val packs = SystemIconPack.entries
        assertEquals(4, packs.size)
        services.forEach { spec ->
            val (primary, secondary) = streamingServiceColors(spec.id)
            assertFalse(primary == Color.Transparent)
            assertFalse(secondary == Color.Transparent)
        }
        assertEquals(24, services.size * packs.size)
    }

    @Test
    fun `openStatsDashboard pushes StatsDashboard and back returns cleanly to tab root`() {
        val initial = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val statsState = ConsoleNavReducer.openStatsDashboard(initial)
        assertEquals(TabDestination.StatsDashboard, statsState.currentDestination)
        assertFalse(statsState.isHudVisible)
        assertEquals("stats_dashboard", statsState.screenKey)

        val popped = ConsoleNavReducer.onBack(statsState, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, popped.effect)
        assertEquals(TabDestination.Root(ConsoleTab.HOME), popped.state.currentDestination)
        assertTrue(popped.state.isHudVisible)
    }
}
