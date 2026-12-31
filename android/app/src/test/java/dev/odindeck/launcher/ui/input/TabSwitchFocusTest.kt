package dev.odindeck.launcher.ui.input

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.isPagerSyncPending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabSwitchFocusTest {
    private val focus = TabSwitchFocus().apply { onPageFocusChanged(page = 4, hasFocus = true) }

    @Test
    fun `focus on a page never scrolls the tab pager`() {
        assertEquals(0f, KeepPagerInPlaceOnFocus.calculateScrollDistance(offset = -1900f, size = 200f, containerSize = 1920f), 0f)
    }

    @Test
    fun `presses reach the open page when no switch is running`() {
        assertFalse(focus.onPress(Key.DirectionRight, openPage = 4, isSwitching = false))
        assertFalse(focus.onPress(Key.DirectionCenter, openPage = 4, isSwitching = false))
        assertNull(focus.takeHeldDirection())
    }

    @Test
    fun `the last direction pressed during the slide is held once`() {
        assertTrue(focus.onPress(Key.DirectionRight, openPage = 4, isSwitching = true))
        assertTrue(focus.onPress(Key.DirectionDown, openPage = 4, isSwitching = true))
        assertEquals(FocusDirection.Down, focus.takeHeldDirection())
        assertNull(focus.takeHeldDirection())
    }

    @Test
    fun `a press is held after the slide until the new page has the focus`() {
        assertTrue(focus.onPress(Key.DirectionLeft, openPage = 5, isSwitching = false))
        focus.onPageFocusChanged(page = 5, hasFocus = true)
        focus.onPageFocusChanged(page = 4, hasFocus = false)
        assertEquals(5, focus.focusedPage)
        assertFalse(focus.onPress(Key.DirectionLeft, openPage = 5, isSwitching = false))
    }

    @Test
    fun `confirm during the slide is dropped and other keys pass`() {
        assertTrue(focus.onPress(Key.DirectionCenter, openPage = 4, isSwitching = true))
        assertTrue(focus.onPress(Key.Enter, openPage = 4, isSwitching = true))
        assertFalse(focus.onPress(Key.A, openPage = 4, isSwitching = true))
        assertNull(focus.takeHeldDirection())
    }

    @Test
    fun `presses are free when nothing has the focus`() {
        focus.onPageFocusChanged(page = 4, hasFocus = false)
        assertFalse(focus.onPress(Key.DirectionDown, openPage = 5, isSwitching = false))
    }

    @Test
    fun `where the pager stops counts only after it followed the chosen tab`() {
        assertTrue(isPagerSyncPending(syncedTab = ConsoleTab.HOME, activeTab = ConsoleTab.MEDIA))
        assertFalse(isPagerSyncPending(syncedTab = ConsoleTab.MEDIA, activeTab = ConsoleTab.MEDIA))
    }
}
