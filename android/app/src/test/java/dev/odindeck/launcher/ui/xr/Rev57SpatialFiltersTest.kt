package dev.odindeck.launcher.ui.xr

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev57SpatialFiltersTest {
    @Test
    fun `up from row 0 enters filterFocused preserving itemIndex and down returns to itemIndex`() {
        val initial = SpatialXmbNavState(filterFocused = false, itemIndex = 2)
        val inFilter = stepSpatialXmbNav(initial, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertTrue(inFilter.filterFocused)
        assertEquals(2, inFilter.itemIndex)

        val backToGrid = stepSpatialXmbNav(inFilter, KeyEvent.KEYCODE_DPAD_DOWN, itemCount = 12, columns = 5)
        assertFalse(backToGrid.filterFocused)
        assertEquals(2, backToGrid.itemIndex)
    }

    @Test
    fun `up from row 1 moves up in grid before entering filter`() {
        val row1 = SpatialXmbNavState(filterFocused = false, itemIndex = 6)
        val upToRow0 = stepSpatialXmbNav(row1, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertFalse(upToRow0.filterFocused)
        assertEquals(1, upToRow0.itemIndex)

        val upToFilter = stepSpatialXmbNav(upToRow0, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertTrue(upToFilter.filterFocused)
        assertEquals(1, upToFilter.itemIndex)
    }

    @Test
    fun `empty filtered catalog stays on filterFocused`() {
        val start = SpatialXmbNavState(filterFocused = false, itemIndex = 3)
        val afterDown = stepSpatialXmbNav(start, KeyEvent.KEYCODE_DPAD_DOWN, itemCount = 0, columns = 5)
        assertTrue(afterDown.filterFocused)
        assertEquals(0, afterDown.itemIndex)

        val afterLeft = stepSpatialXmbNav(afterDown, KeyEvent.KEYCODE_DPAD_LEFT, itemCount = 0, columns = 5)
        assertTrue(afterLeft.filterFocused)
        assertEquals(0, afterLeft.itemIndex)
    }
}
