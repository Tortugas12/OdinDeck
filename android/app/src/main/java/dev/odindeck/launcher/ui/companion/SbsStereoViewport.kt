package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.dp

internal fun resolveSbsViewportActive(
    is3dSbsActive: Boolean,
    isExternalDisplaySbsWide: Boolean,
): Boolean = is3dSbsActive && isExternalDisplaySbsWide

internal fun resolveSbsParallaxDp(depthStep: Int): Float =
    when (depthStep.coerceIn(0, 3)) {
        0 -> 0f
        1 -> 4f
        2 -> 8f
        else -> 14f
    }

internal fun sbsDepthLabel(depthStep: Int): String =
    when (depthStep.coerceIn(0, 3)) {
        0 -> "Off"
        1 -> "Low"
        2 -> "Med"
        else -> "High"
    }

internal fun stepSbsDepth(
    currentStep: Int,
    delta: Int,
): Int = (currentStep + delta).coerceIn(0, 3)

val LocalSbsStereoActive = compositionLocalOf { false }

/**
 * Renders a single interactive Compose tree into a 7-plane Full-SBS stereo viewport
 * (left eye + right eye with per-plane symmetric parallax) without duplicating focus nodes.
 */
@Composable
fun SbsStereoViewport(
    active: Boolean,
    depthStep: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent() } }
    if (!active) {
        CompositionLocalProvider(
            LocalSbsStereoActive provides false,
            LocalSbsLayerController provides null,
        ) {
            movableContent()
        }
        return
    }
    val graphicsContext = LocalGraphicsContext.current
    val controller = remember(graphicsContext) { SbsStereoLayerController(graphicsContext) }
    DisposableEffect(controller) {
        onDispose { controller.releaseAll() }
    }
    val fallbackLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val halfPlaneDisparitiesPx =
        remember(depthStep, density) {
            val planes = SbsDepthPlane.entries
            FloatArray(planes.size) { index ->
                with(density) { (resolveSbsPlaneDisparityDp(planes[index], depthStep) / 2f).dp.toPx() }
            }
        }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        // Subscribe outer stereo compositor to draw-only invalidations from child planes/fallbackLayer.
                        controller.compositeRevision
                        controller.isCompositingOuter = true
                        try {
                            drawContent()
                        } finally {
                            controller.isCompositingOuter = false
                        }
                        controller.rebuildPlaneBuckets()
                        val halfW = size.width / 2f
                        drawStereoEye(
                            clipLeft = 0f,
                            clipRight = halfW,
                            eyeOffsetX = 0f,
                            disparitySign = 1f,
                            halfPlaneDisparitiesPx = halfPlaneDisparitiesPx,
                            controller = controller,
                            fallbackLayer = fallbackLayer,
                        )
                        drawStereoEye(
                            clipLeft = halfW,
                            clipRight = size.width,
                            eyeOffsetX = halfW,
                            disparitySign = -1f,
                            halfPlaneDisparitiesPx = halfPlaneDisparitiesPx,
                            controller = controller,
                            fallbackLayer = fallbackLayer,
                        )
                    },
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(0.5f)
                        .fillMaxHeight()
                        .clipToBounds()
                        .onGloballyPositioned { controller.viewportCoordinates = it }
                        .drawWithContent {
                            fallbackLayer.record { this@drawWithContent.drawContent() }
                            if (!controller.isCompositingOuter) {
                                controller.notifyDirty()
                            }
                        },
            ) {
                val halfWidthConfig = rememberHalfWidthConfiguration()
                CompositionLocalProvider(
                    LocalSbsStereoActive provides true,
                    LocalSbsLayerController provides controller,
                    androidx.compose.ui.platform.LocalConfiguration provides halfWidthConfig,
                ) {
                    movableContent()
                }
            }
        }
    }
}

@Composable
private fun rememberHalfWidthConfiguration(): android.content.res.Configuration {
    val baseConfig = androidx.compose.ui.platform.LocalConfiguration.current
    return remember(baseConfig) {
        android.content.res.Configuration(baseConfig).apply {
            screenWidthDp = (baseConfig.screenWidthDp / 2).coerceAtLeast(320)
            smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
        }
    }
}

private fun DrawScope.drawStereoEye(
    clipLeft: Float,
    clipRight: Float,
    eyeOffsetX: Float,
    disparitySign: Float,
    halfPlaneDisparitiesPx: FloatArray,
    controller: SbsStereoLayerController,
    fallbackLayer: GraphicsLayer,
) {
    val planes = SbsDepthPlane.entries
    clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
        for (p in 0 until planes.size) {
            val plane = planes[p]
            val planeShift = disparitySign * halfPlaneDisparitiesPx[p]
            if (plane == SbsDepthPlane.BACKGROUND_ROWS) {
                translate(left = eyeOffsetX + planeShift) {
                    drawLayer(fallbackLayer)
                }
            }
            val bucket = controller.bucketFor(plane)
            for (i in 0 until bucket.size) {
                val entry = bucket[i]
                val offset = controller.resolveOffsetInViewport(entry.childCoordinates)
                translate(
                    left = eyeOffsetX + planeShift + offset.x,
                    top = offset.y,
                ) {
                    drawLayer(entry.layer)
                }
            }
        }
    }
}
