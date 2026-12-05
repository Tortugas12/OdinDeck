package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.shouldShowExternalMainPresentation
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.components.displaySizeLabel
import dev.odindeck.launcher.ui.components.nextThreeDofMode
import dev.odindeck.launcher.ui.components.stepDisplaySizePercent
import dev.odindeck.plugin.Xr3DofMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev20ExternalDisplayAndXrFixTest {
    private val mainDisplay =
        DisplayDescriptor(
            displayId = 0,
            name = "Built-in Screen",
            widthPx = 1920,
            heightPx = 1080,
            refreshHz = 60f,
            flags = 0,
            isInternalSink = true,
            isDirectExternalSink = false,
        )

    @Test
    fun `odin 3 pro classifies viture beast hdmi screen 1920x1200 with flags 0 as external display`() {
        val beastDisplay =
            DisplayDescriptor(
                displayId = 7,
                name = "HDMI Screen",
                widthPx = 1920,
                heightPx = 1200,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = null,
                isDirectExternalSink = null,
            )

        assertEquals(DisplayRole.EXTERNAL_DISPLAY, DisplayClassifier.classify(beastDisplay, "AYN Odin 3 Pro"))

        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, beastDisplay),
                deviceModel = "AYN Odin 3 Pro",
                attachedUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201),
            )
        assertNull(inventory.selectedCompanion)
        assertEquals(7, inventory.selectedExternal?.descriptor?.displayId)
        assertEquals(ExternalDisplayKind.VITURE_BEAST, inventory.externalKind)
    }

    @Test
    fun `odin 3 pro classifies 1920x1080 external monitor with flags 0 as external display`() {
        val monitorDisplay =
            DisplayDescriptor(
                displayId = 8,
                name = "HDMI Screen",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = null,
                isDirectExternalSink = null,
            )

        assertEquals(DisplayRole.EXTERNAL_DISPLAY, DisplayClassifier.classify(monitorDisplay, "AYN Odin 3 Pro"))
    }

    @Test
    fun `ayn thor pro preserves built-in companion classification for 1240x1080 bottom oled`() {
        val thorBottom =
            DisplayDescriptor(
                displayId = 1,
                name = "Secondary OLED",
                widthPx = 1240,
                heightPx = 1080,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = null,
                isDirectExternalSink = null,
            )

        assertEquals(DisplayRole.BUILTIN_COMPANION, DisplayClassifier.classify(thorBottom, "AYN Thor Pro"))
    }

    @Test
    fun `external main presentation gating activates only while browsing with external display and auto-route`() {
        assertTrue(shouldShowExternalMainPresentation(externalDisplayId = 7, autoRouteEnabled = true, hasActiveGame = false))
        assertFalse(shouldShowExternalMainPresentation(externalDisplayId = 7, autoRouteEnabled = true, hasActiveGame = true))
        assertFalse(shouldShowExternalMainPresentation(externalDisplayId = null, autoRouteEnabled = true, hasActiveGame = false))
        assertFalse(shouldShowExternalMainPresentation(externalDisplayId = 7, autoRouteEnabled = false, hasActiveGame = false))
    }

    @Test
    fun `handheld external overlay is active during external browsing and external gameplay`() {
        val sampleGame =
            GameItem(
                id = "g1",
                remoteId = "1",
                platformId = "snes",
                platformSlug = "snes",
                sourceType = SourceType.LOCAL_ROM,
                title = "Chrono Trigger",
                sortTitle = "chrono trigger",
                isInstalled = true,
            )

        assertFalse(CompanionDisplayState().isHandheldExternalOverlayActive)
        assertTrue(CompanionDisplayState(isExternalMainPresentationShowing = true).isHandheldExternalOverlayActive)
        assertTrue(
            CompanionDisplayState(
                activeExternalDisplayId = 7,
                activeGame = sampleGame,
            ).isHandheldExternalOverlayActive,
        )
    }

    @Test
    fun `nextThreeDofMode cycles strictly between 0DoF, Anchor, and Smooth Follow`() {
        assertEquals(Xr3DofMode.ANCHOR, nextThreeDofMode(Xr3DofMode.ZERO_DOF))
        assertEquals(Xr3DofMode.SMOOTH_FOLLOW, nextThreeDofMode(Xr3DofMode.ANCHOR))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.SMOOTH_FOLLOW))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.ULTRAWIDE))
        assertEquals(Xr3DofMode.ZERO_DOF, nextThreeDofMode(Xr3DofMode.SIDE))
    }

    @Test
    fun `display size stepper covers all 5 Beast presets cleanly and clamps at ends`() {
        assertEquals(75, stepDisplaySizePercent(75, -1))
        assertEquals(85, stepDisplaySizePercent(75, 1))
        assertEquals(100, stepDisplaySizePercent(85, 1))
        assertEquals(110, stepDisplaySizePercent(100, 1))
        assertEquals(120, stepDisplaySizePercent(110, 1))
        assertEquals(120, stepDisplaySizePercent(120, 1))
        assertEquals(110, stepDisplaySizePercent(120, -1))

        assertEquals("Small", displaySizeLabel(75))
        assertEquals("Medium", displaySizeLabel(85))
        assertEquals("Large", displaySizeLabel(100))
        assertEquals("Extra", displaySizeLabel(110))
        assertEquals("Ultra", displaySizeLabel(120))
    }
}
