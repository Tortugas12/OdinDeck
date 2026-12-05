package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.settings.formatGlanceStatusText
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrLiveImuSample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev23VitureImuAndBackButtonTest {
    @Test
    fun `formatGlanceStatusText formats live pitch center and X Y Z axes to 2 decimals`() {
        val state =
            XrDeviceStateDto(
                isConnected = true,
                anchorBaselinePitchDeg = 5.4f,
            )
        val liveImu =
            XrLiveImuSample(
                pitchDegrees = -22.7f,
                accelX = 0.041f,
                accelY = -0.923f,
                accelZ = 0.386f,
                timestampMs = 1234L,
            )

        val text = formatGlanceStatusText(xrState = state, liveImu = liveImu)

        assertTrue(text.contains("Pitch: -22°"))
        assertTrue(text.contains("(center: 5°)"))
        assertTrue(text.contains("X: 0.04 Y: -0.92 Z: 0.39"))
    }

    @Test
    fun `formatGlanceStatusText handles usb permission open failed waiting and disconnected states`() {
        assertEquals(
            "USB permission needed — unplug and replug glasses, then tap Always Allow.",
            formatGlanceStatusText(
                xrState = XrDeviceStateDto(isConnected = true, sdkBackingMode = "VITURE_SDK_NO_USB_PERM"),
                liveImu = null,
            ),
        )
        assertEquals(
            "Beast SDK failed to open USB session — unplug and replug glasses.",
            formatGlanceStatusText(
                xrState = XrDeviceStateDto(isConnected = true, sdkBackingMode = "VITURE_SDK_OPEN_FAILED"),
                liveImu = null,
            ),
        )
        assertEquals(
            "Active in Anchor mode • Waiting for Beast IMU sensor...",
            formatGlanceStatusText(
                xrState = XrDeviceStateDto(isConnected = true),
                liveImu = null,
            ),
        )
        assertEquals(
            "Active only in Anchor (3DoF) mode. Recenter with the bottom-right button or Quick Console.",
            formatGlanceStatusText(
                xrState = null,
                liveImu = null,
            ),
        )
    }

    @Test
    fun `hardware KEYCODE_BACK routes to RECENTER_XR_ANCHOR while B and Escape route to BACK`() {
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR, shouldEmit = true),
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_BACK,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = true,
            ),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_BUTTON_B,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
            ),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_ESCAPE,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = true,
            ),
        )
    }
}
