package dev.odindeck.launcher

import dev.odindeck.launcher.ui.companion.browsingCompanionLabelsFor
import dev.odindeck.launcher.ui.components.QuickConsoleSection
import dev.odindeck.launcher.ui.components.QuickToggleId
import dev.odindeck.launcher.ui.components.resolveQuickConsoleSections
import dev.odindeck.launcher.ui.components.resolveQuickToggleGrid
import dev.odindeck.launcher.ui.components.resolveVpnTileLabel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Rev39QuickConsoleAndCompanionXrTest {
    @Test
    fun `resolveQuickToggleGrid returns 2x3 layout on non-AYN devices`() {
        assertEquals(
            listOf(
                listOf(QuickToggleId.WIFI, QuickToggleId.BLUETOOTH, QuickToggleId.VPN_OR_TAILSCALE),
                listOf(QuickToggleId.ROTATION, QuickToggleId.CAST, QuickToggleId.DND),
            ),
            resolveQuickToggleGrid(aynSupported = false),
        )
    }

    @Test
    fun `resolveQuickToggleGrid returns 3x3 layout on AYN devices`() {
        assertEquals(
            listOf(
                listOf(QuickToggleId.WIFI, QuickToggleId.BLUETOOTH, QuickToggleId.VPN_OR_TAILSCALE),
                listOf(QuickToggleId.ROTATION, QuickToggleId.CAST, QuickToggleId.DND),
                listOf(QuickToggleId.AYN_PERF, QuickToggleId.AYN_FAN, QuickToggleId.AYN_BYPASS),
            ),
            resolveQuickToggleGrid(aynSupported = true),
        )
    }

    @Test
    fun `resolveVpnTileLabel returns Tailscale when installed and VPN otherwise`() {
        assertEquals("Tailscale", resolveVpnTileLabel(tailscaleInstalled = true))
        assertEquals("VPN", resolveVpnTileLabel(tailscaleInstalled = false))
    }

    @Test
    fun `resolveQuickConsoleSections enforces deterministic section order`() {
        assertEquals(
            listOf(
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            resolveQuickConsoleSections(isScraping = false, showPcStreaming = false, showDisplays = false),
        )
        assertEquals(
            listOf(
                QuickConsoleSection.ACTIVE_SCRAPE,
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.PC_STREAMING,
                QuickConsoleSection.DISPLAYS,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            resolveQuickConsoleSections(isScraping = true, showPcStreaming = true, showDisplays = true),
        )
        assertEquals(
            listOf(
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.PC_STREAMING,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            resolveQuickConsoleSections(isScraping = false, showPcStreaming = true, showDisplays = false),
        )
    }

    @Test
    fun `browsingCompanionLabelsFor puts VITURE Beast on Page 0 when XR connected`() {
        assertEquals(listOf("VITURE Beast", "Inspector"), browsingCompanionLabelsFor(hasXrBeast = true))
        assertEquals(listOf("Inspector"), browsingCompanionLabelsFor(hasXrBeast = false))
    }
}
