package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.Xr3DofMode
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev47ImuSleepGateTest {
    @Test
    fun `idle 0DoF pauses IMU polling when telemetry is off`() {
        assertFalse(
            shouldPollImu(
                threeDofMode = Xr3DofMode.ZERO_DOF,
                glanceDownEnabled = true,
                imuTelemetryEnabled = false,
            ),
        )
        assertFalse(
            shouldPollImu(
                threeDofMode = Xr3DofMode.SMOOTH_FOLLOW,
                glanceDownEnabled = true,
                imuTelemetryEnabled = false,
            ),
        )
    }

    @Test
    fun `ANCHOR mode polls IMU only when glanceDown or telemetry is enabled`() {
        assertTrue(
            shouldPollImu(
                threeDofMode = Xr3DofMode.ANCHOR,
                glanceDownEnabled = true,
                imuTelemetryEnabled = false,
            ),
        )
        assertFalse(
            shouldPollImu(
                threeDofMode = Xr3DofMode.ANCHOR,
                glanceDownEnabled = false,
                imuTelemetryEnabled = false,
            ),
        )
    }

    @Test
    fun `live IMU telemetry enables polling regardless of 3DoF mode`() {
        Xr3DofMode.entries.forEach { mode ->
            assertTrue(
                shouldPollImu(
                    threeDofMode = mode,
                    glanceDownEnabled = false,
                    imuTelemetryEnabled = true,
                ),
            )
        }
    }
}
