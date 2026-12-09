package dev.odindeck.launcher

import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.components.QuickDrawerScrollExitAction
import dev.odindeck.launcher.ui.components.resolveQuickDrawerScrollExitAction
import dev.odindeck.launcher.ui.input.shouldRehideSystemBars
import dev.odindeck.launcher.ui.input.shouldTriggerOverlayFocusRecovery
import dev.odindeck.launcher.ui.settings.shouldScrollRailToSelected
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev37UxPolishAndFocusFixesTest {
    @Test
    fun `global search back exits text editing first and dismisses overlay on second back`() {
        val opened = HostNavCoordinator.toggleGlobalSearchModal(HostModalState())
        assertTrue(opened.showGlobalSearch)
        assertFalse(opened.isGlobalSearchEditing)

        val editing = opened.copy(isGlobalSearchEditing = true)
        val afterFirstBack = HostNavCoordinator.dismissTopModalLayer(editing)
        assertTrue(afterFirstBack.showGlobalSearch)
        assertFalse(afterFirstBack.isGlobalSearchEditing)

        val afterSecondBack = HostNavCoordinator.dismissTopModalLayer(afterFirstBack)
        assertFalse(afterSecondBack.showGlobalSearch)
        assertFalse(afterSecondBack.isGlobalSearchEditing)
    }

    @Test
    fun `toggling global search always resets editing state`() {
        val editing = HostModalState(showGlobalSearch = true, isGlobalSearchEditing = true)
        val closed = HostNavCoordinator.toggleGlobalSearchModal(editing)
        assertFalse(closed.showGlobalSearch)
        assertFalse(closed.isGlobalSearchEditing)
    }

    @Test
    fun `overlay focus recovery triggers when an overlay is open and not playing external game`() {
        assertTrue(shouldTriggerOverlayFocusRecovery(hasOverlayOpen = true, isInGameOnExternalDisplay = false))
        assertFalse(shouldTriggerOverlayFocusRecovery(hasOverlayOpen = false, isInGameOnExternalDisplay = false))
        assertFalse(shouldTriggerOverlayFocusRecovery(hasOverlayOpen = true, isInGameOnExternalDisplay = true))
    }

    @Test
    fun `quick drawer scroll exit blocks premature header or footer jumps until scroll extremes reached`() {
        assertEquals(
            QuickDrawerScrollExitAction.SCROLL_UP,
            resolveQuickDrawerScrollExitAction(directionUp = true, directionDown = false, scrollValue = 120, maxScrollValue = 400),
        )
        assertEquals(
            QuickDrawerScrollExitAction.ALLOW_EXIT,
            resolveQuickDrawerScrollExitAction(directionUp = true, directionDown = false, scrollValue = 0, maxScrollValue = 400),
        )
        assertEquals(
            QuickDrawerScrollExitAction.SCROLL_DOWN,
            resolveQuickDrawerScrollExitAction(directionUp = false, directionDown = true, scrollValue = 120, maxScrollValue = 400),
        )
        assertEquals(
            QuickDrawerScrollExitAction.ALLOW_EXIT,
            resolveQuickDrawerScrollExitAction(directionUp = false, directionDown = true, scrollValue = 400, maxScrollValue = 400),
        )
        assertEquals(
            QuickDrawerScrollExitAction.ALLOW_EXIT,
            resolveQuickDrawerScrollExitAction(directionUp = false, directionDown = false, scrollValue = 120, maxScrollValue = 400),
        )
    }

    @Test
    fun `immersive bar guard rehides system bars only when ime is hidden and bars are visible`() {
        assertTrue(shouldRehideSystemBars(imeVisible = false, statusBarsVisible = false, navBarsVisible = true))
        assertTrue(shouldRehideSystemBars(imeVisible = false, statusBarsVisible = true, navBarsVisible = false))
        assertFalse(shouldRehideSystemBars(imeVisible = false, statusBarsVisible = false, navBarsVisible = false))
        assertFalse(shouldRehideSystemBars(imeVisible = true, statusBarsVisible = true, navBarsVisible = true))
    }

    @Test
    fun `settings rail skips scrolling when selected category is already fully visible`() {
        val visible = setOf(2, 3, 4, 5, 6)
        assertFalse(shouldScrollRailToSelected(selectedIndex = 4, fullyVisibleIndices = visible))
        assertTrue(shouldScrollRailToSelected(selectedIndex = 1, fullyVisibleIndices = visible))
        assertTrue(shouldScrollRailToSelected(selectedIndex = 12, fullyVisibleIndices = visible))
        assertFalse(shouldScrollRailToSelected(selectedIndex = -1, fullyVisibleIndices = visible))
    }
}
