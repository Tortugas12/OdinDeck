package dev.odindeck.launcher

import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.xr.XrHomeCategory
import dev.odindeck.launcher.ui.xr.computeCarouselCardPose
import dev.odindeck.launcher.ui.xr.computeXmbRibbonScrollOffsetPx
import dev.odindeck.launcher.ui.xr.resolveXmbColumns
import dev.odindeck.launcher.ui.xr.resolveXmbItemPlane
import dev.odindeck.launcher.ui.xr.stepCarouselIndex
import dev.odindeck.launcher.ui.xr.stepHomeCategory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev40XrSpatialNavigationTest {
    @Test
    fun `resolveXmbColumns clamps handheld grid counts to 3 or 4 compact XR columns`() {
        assertEquals(3, resolveXmbColumns(1))
        assertEquals(3, resolveXmbColumns(2))
        assertEquals(3, resolveXmbColumns(3))
        assertEquals(4, resolveXmbColumns(4))
        assertEquals(4, resolveXmbColumns(6))
        assertEquals(4, resolveXmbColumns(8))
    }

    @Test
    fun `computeCarouselCardPose elevates focused card to Plane 3 and tilts neighbors on Plane 2`() {
        val focused = computeCarouselCardPose(offset = 0, isFocused = true)
        assertEquals(1.12f, focused.scale, 0.001f)
        assertEquals(0f, focused.rotationYDeg, 0.001f)
        assertEquals(1f, focused.alpha, 0.001f)
        assertEquals(SbsDepthPlane.FOCUSED_GAME, focused.depthPlane)

        val rightNeighbor = computeCarouselCardPose(offset = 1, isFocused = false)
        assertEquals(0.92f, rightNeighbor.scale, 0.001f)
        assertEquals(-16f, rightNeighbor.rotationYDeg, 0.001f)
        assertEquals(SbsDepthPlane.BACKGROUND_ROWS, rightNeighbor.depthPlane)
        assertTrue(rightNeighbor.alpha < focused.alpha)

        val leftNeighbor = computeCarouselCardPose(offset = -1, isFocused = false)
        assertEquals(16f, leftNeighbor.rotationYDeg, 0.001f)
        assertEquals(SbsDepthPlane.BACKGROUND_ROWS, leftNeighbor.depthPlane)

        val farNeighbor = computeCarouselCardPose(offset = 2, isFocused = false)
        assertEquals(0.78f, farNeighbor.scale, 0.001f)
        assertEquals(-32f, farNeighbor.rotationYDeg, 0.001f)
        assertTrue(farNeighbor.alpha < rightNeighbor.alpha)
    }

    @Test
    fun `resolveXmbItemPlane separates background rows, focused row, and popped focused game`() {
        assertEquals(
            SbsDepthPlane.BACKGROUND_ROWS,
            resolveXmbItemPlane(rowIdx = 0, focusedRow = 2, isFocusedGame = false),
        )
        assertEquals(
            SbsDepthPlane.FOCUSED_ROW,
            resolveXmbItemPlane(rowIdx = 2, focusedRow = 2, isFocusedGame = false),
        )
        assertEquals(
            SbsDepthPlane.FOCUSED_GAME,
            resolveXmbItemPlane(rowIdx = 2, focusedRow = 2, isFocusedGame = true),
        )
    }

    @Test
    fun `computeXmbRibbonScrollOffsetPx scrolls continuously row by row without page snapping`() {
        val rowPitch = 196f
        val topRest = 108f
        assertEquals(108f, computeXmbRibbonScrollOffsetPx(0, rowPitch, topRest), 0.001f)
        assertEquals(108f - 196f, computeXmbRibbonScrollOffsetPx(1, rowPitch, topRest), 0.001f)
        assertEquals(108f - 392f, computeXmbRibbonScrollOffsetPx(2, rowPitch, topRest), 0.001f)
        assertEquals(108f, computeXmbRibbonScrollOffsetPx(-3, rowPitch, topRest), 0.001f)
    }

    @Test
    fun `stepCarouselIndex and stepHomeCategory clamp cleanly at boundaries`() {
        assertEquals(0, stepCarouselIndex(currentIndex = 0, delta = -1, itemCount = 5))
        assertEquals(1, stepCarouselIndex(currentIndex = 0, delta = 1, itemCount = 5))
        assertEquals(4, stepCarouselIndex(currentIndex = 4, delta = 1, itemCount = 5))
        assertEquals(0, stepCarouselIndex(currentIndex = 2, delta = 1, itemCount = 0))

        assertEquals(XrHomeCategory.RECENT, stepHomeCategory(XrHomeCategory.RECENT, -1))
        assertEquals(XrHomeCategory.FAVORITES, stepHomeCategory(XrHomeCategory.RECENT, 1))
        assertEquals(XrHomeCategory.COLLECTIONS, stepHomeCategory(XrHomeCategory.COLLECTIONS, 1))
    }
}
