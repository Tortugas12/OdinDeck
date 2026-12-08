package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
 * Renders a single interactive Compose tree into a Full-SBS stereo viewport
 * (left eye + right eye with symmetric parallax) without duplicating focus nodes.
 */
@Composable
fun SbsStereoViewport(
    active: Boolean,
    depthStep: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!active) {
        CompositionLocalProvider(LocalSbsStereoActive provides false) {
            content()
        }
        return
    }
    val graphicsLayer = rememberGraphicsLayer()
    val halfParallaxPx = with(LocalDensity.current) { (resolveSbsParallaxDp(depthStep) / 2f).dp.toPx() }
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color.Black)) {
        val eyeWidth = maxWidth / 2
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        val halfW = size.width / 2f
                        clipRect(left = 0f, top = 0f, right = halfW, bottom = size.height) {
                            translate(left = halfParallaxPx) { drawLayer(graphicsLayer) }
                        }
                        clipRect(left = halfW, top = 0f, right = size.width, bottom = size.height) {
                            translate(left = halfW - halfParallaxPx) { drawLayer(graphicsLayer) }
                        }
                    },
        ) {
            Box(
                modifier =
                    Modifier
                        .width(eyeWidth)
                        .fillMaxHeight()
                        .drawWithContent {
                            graphicsLayer.record { this@drawWithContent.drawContent() }
                        },
            ) {
                CompositionLocalProvider(LocalSbsStereoActive provides true) {
                    content()
                }
            }
        }
    }
}
