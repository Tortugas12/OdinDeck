package dev.odindeck.launcher.ui

import android.view.KeyEvent
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.components.shouldRequestAppDrawerFocus
import dev.odindeck.launcher.ui.input.shouldConsumeMainStageKeyEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev93MediaDetailFullPageTest {
    private val sampleGame =
        GameItem(
            id = "game-1",
            remoteId = "rem-1",
            title = "Sample Game",
            sortTitle = "sample game",
            platformId = "plat-1",
            platformSlug = "snes",
            sourceType = SourceType.LOCAL_ROM,
            isInstalled = true,
        )

    private val samplePlatform =
        PlatformItem(
            id = "plat-1",
            slug = "snes",
            name = "SNES",
            abbreviation = "SNES",
            fsSlug = "snes",
            sourceType = SourceType.LOCAL_ROM,
            romCount = 10,
            installedCount = 10,
            totalSizeBytes = 0L,
        )

    private val sampleApp =
        InstalledAppItem(
            packageName = "com.example.app",
            label = "Example App",
            icon = null,
        )

    @Test
    fun `media detail open does not trip blocking dialog or main stage focus barrier`() {
        val state = HostModalState(hasMediaDetailOpen = true)

        assertFalse(state.hasBlockingDialog, "Full-page Media Detail must not set hasBlockingDialog")
        assertFalse(state.hasAnyOpen, "Full-page Media Detail must not set hasAnyOpen / blockMain")
        assertFalse(
            shouldConsumeMainStageKeyEvent(hasModalOpen = state.hasAnyOpen, keyCode = KeyEvent.KEYCODE_DPAD_DOWN),
            "D-pad keys must reach full-page Media Detail instead of being swallowed",
        )
        assertFalse(
            shouldConsumeMainStageKeyEvent(hasModalOpen = state.hasAnyOpen, keyCode = KeyEvent.KEYCODE_BUTTON_A),
            "Button A must reach full-page Media Detail instead of being swallowed",
        )
        assertFalse(
            shouldClearMainStageFocus(blockMain = state.hasAnyOpen, mainStageHasFocus = true),
            "Focus on full-page Media Detail must not be cleared",
        )
    }

    @Test
    fun `dismissing media detail still clears hasMediaDetailOpen cleanly`() {
        val openState = HostModalState(hasMediaDetailOpen = true)
        val dismissed = HostNavCoordinator.dismissTopModalLayer(openState)

        assertFalse(dismissed.hasMediaDetailOpen)
        assertTrue(HostNavCoordinator.shouldClearMediaDetailOnDismiss(openState, dismissed))
    }

    @Test
    fun `all remaining blocking dialog and drawer flags still block main stage`() {
        val blockingStates =
            listOf(
                HostModalState(quickActionsGame = sampleGame),
                HostModalState(assignCollectionsGame = sampleGame),
                HostModalState(showManageCollections = true),
                HostModalState(editingPlatform = samplePlatform),
                HostModalState(menuApp = sampleApp),
                HostModalState(showGlobalSearch = true),
                HostModalState(hasPending3dDialog = true),
                HostModalState(hasActiveConflict = true),
                HostModalState(hasActiveMediaPlayer = true),
            )

        for (state in blockingStates) {
            assertTrue(state.hasBlockingDialog, "Expected hasBlockingDialog for $state")
            assertTrue(state.hasAnyOpen, "Expected hasAnyOpen for $state")
        }

        for (drawer in ActiveDrawer.entries) {
            val drawerState = HostModalState(activeDrawer = drawer)
            assertFalse(drawerState.hasBlockingDialog)
            assertTrue(drawerState.hasDrawerOpen)
            assertTrue(drawerState.hasAnyOpen)
        }
    }

    @Test
    fun `app drawer focus isolation stays intact`() {
        val appDrawerState = HostModalState(activeDrawer = ActiveDrawer.APPS)

        assertTrue(appDrawerState.hasAnyOpen)
        assertTrue(shouldRequestAppDrawerFocus(visible = true, isActiveDrawer = true, hasFocus = false))
        assertTrue(shouldClearMainStageFocus(blockMain = appDrawerState.hasAnyOpen, mainStageHasFocus = true))
        assertTrue(shouldConsumeMainStageKeyEvent(hasModalOpen = appDrawerState.hasAnyOpen, keyCode = KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(shouldConsumeMainStageKeyEvent(hasModalOpen = appDrawerState.hasAnyOpen, keyCode = KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(
            false,
            shouldConsumeMainStageKeyEvent(hasModalOpen = appDrawerState.hasAnyOpen, keyCode = KeyEvent.KEYCODE_BUTTON_B),
        )
        assertEquals(
            false,
            shouldConsumeMainStageKeyEvent(hasModalOpen = appDrawerState.hasAnyOpen, keyCode = KeyEvent.KEYCODE_BACK),
        )
    }
}
