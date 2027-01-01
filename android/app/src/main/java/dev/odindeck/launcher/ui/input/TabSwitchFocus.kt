package dev.odindeck.launcher.ui.input

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/** Frames that a newly opened tab gets to place its own initial focus before the first control is taken instead. */
private const val INITIAL_FOCUS_GRACE_FRAMES = 10

/** The tab pager moves only to change tabs. Focus on a page that is out of view must never scroll the pager back to it. */
internal object KeepPagerInPlaceOnFocus : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

/** Whether a key press would still go to a page other than the one that is opening or open. */
internal fun isPressForLeavingPage(
    focusedPage: Int?,
    openPage: Int,
    isSwitching: Boolean,
): Boolean = isSwitching || (focusedPage != null && focusedPage != openPage)

internal fun focusDirectionOf(key: Key): FocusDirection? =
    when (key) {
        Key.DirectionUp -> FocusDirection.Up
        Key.DirectionDown -> FocusDirection.Down
        Key.DirectionLeft -> FocusDirection.Left
        Key.DirectionRight -> FocusDirection.Right
        else -> null
    }

internal fun isConfirmKey(key: Key): Boolean = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/**
 * The page that is sliding out keeps the focus until the new one can take it. Meanwhile the last direction press is
 * held back for the new page, and a confirm press is dropped, since it would open something that is no longer shown.
 */
internal class TabSwitchFocus {
    var focusedPage by mutableStateOf<Int?>(null)
        private set
    private var heldDirection: FocusDirection? = null

    fun onPageFocusChanged(
        page: Int,
        hasFocus: Boolean,
    ) {
        if (hasFocus) {
            focusedPage = page
        } else if (focusedPage == page) {
            focusedPage = null
        }
    }

    /** Returns whether the press was taken, so that it doesn't reach the page that has the focus. */
    fun onPress(
        key: Key,
        openPage: Int,
        isSwitching: Boolean,
    ): Boolean {
        if (!isPressForLeavingPage(focusedPage, openPage, isSwitching)) return false
        val direction = focusDirectionOf(key)
        if (direction != null) heldDirection = direction
        return direction != null || isConfirmKey(key)
    }

    fun takeHeldDirection(): FocusDirection? = heldDirection.also { heldDirection = null }
}

internal fun Modifier.holdKeysWhileSwitchingTabs(
    focus: TabSwitchFocus,
    pagerState: PagerState,
    isSwitching: () -> Boolean,
): Modifier =
    onPreviewKeyEvent { event: KeyEvent ->
        event.type == KeyEventType.KeyDown && focus.onPress(event.key, pagerState.settledPage, isSwitching())
    }

internal fun Modifier.reportPageFocus(
    focus: TabSwitchFocus,
    page: Int,
): Modifier = onFocusChanged { focus.onPageFocusChanged(page, it.hasFocus) }

/** Once [page] is open, sees to it that the focus arrives there, then carries out the direction press that was held. */
@Composable
internal fun HandFocusToOpenPage(
    focus: TabSwitchFocus,
    page: Int,
    isOpen: Boolean,
): FocusRequester {
    val pageRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(page, isOpen) {
        if (!isOpen) return@LaunchedEffect
        repeat(INITIAL_FOCUS_GRACE_FRAMES) {
            if (focus.focusedPage != page) withFrameNanos { }
        }
        val isLeftBehind = focus.focusedPage.let { it != null && it != page }
        if (isLeftBehind && !TypingFocus.isTyping) {
            val taken = runCatching { pageRequester.requestFocus() }.getOrDefault(false)
            // A page without any control: let go of the old one, or its presses would be held back for good.
            if (!taken) focusManager.clearFocus(force = true)
        }
        val held = focus.takeHeldDirection()
        if (held != null && focus.focusedPage == page) focusManager.moveFocus(held)
    }
    return pageRequester
}
