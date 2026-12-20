package dev.odindeck.launcher

import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.components.resolveDrawerStereoHorizontalPaddingDp
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev58FocusAndXrUiTest {
    @Test
    fun `activeDrawer peels before full-page hasMediaDetailOpen without blocking main stage`() {
        val modalWithMediaAndDrawer =
            HostModalState(
                activeDrawer = ActiveDrawer.QUICK_CONSOLE,
                hasMediaDetailOpen = true,
            )

        assertFalse(modalWithMediaAndDrawer.hasBlockingDialog)
        assertTrue(modalWithMediaAndDrawer.hasAnyOpen)

        val afterFirstDismiss = HostNavCoordinator.dismissTopModalLayer(modalWithMediaAndDrawer)
        assertEquals(null, afterFirstDismiss.activeDrawer)
        assertTrue(afterFirstDismiss.hasMediaDetailOpen)
        assertFalse(afterFirstDismiss.hasAnyOpen)

        val afterSecondDismiss = HostNavCoordinator.dismissTopModalLayer(afterFirstDismiss)
        assertFalse(afterSecondDismiss.hasMediaDetailOpen)
        assertFalse(afterSecondDismiss.hasAnyOpen)
    }

    @Test
    fun `filter bar overlay focus recovery is suppressed when not active layer`() {
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = false,
                recoveryEpoch = 2,
                layerHasFocus = false,
            ),
        )
        assertTrue(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 2,
                layerHasFocus = false,
            ),
        )
    }

    @Test
    fun `drawer stereo horizontal padding enforces at least 24dp when 3D SBS is active`() {
        assertEquals(12, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = false, defaultDp = 12))
        assertEquals(16, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = false, defaultDp = 16))
        assertTrue(resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = true, defaultDp = 12) >= 24)
        assertTrue(resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = true, defaultDp = 16) >= 24)
        assertEquals(32, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = true, defaultDp = 32))
    }
}
