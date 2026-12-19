package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Returns true when a lazy list or grid has scrolled past item 0 (index > 0 or non-zero offset),
 * meaning a header rendered at item 0 may be clipped or disposed and must be scrolled back into
 * view before requesting focus on it.
 */
internal fun shouldScrollToHeaderOnUp(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Boolean = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0

/**
 * Intercepts D-pad Up key-down events when the container is scrolled past its top item and
 * delegates to [onScrollToTop] instead of allowing Compose focus search to hit a detached
 * header [FocusRequester].
 */
internal fun Modifier.scrollToTopOnUp(
    isScrolledPastTop: () -> Boolean,
    onScrollToTop: () -> Unit,
): Modifier =
    onPreviewKeyEvent { event ->
        val native = event.nativeKeyEvent
        if (native.action == KeyEvent.ACTION_DOWN &&
            native.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
            isScrolledPastTop()
        ) {
            onScrollToTop()
            true
        } else {
            false
        }
    }

/**
 * Scrolls the container back to item 0, waits one frame for the header item to compose and
 * attach, then attempts to move focus to [targetFocus].
 */
internal fun CoroutineScope.launchScrollToHeader(
    animateScrollToTop: suspend () -> Unit,
    targetFocus: FocusRequester?,
) {
    launch {
        animateScrollToTop()
        withFrameNanos { }
        if (targetFocus != null) {
            runCatching { targetFocus.requestFocus() }
        }
    }
}
