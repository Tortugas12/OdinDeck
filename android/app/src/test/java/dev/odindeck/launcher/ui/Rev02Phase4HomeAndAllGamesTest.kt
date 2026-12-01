package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.ControllerFilter
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.InstallFilter
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.SortMode
import dev.odindeck.launcher.core.model.SourceType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Rev02Phase4HomeAndAllGamesTest {
    private fun sampleLibrary(): List<GameItem> =
        listOf(
            GameItem(
                id = "romm_1",
                remoteId = "1",
                platformId = "romm_ps2",
                platformSlug = "ps2",
                sourceType = SourceType.ROMM,
                title = "Shadow of the Colossus",
                sortTitle = "Shadow of the Colossus",
                isInstalled = true,
                playtimeSeconds = 7200L,
                isFavorite = true,
                raEarnedCount = 12,
                raTotalCount = 30,
                controllerSupport = ControllerSupport.FULL,
            ),
            GameItem(
                id = "local_pc_hades",
                remoteId = "local_pc_hades",
                platformId = "local_pc",
                platformSlug = "pc",
                sourceType = SourceType.LOCAL,
                title = "Hades",
                sortTitle = "Hades",
                isInstalled = true,
                playtimeSeconds = 3600L,
                isFavorite = true,
                raEarnedCount = 0,
                raTotalCount = 0,
                controllerSupport = ControllerSupport.FULL,
            ),
            GameItem(
                id = "pc_cyberpunk",
                remoteId = "cyberpunk",
                platformId = "pc_artemis",
                platformSlug = "pc_artemis",
                sourceType = SourceType.PLAYNITE_PC,
                title = "Cyberpunk 2077",
                sortTitle = "Cyberpunk 2077",
                isInstalled = false,
                playtimeSeconds = 1800L,
                isFavorite = false,
                raEarnedCount = 5,
                raTotalCount = 20,
                controllerSupport = ControllerSupport.PARTIAL,
            ),
        )

    @Test
    fun `home library stats aggregates playtime, installed, total, favorites with pinned apps, and RA earned`() {
        val stats = HomeLibraryStats.aggregate(sampleLibrary(), pinnedAppsCount = 2)
        assertEquals(12600L, stats.totalPlaytimeSeconds)
        assertEquals(2, stats.installedCount)
        assertEquals(3, stats.totalGamesCount)
        assertEquals(2, stats.favoriteGamesCount)
        assertEquals(2, stats.pinnedAppsCount)
        assertEquals(4, stats.totalFavoritesCount)
        assertEquals(17, stats.raEarnedCount)
    }

    @Test
    fun `all games filters and sorts across RomM, Local PC shortcuts, and Playnite Streaming sources`() {
        val library = sampleLibrary()

        // Default ALL includes all 3 sources
        val all = ParsingUtils.applyFilterAndSort(library, FilterState(sortMode = SortMode.NAME_ASC))
        assertEquals(listOf("Cyberpunk 2077", "Hades", "Shadow of the Colossus"), all.map { it.title })

        // Installed only includes RomM + Local PC shortcut
        val installed =
            ParsingUtils.applyFilterAndSort(
                library,
                FilterState(installFilter = InstallFilter.INSTALLED, sortMode = SortMode.MOST_PLAYED),
            )
        assertEquals(listOf("Shadow of the Colossus", "Hades"), installed.map { it.title })

        // Full controller filter excludes PARTIAL streaming title
        val fullCtrl =
            ParsingUtils.applyFilterAndSort(
                library,
                FilterState(controllerFilter = ControllerFilter.FULL_ONLY, sortMode = SortMode.NAME_ASC),
            )
        assertEquals(listOf("Hades", "Shadow of the Colossus"), fullCtrl.map { it.title })

        // Search query matches across sources
        val search = ParsingUtils.applyFilterAndSort(library, FilterState(query = "cyber"))
        assertEquals(listOf("Cyberpunk 2077"), search.map { it.title })
    }
}
