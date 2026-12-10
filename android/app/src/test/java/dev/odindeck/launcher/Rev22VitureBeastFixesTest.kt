package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.ui.companion.cardLabelsFor
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev22VitureBeastFixesTest {
    private val mainScreen =
        DisplayDescriptor(
            displayId = 0,
            name = "Built-in Screen",
            widthPx = 1920,
            heightPx = 1080,
            refreshHz = 120f,
            flags = 0,
            isInternalSink = true,
            isDirectExternalSink = false,
        )

    private val hdmiExternal1200p =
        DisplayDescriptor(
            displayId = 15,
            name = "HDMI Screen",
            widthPx = 1920,
            heightPx = 1200,
            refreshHz = 60f,
            flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
            isInternalSink = true,
            isDirectExternalSink = false,
        )

    private val thorBottomOled =
        DisplayDescriptor(
            displayId = 1,
            name = "Built-in Screen",
            widthPx = 1240,
            heightPx = 1080,
            refreshHz = 60f,
            flags = 0,
            isInternalSink = true,
            isDirectExternalSink = false,
        )

    @Test
    fun `odin 3 pro classifies HDMI Screen with internal sink flag as external display and respects usb beast vs monitor`() {
        val role = DisplayClassifier.classify(hdmiExternal1200p, deviceModel = "AYN Odin 3 Pro")
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, role)

        val beastKind =
            UsbDisplayDetector.detectExternalDisplayKind(
                hdmiExternal1200p,
                attachedUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201),
            )
        assertEquals(ExternalDisplayKind.VITURE_BEAST, beastKind)

        val monitorKind =
            UsbDisplayDetector.detectExternalDisplayKind(
                hdmiExternal1200p,
                attachedUsbVidPids = emptySet(),
            )
        assertEquals(ExternalDisplayKind.MONITOR, monitorKind)
    }

    @Test
    fun `ayn thor pro keeps built-in bottom oled as companion and prevents override collision with external`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainScreen, thorBottomOled, hdmiExternal1200p),
                deviceModel = "AYN Thor Pro",
                overrideDisplayId = 15,
            )
        assertEquals(DisplayRole.BUILTIN_COMPANION, inventory.displays.first { it.descriptor.displayId == 1 }.role)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, inventory.displays.first { it.descriptor.displayId == 15 }.role)
        assertEquals(15, inventory.selectedCompanion?.descriptor?.displayId)
        assertNull(inventory.selectedExternal)

        val defaultInventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainScreen, thorBottomOled, hdmiExternal1200p),
                deviceModel = "AYN Thor Pro",
            )
        assertEquals(1, defaultInventory.selectedCompanion?.descriptor?.displayId)
        assertEquals(15, defaultInventory.selectedExternal?.descriptor?.displayId)
    }

    @Test
    fun `bottom-right keycode back routes solely to recenter xr anchor while B and escape map to back`() {
        assertEquals(
            GamepadAction.RECENTER_XR_ANCHOR,
            GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BACK, swapNintendoButtons = false),
        )
        assertEquals(
            GamepadAction.RECENTER_XR_ANCHOR,
            GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BACK, swapNintendoButtons = true),
        )
        assertEquals(
            GamepadAction.BACK,
            GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_B, swapNintendoButtons = false),
        )
        assertEquals(
            GamepadAction.BACK,
            GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_ESCAPE, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR, shouldEmit = false),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_UP, 0, swapNintendoButtons = false),
        )
    }

    @Test
    fun `in-game companion card labels place viture beast first when connected and include media tab`() {
        assertEquals(
            listOf("VITURE Beast", "Artwork", "Media", "Telemetry", "RA", "Controls"),
            cardLabelsFor(hasXrBeast = true),
        )
        assertEquals(
            listOf("Artwork", "Media", "Telemetry", "RA", "Controls"),
            cardLabelsFor(hasXrBeast = false),
        )
    }
}
