package dev.odindeck.launcher

import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.resolveSbsParallaxDp
import dev.odindeck.launcher.ui.companion.resolveSbsPlaneDisparityDp
import dev.odindeck.launcher.ui.companion.resolveSpatial3dLayoutActive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev40XrSpatialDepthAndLayoutTest {
    @Test
    fun `depth step 0 flattens all 6 stereo planes to zero disparity`() {
        SbsDepthPlane.entries.forEach { plane ->
            assertEquals(0f, resolveSbsPlaneDisparityDp(plane, 0), 0.001f)
        }
    }

    @Test
    fun `all 6 plane disparities match spec for steps 1 to 3`() {
        val expectedByPlane =
            mapOf(
                SbsDepthPlane.BACKDROP to listOf(0f, 0f, 0f),
                SbsDepthPlane.HUD_ANCHOR to listOf(2f, 3f, 5f),
                SbsDepthPlane.BACKGROUND_ROWS to listOf(4f, 6f, 9f),
                SbsDepthPlane.FOCUSED_ROW to listOf(7f, 11f, 16f),
                SbsDepthPlane.FOCUSED_GAME to listOf(11f, 17f, 24f),
                SbsDepthPlane.OVERLAY to listOf(15f, 23f, 32f),
            )
        expectedByPlane.forEach { (plane, expected) ->
            assertEquals(expected[0], resolveSbsPlaneDisparityDp(plane, 1), 0.001f)
            assertEquals(expected[1], resolveSbsPlaneDisparityDp(plane, 2), 0.001f)
            assertEquals(expected[2], resolveSbsPlaneDisparityDp(plane, 3), 0.001f)
        }
    }

    @Test
    fun `out of range depth steps clamp cleanly to 0 and 3`() {
        SbsDepthPlane.entries.forEach { plane ->
            assertEquals(
                resolveSbsPlaneDisparityDp(plane, 0),
                resolveSbsPlaneDisparityDp(plane, -5),
                0.001f,
            )
            assertEquals(
                resolveSbsPlaneDisparityDp(plane, 3),
                resolveSbsPlaneDisparityDp(plane, 99),
                0.001f,
            )
        }
    }

    @Test
    fun `plane disparities increase monotonically for positive depth steps`() {
        for (step in 1..3) {
            val backdrop = resolveSbsPlaneDisparityDp(SbsDepthPlane.BACKDROP, step)
            val hudAnchor = resolveSbsPlaneDisparityDp(SbsDepthPlane.HUD_ANCHOR, step)
            val backgroundRows = resolveSbsPlaneDisparityDp(SbsDepthPlane.BACKGROUND_ROWS, step)
            val focusedRow = resolveSbsPlaneDisparityDp(SbsDepthPlane.FOCUSED_ROW, step)
            val focusedGame = resolveSbsPlaneDisparityDp(SbsDepthPlane.FOCUSED_GAME, step)
            val overlay = resolveSbsPlaneDisparityDp(SbsDepthPlane.OVERLAY, step)
            assertTrue(backdrop <= hudAnchor)
            assertTrue(hudAnchor < backgroundRows)
            assertTrue(backgroundRows < focusedRow)
            assertTrue(focusedRow < focusedGame)
            assertTrue(focusedGame < overlay)
        }
    }

    @Test
    fun `spatial 3d layout activates only when both stereo and preference are enabled`() {
        assertTrue(resolveSpatial3dLayoutActive(isSbsStereoActive = true, xrSpatial3dLayoutEnabled = true))
        assertFalse(resolveSpatial3dLayoutActive(isSbsStereoActive = false, xrSpatial3dLayoutEnabled = true))
        assertFalse(resolveSpatial3dLayoutActive(isSbsStereoActive = true, xrSpatial3dLayoutEnabled = false))
        assertFalse(resolveSpatial3dLayoutActive(isSbsStereoActive = false, xrSpatial3dLayoutEnabled = false))
    }

    @Test
    fun `default launcher preferences enable spatial 3d layout and legacy parallax stays intact`() {
        assertTrue(LauncherPreferences().xrSpatial3dLayoutEnabled)
        assertEquals(0f, resolveSbsParallaxDp(0), 0.001f)
        assertEquals(4f, resolveSbsParallaxDp(1), 0.001f)
        assertEquals(8f, resolveSbsParallaxDp(2), 0.001f)
        assertEquals(14f, resolveSbsParallaxDp(3), 0.001f)
    }
}
