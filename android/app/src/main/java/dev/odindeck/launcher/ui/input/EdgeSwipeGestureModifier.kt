package dev.odindeck.launcher.ui.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.components.DrawerSlideEdge
import dev.odindeck.launcher.ui.components.resolveDrawerSlideEdge
import kotlin.math.abs

internal const val EDGE_SWIPE_BAND_DP = 44f
internal const val EDGE_SWIPE_THRESHOLD_DP = 56f
internal const val EDGE_SWIPE_AXIS_DOMINANCE = 1.5f

internal sealed interface EdgeSwipeOutcome {
    data class OpenDrawer(
        val drawer: ActiveDrawer,
    ) : EdgeSwipeOutcome

    data object DismissDrawer : EdgeSwipeOutcome
}

internal fun isInAnyEdgeBand(
    startX: Float,
    startY: Float,
    widthPx: Float,
    heightPx: Float,
    edgeBandPx: Float,
): Boolean =
    startX <= edgeBandPx ||
        startX >= widthPx - edgeBandPx ||
        startY <= edgeBandPx ||
        startY >= heightPx - edgeBandPx

private fun isDominantSwipe(
    primaryDelta: Float,
    crossDelta: Float,
    thresholdPx: Float,
): Boolean = primaryDelta >= thresholdPx && primaryDelta > abs(crossDelta) * EDGE_SWIPE_AXIS_DOMINANCE

private fun classifyOpenSwipe(
    startX: Float,
    startY: Float,
    dx: Float,
    dy: Float,
    widthPx: Float,
    heightPx: Float,
    edgeBandPx: Float,
    thresholdPx: Float,
): EdgeSwipeOutcome? =
    when {
        startY <= edgeBandPx && isDominantSwipe(dy, dx, thresholdPx) ->
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.MEDIA)
        startY >= heightPx - edgeBandPx && isDominantSwipe(-dy, dx, thresholdPx) ->
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.APPS)
        startX >= widthPx - edgeBandPx && isDominantSwipe(-dx, dy, thresholdPx) ->
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.QUICK_CONSOLE)
        startX <= edgeBandPx && isDominantSwipe(dx, dy, thresholdPx) ->
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.SETTINGS)
        else -> null
    }

private fun classifyDismissSwipe(
    activeDrawer: ActiveDrawer,
    dx: Float,
    dy: Float,
    thresholdPx: Float,
): EdgeSwipeOutcome? {
    val isClosing =
        when (resolveDrawerSlideEdge(activeDrawer)) {
            DrawerSlideEdge.TOP -> isDominantSwipe(-dy, dx, thresholdPx)
            DrawerSlideEdge.BOTTOM -> isDominantSwipe(dy, dx, thresholdPx)
            DrawerSlideEdge.RIGHT -> isDominantSwipe(dx, dy, thresholdPx)
            DrawerSlideEdge.LEFT -> isDominantSwipe(-dx, dy, thresholdPx)
        }
    return if (isClosing) EdgeSwipeOutcome.DismissDrawer else null
}

private fun hasValidSwipeGeometry(
    widthPx: Float,
    heightPx: Float,
    edgeBandPx: Float,
    thresholdPx: Float,
): Boolean = widthPx > 0f && heightPx > 0f && edgeBandPx > 0f && thresholdPx > 0f

internal fun classifyEdgeSwipe(
    startX: Float,
    startY: Float,
    dx: Float,
    dy: Float,
    widthPx: Float,
    heightPx: Float,
    edgeBandPx: Float,
    thresholdPx: Float,
    activeDrawer: ActiveDrawer?,
): EdgeSwipeOutcome? {
    if (!hasValidSwipeGeometry(widthPx, heightPx, edgeBandPx, thresholdPx)) return null
    return if (activeDrawer != null) {
        classifyDismissSwipe(activeDrawer, dx, dy, thresholdPx)
    } else {
        classifyOpenSwipe(startX, startY, dx, dy, widthPx, heightPx, edgeBandPx, thresholdPx)
    }
}

internal fun resolveEdgeSwipePass(
    activeDrawer: ActiveDrawer?,
    startY: Float,
    heightPx: Float,
    edgeBandPx: Float,
): PointerEventPass =
    if (activeDrawer == null && heightPx > 0f && startY >= heightPx - edgeBandPx) {
        PointerEventPass.Initial
    } else {
        PointerEventPass.Main
    }

internal fun isEdgeSwipePointerBlocked(
    pressed: Boolean,
    isConsumed: Boolean,
): Boolean = !pressed || isConsumed

/**
 * Closes a top or bottom drawer when a drag inside its list pulls past the end of that list.
 *
 * A list consumes every vertical drag, so [drawerDismissSwipe] never sees those moves directly. Only
 * leftover scroll from a finger that is down counts: gamepad focus also scrolls lists, and a drag
 * that moved the list first must not close the drawer when it reaches the end.
 */
internal class DrawerOverscrollTracker(
    private val drawer: ActiveDrawer,
    private val thresholdPx: Float,
) {
    private var isTracking = false
    private var pulledPx = 0f

    fun onPointerDown() {
        isTracking = true
        pulledPx = 0f
    }

    fun onPointerUp() {
        isTracking = false
    }

    /** Returns true once, when the pull is long enough to close the drawer. */
    fun onScroll(
        consumedY: Float,
        availableY: Float,
    ): Boolean {
        if (!isTracking) return false
        if (consumedY != 0f) {
            isTracking = false
            return false
        }
        pulledPx +=
            when (resolveDrawerSlideEdge(drawer)) {
                DrawerSlideEdge.BOTTOM -> availableY
                DrawerSlideEdge.TOP -> -availableY
                DrawerSlideEdge.LEFT, DrawerSlideEdge.RIGHT -> 0f
            }
        val shouldDismiss = pulledPx >= thresholdPx
        if (shouldDismiss) isTracking = false
        return shouldDismiss
    }
}

/**
 * Closes the open drawer when the user swipes it back toward the edge it came from. Drawers are
 * opened from FloatingBottomDock or the gamepad, never by swiping.
 */
@Composable
internal fun Modifier.drawerDismissSwipe(
    activeDrawer: ActiveDrawer?,
    hasBlockingOverlay: Boolean,
    onDismissDrawer: () -> Unit,
): Modifier {
    if (activeDrawer == null || hasBlockingOverlay) return this
    val latestOnDismiss by rememberUpdatedState(onDismissDrawer)
    val thresholdPx = with(LocalDensity.current) { EDGE_SWIPE_THRESHOLD_DP.dp.toPx() }
    val tracker = remember(activeDrawer, thresholdPx) { DrawerOverscrollTracker(activeDrawer, thresholdPx) }
    val scrollConnection =
        remember(tracker) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput && tracker.onScroll(consumed.y, available.y)) latestOnDismiss()
                    return Offset.Zero
                }
            }
        }
    return nestedScroll(scrollConnection).pointerInput(tracker) {
        val edgeBandPx = EDGE_SWIPE_BAND_DP.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            tracker.onPointerDown()
            var isSwipeCandidate = true
            var change: PointerInputChange? = down
            while (change != null && change.pressed) {
                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || isEdgeSwipePointerBlocked(change.pressed, change.isConsumed)) {
                    isSwipeCandidate = false
                } else if (isSwipeCandidate) {
                    val delta = change.position - down.position
                    val outcome =
                        classifyEdgeSwipe(
                            startX = down.position.x,
                            startY = down.position.y,
                            dx = delta.x,
                            dy = delta.y,
                            widthPx = size.width.toFloat(),
                            heightPx = size.height.toFloat(),
                            edgeBandPx = edgeBandPx,
                            thresholdPx = thresholdPx,
                            activeDrawer = activeDrawer,
                        )
                    if (outcome == EdgeSwipeOutcome.DismissDrawer) {
                        change.consume()
                        isSwipeCandidate = false
                        latestOnDismiss()
                    }
                }
            }
            tracker.onPointerUp()
        }
    }
}
