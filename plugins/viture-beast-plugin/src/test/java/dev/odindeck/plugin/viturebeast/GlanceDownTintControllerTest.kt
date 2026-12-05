package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.Xr3DofMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GlanceDownTintControllerTest {
    @Test
    fun `pitch below trigger turns transparent only after debounce`() {
        val c = GlanceDownTintController()
        assertFalse(c.onPitchSample(-25f, 0).changed)
        assertFalse(c.onPitchSample(-25f, 249).changed)
        val t = c.onPitchSample(-25f, 250)
        assertTrue(t.changed)
        assertTrue(t.isTransparent)
    }

    @Test
    fun `brief head bobbing does not flicker`() {
        val c = GlanceDownTintController()
        c.onPitchSample(-30f, 0)
        c.onPitchSample(-5f, 100)
        c.onPitchSample(-30f, 150)
        assertFalse(c.onPitchSample(-30f, 300).changed)
        assertTrue(c.onPitchSample(-30f, 400).changed)
    }

    @Test
    fun `hysteresis band holds transparent state`() {
        val c = GlanceDownTintController()
        c.onPitchSample(-30f, 0)
        c.onPitchSample(-30f, 250)
        listOf(-20f, -16f, -15f).forEachIndexed { i, p ->
            val t = c.onPitchSample(p, 1000L + i * 500)
            assertFalse(t.changed)
            assertTrue(t.isTransparent)
        }
    }

    @Test
    fun `looking back up at minus 14 for debounce restores`() {
        val c = GlanceDownTintController()
        c.onPitchSample(-30f, 0)
        c.onPitchSample(-30f, 250)
        assertFalse(c.onPitchSample(-14f, 1000).changed)
        val t = c.onPitchSample(-14f, 1250)
        assertTrue(t.changed)
        assertFalse(t.isTransparent)
    }

    @Test
    fun `disabling config resets cleanly`() {
        val c = GlanceDownTintController()
        c.onPitchSample(-30f, 0)
        c.onPitchSample(-30f, 250)
        c.updateConfig(GlanceDownConfig(enabled = false))
        val t = c.onPitchSample(-40f, 500)
        assertFalse(t.isTransparent)
        assertFalse(t.changed)
        c.updateConfig(GlanceDownConfig(enabled = true))
        assertFalse(c.onPitchSample(-40f, 600).changed)
    }

    @Test
    fun `anchor only gating ignores pitch when inactive and restores on exit`() {
        val c = GlanceDownTintController(initialAnchorActive = false)
        assertFalse(c.onPitchSample(-35f, 0).changed)
        assertFalse(c.onPitchSample(-35f, 500).isTransparent)

        val entered = c.setAnchorModeActive(active = true, currentPitchDeg = 0f, hasImuSample = true)
        assertTrue(entered.baselineUpdated)
        c.onPitchSample(-25f, 1000)
        val triggered = c.onPitchSample(-25f, 1250)
        assertTrue(triggered.changed)
        assertTrue(triggered.isTransparent)

        val exited = c.setAnchorModeActive(active = false)
        assertTrue(exited.changed)
        assertFalse(exited.isTransparent)
    }

    @Test
    fun `reclined recenter shifts baseline and evaluates relative pitch`() {
        val c = GlanceDownTintController(initialAnchorActive = true)
        val recentered = c.recenter(currentPitchDeg = 20f)
        assertTrue(recentered.baselineUpdated)
        assertEquals(20f, c.currentBaselinePitchDeg())

        // -10 deg absolute is -30 deg relative to +20 deg baseline -> triggers glance-down.
        assertFalse(c.onPitchSample(-10f, 0).changed)
        val down = c.onPitchSample(-10f, 250)
        assertTrue(down.changed)
        assertTrue(down.isTransparent)

        // +6 deg absolute is -14 deg relative -> meets release threshold (-22 + 8 = -14).
        assertFalse(c.onPitchSample(6f, 500).changed)
        val up = c.onPitchSample(6f, 750)
        assertTrue(up.changed)
        assertFalse(up.isTransparent)
    }

    @Test
    fun `entering anchor before first imu sample captures baseline on first sample`() {
        val c = GlanceDownTintController(initialAnchorActive = false)
        val entered = c.setAnchorModeActive(active = true, currentPitchDeg = 0f, hasImuSample = false)
        assertTrue(entered.baselineUpdated)

        val first = c.onPitchSample(15f, 100)
        assertTrue(first.baselineUpdated)
        assertFalse(first.isTransparent)
        assertEquals(15f, c.currentBaselinePitchDeg())

        // -10 deg absolute is -25 deg relative to +15 deg baseline -> triggers after debounce.
        assertFalse(c.onPitchSample(-10f, 200).changed)
        val triggered = c.onPitchSample(-10f, 450)
        assertTrue(triggered.changed)
        assertTrue(triggered.isTransparent)
    }

    @Test
    fun `shortestAngleDeltaDeg wraps cleanly across plus minus 180 boundary`() {
        assertEquals(-25f, shortestAngleDeltaDeg(currentDeg = 165f, baselineDeg = -170f), 0.001f)
        assertEquals(25f, shortestAngleDeltaDeg(currentDeg = -170f, baselineDeg = 165f), 0.001f)

        val c = GlanceDownTintController(initialAnchorActive = true)
        c.recenter(currentPitchDeg = -170f)
        assertFalse(c.onPitchSample(165f, 0).changed)
        val triggered = c.onPitchSample(165f, 250)
        assertTrue(triggered.changed)
        assertTrue(triggered.isTransparent)
    }

    @Test
    fun `decodeNativeDof maps hardware callback integers cleanly`() {
        assertEquals(Xr3DofMode.ZERO_DOF, VitureBeastProtocolMapper.decodeNativeDof(0))
        assertEquals(Xr3DofMode.ANCHOR, VitureBeastProtocolMapper.decodeNativeDof(1))
        assertEquals(Xr3DofMode.SMOOTH_FOLLOW, VitureBeastProtocolMapper.decodeNativeDof(2))
        assertNull(VitureBeastProtocolMapper.decodeNativeDof(-1))
        assertNull(VitureBeastProtocolMapper.decodeNativeDof(99))
    }
}
