package dev.odindeck.launcher.ui.xr

import android.view.KeyEvent
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev56SpatialMediaTest {
    @Test
    fun `up from row 0 enters header and down returns to catalog`() {
        val initial = SpatialMediaNavState(headerFocused = false, headerIndex = 0, itemIndex = 2)
        val inHeader = stepSpatialMediaNav(initial, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertTrue(inHeader.headerFocused)
        assertEquals(0, inHeader.headerIndex)
        assertEquals(2, inHeader.itemIndex)

        val backToCatalog = stepSpatialMediaNav(inHeader, KeyEvent.KEYCODE_DPAD_DOWN, itemCount = 12, columns = 5)
        assertFalse(backToCatalog.headerFocused)
        assertEquals(2, backToCatalog.itemIndex)
    }

    @Test
    fun `left and right in header cycle across all 5 buttons including Filter and Refresh`() {
        var state = SpatialMediaNavState(headerFocused = true, headerIndex = 0, itemIndex = 0)
        repeat(SPATIAL_MEDIA_HEADER_COUNT + 2) {
            state = stepSpatialMediaNav(state, KeyEvent.KEYCODE_DPAD_RIGHT, itemCount = 10, columns = 5)
        }
        assertEquals(SPATIAL_MEDIA_HEADER_COUNT - 1, state.headerIndex)

        repeat(SPATIAL_MEDIA_HEADER_COUNT + 2) {
            state = stepSpatialMediaNav(state, KeyEvent.KEYCODE_DPAD_LEFT, itemCount = 10, columns = 5)
        }
        assertEquals(0, state.headerIndex)
    }

    @Test
    fun `empty library keeps focus on header while allowing header navigation`() {
        val start = SpatialMediaNavState(headerFocused = false, headerIndex = 0, itemIndex = 0)
        val movedRight = stepSpatialMediaNav(start, KeyEvent.KEYCODE_DPAD_RIGHT, itemCount = 0, columns = 5)
        assertTrue(movedRight.headerFocused)
        assertEquals(1, movedRight.headerIndex)

        val afterDown = stepSpatialMediaNav(movedRight, KeyEvent.KEYCODE_DPAD_DOWN, itemCount = 0, columns = 5)
        assertTrue(afterDown.headerFocused)
        assertEquals(1, afterDown.headerIndex)
    }

    @Test
    fun `grid navigation moves across rows before entering header`() {
        val row1 = SpatialMediaNavState(headerFocused = false, headerIndex = 0, itemIndex = 6)
        val upToRow0 = stepSpatialMediaNav(row1, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertFalse(upToRow0.headerFocused)
        assertEquals(1, upToRow0.itemIndex)

        val upToHeader = stepSpatialMediaNav(upToRow0, KeyEvent.KEYCODE_DPAD_UP, itemCount = 12, columns = 5)
        assertTrue(upToHeader.headerFocused)
    }

    @Test
    fun `resolveXmbItemPlane assigns FOCUSED_GAME, FOCUSED_ROW, and BACKGROUND_ROWS`() {
        assertEquals(SbsDepthPlane.FOCUSED_GAME, resolveXmbItemPlane(rowIdx = 1, focusedRow = 1, isFocusedGame = true))
        assertEquals(SbsDepthPlane.FOCUSED_ROW, resolveXmbItemPlane(rowIdx = 1, focusedRow = 1, isFocusedGame = false))
        assertEquals(SbsDepthPlane.BACKGROUND_ROWS, resolveXmbItemPlane(rowIdx = 0, focusedRow = 1, isFocusedGame = false))
    }
}
