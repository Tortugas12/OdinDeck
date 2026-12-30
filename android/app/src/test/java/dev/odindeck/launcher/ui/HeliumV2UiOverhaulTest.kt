package dev.odindeck.launcher.ui

import dev.odindeck.launcher.ui.components.FLOATING_DOCK_CLEARANCE_DP
import dev.odindeck.launcher.ui.components.GAMEPAD_HINT_BAR_HEIGHT_DP
import dev.odindeck.launcher.ui.components.resolveBannerBottomPaddingDp
import dev.odindeck.launcher.ui.components.resolveFloatingDockBottomOffsetDp
import dev.odindeck.launcher.ui.components.resolveFloatingDockClearanceDp
import dev.odindeck.launcher.ui.components.shouldShowDockOnMainDisplay
import dev.odindeck.launcher.ui.home.shouldUseMediaStreamingHome
import dev.odindeck.launcher.ui.input.HorizontalTabSwipeDirection
import dev.odindeck.launcher.ui.input.classifyHorizontalTabSwipe
import dev.odindeck.launcher.ui.input.shouldShowGamepadHintBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeliumV2UiOverhaulTest {
    @Test
    fun `classifyHorizontalTabSwipe detects dominant left and right swipes`() {
        assertEquals(HorizontalTabSwipeDirection.PREV, classifyHorizontalTabSwipe(dx = 120f, dy = 10f, thresholdPx = 60f))
        assertEquals(HorizontalTabSwipeDirection.NEXT, classifyHorizontalTabSwipe(dx = -120f, dy = 10f, thresholdPx = 60f))
        assertNull(classifyHorizontalTabSwipe(dx = 30f, dy = 5f, thresholdPx = 60f))
        assertNull(classifyHorizontalTabSwipe(dx = 80f, dy = 80f, thresholdPx = 60f))
        assertNull(classifyHorizontalTabSwipe(dx = 100f, dy = 0f, thresholdPx = 0f))
    }

    @Test
    fun `shouldAnimatePagerToTarget guards against active user scroll`() {
        assertTrue(shouldAnimatePagerToTarget(targetPage = 2, currentPage = 1, isScrollInProgress = false))
        assertFalse(shouldAnimatePagerToTarget(targetPage = 1, currentPage = 1, isScrollInProgress = false))
        assertFalse(shouldAnimatePagerToTarget(targetPage = 2, currentPage = 1, isScrollInProgress = true))
    }

    @Test
    fun `shouldUseMediaStreamingHome activates only without games when media or streaming exist`() {
        assertTrue(shouldUseMediaStreamingHome(hasGames = false, continueWatchingCount = 1, streamingServiceCount = 0))
        assertTrue(shouldUseMediaStreamingHome(hasGames = false, continueWatchingCount = 0, streamingServiceCount = 2))
        assertFalse(shouldUseMediaStreamingHome(hasGames = false, continueWatchingCount = 0, streamingServiceCount = 0))
        assertFalse(shouldUseMediaStreamingHome(hasGames = true, continueWatchingCount = 3, streamingServiceCount = 3))
    }

    @Test
    fun `shouldShowGamepadHintBar shows only when physical gamepad is connected and unhidden`() {
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = true))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = false))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = true))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = false))
    }

    @Test
    fun `dock routing hides main dock when disabled or companion display is active`() {
        assertTrue(shouldShowDockOnMainDisplay(baseVisible = true, dockEnabled = true, hasCompanionDisplay = false))
        assertFalse(shouldShowDockOnMainDisplay(baseVisible = true, dockEnabled = false, hasCompanionDisplay = false))
        assertFalse(shouldShowDockOnMainDisplay(baseVisible = true, dockEnabled = true, hasCompanionDisplay = true))
        assertFalse(shouldShowDockOnMainDisplay(baseVisible = false, dockEnabled = true, hasCompanionDisplay = false))
    }

    @Test
    fun `floating dock bottom offset and clearance account for visible hint bar`() {
        assertEquals(0, resolveFloatingDockBottomOffsetDp(showHintBar = false))
        assertEquals(GAMEPAD_HINT_BAR_HEIGHT_DP, resolveFloatingDockBottomOffsetDp(showHintBar = true))
        assertEquals(0, resolveFloatingDockClearanceDp(showDockOnMain = false, showHintBar = true))
        assertEquals(FLOATING_DOCK_CLEARANCE_DP, resolveFloatingDockClearanceDp(showDockOnMain = true, showHintBar = false))
        assertEquals(
            FLOATING_DOCK_CLEARANCE_DP + GAMEPAD_HINT_BAR_HEIGHT_DP,
            resolveFloatingDockClearanceDp(showDockOnMain = true, showHintBar = true),
        )
    }

    @Test
    fun `a banner stays above the dock`() {
        assertEquals(48, resolveBannerBottomPaddingDp(dockClearanceDp = 0))
        val clearance = resolveFloatingDockClearanceDp(showDockOnMain = true, showHintBar = true)
        assertEquals(clearance, resolveBannerBottomPaddingDp(clearance))
    }
}
