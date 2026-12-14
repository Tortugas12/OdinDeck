package dev.odindeck.launcher.ui.input

import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

internal object GamepadPresenceHelper

internal enum class SystemBackAction {
    RECENTER_XR_ANCHOR,
    NAVIGATE_BACK,
    IGNORE,
}

internal fun resolveSystemBackAction(
    isXrAnchorActive: Boolean,
    hasPhysicalGamepad: Boolean,
    hasOpenModal: Boolean = false,
): SystemBackAction =
    when {
        hasOpenModal -> SystemBackAction.NAVIGATE_BACK
        isXrAnchorActive -> SystemBackAction.RECENTER_XR_ANCHOR
        !hasPhysicalGamepad -> SystemBackAction.NAVIGATE_BACK
        else -> SystemBackAction.IGNORE
    }

internal fun shouldShowGamepadHintBar(
    hideWithGamepad: Boolean,
    hasPhysicalGamepad: Boolean,
): Boolean = !(hideWithGamepad && hasPhysicalGamepad)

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

@Composable
internal fun rememberHasPhysicalGamepad(): Boolean {
    val context = LocalContext.current
    var hasGamepad by remember { mutableStateOf(hasConnectedPhysicalGamepad()) }

    DisposableEffect(context) {
        hasGamepad = hasConnectedPhysicalGamepad()
        val inputManager = runCatching { context.getSystemService(InputManager::class.java) }.getOrNull()
        if (inputManager == null) {
            onDispose {}
        } else {
            val listener =
                object : InputManager.InputDeviceListener {
                    override fun onInputDeviceAdded(deviceId: Int) {
                        hasGamepad = hasConnectedPhysicalGamepad()
                    }

                    override fun onInputDeviceRemoved(deviceId: Int) {
                        hasGamepad = hasConnectedPhysicalGamepad()
                    }

                    override fun onInputDeviceChanged(deviceId: Int) {
                        hasGamepad = hasConnectedPhysicalGamepad()
                    }
                }
            inputManager.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
            onDispose { inputManager.unregisterInputDeviceListener(listener) }
        }
    }
    return hasGamepad
}
