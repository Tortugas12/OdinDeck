package dev.odindeck.launcher.ui.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.ActiveDrawer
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
        when (activeDrawer) {
            ActiveDrawer.MEDIA -> isDominantSwipe(-dy, dx, thresholdPx)
            ActiveDrawer.APPS -> isDominantSwipe(dy, dx, thresholdPx)
            ActiveDrawer.QUICK_CONSOLE -> isDominantSwipe(dx, dy, thresholdPx)
            ActiveDrawer.SETTINGS -> isDominantSwipe(-dx, dy, thresholdPx)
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
 * Legacy edge-swipe drawer modifier kept as a pure helper reference only.
 * No longer attached in OdinDeckAppHost; replaced on all devices by FloatingBottomDock.
 */
internal fun Modifier.edgeSwipeDrawerGestures(
    enabled: Boolean,
    activeDrawer: ActiveDrawer?,
    hasBlockingOverlay: Boolean,
    onOpenDrawer: (ActiveDrawer) -> Unit,
    onDismissDrawer: () -> Unit,
): Modifier =
    if (!enabled || hasBlockingOverlay) {
        this
    } else {
        pointerInput(enabled, activeDrawer, hasBlockingOverlay) {
            val edgeBandPx = EDGE_SWIPE_BAND_DP.dp.toPx()
            val thresholdPx = EDGE_SWIPE_THRESHOLD_DP.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startX = down.position.x
                val startY = down.position.y
                val widthPx = size.width.toFloat()
                val heightPx = size.height.toFloat()
                if (activeDrawer == null && !isInAnyEdgeBand(startX, startY, widthPx, heightPx, edgeBandPx)) {
                    return@awaitEachGesture
                }
                val observePass = resolveEdgeSwipePass(activeDrawer, startY, heightPx, edgeBandPx)
                var tracking = true
                while (tracking) {
                    val event = awaitPointerEvent(pass = observePass)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    val isBlocked = change == null || isEdgeSwipePointerBlocked(change.pressed, change.isConsumed)
                    if (isBlocked) {
                        tracking = false
                    } else {
                        val outcome =
                            classifyEdgeSwipe(
                                startX = startX,
                                startY = startY,
                                dx = change.position.x - startX,
                                dy = change.position.y - startY,
                                widthPx = widthPx,
                                heightPx = heightPx,
                                edgeBandPx = edgeBandPx,
                                thresholdPx = thresholdPx,
                                activeDrawer = activeDrawer,
                            )
                        if (outcome != null) {
                            change.consume()
                            tracking = false
                            when (outcome) {
                                is EdgeSwipeOutcome.OpenDrawer -> onOpenDrawer(outcome.drawer)
                                EdgeSwipeOutcome.DismissDrawer -> onDismissDrawer()
                            }
                        }
                    }
                }
            }
        }
    }
