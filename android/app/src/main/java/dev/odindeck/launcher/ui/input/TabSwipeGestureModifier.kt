package dev.odindeck.launcher.ui.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal const val TAB_SWIPE_THRESHOLD_DP = 56f
internal const val TAB_SWIPE_CAROUSEL_THRESHOLD_DP = 36f
internal const val TAB_SWIPE_AXIS_DOMINANCE = 1.35f

internal enum class HorizontalTabSwipeDirection {
    PREV,
    NEXT,
}

internal fun classifyHorizontalTabSwipe(
    dx: Float,
    dy: Float,
    thresholdPx: Float,
): HorizontalTabSwipeDirection? {
    if (thresholdPx <= 0f) return null
    val absDx = abs(dx)
    val absDy = abs(dy)
    if (absDx < thresholdPx || absDx <= absDy * TAB_SWIPE_AXIS_DOMINANCE) return null
    return if (dx > 0f) HorizontalTabSwipeDirection.PREV else HorizontalTabSwipeDirection.NEXT
}

/**
 * Observes unconsumed horizontal swipes on [PointerEventPass.Main] so nested horizontal
 * carousels consume their own drags first, while swiping on the top HUD tab bar smoothly
 * moves one tab at a time.
 */
@Composable
internal fun Modifier.horizontalTabSwipeGesture(
    enabled: Boolean,
    onPrevTab: () -> Unit,
    onNextTab: () -> Unit,
    thresholdDp: Float = TAB_SWIPE_THRESHOLD_DP,
): Modifier {
    if (!enabled) return this
    val latestOnPrevTab by rememberUpdatedState(onPrevTab)
    val latestOnNextTab by rememberUpdatedState(onNextTab)
    return pointerInput(enabled, thresholdDp) {
        val thresholdPx = thresholdDp.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val startX = down.position.x
            val startY = down.position.y
            var tracking = true
            while (tracking) {
                val event = awaitPointerEvent(pass = PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed || change.isConsumed) {
                    tracking = false
                } else {
                    val direction =
                        classifyHorizontalTabSwipe(
                            dx = change.position.x - startX,
                            dy = change.position.y - startY,
                            thresholdPx = thresholdPx,
                        )
                    if (direction != null) {
                        change.consume()
                        when (direction) {
                            HorizontalTabSwipeDirection.PREV -> latestOnPrevTab()
                            HorizontalTabSwipeDirection.NEXT -> latestOnNextTab()
                        }
                        tracking = false
                    }
                }
            }
        }
    }
}
