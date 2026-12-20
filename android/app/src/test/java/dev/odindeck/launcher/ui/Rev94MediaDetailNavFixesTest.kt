package dev.odindeck.launcher.ui

import dev.odindeck.launcher.ui.input.GamepadAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev94MediaDetailNavFixesTest {
    @Test
    fun `dismissTopModalLayer closes active drawer before full-page media detail`() {
        for (drawer in ActiveDrawer.entries) {
            val state = HostModalState(activeDrawer = drawer, hasMediaDetailOpen = true)

            val afterFirstBack = HostNavCoordinator.dismissTopModalLayer(state)
            assertNull(afterFirstBack.activeDrawer, "Expected $drawer to close before Media Detail")
            assertTrue(afterFirstBack.hasMediaDetailOpen, "Expected Media Detail to remain open after closing $drawer")

            val afterSecondBack = HostNavCoordinator.dismissTopModalLayer(afterFirstBack)
            assertFalse(afterSecondBack.hasMediaDetailOpen, "Expected Media Detail to close on second back")
            assertFalse(afterSecondBack.hasAnyOpen)
        }
    }

    @Test
    fun `shoulder tab switching and filter bar toggle are blocked when media detail is open`() {
        val navState = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        val detailOpenModal = HostModalState(hasMediaDetailOpen = true)
        var navUpdated = false
        var tabFeedback = false
        var confirmFeedback = false

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.NEXT_TAB,
            navState = navState,
            focusState = HostFocusState(),
            modalState = detailOpenModal,
            onUpdateNav = { navUpdated = true },
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = { tabFeedback = true },
            onConfirmFeedback = { confirmFeedback = true },
        )
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.PREV_TAB,
            navState = navState,
            focusState = HostFocusState(),
            modalState = detailOpenModal,
            onUpdateNav = { navUpdated = true },
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = { tabFeedback = true },
            onConfirmFeedback = { confirmFeedback = true },
        )
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.FILTER_BAR,
            navState = navState,
            focusState = HostFocusState(),
            modalState = detailOpenModal,
            onUpdateNav = { navUpdated = true },
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = { tabFeedback = true },
            onConfirmFeedback = { confirmFeedback = true },
        )

        assertFalse(navUpdated, "L1/R1 and filter bar must not mutate nav while Media Detail is open")
        assertFalse(tabFeedback)
        assertFalse(confirmFeedback)
    }

    @Test
    fun `back and drawer toggles still work when media detail is open`() {
        val navState = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        val detailOpenModal = HostModalState(hasMediaDetailOpen = true)
        var backCalled = false
        var updatedModal: HostModalState? = null

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.BACK,
            navState = navState,
            focusState = HostFocusState(),
            modalState = detailOpenModal,
            onUpdateNav = {},
            onUpdateModal = { updatedModal = it },
            onResetSettingsFocus = {},
            onBack = { backCalled = true },
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertTrue(backCalled)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.APP_DRAWER,
            navState = navState,
            focusState = HostFocusState(),
            modalState = detailOpenModal,
            onUpdateNav = {},
            onUpdateModal = { updatedModal = it },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertEquals(ActiveDrawer.APPS, updatedModal?.activeDrawer)
        assertTrue(updatedModal?.hasMediaDetailOpen == true)
    }
}
