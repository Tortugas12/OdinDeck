package dev.odindeck.plugin.viturebeast

import org.junit.jupiter.api.Assertions.assertFalse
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
}
