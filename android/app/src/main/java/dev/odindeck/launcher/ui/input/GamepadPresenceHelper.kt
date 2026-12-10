package dev.odindeck.launcher.ui.input

import android.view.InputDevice

internal object GamepadPresenceHelper

internal enum class SystemBackAction {
    RECENTER_XR_ANCHOR,
    NAVIGATE_BACK,
    IGNORE,
}

internal fun resolveSystemBackAction(
    isXrAnchorActive: Boolean,
    hasPhysicalGamepad: Boolean,
): SystemBackAction =
    when {
        isXrAnchorActive -> SystemBackAction.RECENTER_XR_ANCHOR
        !hasPhysicalGamepad -> SystemBackAction.NAVIGATE_BACK
        else -> SystemBackAction.IGNORE
    }

internal fun hasConnectedPhysicalGamepad(): Boolean =
    runCatching {
        InputDevice.getDeviceIds().any { id ->
            val device = InputDevice.getDevice(id) ?: return@any false
            if (device.isVirtual) return@any false
            val sources = device.sources
            (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        }
    }.getOrDefault(false)
