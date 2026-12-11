package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.Xr3DofMode
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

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

    @Test
    fun `hardware state events still drain when IMU polling is idle`() {
        assertFalse(
            shouldPollImu(
                threeDofMode = Xr3DofMode.ZERO_DOF,
                glanceDownEnabled = false,
                imuTelemetryEnabled = false,
            ),
        )
        assertTrue(shouldPollHardwareEvents(nativeSessionOpen = true))
        assertFalse(shouldPollHardwareEvents(nativeSessionOpen = false))
    }

    @Test
    fun `native adapter separates hardware event polling and cancels idle IMU timer`() {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/plugin/viturebeast/NativeVitureSdkAdapter.kt"),
                File("plugins/viture-beast-plugin/src/main/java/dev/odindeck/plugin/viturebeast/NativeVitureSdkAdapter.kt"),
            )
        val source = candidates.firstOrNull { it.exists() }?.readText()
        assertTrue(source != null, "NativeVitureSdkAdapter.kt should be readable in unit tests")
        assertTrue(source!!.contains("hardwareEventPollTask"), "Hardware event polling must use its own task")
        assertTrue(source.contains("HARDWARE_EVENT_POLL_MS = 250L"), "Hardware event poll cadence should be 250ms")
        assertTrue(
            source.contains("imuPollTask?.cancel(false)") && source.contains("imuPollTask = null"),
            "Idle IMU polling must cancel and null imuPollTask so 0Hz wakeups occur when idle",
        )
        val syncImuBody =
            Regex("""private fun syncImuPollingLocked\(\)\s*\{.*?\n\s{4}\}""", RegexOption.DOT_MATCHES_ALL)
                .find(source)
                ?.value
                .orEmpty()
        assertTrue(syncImuBody.isNotEmpty(), "syncImuPollingLocked should exist")
        assertFalse(
            syncImuBody.contains("drainHardwareStateEvents()"),
            "drainHardwareStateEvents() must not be gated inside syncImuPollingLocked()",
        )
    }
}
