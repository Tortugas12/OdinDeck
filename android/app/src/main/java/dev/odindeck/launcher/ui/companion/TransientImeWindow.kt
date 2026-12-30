package dev.odindeck.launcher.ui.companion

import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Connects [window] to the keyboard only while a text field is being edited.
 *
 * Android has one InputMethodManager per display, and it holds on to the last window it served. When
 * a display is unplugged that manager is never told the window is gone, so every unplugged screen
 * would keep a whole launcher UI in memory.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TransientImeWindow(
    window: Window,
    content: @Composable () -> Unit,
) {
    val interceptor =
        remember(window) {
            object : PlatformTextInputInterceptor {
                override suspend fun interceptStartInputMethod(
                    request: PlatformTextInputMethodRequest,
                    nextHandler: PlatformTextInputSession,
                ): Nothing =
                    try {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                        coroutineScope {
                            launch {
                                // The window has to be laid out once before the keyboard accepts it.
                                delay(IME_ATTACH_DELAY_MS)
                                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.ime())
                            }
                            nextHandler.startInputMethod(request)
                        }
                    } finally {
                        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                    }
            }
        }
    InterceptPlatformTextInput(interceptor, content)
}

private const val IME_ATTACH_DELAY_MS = 150L
