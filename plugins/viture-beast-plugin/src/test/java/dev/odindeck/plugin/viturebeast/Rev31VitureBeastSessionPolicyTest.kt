package dev.odindeck.plugin.viturebeast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev31VitureBeastSessionPolicyTest {
    @Test
    fun `launcher SBS ON and 2D game launch forces 2D and restores SBS on exit`() {
        val target = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(launchIn3dSbs = false)
        assertFalse(target)
        assertEquals(true, VitureGameSessionSbsPolicy.resolveSbsOnExit(sbsStateBeforeGame = true, currentSbsActive = target))
    }

    @Test
    fun `launcher SBS OFF and 3D game launch enables SBS and restores 2D on exit`() {
        val target = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(launchIn3dSbs = true)
        assertTrue(target)
        assertEquals(false, VitureGameSessionSbsPolicy.resolveSbsOnExit(sbsStateBeforeGame = false, currentSbsActive = target))
    }

    @Test
    fun `launcher SBS ON and 3D game launch skips redundant exit toggle`() {
        val target = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(launchIn3dSbs = true)
        assertTrue(target)
        assertNull(VitureGameSessionSbsPolicy.resolveSbsOnExit(sbsStateBeforeGame = true, currentSbsActive = target))
    }

    @Test
    fun `launcher SBS OFF and 2D game launch skips redundant exit toggle`() {
        val target = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(launchIn3dSbs = false)
        assertFalse(target)
        assertNull(VitureGameSessionSbsPolicy.resolveSbsOnExit(sbsStateBeforeGame = false, currentSbsActive = target))
    }

    @Test
    fun `decodeHardwareWearStatus maps unsupported off-head and worn values`() {
        assertEquals(false to true, decodeHardwareWearStatus(-1))
        assertEquals(true to false, decodeHardwareWearStatus(0))
        assertEquals(true to true, decodeHardwareWearStatus(1))
    }

    @Test
    fun `imu telemetry gate defaults false and resets when callbacks drop to zero`() {
        val gate = VitureImuTelemetryGate()
        assertFalse(gate.isEnabled)
        assertFalse(gate.shouldDispatchBinderSample())

        gate.setEnabled(true)
        assertTrue(gate.isEnabled)
        assertTrue(gate.shouldDispatchBinderSample())

        gate.onCallbackCountChanged(1)
        assertTrue(gate.shouldDispatchBinderSample())

        gate.onCallbackCountChanged(0)
        assertFalse(gate.isEnabled)
        assertFalse(gate.shouldDispatchBinderSample())

        gate.setEnabled(true)
        assertTrue(gate.shouldDispatchBinderSample())
        gate.setEnabled(false)
        assertFalse(gate.shouldDispatchBinderSample())
    }
}
