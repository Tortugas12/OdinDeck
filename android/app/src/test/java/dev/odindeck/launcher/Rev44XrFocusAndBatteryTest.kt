package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.ui.companion.resolveCompanionTelemetryIntervalMs
import dev.odindeck.launcher.ui.components.QuickConsoleSection
import dev.odindeck.launcher.ui.components.resolveQuickConsoleSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev44XrFocusAndBatteryTest {
    @Test
    fun `resolveQuickConsoleSections includes XR_CONTROLS when showXrControls is true and omits when false`() {
        val withXr =
            resolveQuickConsoleSections(
                isScraping = false,
                showPcStreaming = false,
                showDisplays = true,
                showMedia = false,
                showXrControls = true,
            )
        assertTrue(QuickConsoleSection.XR_CONTROLS in withXr)
        assertEquals(
            listOf(
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.XR_CONTROLS,
                QuickConsoleSection.DISPLAYS,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            withXr,
        )

        val withoutXr =
            resolveQuickConsoleSections(
                isScraping = false,
                showPcStreaming = false,
                showDisplays = true,
                showMedia = false,
                showXrControls = false,
            )
        assertFalse(QuickConsoleSection.XR_CONTROLS in withoutXr)
    }

    @Test
    fun `resolveCompanionTelemetryIntervalMs gates polling strictly to IN_GAME Telemetry and Artwork tabs`() {
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.BROWSING, "Telemetry"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.BROWSING, "Artwork"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.BLACKOUT, "Telemetry"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.YIELDED, "Telemetry"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.DISCONNECTED, "Telemetry"))

        assertEquals(1_000L, resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "Telemetry"))
        assertEquals(5_000L, resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "Artwork"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "Media"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "RA"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "Controls"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, "VITURE Beast"))
        assertNull(resolveCompanionTelemetryIntervalMs(CompanionMode.IN_GAME, null))
    }
}
