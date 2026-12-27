package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev12FavoritesAndAnchoredHintsTest {
    @Test
    fun `PlatformCanonicalizer mergePlatforms marks favorited slugs including aliases and sorts favorites first`() {
        val rawPlatforms =
            listOf(
                platform(id = "romm_ngc", slug = "gc", name = "Nintendo GameCube", sourceType = SourceType.ROMM),
                platform(id = "romm_snes", slug = "snes", name = "Super Nintendo", sourceType = SourceType.ROMM),
                platform(id = "pc_artemis", slug = "pc_artemis", name = "PC", sourceType = SourceType.PLAYNITE_PC),
            )
        val merged =
            PlatformCanonicalizer.mergePlatforms(
                platforms = rawPlatforms,
                games = emptyList(),
                favoriteSlugs = setOf("gc", "pc_artemis"),
            )

        assertEquals(3, merged.size)
        assertTrue(merged[0].isFavorite)
        assertEquals("PC Streaming", merged[0].name)
        assertTrue(merged[1].isFavorite)
        assertEquals("ngc", merged[1].slug)
        assertFalse(merged[2].isFavorite)
        assertEquals("snes", merged[2].slug)
    }

    @Test
    fun `ParsingUtils applyFilterAndSort filters strictly to favorited games when favoritesOnly is true`() {
        val fav = game(id = "g1", title = "Chrono Trigger", isFavorite = true)
        val nonFav = game(id = "g2", title = "EarthBound", isFavorite = false)

        val onlyFavs = ParsingUtils.applyFilterAndSort(listOf(fav, nonFav), FilterState(favoritesOnly = true))
        assertEquals(listOf(fav), onlyFavs)

        val all = ParsingUtils.applyFilterAndSort(listOf(fav, nonFav), FilterState(favoritesOnly = false))
        assertEquals(2, all.size)
    }

    @Test
    fun `HomeLibraryStats aggregate includes favoritePlatformsCount in totalFavoritesCount`() {
        val stats =
            HomeLibraryStats.aggregate(
                games = listOf(game("g1", "Game 1", isFavorite = true), game("g2", "Game 2", isFavorite = false)),
                pinnedAppsCount = 2,
                favoritePlatformsCount = 3,
            )
        assertEquals(1, stats.favoriteGamesCount)
        assertEquals(3, stats.favoritePlatformsCount)
        assertEquals(2, stats.pinnedAppsCount)
        assertEquals(6, stats.totalFavoritesCount)
    }

    @Test
    fun `resolveHintBarLayout keeps anchored leftPinned and omits redundant Home on HOME tab`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val settingsFocus = SettingsFocusState()
        val homeLayout = resolveHintBarLayout(home, settingsFocus, null)
        val expectedLeft = homeLayout.leftPinned
        val expectedHomeRight = homeLayout.rightPinned
        val expectedNonHomeRight =
            resolveHintBarLayout(ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES), settingsFocus, null).rightPinned

        assertEquals("L1", expectedLeft.single().button)
        assertEquals("R1", expectedLeft.single().secondaryButton)
        assertEquals(listOf("L1+R1", "L3", "R3", "Select", "Start"), expectedHomeRight.map { it.button })
        assertEquals(
            listOf(
                GamepadAction.GLOBAL_SEARCH,
                GamepadAction.APP_DRAWER,
                GamepadAction.MEDIA_OVERLAY,
                GamepadAction.SETTINGS_DRAWER,
                GamepadAction.QUICK_MENU,
            ),
            expectedHomeRight.map { it.action },
        )
        assertEquals(listOf("L1+R1", "L3", "R3", "Select", "Start", "Home"), expectedNonHomeRight.map { it.button })
        assertEquals(
            listOf(
                GamepadAction.GLOBAL_SEARCH,
                GamepadAction.APP_DRAWER,
                GamepadAction.MEDIA_OVERLAY,
                GamepadAction.SETTINGS_DRAWER,
                GamepadAction.QUICK_MENU,
                GamepadAction.GO_HOME,
            ),
            expectedNonHomeRight.map { it.action },
        )

        ConsoleTab.entries.forEach { tab ->
            val layout = resolveHintBarLayout(ConsoleNavReducer.selectTab(home, tab), settingsFocus, null)
            assertEquals(expectedLeft, layout.leftPinned, "leftPinned shifted on tab $tab")
            val expectedRight = if (tab == ConsoleTab.HOME) expectedHomeRight else expectedNonHomeRight
            assertEquals(expectedRight, layout.rightPinned, "rightPinned shifted on tab $tab")
        }
    }

    @Test
    fun `resolveHintBarLayout uses L1+R1 global search and dynamic L2 R2 sub-tabs on Media tab`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val mediaLayout =
            resolveHintBarLayout(
                navState = ConsoleNavReducer.selectTab(home, ConsoleTab.MEDIA),
                settingsFocusState = SettingsFocusState(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = true,
            )
        assertEquals(
            listOf(GamepadAction.PREV_TAB, GamepadAction.PREV_SUB_TAB),
            mediaLayout.leftPinned.map { it.action },
        )
        assertEquals(null, mediaLayout.contextual.firstOrNull { it.action == GamepadAction.GLOBAL_SEARCH })
        val searchHint = mediaLayout.rightPinned.first { it.action == GamepadAction.GLOBAL_SEARCH }
        assertEquals("L1+R1", searchHint.button)
        assertEquals("Search", searchHint.label)
    }

    private fun platform(
        id: String,
        slug: String,
        name: String,
        sourceType: SourceType,
    ) = PlatformItem(
        id = id,
        slug = slug,
        fsSlug = slug,
        name = name,
        abbreviation = slug.uppercase(),
        sourceType = sourceType,
        romCount = 1,
        installedCount = 0,
        totalSizeBytes = 0L,
    )

    private fun game(
        id: String,
        title: String,
        isFavorite: Boolean,
    ) = GameItem(
        id = id,
        remoteId = id,
        platformId = "snes",
        platformSlug = "snes",
        sourceType = SourceType.ROMM,
        title = title,
        sortTitle = title.lowercase(),
        isInstalled = false,
        controllerSupport = ControllerSupport.FULL,
        isFavorite = isFavorite,
    )
}
