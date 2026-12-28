package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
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
 * Returns true when focus enters a top-row content item while the container is still scrolled
 * past item 0 offset 0, so the container should animate back to `(0, 0)` to reveal headers,
 * filter bars, and top padding.
 */
internal fun shouldScrollToTopOnFocus(
    hasFocus: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Boolean = hasFocus && shouldScrollToHeaderOnUp(firstVisibleItemIndex, firstVisibleItemScrollOffset)

/**
 * Scrolls the container back to item 0 offset 0 whenever focus enters this top-row content
 * element while the container is still scrolled past the top. Works identically for D-pad,
 * analog stick, and keyboard navigation without fighting touch scrolling.
 */
internal fun Modifier.scrollToTopOnFocus(
    isScrolledPastTop: () -> Boolean,
    onScrollToTop: () -> Unit,
): Modifier =
    onFocusChanged { state ->
        if (state.hasFocus && isScrolledPastTop()) {
            onScrollToTop()
        }
    }

/**
 * Combines [scrollToTopOnFocus] and optional [scrollToTopOnUp] for top-row items of a lazy list
 * or grid so returning to the first row immediately restores the full top of the screen, and
 * pressing D-pad Up while still scrolled past top also scrolls to item 0 and optionally focuses
 * the header.
 */
internal fun Modifier.scrollToTopFromFirstRow(
    isScrolledPastTop: () -> Boolean,
    onScrollToTop: () -> Unit,
    onScrollToHeaderOnUp: (() -> Unit)? = null,
): Modifier =
    scrollToTopOnFocus(
        isScrolledPastTop = isScrolledPastTop,
        onScrollToTop = onScrollToTop,
    ).let { mod ->
        if (onScrollToHeaderOnUp != null) {
            mod.scrollToTopOnUp(
                isScrolledPastTop = isScrolledPastTop,
                onScrollToTop = onScrollToHeaderOnUp,
            )
        } else {
            mod
        }
    }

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
 * Convenience composable returning a [scrollToTopFromFirstRow] modifier wired to a [LazyListState].
 */
@Composable
internal fun rememberListScrollToTopModifier(
    listState: LazyListState,
    headerFocusRequester: FocusRequester? = null,
): Modifier {
    val scope = rememberCoroutineScope()
    val isPastTop = { shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
    return Modifier.scrollToTopFromFirstRow(
        isScrolledPastTop = isPastTop,
        onScrollToTop = { scope.launch { listState.animateScrollToItem(0) } },
        onScrollToHeaderOnUp = { scope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFocusRequester) },
    )
}

/**
 * Convenience composable returning a [scrollToTopFromFirstRow] modifier wired to a [LazyGridState].
 */
@Composable
internal fun rememberGridScrollToTopModifier(
    gridState: LazyGridState,
    headerFocusRequester: FocusRequester? = null,
): Modifier {
    val scope = rememberCoroutineScope()
    val isPastTop = { shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) }
    return Modifier.scrollToTopFromFirstRow(
        isScrolledPastTop = isPastTop,
        onScrollToTop = { scope.launch { gridState.animateScrollToItem(0) } },
        onScrollToHeaderOnUp = { scope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, headerFocusRequester) },
    )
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
