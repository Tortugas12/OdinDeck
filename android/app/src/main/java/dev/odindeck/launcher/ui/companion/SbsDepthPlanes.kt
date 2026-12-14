package dev.odindeck.launcher.ui.companion

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo

/**
 * Ordered stereo depth planes for the 7-plane Full-SBS compositor (Plane 0 = farthest, Plane 6 = closest).
 */
enum class SbsDepthPlane(
    internal val disparitiesDp: FloatArray,
) {
    BACKDROP(floatArrayOf(0f, 0f, 0f, 0f)),
    HUD_ANCHOR(floatArrayOf(0f, 2f, 3f, 5f)),
    BACKGROUND_ROWS(floatArrayOf(0f, 4f, 6f, 9f)),
    FOCUSED_ROW(floatArrayOf(0f, 7f, 11f, 16f)),
    FOCUSED_GAME(floatArrayOf(0f, 11f, 17f, 24f)),
    OVERLAY_SCRIM(floatArrayOf(0f, 0f, 0f, 0f)),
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

internal fun <T> createSbsPlaneBuckets(): Array<MutableList<T>> = Array(SbsDepthPlane.entries.size) { mutableListOf() }

internal inline fun <T> populateSbsPlaneBuckets(
    buckets: Array<MutableList<T>>,
    entries: List<T>,
    planeOf: (T) -> SbsDepthPlane,
) {
    for (i in 0 until buckets.size) {
        buckets[i].clear()
    }
    for (i in 0 until entries.size) {
        val entry = entries[i]
        buckets[planeOf(entry).ordinal].add(entry)
    }
}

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
    internal var bucketsDirty: Boolean = false
        private set
    private val registered = LinkedHashMap<Any, RegisteredPlaneEntry>()
    private val entryList = ArrayList<RegisteredPlaneEntry>()
    private val planeBuckets: Array<MutableList<RegisteredPlaneEntry>> = createSbsPlaneBuckets()

    internal fun notifyDirty() {
        if (!isCompositingOuter) {
            compositeRevision += 1L
        }
    }

    internal fun updateCoordinatesWithoutInvalidation(
        nodeId: Any,
        coordinates: LayoutCoordinates,
    ) {
        val entry = registered[nodeId] ?: return
        entry.childCoordinates = coordinates
    }

    internal fun recordIntoPlane(
        plane: SbsDepthPlane,
        nodeId: Any,
        childCoordinates: LayoutCoordinates?,
        drawScope: ContentDrawScope,
    ) {
        var entry = registered[nodeId]
        if (entry == null) {
            entry = RegisteredPlaneEntry(plane = plane, layer = graphicsContext.createGraphicsLayer())
            registered[nodeId] = entry
            entryList.add(entry)
            bucketsDirty = true
        } else if (entry.plane != plane) {
            entry.plane = plane
            bucketsDirty = true
        }
        if (childCoordinates != null) entry.childCoordinates = childCoordinates
        with(drawScope) {
            entry.layer.record { drawScope.drawContent() }
        }
        notifyDirty()
    }

    internal fun rebuildPlaneBuckets(): Boolean {
        if (!bucketsDirty) return false
        populateSbsPlaneBuckets(planeBuckets, entryList) { it.plane }
        bucketsDirty = false
        return true
    }

    internal fun bucketFor(plane: SbsDepthPlane): List<RegisteredPlaneEntry> = planeBuckets[plane.ordinal]

    internal fun resolveOffsetInViewport(childCoordinates: LayoutCoordinates?): Offset {
        val root = viewportCoordinates?.takeIf { it.isAttached } ?: return Offset.Zero
        val child = childCoordinates?.takeIf { it.isAttached } ?: return Offset.Zero
        return root.localPositionOf(child, Offset.Zero)
    }

    internal fun releaseNode(nodeId: Any) {
        registered.remove(nodeId)?.let { entry ->
            entryList.remove(entry)
            graphicsContext.releaseGraphicsLayer(entry.layer)
            bucketsDirty = true
            notifyDirty()
        }
    }

    internal fun releaseAll() {
        for (i in 0 until entryList.size) {
            graphicsContext.releaseGraphicsLayer(entryList[i].layer)
        }
        entryList.clear()
        registered.clear()
        for (i in 0 until planeBuckets.size) {
            planeBuckets[i].clear()
        }
        bucketsDirty = false
    }
}

val LocalSbsLayerController = compositionLocalOf<SbsStereoLayerController?> { null }

/**
 * Assigns this composable subtree to [plane] inside [SbsStereoViewport].
 * Zero-cost no-op in 2D mode when [LocalSbsLayerController.current] is null.
 */
fun Modifier.sbsDepthPlane(plane: SbsDepthPlane): Modifier = this then SbsDepthPlaneElement(plane)

private data class SbsDepthPlaneElement(
    val plane: SbsDepthPlane,
) : ModifierNodeElement<SbsDepthPlaneNode>() {
    override fun create(): SbsDepthPlaneNode = SbsDepthPlaneNode(plane)

    override fun update(node: SbsDepthPlaneNode) {
        node.updatePlane(plane)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "sbsDepthPlane"
        properties["plane"] = plane
    }
}

private class SbsDepthPlaneNode(
    var plane: SbsDepthPlane,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var childCoordinates: LayoutCoordinates? = null
    private var attachedController: SbsStereoLayerController? = null

    fun updatePlane(newPlane: SbsDepthPlane) {
        if (plane != newPlane) {
            plane = newPlane
            attachedController?.releaseNode(this)
            attachedController = null
            childCoordinates = null
            invalidateDraw()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        childCoordinates = coordinates
        attachedController?.updateCoordinatesWithoutInvalidation(this, coordinates)
    }

    override fun ContentDrawScope.draw() {
        val controller = currentValueOf(LocalSbsLayerController)
        if (controller == null) {
            attachedController?.releaseNode(this@SbsDepthPlaneNode)
            attachedController = null
            drawContent()
            return
        }
        if (attachedController != null && attachedController !== controller) {
            attachedController?.releaseNode(this@SbsDepthPlaneNode)
        }
        attachedController = controller
        controller.recordIntoPlane(
            plane = plane,
            nodeId = this@SbsDepthPlaneNode,
            childCoordinates = childCoordinates,
            drawScope = this,
        )
    }

    override fun onReset() {
        attachedController?.releaseNode(this)
        attachedController = null
        childCoordinates = null
    }

    override fun onDetach() {
        attachedController?.releaseNode(this)
        attachedController = null
        childCoordinates = null
    }
}
