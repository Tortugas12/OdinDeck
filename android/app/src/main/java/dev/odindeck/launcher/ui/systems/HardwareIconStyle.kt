package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke

internal data class HardwareIconStyle(
    val pack: SystemIconPack,
    val bodyFill: Color,
    val accentFill: Color,
    val detailColor: Color,
    val highlightColor: Color,
    val strokeColor: Color,
    val strokeWidthPx: Float,
    val isBlueprint: Boolean,
)

private val BlueprintBackgroundCutout = Color(0xFF0B101A)

internal fun DrawScope.resolveHardwareStyle(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
    emblemBody: Color = primary,
    emblemAccent: Color = secondary,
): HardwareIconStyle =
    when (pack) {
        SystemIconPack.SILHOUETTE ->
            HardwareIconStyle(
                pack = pack,
                bodyFill = onSurface.copy(alpha = 0.94f),
                accentFill = primary,
                detailColor = BlueprintBackgroundCutout.copy(alpha = 0.72f),
                highlightColor = onSurface.copy(alpha = 0.16f),
                strokeColor = primary,
                strokeWidthPx = size.minDimension * 0.055f,
                isBlueprint = false,
            )
        SystemIconPack.EMBLEMS ->
            HardwareIconStyle(
                pack = pack,
                bodyFill = emblemBody,
                accentFill = emblemAccent,
                detailColor = BlueprintBackgroundCutout.copy(alpha = 0.78f),
                highlightColor = Color.White.copy(alpha = 0.24f),
                strokeColor = emblemAccent,
                strokeWidthPx = size.minDimension * 0.048f,
                isBlueprint = false,
            )
        SystemIconPack.BLUEPRINT ->
            HardwareIconStyle(
                pack = pack,
                bodyFill = primary.copy(alpha = 0.10f),
                accentFill = secondary,
                detailColor = secondary.copy(alpha = 0.85f),
                highlightColor = secondary.copy(alpha = 0.45f),
                strokeColor = primary,
                strokeWidthPx = size.minDimension * 0.036f,
                isBlueprint = true,
            )
        SystemIconPack.OLED_NEON ->
            HardwareIconStyle(
                pack = pack,
                bodyFill = Color.Black,
                accentFill = primary,
                detailColor = Color.Black,
                highlightColor = primary.copy(alpha = 0.28f),
                strokeColor = primary,
                strokeWidthPx = size.minDimension * 0.040f,
                isBlueprint = false,
            )
    }

internal fun DrawScope.drawHardwarePath(
    path: Path,
    style: HardwareIconStyle,
    useAccent: Boolean = false,
) {
    val lineColor = if (useAccent) style.accentFill else style.strokeColor
    when {
        style.pack == SystemIconPack.OLED_NEON -> {
            drawPath(path = path, color = Color.Black, style = Fill)
            drawPath(
                path = path,
                color = lineColor.copy(alpha = 0.28f),
                style = Stroke(width = style.strokeWidthPx * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        style.isBlueprint ->
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        else -> {
            drawPath(path = path, color = if (useAccent) style.accentFill else style.bodyFill, style = Fill)
            drawPath(
                path = path,
                color = style.highlightColor,
                style = Stroke(width = style.strokeWidthPx * 0.45f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

internal fun DrawScope.drawHardwareRoundRect(
    topLeft: Offset,
    rectSize: Size,
    cornerRadius: CornerRadius,
    style: HardwareIconStyle,
    useAccent: Boolean = false,
) {
    val lineColor = if (useAccent) style.accentFill else style.strokeColor
    when {
        style.pack == SystemIconPack.OLED_NEON -> {
            drawRoundRect(color = Color.Black, topLeft = topLeft, size = rectSize, cornerRadius = cornerRadius)
            drawRoundRect(
                color = lineColor.copy(alpha = 0.28f),
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawRoundRect(
                color = lineColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        style.isBlueprint ->
            drawRoundRect(
                color = lineColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        else -> {
            drawRoundRect(
                color = if (useAccent) style.accentFill else style.bodyFill,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
            )
            drawRoundRect(
                color = style.highlightColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx * 0.4f),
            )
        }
    }
}

internal fun DrawScope.drawHardwareScreen(
    topLeft: Offset,
    rectSize: Size,
    cornerRadius: CornerRadius,
    style: HardwareIconStyle,
) {
    when {
        style.pack == SystemIconPack.OLED_NEON -> {
            drawRoundRect(color = Color.Black, topLeft = topLeft, size = rectSize, cornerRadius = cornerRadius)
            drawRoundRect(
                color = style.accentFill,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx * 0.85f),
            )
        }
        style.isBlueprint ->
            drawRoundRect(
                color = style.accentFill,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx * 0.85f),
            )
        else -> {
            drawRoundRect(color = style.detailColor, topLeft = topLeft, size = rectSize, cornerRadius = cornerRadius)
            drawRoundRect(
                color = style.accentFill.copy(alpha = 0.38f),
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = style.strokeWidthPx * 0.45f),
            )
        }
    }
}

internal fun DrawScope.drawHardwareCross(
    center: Offset,
    arm: Float,
    style: HardwareIconStyle,
    color: Color = if (style.isBlueprint || style.pack == SystemIconPack.OLED_NEON) style.accentFill else style.detailColor,
) {
    val w = style.strokeWidthPx * 1.05f
    drawLine(color, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), w, StrokeCap.Round)
    drawLine(color, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), w, StrokeCap.Round)
}

internal fun DrawScope.drawHardwareDot(
    center: Offset,
    radius: Float,
    style: HardwareIconStyle,
    color: Color = if (style.isBlueprint || style.pack == SystemIconPack.OLED_NEON) style.accentFill else style.detailColor,
) {
    if (style.pack == SystemIconPack.OLED_NEON) {
        drawCircle(Color.Black, radius = radius, center = center)
        drawCircle(color, radius = radius, center = center, style = Stroke(width = style.strokeWidthPx * 0.85f))
    } else if (style.isBlueprint) {
        drawCircle(color, radius = radius, center = center, style = Stroke(width = style.strokeWidthPx * 0.8f))
    } else {
        drawCircle(color, radius = radius, center = center)
    }
}
