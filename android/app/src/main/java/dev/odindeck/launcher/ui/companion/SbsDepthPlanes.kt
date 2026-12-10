package dev.odindeck.launcher.ui.companion

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Ordered stereo depth planes for the 6-plane Full-SBS compositor (Plane 0 = farthest, Plane 5 = closest).
 */
enum class SbsDepthPlane(
    internal val disparitiesDp: FloatArray,
) {
    BACKDROP(floatArrayOf(0f, 0f, 0f, 0f)),
    HUD_ANCHOR(floatArrayOf(0f, 2f, 3f, 5f)),
    BACKGROUND_ROWS(floatArrayOf(0f, 4f, 6f, 9f)),
    FOCUSED_ROW(floatArrayOf(0f, 7f, 11f, 16f)),
    FOCUSED_GAME(floatArrayOf(0f, 11f, 17f, 24f)),
    OVERLAY(floatArrayOf(0f, 15f, 23f, 32f)),
}

/**
 * Returns the stereo disparity in dp for [plane] at [depthStep] (clamped to `0..3`).
 */
fun resolveSbsPlaneDisparityDp(
    plane: SbsDepthPlane,
    depthStep: Int,
): Float = plane.disparitiesDp[depthStep.coerceIn(0, 3)]

/**
 * Returns true when the XR spatial 3D floating layout should be active.
 */
fun resolveSpatial3dLayoutActive(
    isSbsStereoActive: Boolean,
    xrSpatial3dLayoutEnabled: Boolean,
): Boolean = isSbsStereoActive && xrSpatial3dLayoutEnabled

internal class RegisteredPlaneEntry(
    var plane: SbsDepthPlane,
    val layer: GraphicsLayer,
    var childCoordinates: LayoutCoordinates? = null,
)

/**
 * Coordinates persistent per-plane [GraphicsLayer] recording and outer-viewport invalidation inside [SbsStereoViewport].
 */
class SbsStereoLayerController(
    private val graphicsContext: GraphicsContext,
) {
    internal var viewportCoordinates: LayoutCoordinates? = null
    internal var isCompositingOuter: Boolean = false
    internal var compositeRevision by mutableLongStateOf(0L)
        private set
    private val registered = LinkedHashMap<Any, RegisteredPlaneEntry>()

    internal fun notifyDirty() {
        if (!isCompositingOuter) {
            compositeRevision += 1L
        }
    }

    internal fun updateCoordinates(
        nodeId: Any,
        coordinates: LayoutCoordinates,
    ) {
        val entry = registered[nodeId] ?: return
        entry.childCoordinates = coordinates
        notifyDirty()
    }

    internal fun recordIntoPlane(
        plane: SbsDepthPlane,
        nodeId: Any,
        childCoordinates: LayoutCoordinates?,
        drawScope: ContentDrawScope,
    ) {
        val entry =
            registered.getOrPut(nodeId) {
                RegisteredPlaneEntry(plane = plane, layer = graphicsContext.createGraphicsLayer())
            }
        entry.plane = plane
        if (childCoordinates != null) entry.childCoordinates = childCoordinates
        with(drawScope) {
            entry.layer.record { drawScope.drawContent() }
        }
        notifyDirty()
    }

    internal fun entriesFor(plane: SbsDepthPlane): List<RegisteredPlaneEntry> =
        registered.values.filter { it.plane == plane }

    internal fun resolveOffsetInViewport(childCoordinates: LayoutCoordinates?): Offset {
        val root = viewportCoordinates?.takeIf { it.isAttached } ?: return Offset.Zero
        val child = childCoordinates?.takeIf { it.isAttached } ?: return Offset.Zero
        return root.localPositionOf(child, Offset.Zero)
    }

    internal fun releaseNode(nodeId: Any) {
        registered.remove(nodeId)?.let {
            graphicsContext.releaseGraphicsLayer(it.layer)
            notifyDirty()
        }
    }

    internal fun releaseAll() {
        registered.values.forEach { graphicsContext.releaseGraphicsLayer(it.layer) }
        registered.clear()
    }
}

val LocalSbsLayerController = compositionLocalOf<SbsStereoLayerController?> { null }

private class LayoutCoordinatesRef {
    var value: LayoutCoordinates? = null
}

/**
 * Assigns this composable subtree to [plane] inside [SbsStereoViewport].
 * Zero-cost no-op in 2D mode when [LocalSbsLayerController.current] is null.
 */
fun Modifier.sbsDepthPlane(plane: SbsDepthPlane): Modifier =
    composed {
        val controller = LocalSbsLayerController.current ?: return@composed this
        val childCoords = remember { LayoutCoordinatesRef() }
        val nodeId = remember { Any() }
        DisposableEffect(controller, nodeId) {
            onDispose { controller.releaseNode(nodeId) }
        }
        this
            .onGloballyPositioned { coords ->
                childCoords.value = coords
                controller.updateCoordinates(nodeId, coords)
            }.drawWithContent {
                controller.recordIntoPlane(
                    plane = plane,
                    nodeId = nodeId,
                    childCoordinates = childCoords.value,
                    drawScope = this,
                )
            }
    }
