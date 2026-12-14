package dev.odindeck.launcher

import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.SbsStereoLayerController
import dev.odindeck.launcher.ui.companion.resolveSbsParallaxDp
import dev.odindeck.launcher.ui.companion.resolveSbsViewportActive
import dev.odindeck.launcher.ui.companion.sbsDepthLabel
import dev.odindeck.launcher.ui.companion.shouldFinishExternalMainActivity
import dev.odindeck.launcher.ui.companion.stepSbsDepth
import dev.odindeck.launcher.ui.components.CYCLABLE_3DOF_MODES
import dev.odindeck.launcher.ui.components.threeDofLabel
import dev.odindeck.launcher.ui.settings.formatWearStatusText
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev31SbsUiAndControlsTest {
    @Test
    fun `resolveSbsViewportActive requires both active 3D SBS session and wide external display`() {
        assertTrue(resolveSbsViewportActive(is3dSbsActive = true, isExternalDisplaySbsWide = true))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = true, isExternalDisplaySbsWide = false))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = false, isExternalDisplaySbsWide = true))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = false, isExternalDisplaySbsWide = false))
    }

    @Test
    fun `sbs depth helpers clamp steps and map labels and parallax`() {
        assertEquals(0, stepSbsDepth(0, -1))
        assertEquals(1, stepSbsDepth(0, 1))
        assertEquals(2, stepSbsDepth(3, -1))
        assertEquals(3, stepSbsDepth(3, 1))

        assertEquals("Off", sbsDepthLabel(0))
        assertEquals("Low", sbsDepthLabel(1))
        assertEquals("Med", sbsDepthLabel(2))
        assertEquals("High", sbsDepthLabel(3))
        assertEquals("Off", sbsDepthLabel(-5))
        assertEquals("High", sbsDepthLabel(99))

        assertEquals(0f, resolveSbsParallaxDp(0))
        assertEquals(4f, resolveSbsParallaxDp(1))
        assertEquals(8f, resolveSbsParallaxDp(2))
        assertEquals(14f, resolveSbsParallaxDp(3))
        assertEquals(0f, resolveSbsParallaxDp(-1))
        assertEquals(14f, resolveSbsParallaxDp(10))
    }

    @Test
    fun `cyclable 3DoF modes expose strictly 0DoF Anchor and Smooth Follow without duplicate float mode`() {
        assertEquals(
            listOf(Xr3DofMode.ZERO_DOF, Xr3DofMode.ANCHOR, Xr3DofMode.SMOOTH_FOLLOW),
            CYCLABLE_3DOF_MODES,
        )
        assertEquals("0DoF", threeDofLabel(Xr3DofMode.ZERO_DOF))
        assertEquals("Anchor", threeDofLabel(Xr3DofMode.ANCHOR))
        assertEquals("Smooth Follow", threeDofLabel(Xr3DofMode.SMOOTH_FOLLOW))
    }

    @Test
    fun `shouldFinishExternalMainActivity finishes when glasses are not worn and stays open while worn`() {
        val wornBrowsing =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                activeGame = null,
                isGlassesWornDebounced = true,
            )
        assertFalse(
            shouldFinishExternalMainActivity(
                state = wornBrowsing,
                hostedDisplayId = 2,
                autoRouteEnabled = true,
            ),
        )
        assertTrue(
            shouldFinishExternalMainActivity(
                state = wornBrowsing.copy(isGlassesWornDebounced = false),
                hostedDisplayId = 2,
                autoRouteEnabled = true,
            ),
        )
    }

    @Test
    fun `formatWearStatusText covers worn off-head unsupported and disconnected states`() {
        assertEquals(
            "Wear Detection: Active (Glasses worn)",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = true),
            ),
        )
        assertEquals(
            "Wear Detection: Off-head (Routed to handheld)",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
            ),
        )
        assertEquals(
            "Wear Detection: Requires Beast firmware & SDK update",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = false, isWorn = true),
            ),
        )
        assertEquals(
            "Wear Detection: Flips launcher to handheld when glasses are removed (running games stay untouched).",
            formatWearStatusText(null),
        )
        assertEquals(
            "Wear Detection: Flips launcher to handheld when glasses are removed (running games stay untouched).",
            formatWearStatusText(XrDeviceStateDto(isConnected = false)),
        )
    }

    @Test
    fun `SbsStereoLayerController skips bucket rebuilds on unchanged animation frames and suppresses outer notifyDirty`() {
        val layer = mockk<GraphicsLayer>(relaxed = true)
        val graphicsContext = mockk<GraphicsContext>(relaxed = true)
        every { graphicsContext.createGraphicsLayer() } returns layer
        val drawScope = mockk<ContentDrawScope>(relaxed = true)

        val controller = SbsStereoLayerController(graphicsContext)
        assertFalse(controller.bucketsDirty)
        assertFalse(controller.rebuildPlaneBuckets())

        val nodeId = Any()
        controller.recordIntoPlane(SbsDepthPlane.OVERLAY, nodeId, null, drawScope)
        assertTrue(controller.bucketsDirty)
        assertTrue(controller.rebuildPlaneBuckets())
        assertFalse(controller.bucketsDirty)
        assertEquals(1, controller.bucketFor(SbsDepthPlane.OVERLAY).size)

        // Repeated animation frame on the same plane must NOT mark buckets dirty
        controller.recordIntoPlane(SbsDepthPlane.OVERLAY, nodeId, null, drawScope)
        assertFalse(controller.bucketsDirty)
        assertFalse(controller.rebuildPlaneBuckets())

        // Changing plane or releasing node marks buckets dirty again
        controller.recordIntoPlane(SbsDepthPlane.HUD_ANCHOR, nodeId, null, drawScope)
        assertTrue(controller.bucketsDirty)
        assertTrue(controller.rebuildPlaneBuckets())
        assertEquals(1, controller.bucketFor(SbsDepthPlane.HUD_ANCHOR).size)
        assertEquals(0, controller.bucketFor(SbsDepthPlane.OVERLAY).size)

        // Outer compositing guard suppresses notifyDirty()
        val revBeforeOuter = controller.compositeRevision
        controller.isCompositingOuter = true
        controller.notifyDirty()
        assertEquals(revBeforeOuter, controller.compositeRevision)
        controller.isCompositingOuter = false
        controller.notifyDirty()
        assertEquals(revBeforeOuter + 1L, controller.compositeRevision)

        controller.releaseNode(nodeId)
        assertTrue(controller.bucketsDirty)
        assertTrue(controller.rebuildPlaneBuckets())
        assertEquals(0, controller.bucketFor(SbsDepthPlane.HUD_ANCHOR).size)
    }
}
