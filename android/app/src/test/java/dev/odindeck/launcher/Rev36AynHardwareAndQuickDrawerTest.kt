package dev.odindeck.launcher

import dev.odindeck.launcher.core.device.AynFanMode
import dev.odindeck.launcher.core.device.AynHardwareController
import dev.odindeck.launcher.core.device.AynPerformanceMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev36AynHardwareAndQuickDrawerTest {
    @Test
    fun `performance mode cycles cleanly and resolves known sys values`() {
        assertEquals(AynPerformanceMode.PERFORMANCE, AynPerformanceMode.STANDARD.next())
        assertEquals(AynPerformanceMode.HIGH_PERFORMANCE, AynPerformanceMode.PERFORMANCE.next())
        assertEquals(AynPerformanceMode.STANDARD, AynPerformanceMode.HIGH_PERFORMANCE.next())

        assertEquals(AynPerformanceMode.STANDARD, AynPerformanceMode.fromSysValue(0))
        assertEquals(AynPerformanceMode.PERFORMANCE, AynPerformanceMode.fromSysValue(1))
        assertEquals(AynPerformanceMode.HIGH_PERFORMANCE, AynPerformanceMode.fromSysValue(2))
        assertNull(AynPerformanceMode.fromSysValue(99))
    }

    @Test
    fun `thermal safety guard promotes unsafe fan modes for performance and high performance`() {
        // Standard allows all fan modes
        assertEquals(AynFanMode.OFF, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.STANDARD, AynFanMode.OFF))
        assertEquals(AynFanMode.QUIET, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.STANDARD, AynFanMode.QUIET))

        // Performance disallows OFF -> SMART
        assertEquals(AynFanMode.SMART, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.PERFORMANCE, AynFanMode.OFF))
        assertEquals(AynFanMode.QUIET, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.PERFORMANCE, AynFanMode.QUIET))

        // High Performance disallows OFF and QUIET -> SMART
        assertEquals(AynFanMode.SMART, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.OFF))
        assertEquals(AynFanMode.SMART, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.QUIET))
        assertEquals(AynFanMode.SPORT, AynHardwareController.resolveSafeFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.SPORT))
    }

    @Test
    fun `nextFanMode cycles only legal modes for active performance profile`() {
        assertEquals(AynFanMode.QUIET, AynHardwareController.nextFanMode(AynPerformanceMode.STANDARD, AynFanMode.OFF))
        assertEquals(AynFanMode.OFF, AynHardwareController.nextFanMode(AynPerformanceMode.STANDARD, AynFanMode.SPORT))

        assertEquals(AynFanMode.SMART, AynHardwareController.nextFanMode(AynPerformanceMode.PERFORMANCE, AynFanMode.QUIET))
        assertEquals(AynFanMode.QUIET, AynHardwareController.nextFanMode(AynPerformanceMode.PERFORMANCE, AynFanMode.SPORT))

        assertEquals(AynFanMode.SPORT, AynHardwareController.nextFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.SMART))
        assertEquals(AynFanMode.SMART, AynHardwareController.nextFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.SPORT))
        assertEquals(AynFanMode.SMART, AynHardwareController.nextFanMode(AynPerformanceMode.HIGH_PERFORMANCE, AynFanMode.OFF))
    }
}
