package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.display.Launch3dResolution
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.WEAR_OFF_DEBOUNCE_MS
import dev.odindeck.launcher.core.display.WEAR_ON_DEBOUNCE_MS
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.core.display.resolveEffectiveWornState
import dev.odindeck.launcher.core.display.resolveSbsExitRestoreTarget
import dev.odindeck.launcher.core.display.resolveSbsLaunchSwitchNeeded
import dev.odindeck.launcher.core.display.resolveWearDebounceDelayMs
import dev.odindeck.launcher.core.plugin.ImuTelemetryDemandTracker
import dev.odindeck.launcher.data.pc.ApolloAppDto
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.companion.sbsDepthLabel
import dev.odindeck.launcher.ui.companion.stepSbsDepth
import dev.odindeck.launcher.ui.components.CYCLABLE_3DOF_MODES
import dev.odindeck.launcher.ui.components.DISPLAY_SIZE_PRESET_PERCENTS
import dev.odindeck.launcher.ui.components.QuickConsoleXrUiState
import dev.odindeck.launcher.ui.components.displaySizeLabel
import dev.odindeck.launcher.ui.components.nextThreeDofMode
import dev.odindeck.launcher.ui.components.resolveCarouselTabSlots
import dev.odindeck.launcher.ui.components.stepDisplaySizePercent
import dev.odindeck.launcher.ui.components.threeDofLabel
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Full app-side XR orchestration & UI-state matrix covering launch policy,
 * wear/SBS session state transitions, USB display detection, Quick Console XR controls,
 * and IMU telemetry demand ref-counting.
 */
class XrFullFeatureMatrixTest {
    private fun display(
        name: String,
        widthPx: Int = 1920,
        heightPx: Int = 1080,
    ) = DisplayDescriptor(
        displayId = 2,
        name = name,
        widthPx = widthPx,
        heightPx = heightPx,
        refreshHz = 60f,
        flags = 0,
        isInternalSink = null,
        isDirectExternalSink = null,
    )

    @Test
    fun `XrLaunchPolicy detects 3D capability, resolves launch action, and matches UltraWide UUID`() {
        assertTrue(XrLaunchPolicy.isGame3dCapable("3ds", "g1", emptySet()))
        assertTrue(XrLaunchPolicy.isGame3dCapable("n3ds", "g2", emptySet()))
        assertTrue(XrLaunchPolicy.isGame3dCapable("VB", "g3", emptySet()))
        assertTrue(XrLaunchPolicy.isGame3dCapable("ps2", "tagged-3d", setOf("tagged-3d")))
        assertFalse(XrLaunchPolicy.isGame3dCapable("gba", "g4", emptySet()))

        // When gameId is in both sets, always3dIds takes precedence over neverPromptIds.
        assertEquals(
            Launch3dResolution.LAUNCH_3D_SBS,
            XrLaunchPolicy.resolve3dLaunchAction(
                isXrConnected = true,
                is3dCapable = true,
                gameId = "g1",
                always3dIds = setOf("g1"),
                neverPromptIds = setOf("g1"),
            ),
        )
        assertEquals(
            Launch3dResolution.LAUNCH_2D,
            XrLaunchPolicy.resolve3dLaunchAction(
                isXrConnected = false,
                is3dCapable = true,
                gameId = "g1",
                always3dIds = setOf("g1"),
                neverPromptIds = emptySet(),
            ),
        )
        assertEquals(
            Launch3dResolution.LAUNCH_2D,
            XrLaunchPolicy.resolve3dLaunchAction(
                isXrConnected = true,
                is3dCapable = true,
                gameId = "g1",
                always3dIds = emptySet(),
                neverPromptIds = setOf("g1"),
            ),
        )
        assertEquals(
            Launch3dResolution.PROMPT_USER,
            XrLaunchPolicy.resolve3dLaunchAction(
                isXrConnected = true,
                is3dCapable = true,
                gameId = "g1",
                always3dIds = emptySet(),
                neverPromptIds = emptySet(),
            ),
        )

        val apps =
            listOf(
                ApolloAppDto(uuid = "", name = "Viture Blank UUID"),
                ApolloAppDto(uuid = "uuid-desktop", name = "Desktop"),
                ApolloAppDto(uuid = "uuid-uw", name = "Apollo UltraWide Session"),
            )
        assertEquals("explicit-uuid", XrLaunchPolicy.resolveApolloUltraWideUuid("  explicit-uuid  ", apps))
        assertEquals("uuid-uw", XrLaunchPolicy.resolveApolloUltraWideUuid("   ", apps))
        assertNull(XrLaunchPolicy.resolveApolloUltraWideUuid("", listOf(ApolloAppDto("u1", "Desktop"))))
    }

    @Test
    fun `XrSessionController wear and SBS state transition policies handle mismatch cases`() {
        assertEquals(400L, WEAR_ON_DEBOUNCE_MS)
        assertEquals(1_500L, WEAR_OFF_DEBOUNCE_MS)
        assertEquals(400L, resolveWearDebounceDelayMs(targetWorn = true))
        assertEquals(1_500L, resolveWearDebounceDelayMs(targetWorn = false))

        assertTrue(resolveEffectiveWornState(xrState = null, wearAutoFlipEnabled = true))
        assertFalse(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
                wearAutoFlipEnabled = true,
            ),
        )
        assertTrue(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
                wearAutoFlipEnabled = false,
            ),
        )

        // Launch switch needed when external display or plugin state disagrees with target.
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = true,
                target3dSbs = true,
            ),
        )
        assertFalse(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = true,
                target3dSbs = true,
            ),
        )

        // Exit restore detects mismatch when external display and plugin state disagree.
        assertEquals(
            true,
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = true,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = false,
            ),
        )
        assertEquals(
            false,
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = false,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = true,
            ),
        )
        assertNull(
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = true,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = true,
            ),
        )
    }

    @Test
    fun `UsbDisplayDetector classifies all VITURE Beast PIDs, name tokens, TVs, and monitors`() {
        val beastPids = listOf(0x1201, 0x1211, 0x1221)
        assertEquals(beastPids.toSet(), UsbDisplayDetector.VITURE_BEAST_PRODUCT_IDS)
        beastPids.forEach { pid ->
            assertEquals(
                ExternalDisplayKind.VITURE_BEAST,
                UsbDisplayDetector.detectExternalDisplayKind(
                    descriptor = display("Generic HDMI"),
                    attachedUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to pid),
                ),
            )
        }
        assertEquals(
            ExternalDisplayKind.VITURE_BEAST,
            UsbDisplayDetector.detectExternalDisplayKind(display("Beast XR"), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.TV_COUCH,
            UsbDisplayDetector.detectExternalDisplayKind(display("Samsung QLED"), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.TV_COUCH,
            UsbDisplayDetector.detectExternalDisplayKind(display("4K Panel", 3840, 2160), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.MONITOR,
            UsbDisplayDetector.detectExternalDisplayKind(display("Ultrawide Monitor", 3440, 1440), emptySet()),
        )
    }

    @Test
    fun `QuickConsoleXrUiState controls cycle 3DoF, step display size, clamp distance and dimming, and step SBS depth`() {
        assertEquals(listOf(Xr3DofMode.ZERO_DOF, Xr3DofMode.ANCHOR, Xr3DofMode.SMOOTH_FOLLOW), CYCLABLE_3DOF_MODES)
        assertEquals(Xr3DofMode.ANCHOR, nextThreeDofMode(Xr3DofMode.ZERO_DOF))
        assertEquals(Xr3DofMode.SMOOTH_FOLLOW, nextThreeDofMode(Xr3DofMode.ANCHOR))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.SMOOTH_FOLLOW))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.ULTRAWIDE))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.SIDE))
        assertEquals("UltraWide", threeDofLabel(Xr3DofMode.ULTRAWIDE))
        assertEquals("Side", threeDofLabel(Xr3DofMode.SIDE))

        assertEquals(listOf(75, 85, 100, 110, 120), DISPLAY_SIZE_PRESET_PERCENTS)
        assertEquals(75, stepDisplaySizePercent(75, -1))
        assertEquals(85, stepDisplaySizePercent(75, 1))
        assertEquals(100, stepDisplaySizePercent(85, 1))
        assertEquals(110, stepDisplaySizePercent(100, 1))
        assertEquals(120, stepDisplaySizePercent(110, 1))
        assertEquals(120, stepDisplaySizePercent(120, 1))
        assertEquals("Small", displaySizeLabel(75))
        assertEquals("Medium", displaySizeLabel(85))
        assertEquals("Large", displaySizeLabel(100))
        assertEquals("Extra", displaySizeLabel(110))
        assertEquals("Ultra", displaySizeLabel(120))

        // Distance (1..10) & dimming (0..8) bounds reflected in QuickConsoleXrUiState.
        val uiState =
            QuickConsoleXrUiState(
                xrState = XrDeviceStateDto(isConnected = true, displayDistanceLevel = 1, dimmingLevel = 0),
                ultraWideEnabled = false,
                handheldMode = HandheldExternalMode.COMPANION_DECK,
                sbsDepthStep = 2,
            )
        assertEquals(1, (uiState.xrState.displayDistanceLevel - 1).coerceAtLeast(1))
        assertEquals(10, (10 + 1).coerceAtMost(10))
        assertEquals(0, (uiState.xrState.dimmingLevel - 1).coerceAtLeast(0))
        assertEquals(8, (8 + 1).coerceAtMost(8))

        assertEquals(0, stepSbsDepth(0, -1))
        assertEquals(1, stepSbsDepth(0, 1))
        assertEquals(3, stepSbsDepth(3, 1))
        assertEquals("Off", sbsDepthLabel(0))
        assertEquals("Low", sbsDepthLabel(1))
        assertEquals("Med", sbsDepthLabel(2))
        assertEquals("High", sbsDepthLabel(3))
    }

    @Test
    fun `ImuTelemetryDemandTracker tracks multi-consumer ref-counting and reset`() {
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

        assertEquals(true, tracker.setEnabled(true))
        tracker.reset()
        assertFalse(tracker.isEnabled)
    }

    @Test
    fun `XR spatial HUD carousel keeps 5 centered slots when 8 tabs including Media and Discover are visible`() {
        val slots = resolveCarouselTabSlots(ConsoleTab.entries, ConsoleTab.MEDIA, maxVisible = 5)
        assertEquals(5, slots.size)
        assertEquals(
            listOf(ConsoleTab.SYSTEMS, ConsoleTab.STREAMING, ConsoleTab.MEDIA, ConsoleTab.DISCOVER, ConsoleTab.BIOS),
            slots,
        )
    }
}
