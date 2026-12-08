package dev.odindeck.launcher

import dev.odindeck.launcher.core.plugin.ImuTelemetryDemandTracker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev35ImuGatingAndStabilityTest {
    @Test
    fun `imu telemetry demand tracker transitions only on zero-to-nonzero and nonzero-to-zero`() {
        val tracker = ImuTelemetryDemandTracker()
        assertFalse(tracker.isEnabled)

        assertEquals(true, tracker.setEnabled(true))
        assertTrue(tracker.isEnabled)

        assertNull(tracker.setEnabled(true))
        assertTrue(tracker.isEnabled)

        assertNull(tracker.setEnabled(false))
        assertTrue(tracker.isEnabled)

        assertEquals(false, tracker.setEnabled(false))
        assertFalse(tracker.isEnabled)

        assertNull(tracker.setEnabled(false))
        assertFalse(tracker.isEnabled)

        assertEquals(true, tracker.setEnabled(true))
        tracker.reset()
        assertFalse(tracker.isEnabled)
    }
}
