package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.pc.StreamingServiceSpec
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.HostFocusState
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import dev.odindeck.launcher.ui.search.GlobalSearchEngine
import dev.odindeck.launcher.ui.search.GlobalSearchResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev36GlobalSearchAndInputTest {
    private fun game(
        id: String,
        title: String,
        platformSlug: String = "ps2",
        sourceType: SourceType = SourceType.LOCAL_ROM,
        isInstalled: Boolean = true,
        isFavorite: Boolean = false,
        isHidden: Boolean = false,
        lastPlayedAt: Long? = null,
        pcSourceStore: String? = null,
    ) = GameItem(
        id = id,
        remoteId = id,
        platformId = "plat:$platformSlug",
        platformSlug = platformSlug,
        sourceType = sourceType,
        title = title,
        sortTitle = title,
        isInstalled = isInstalled,
        isFavorite = isFavorite,
        isHidden = isHidden,
        lastPlayedAt = lastPlayedAt,
        pcSourceStore = pcSourceStore,
    )

    @Test
    fun `gamepad key mapper maps R2 to NEXT_SUB_TAB and SEARCH to GLOBAL_SEARCH`() {
        assertEquals(GamepadAction.NEXT_SUB_TAB, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_R2, false))
        assertEquals(GamepadAction.GLOBAL_SEARCH, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_SEARCH, false))
    }

    @Test
    fun `global search modal blocks main stage, closes drawers, and dismisses cleanly`() {
        val withDrawer = HostModalState(activeDrawer = ActiveDrawer.QUICK_CONSOLE)
        val opened = HostNavCoordinator.toggleGlobalSearchModal(withDrawer)
        assertTrue(opened.showGlobalSearch)
        assertTrue(opened.hasBlockingDialog)
        assertTrue(opened.hasAnyOpen)
        assertFalse(opened.showQuickDrawer)

        val closed = HostNavCoordinator.dismissTopModalLayer(opened)
        assertFalse(closed.showGlobalSearch)
        assertFalse(closed.hasAnyOpen)

        val withConflict = HostModalState(hasActiveConflict = true)
        assertEquals(withConflict, HostNavCoordinator.toggleGlobalSearchModal(withConflict))
    }

    @Test
    fun `handleGlobalGamepadAction toggles global search overlay`() {
        var modal = HostModalState(activeDrawer = ActiveDrawer.APPS)
        var feedbackCount = 0
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.GLOBAL_SEARCH,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = modal,
            onUpdateNav = {},
            onUpdateModal = { modal = it },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = { feedbackCount += 1 },
        )
        assertTrue(modal.showGlobalSearch)
        assertFalse(modal.showAppDrawer)
        assertEquals(1, feedbackCount)
    }

    @Test
    fun `blank query returns recent and favorite games plus quick settings jumps`() {
        val games =
            listOf(
                game("g1", "Alpha", lastPlayedAt = 100L),
                game("g2", "Beta", lastPlayedAt = 500L),
                game("g3", "Hidden", lastPlayedAt = 999L, isHidden = true),
            )
        val settings = GlobalSearchEngine.defaultSettingsTargets()
        val results = GlobalSearchEngine.search("", games, emptyList(), emptyList(), settings)

        val gameResults = results.filterIsInstance<GlobalSearchResult.GameResult>()
        val settingsResults = results.filterIsInstance<GlobalSearchResult.SettingsResult>()
        assertEquals(listOf("Beta", "Alpha"), gameResults.map { it.game.title })
        assertEquals(4, settingsResults.size)
    }

    @Test
    fun `search ranks prefix ahead of word-boundary ahead of substring and matches keywords`() {
        val games =
            listOf(
                game("sub", "Subzero Fighter"),
                game("word", "The Zero Escape"),
                game("prefix", "Zero Mission"),
            )
        val apps =
            listOf(
                InstalledAppItem("com.example.retro", "RetroArch", icon = null, category = AppCategory.EMULATOR),
                InstalledAppItem("com.example.hidden", "Zero Hidden App", icon = null, isHidden = true),
            )
        val streams =
            listOf(
                ResolvedStreamingService(
                    spec = StreamingServiceSpec("pxplay", "PXPlay", "PlayStation Remote Play", listOf("ps.pkg"), null, 0xFF0000FF),
                    installedPackage = "ps.pkg",
                    launchMode = StreamingLaunchMode.INSTALLED_APP,
                ),
            )
        val settings = GlobalSearchEngine.defaultSettingsTargets()

        val zeroResults = GlobalSearchEngine.search("zero", games, apps, streams, settings)
        assertEquals(
            listOf("Zero Mission", "The Zero Escape", "Subzero Fighter"),
            zeroResults.filterIsInstance<GlobalSearchResult.GameResult>().map { it.game.title },
        )

        val vitureResults = GlobalSearchEngine.search("viture", games, apps, streams, settings)
        assertTrue(
            vitureResults.any {
                it is GlobalSearchResult.SettingsResult && it.target.sectionKey == ConsoleNavState.SECTION_XR_DISPLAY
            },
        )

        val streamResults = GlobalSearchEngine.search("pxplay", games, apps, streams, settings)
        assertTrue(streamResults.any { it is GlobalSearchResult.StreamingResult && it.service.spec.id == "pxplay" })

        val noMatch = GlobalSearchEngine.search("zzzz-nonexistent-query", games, apps, streams, settings)
        assertTrue(noMatch.isEmpty())
    }
}
