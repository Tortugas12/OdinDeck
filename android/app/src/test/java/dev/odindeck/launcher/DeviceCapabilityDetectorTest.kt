package dev.odindeck.launcher

import dev.odindeck.launcher.core.device.DeviceCapabilities
import dev.odindeck.launcher.core.device.DeviceCapabilityDetector
import dev.odindeck.launcher.core.device.PowerAction
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import dev.odindeck.launcher.ui.components.formatPerformanceHudLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityDetectorTest {
    @Test
    fun `power actions are strictly capability-gated`() {
        assertEquals(emptyList<PowerAction>(), DeviceCapabilityDetector.resolveAvailablePowerActions(DeviceCapabilities()))
        assertEquals(
            listOf(PowerAction.SLEEP_LOCK),
            DeviceCapabilityDetector.resolveAvailablePowerActions(DeviceCapabilities(hasShizuku = true)),
        )
        assertEquals(
            listOf(PowerAction.SLEEP_LOCK, PowerAction.REBOOT, PowerAction.POWER_OFF),
            DeviceCapabilityDetector.resolveAvailablePowerActions(DeviceCapabilities(hasRoot = true)),
        )
    }

    @Test
    fun `refresh rate cycles cleanly through supported display modes`() {
        assertNull(DeviceCapabilityDetector.resolveNextRefreshRateHz(listOf(60), 60))
        assertEquals(90, DeviceCapabilityDetector.resolveNextRefreshRateHz(listOf(60, 90, 120), 60))
        assertEquals(120, DeviceCapabilityDetector.resolveNextRefreshRateHz(listOf(60, 90, 120), 90))
        assertEquals(60, DeviceCapabilityDetector.resolveNextRefreshRateHz(listOf(60, 90, 120), 120))
    }

    @Test
    fun `performance HUD line formats battery, watts, temp, RAM, and FPS`() {
        val line =
            formatPerformanceHudLine(
                DeviceTelemetrySnapshot(
                    batteryPercent = 82,
                    watts = 6.4,
                    batteryTempC = 34f,
                    ramUsedMb = 4096,
                    ramTotalMb = 8192,
                    fps = 59.8f,
                ),
            )
        assertTrue(line.contains("60 FPS"))
        assertTrue(line.contains("82%"))
        assertTrue(line.contains("6.4W"))
        assertTrue(line.contains("34°C"))
        assertTrue(line.contains("RAM 4.0/8G"))
    }
}
