package dev.odindeck.launcher

import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.components.AssignCollectionsInitialFocusTarget
import dev.odindeck.launcher.ui.components.QuickConsoleSection
import dev.odindeck.launcher.ui.components.resolveAssignCollectionsInitialFocusTarget
import dev.odindeck.launcher.ui.components.resolveQuickConsoleSections
import dev.odindeck.launcher.ui.library.resolveVisibleFocusTargetIndex
import dev.odindeck.launcher.ui.xr.computeCarouselCardPose
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev59FocusAndXrPolishTest {
    @Test
    fun `XR-07 computeCarouselCardPose returns FOCUSED_GAME for focused card`() {
        val focusedByOffset = computeCarouselCardPose(offset = 0, isFocused = false)
        assertEquals(SbsDepthPlane.FOCUSED_GAME, focusedByOffset.depthPlane)

        val focusedExplicit = computeCarouselCardPose(offset = 1, isFocused = true)
        assertEquals(SbsDepthPlane.FOCUSED_GAME, focusedExplicit.depthPlane)

        val sideCard = computeCarouselCardPose(offset = 1, isFocused = false)
        assertEquals(SbsDepthPlane.BACKGROUND_ROWS, sideCard.depthPlane)
    }

    @Test
    fun `XR-11 QuickConsoleSection XR_CONTROLS is gated on connected XR state`() {
        val withXr =
            resolveQuickConsoleSections(
                isScraping = false,
                showXrControls = true,
                showPcStreaming = false,
                showDisplays = true,
            )
        assertTrue(QuickConsoleSection.XR_CONTROLS in withXr)

        val withoutXr =
            resolveQuickConsoleSections(
                isScraping = false,
                showXrControls = false,
                showPcStreaming = false,
                showDisplays = false,
            )
        assertFalse(QuickConsoleSection.XR_CONTROLS in withoutXr)
    }

    @Test
    fun `FOC-07 AssignGameCollectionsDialog targets new name field when collections list is empty`() {
        assertEquals(
            AssignCollectionsInitialFocusTarget.NEW_NAME_FIELD,
            resolveAssignCollectionsInitialFocusTarget(hasCollections = false),
        )
        assertEquals(
            AssignCollectionsInitialFocusTarget.FIRST_COLLECTION_TOGGLE,
            resolveAssignCollectionsInitialFocusTarget(hasCollections = true),
        )
    }

    @Test
    fun `FOC-10 resolveVisibleFocusTargetIndex falls back to first visible item when preferred scrolled off-screen`() {
        assertEquals(
            12,
            resolveVisibleFocusTargetIndex(
                preferredIndex = 2,
                visibleIndices = listOf(12, 13, 14, 15),
                firstVisibleIndex = 12,
                itemCount = 30,
            ),
        )
        assertEquals(
            14,
            resolveVisibleFocusTargetIndex(
                preferredIndex = 14,
                visibleIndices = listOf(12, 13, 14, 15),
                firstVisibleIndex = 12,
                itemCount = 30,
            ),
        )
        assertEquals(
            -1,
            resolveVisibleFocusTargetIndex(
                preferredIndex = 0,
                visibleIndices = emptyList(),
                firstVisibleIndex = 0,
                itemCount = 0,
            ),
        )
    }
}
