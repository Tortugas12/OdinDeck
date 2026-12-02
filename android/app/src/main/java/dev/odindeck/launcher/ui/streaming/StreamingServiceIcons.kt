package dev.odindeck.launcher.ui.streaming

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.ui.input.LocalSystemIconPack
import dev.odindeck.launcher.ui.systems.HardwareIconStyle
import dev.odindeck.launcher.ui.systems.SystemIconPack
import dev.odindeck.launcher.ui.systems.drawHardwareDot
import dev.odindeck.launcher.ui.systems.drawHardwarePath
import dev.odindeck.launcher.ui.systems.drawHardwareRoundRect
import dev.odindeck.launcher.ui.systems.resolveBundledIconAssetUri
import dev.odindeck.launcher.ui.systems.resolveHardwareStyle

internal fun streamingServiceColors(serviceId: String): Pair<Color, Color> =
    when (serviceId) {
        StreamingServicesRegistry.SERVICE_ARTEMIS -> Color(0xFF38BDF8) to Color(0xFF818CF8)
        StreamingServicesRegistry.SERVICE_PXPLAY -> Color(0xFF3B82F6) to Color(0xFF60A5FA)
        StreamingServicesRegistry.SERVICE_XBXPLAY -> Color(0xFF22C55E) to Color(0xFF4ADE80)
        StreamingServicesRegistry.SERVICE_XBOX_CLOUD -> Color(0xFF10B981) to Color(0xFF34D399)
        StreamingServicesRegistry.SERVICE_USBANYWHERE -> Color(0xFF06B6D4) to Color(0xFF22D3EE)
        else -> Color(0xFF38BDF8) to Color(0xFF2563EB)
    }

@Composable
fun StreamingServiceIconBadge(
    serviceId: String,
    iconPack: SystemIconPack = LocalSystemIconPack.current,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    val (accent, secondaryAccent) = streamingServiceColors(serviceId)
    val onSurface = MaterialTheme.colorScheme.onSurface
    val primary = if (iconPack == SystemIconPack.OLED_NEON) accent else MaterialTheme.colorScheme.primary
    val secondary = if (iconPack == SystemIconPack.OLED_NEON) secondaryAccent else MaterialTheme.colorScheme.secondary
    val shape = RoundedCornerShape(16.dp)
    var assetFailed by remember(iconPack, serviceId) { mutableStateOf(false) }
    val badgeModifier =
        when {
            iconPack == SystemIconPack.OLED_NEON ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(Color.Black)
                    .border(BorderStroke(1.dp, accent.copy(alpha = 0.45f)), shape)
            !assetFailed ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(Color.Transparent)
            else ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.22f), secondaryAccent.copy(alpha = 0.14f))))
        }

    Box(modifier = badgeModifier, contentAlignment = Alignment.Center) {
        if (!assetFailed) {
            AsyncImage(
                model = resolveBundledIconAssetUri(iconPack, serviceId),
                contentDescription = serviceId,
                contentScale = ContentScale.Crop,
                onError = { assetFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                val style = resolveHardwareStyle(iconPack, primary, secondary, onSurface, accent, secondaryAccent)
                drawStreamingServiceVector(serviceId, style)
            }
        }
    }
}

internal fun DrawScope.drawStreamingServiceVector(
    serviceId: String,
    style: HardwareIconStyle,
) {
    when (serviceId) {
        StreamingServicesRegistry.SERVICE_ARTEMIS -> drawArtemisMoonWaves(style)
        StreamingServicesRegistry.SERVICE_PXPLAY -> drawPxPlayGlyph(style)
        StreamingServicesRegistry.SERVICE_XBXPLAY -> drawXbxPlayGlyph(style)
        StreamingServicesRegistry.SERVICE_XBOX_CLOUD -> drawXboxCloudGlyph(style)
        StreamingServicesRegistry.SERVICE_USBANYWHERE -> drawUsbAnywhereGlyph(style)
        else -> drawSteamLinkGlyph(style)
    }
}

private fun DrawScope.drawArtemisMoonWaves(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    val moon =
        Path().apply {
            moveTo(w * 0.46f, h * 0.12f)
            cubicTo(w * 0.14f, h * 0.16f, w * 0.10f, h * 0.78f, w * 0.48f, h * 0.88f)
            cubicTo(w * 0.28f, h * 0.72f, w * 0.28f, h * 0.28f, w * 0.46f, h * 0.12f)
            close()
        }
    drawHardwarePath(moon, style)
    for (step in 1..2) {
        val inset = 0.12f * step
        drawArc(
            color = style.accentFill,
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(w * (0.48f - inset * 0.4f), h * (0.36f - inset)),
            size = Size(w * (0.28f + inset * 0.8f), h * (0.28f + inset * 2f)),
            style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawPxPlayGlyph(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    val pad =
        Path().apply {
            moveTo(w * 0.24f, h * 0.30f)
            lineTo(w * 0.76f, h * 0.30f)
            cubicTo(w * 0.92f, h * 0.34f, w * 0.94f, h * 0.74f, w * 0.82f, h * 0.86f)
            lineTo(w * 0.66f, h * 0.66f)
            lineTo(w * 0.34f, h * 0.66f)
            lineTo(w * 0.18f, h * 0.86f)
            cubicTo(w * 0.06f, h * 0.74f, w * 0.08f, h * 0.34f, w * 0.24f, h * 0.30f)
            close()
        }
    drawHardwarePath(pad, style)
    drawArc(
        color = style.accentFill,
        startAngle = 215f,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(w * 0.24f, h * 0.08f),
        size = Size(w * 0.52f, h * 0.26f),
        style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round),
    )
    drawHardwareDot(Offset(w * 0.36f, h * 0.48f), size.minDimension * 0.065f, style)
    drawHardwareDot(Offset(w * 0.64f, h * 0.48f), size.minDimension * 0.065f, style)
}

private fun DrawScope.drawXbxPlayGlyph(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    drawHardwareRoundRect(Offset(w * 0.12f, h * 0.14f), Size(w * 0.76f, h * 0.76f), CornerRadius(w * 0.38f), style)
    val lineColor = if (style.isBlueprint || style.pack == SystemIconPack.OLED_NEON) style.accentFill else style.detailColor
    drawLine(lineColor, Offset(w * 0.30f, h * 0.32f), Offset(w * 0.70f, h * 0.72f), style.strokeWidthPx * 1.15f, StrokeCap.Round)
    drawLine(lineColor, Offset(w * 0.70f, h * 0.32f), Offset(w * 0.30f, h * 0.72f), style.strokeWidthPx * 1.15f, StrokeCap.Round)
}

private fun DrawScope.drawXboxCloudGlyph(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    drawHardwareRoundRect(Offset(w * 0.08f, h * 0.40f), Size(w * 0.84f, h * 0.42f), CornerRadius(h * 0.21f), style)
    drawHardwareRoundRect(Offset(w * 0.22f, h * 0.20f), Size(w * 0.48f, h * 0.44f), CornerRadius(w * 0.24f), style)
    val lineColor = if (style.isBlueprint || style.pack == SystemIconPack.OLED_NEON) style.accentFill else style.detailColor
    drawLine(lineColor, Offset(w * 0.38f, h * 0.50f), Offset(w * 0.60f, h * 0.70f), style.strokeWidthPx, StrokeCap.Round)
    drawLine(lineColor, Offset(w * 0.60f, h * 0.50f), Offset(w * 0.38f, h * 0.70f), style.strokeWidthPx, StrokeCap.Round)
}

private fun DrawScope.drawSteamLinkGlyph(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    drawLine(style.accentFill, Offset(w * 0.24f, h * 0.66f), Offset(w * 0.68f, h * 0.34f), style.strokeWidthPx * 1.5f, StrokeCap.Round)
    drawHardwareDot(Offset(w * 0.68f, h * 0.34f), size.minDimension * 0.17f, style, color = style.accentFill)
    drawHardwareDot(Offset(w * 0.24f, h * 0.66f), size.minDimension * 0.13f, style)
    drawArc(
        color = style.accentFill,
        startAngle = -35f,
        sweepAngle = 70f,
        useCenter = false,
        topLeft = Offset(w * 0.64f, h * 0.12f),
        size = Size(w * 0.30f, h * 0.44f),
        style = Stroke(width = style.strokeWidthPx * 0.85f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawUsbAnywhereGlyph(style: HardwareIconStyle) {
    val w = size.width
    val h = size.height
    drawLine(style.accentFill, Offset(w * 0.50f, h * 0.84f), Offset(w * 0.50f, h * 0.18f), style.strokeWidthPx * 1.25f, StrokeCap.Round)
    drawLine(style.accentFill, Offset(w * 0.50f, h * 0.62f), Offset(w * 0.24f, h * 0.42f), style.strokeWidthPx, StrokeCap.Round)
    drawLine(style.accentFill, Offset(w * 0.24f, h * 0.42f), Offset(w * 0.24f, h * 0.30f), style.strokeWidthPx, StrokeCap.Round)
    drawLine(style.accentFill, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.76f, h * 0.34f), style.strokeWidthPx, StrokeCap.Round)
    drawHardwareDot(Offset(w * 0.50f, h * 0.84f), size.minDimension * 0.11f, style, color = style.accentFill)
    drawHardwareDot(Offset(w * 0.24f, h * 0.28f), size.minDimension * 0.08f, style)
    drawHardwareRoundRect(Offset(w * 0.68f, h * 0.24f), Size(w * 0.16f, h * 0.16f), CornerRadius(w * 0.04f), style)
    drawHardwareDot(Offset(w * 0.50f, h * 0.15f), size.minDimension * 0.09f, style, color = style.accentFill)
}
