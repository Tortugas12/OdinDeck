package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.resolvePhysicalDisplayDimensions
import dev.odindeck.launcher.ui.HintBarAnchors
import dev.odindeck.launcher.ui.apps.computeAppDrawerThreeRowHeightDp
import dev.odindeck.launcher.ui.components.resolvePlaceholderCoverBottomPaddingDp
import dev.odindeck.launcher.ui.components.resolveRightPinnedHints
import dev.odindeck.launcher.ui.home.resolveHomeCarouselTileWidthDp
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.shouldFadeHintBarForOverlay
import dev.odindeck.launcher.ui.shouldIncrementStageFocusOnDisplayChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Wave3ContinuityAndDisplayFixTest {
    @Test
    fun `placeholder cover art reserves bottom padding when overlay badges are present`() {
        assertEquals(30, resolvePlaceholderCoverBottomPaddingDp(hasBottomOverlay = true))
        assertEquals(12, resolvePlaceholderCoverBottomPaddingDp(hasBottomOverlay = false))
    }

    @Test
    fun `home carousel tile widths scale in couch mode and stay unchanged otherwise`() {
        assertEquals(142, resolveHomeCarouselTileWidthDp(142, couchModeActive = false))
        assertEquals(138, resolveHomeCarouselTileWidthDp(138, couchModeActive = false))
        assertEquals(132, resolveHomeCarouselTileWidthDp(132, couchModeActive = false))

        assertEquals(206, resolveHomeCarouselTileWidthDp(142, couchModeActive = true))
        assertEquals(200, resolveHomeCarouselTileWidthDp(138, couchModeActive = true))
        assertEquals(191, resolveHomeCarouselTileWidthDp(132, couchModeActive = true))
    }

    @Test
    fun `display hot-switch focus restore and hint bar overlay fade policies`() {
        val monitorSig = "1:MONITOR:false:1920x1080"
        val tvCouchSig = "1:TV_COUCH:true:3840x2160"
        assertFalse(
            shouldIncrementStageFocusOnDisplayChange(
                previousSignature = null,
                currentSignature = monitorSig,
                hasModalOpen = false,
            ),
        )
        assertFalse(
            shouldIncrementStageFocusOnDisplayChange(
                previousSignature = monitorSig,
                currentSignature = monitorSig,
                hasModalOpen = false,
            ),
        )
        assertFalse(
            shouldIncrementStageFocusOnDisplayChange(
                previousSignature = monitorSig,
                currentSignature = tvCouchSig,
                hasModalOpen = true,
            ),
        )
        assertTrue(
            shouldIncrementStageFocusOnDisplayChange(
                previousSignature = monitorSig,
                currentSignature = tvCouchSig,
                hasModalOpen = false,
            ),
        )

        assertTrue(shouldFadeHintBarForOverlay(hasModalOpen = true))
        assertFalse(shouldFadeHintBarForOverlay(hasModalOpen = false))
    }

    @Test
    fun `app drawer three row height fits comfortably on 480dp handheld viewport`() {
        val threeRowHeight = computeAppDrawerThreeRowHeightDp(twoLineLabels = true)
        val availableGridHeight = (480 * 0.86f).toInt() - 79
        assertTrue(
            threeRowHeight <= availableGridHeight,
            "Expected three rows ($threeRowHeight dp) to fit within $availableGridHeight dp",
        )
        assertTrue(threeRowHeight <= 333)
    }

    @Test
    fun `resolveRightPinnedHints keeps R3 Media on wide couch mode while dropping GO_HOME`() {
        val wideCouch =
            resolveRightPinnedHints(
                rightPinned = HintBarAnchors.globalRight,
                screenWidthDp = 1280,
                fontScale = 1.18f,
                hasActiveMedia = false,
            )
        assertTrue(wideCouch.any { it.action == GamepadAction.MEDIA_OVERLAY })
        assertFalse(wideCouch.any { it.action == GamepadAction.GO_HOME })

        val compactNoMedia =
            resolveRightPinnedHints(
                rightPinned = HintBarAnchors.globalRight,
                screenWidthDp = 853,
                fontScale = 1.0f,
                hasActiveMedia = false,
            )
        assertFalse(compactNoMedia.any { it.action == GamepadAction.MEDIA_OVERLAY })
        assertFalse(compactNoMedia.any { it.action == GamepadAction.GO_HOME })
    }

    @Test
    fun `DisplayClassifier recognizes simulated Thor companion overlay in debug mode only and coexists with external`() {
        val main = DisplayDescriptor(0, "Built-in Screen", 1920, 1080, 60f, 0, true, null)
        val simCompanion =
            DisplayDescriptor(
                displayId = 1,
                name = "Overlay #1",
                widthPx = 1240,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = false,
                isDirectExternalSink = false,
                isWirelessCastPresentation = true,
            )
        val simExternal =
            DisplayDescriptor(
                displayId = 2,
                name = "Overlay #2",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = false,
                isDirectExternalSink = false,
            )

        assertEquals(
            DisplayRole.BUILTIN_COMPANION,
            DisplayClassifier.classify(simCompanion, allowDebugSimulatedOverlays = true),
        )
        assertNotEquals(
            DisplayRole.BUILTIN_COMPANION,
            DisplayClassifier.classify(simCompanion, allowDebugSimulatedOverlays = false),
        )

        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(main, simCompanion, simExternal),
                allowDebugSimulatedOverlays = true,
            )
        assertEquals(1, inventory.selectedCompanion?.descriptor?.displayId)
        assertEquals(2, inventory.selectedExternal?.descriptor?.displayId)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, inventory.selectedExternal?.role)
    }

    @Test
    fun `resolvePhysicalDisplayDimensions prefers exact rotated logical fallback while ignoring poisoned fallback`() {
        assertEquals(
            1920 to 1080,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1080,
                physicalHeightPx = 1920,
                rotation = 0,
                fallbackWidthPx = 1920,
                fallbackHeightPx = 1080,
            ),
        )
        assertEquals(
            1080 to 1920,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1080,
                physicalHeightPx = 1920,
                rotation = 0,
                fallbackWidthPx = 1240,
                fallbackHeightPx = 1080,
            ),
        )
    }

    @Test
    fun `UsbDisplayDetector debug xr sim kind override parses values and respects debug flag`() {
        assertEquals(ExternalDisplayKind.VITURE_BEAST, UsbDisplayDetector.parseDebugXrSimKindOverride("viture_beast"))
        assertEquals(ExternalDisplayKind.VITURE_BEAST, UsbDisplayDetector.parseDebugXrSimKindOverride("  VITURE "))
        assertEquals(ExternalDisplayKind.XR_GLASSES, UsbDisplayDetector.parseDebugXrSimKindOverride("xreal"))
        assertEquals(ExternalDisplayKind.TV_COUCH, UsbDisplayDetector.parseDebugXrSimKindOverride("couch"))
        assertEquals(ExternalDisplayKind.MONITOR, UsbDisplayDetector.parseDebugXrSimKindOverride("monitor"))
        assertNull(UsbDisplayDetector.parseDebugXrSimKindOverride(""))
        assertNull(UsbDisplayDetector.parseDebugXrSimKindOverride("unknown"))

        assertNull(
            UsbDisplayDetector.readDebugXrSimKindOverride(
                allowDebugOverride = false,
                propertyReader = { "viture_beast" },
            ),
        )
        assertEquals(
            ExternalDisplayKind.VITURE_BEAST,
            UsbDisplayDetector.readDebugXrSimKindOverride(
                allowDebugOverride = true,
                propertyReader = { "viture_beast" },
            ),
        )

        val simXr2d = DisplayDescriptor(1, "Overlay #1", 1920, 1200, 60f, DisplayClassifier.DISPLAY_FLAG_PRESENTATION, false, false)
        assertEquals(
            ExternalDisplayKind.VITURE_BEAST,
            UsbDisplayDetector.detectExternalDisplayKind(
                descriptor = simXr2d,
                attachedUsbVidPids = emptySet(),
                debugOverrideKind = ExternalDisplayKind.VITURE_BEAST,
            ),
        )
    }
}
