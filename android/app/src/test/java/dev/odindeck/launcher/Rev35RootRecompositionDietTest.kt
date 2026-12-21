package dev.odindeck.launcher

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.HostFocusState
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.countActiveDownloads
import dev.odindeck.launcher.ui.input.GamepadAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev35RootRecompositionDietTest {
    private fun samplePlatform(
        id: String = "plat_snes",
        slug: String = "snes",
        fsSlug: String = "snes",
    ) = PlatformItem(
        id = id,
        slug = slug,
        fsSlug = fsSlug,
        name = "Super Nintendo",
        abbreviation = "SNES",
        sourceType = SourceType.ROMM,
        romCount = 10,
        installedCount = 3,
        totalSizeBytes = 1024L,
    )

    private fun sampleGame(
        id: String = "g_1",
        platformId: String = "plat_snes",
        platformSlug: String = "snes",
    ) = GameItem(
        id = id,
        remoteId = "r_1",
        platformId = platformId,
        platformSlug = platformSlug,
        sourceType = SourceType.ROMM,
        title = "Chrono Trigger",
        sortTitle = "Chrono Trigger",
        isInstalled = true,
    )

    @Test
    fun `countActiveDownloads counts only queued, downloading, and extracting`() {
        val progress =
            mapOf(
                "t1" to DownloadProgress("t1", "g1", 10L, 100L, DownloadStatus.QUEUED),
                "t2" to DownloadProgress("t2", "g2", 50L, 100L, DownloadStatus.DOWNLOADING),
                "t3" to DownloadProgress("t3", "g3", 100L, 100L, DownloadStatus.EXTRACTING),
                "t4" to DownloadProgress("t4", "g4", 100L, 100L, DownloadStatus.COMPLETED),
                "t5" to DownloadProgress("t5", "g5", 20L, 100L, DownloadStatus.FAILED),
                "t6" to DownloadProgress("t6", "g6", 30L, 100L, DownloadStatus.PAUSED),
                "t7" to DownloadProgress("t7", "g7", 0L, 100L, DownloadStatus.CANCELLED),
            )
        assertEquals(3, countActiveDownloads(progress))

        val byteTicked =
            progress + ("t2" to DownloadProgress("t2", "g2", 80L, 100L, DownloadStatus.DOWNLOADING))
        assertEquals(3, countActiveDownloads(byteTicked))
    }

    @Test
    fun `resolveActiveConsoleSlug resolves detail, catalog, root, and retains lastResolved on stats`() {
        val snes = samplePlatform(id = "plat_snes", slug = "snes", fsSlug = "sfc")
        val detailNav = ConsoleNavReducer.openGameDetail(ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES), "g_1")
        assertEquals(
            "snes",
            HostNavCoordinator.resolveActiveConsoleSlug(
                navState = detailNav,
                platforms = listOf(snes),
                detailGamePlatformSlug = "sfc",
                focusedPlatform = null,
                focusedGameSlug = null,
                lastResolved = "gba",
            ),
        )

        val catalogNav = ConsoleNavReducer.openSystemCatalog(ConsoleNavState(activeTab = ConsoleTab.SYSTEMS), "plat_snes")
        assertEquals(
            "snes",
            HostNavCoordinator.resolveActiveConsoleSlug(
                navState = catalogNav,
                platforms = listOf(snes),
                detailGamePlatformSlug = null,
                focusedPlatform = null,
                focusedGameSlug = null,
                lastResolved = null,
            ),
        )

        val rootNav = ConsoleNavState(activeTab = ConsoleTab.SYSTEMS)
        assertEquals(
            "snes",
            HostNavCoordinator.resolveActiveConsoleSlug(
                navState = rootNav,
                platforms = listOf(snes),
                detailGamePlatformSlug = null,
                focusedPlatform = snes,
                focusedGameSlug = "gba",
                lastResolved = null,
            ),
        )

        val statsNav = ConsoleNavReducer.openStatsDashboard(ConsoleNavState(activeTab = ConsoleTab.HOME))
        assertEquals(
            "snes",
            HostNavCoordinator.resolveActiveConsoleSlug(
                navState = statsNav,
                platforms = listOf(snes),
                detailGamePlatformSlug = null,
                focusedPlatform = null,
                focusedGameSlug = null,
                lastResolved = "snes",
            ),
        )
    }

    @Test
    fun `handleGlobalGamepadAction handles quick actions, drawers, blocking dialogs, and xr recenter`() {
        val game = sampleGame()
        var capturedDetailGame: GameItem? = null
        var recenterCalled = false

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_ACTIONS,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(focusedGame = game),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onOpenGameDetails = { capturedDetailGame = it },
        )
        assertEquals(game, capturedDetailGame)

        var drawerModal = HostModalState()
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.QUICK_MENU,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = { drawerModal = it },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertTrue(drawerModal.showQuickDrawer)

        var blockedUpdated = false
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.APP_DRAWER,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(),
            modalState = HostModalState(assignCollectionsGame = game),
            onUpdateNav = {},
            onUpdateModal = { blockedUpdated = true },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertFalse(blockedUpdated)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = ConsoleNavState(activeTab = ConsoleTab.HOME),
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCalled = true },
        )
        assertTrue(recenterCalled)
    }
}
