package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.drawSonyMicrosoftControllerGlyph(
    glyph: SystemIconGlyph,
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.PS1_PAD -> drawPs1Pad(pack, primary, secondary, onSurface)
        SystemIconGlyph.PS2_DUALSHOCK2 -> drawPs2Console(pack, primary, secondary, onSurface)
        SystemIconGlyph.PS3_DUALSHOCK3 -> drawPs3DualShock3(pack, primary, secondary, onSurface)
        SystemIconGlyph.PSP_HANDHELD -> drawPspHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.VITA_HANDHELD -> drawVitaHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.XBOX_DUKE -> drawXboxDuke(pack, primary, secondary, onSurface)
        SystemIconGlyph.XBOX360_PAD -> drawXbox360Tower(pack, primary, secondary, onSurface)
        else -> drawPs1Pad(pack, primary, secondary, onSurface)
    }
}

private fun DrawScope.drawPs1Pad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF94A3B8), Color(0xFF38BDF8))
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.22f)
            lineTo(w * 0.76f, h * 0.22f)
            cubicTo(w * 0.90f, h * 0.22f, w * 0.95f, h * 0.56f, w * 0.88f, h * 0.82f)
            cubicTo(w * 0.84f, h * 0.90f, w * 0.73f, h * 0.88f, w * 0.69f, h * 0.70f)
            lineTo(w * 0.65f, h * 0.56f)
            lineTo(w * 0.35f, h * 0.56f)
            lineTo(w * 0.31f, h * 0.70f)
            cubicTo(w * 0.27f, h * 0.88f, w * 0.16f, h * 0.90f, w * 0.12f, h * 0.82f)
            cubicTo(w * 0.05f, h * 0.56f, w * 0.10f, h * 0.22f, w * 0.24f, h * 0.22f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareCross(Offset(w * 0.25f, h * 0.41f), w * 0.065f, s)
    val d = size.minDimension * 0.036f
    drawHardwareDot(Offset(w * 0.75f, h * 0.33f), d, s, color = if (pack == SystemIconPack.EMBLEMS) Color(0xFF34D399) else s.detailColor)
    drawHardwareDot(Offset(w * 0.75f, h * 0.49f), d, s, color = if (pack == SystemIconPack.EMBLEMS) Color(0xFF60A5FA) else s.detailColor)
    drawHardwareDot(Offset(w * 0.67f, h * 0.41f), d, s, color = if (pack == SystemIconPack.EMBLEMS) Color(0xFFF472B6) else s.detailColor)
    drawHardwareDot(Offset(w * 0.83f, h * 0.41f), d, s, color = if (pack == SystemIconPack.EMBLEMS) Color(0xFFEF4444) else s.detailColor)
}

private fun DrawScope.drawPs2Console(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF3B82F6))
    // Vertical PS2 ribbed monolith tower on left + compact DualShock on right
    drawHardwareRoundRect(Offset(w * 0.14f, h * 0.08f), Size(w * 0.34f, h * 0.84f), CornerRadius(w * 0.04f), s)
    val stripeColor = if (pack == SystemIconPack.EMBLEMS) Color(0xFF3B82F6) else s.accentFill
    drawLine(stripeColor, Offset(w * 0.22f, h * 0.16f), Offset(w * 0.22f, h * 0.84f), s.strokeWidthPx * 0.9f, StrokeCap.Round)
    drawLine(s.detailColor, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.38f, h * 0.80f), s.strokeWidthPx * 0.55f)
    // Compact DualShock 2 silhouette next to tower
    drawHardwareRoundRect(Offset(w * 0.54f, h * 0.48f), Size(w * 0.36f, h * 0.32f), CornerRadius(w * 0.10f), s)
    drawHardwareDot(Offset(w * 0.65f, h * 0.68f), size.minDimension * 0.045f, s)
    drawHardwareDot(Offset(w * 0.79f, h * 0.68f), size.minDimension * 0.045f, s)
}

private fun DrawScope.drawPs3DualShock3(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF6366F1))
    val body =
        Path().apply {
            moveTo(w * 0.25f, h * 0.18f)
            quadraticTo(w * 0.50f, h * 0.14f, w * 0.75f, h * 0.18f)
            cubicTo(w * 0.92f, h * 0.24f, w * 0.94f, h * 0.58f, w * 0.86f, h * 0.84f)
            cubicTo(w * 0.82f, h * 0.92f, w * 0.72f, h * 0.88f, w * 0.66f, h * 0.68f)
            lineTo(w * 0.34f, h * 0.68f)
            cubicTo(w * 0.28f, h * 0.88f, w * 0.18f, h * 0.92f, w * 0.14f, h * 0.84f)
            cubicTo(w * 0.06f, h * 0.58f, w * 0.08f, h * 0.24f, w * 0.25f, h * 0.18f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareDot(Offset(w * 0.50f, h * 0.41f), size.minDimension * 0.065f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.36f, h * 0.61f), size.minDimension * 0.072f, s)
    drawHardwareDot(Offset(w * 0.64f, h * 0.61f), size.minDimension * 0.072f, s)
}

private fun DrawScope.drawPspHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF0EA5E9))
    drawHardwareRoundRect(Offset(w * 0.04f, h * 0.22f), Size(w * 0.92f, h * 0.56f), CornerRadius(h * 0.28f), s)
    drawHardwareScreen(Offset(w * 0.25f, h * 0.30f), Size(w * 0.50f, h * 0.34f), CornerRadius(w * 0.03f), s)
    drawHardwareCross(Offset(w * 0.15f, h * 0.42f), w * 0.045f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.16f, h * 0.60f), size.minDimension * 0.048f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.85f, h * 0.45f), size.minDimension * 0.046f, s, color = s.accentFill)
}

private fun DrawScope.drawVitaHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF0F172A), Color(0xFF22D3EE))
    drawHardwareRoundRect(Offset(w * 0.04f, h * 0.20f), Size(w * 0.92f, h * 0.60f), CornerRadius(h * 0.30f), s)
    drawHardwareScreen(Offset(w * 0.26f, h * 0.28f), Size(w * 0.48f, h * 0.44f), CornerRadius(w * 0.04f), s)
    drawHardwareCross(Offset(w * 0.155f, h * 0.40f), w * 0.042f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.845f, h * 0.40f), size.minDimension * 0.042f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.17f, h * 0.61f), size.minDimension * 0.056f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.83f, h * 0.61f), size.minDimension * 0.056f, s, color = s.accentFill)
}

private fun DrawScope.drawXboxDuke(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF22C55E))
    val body =
        Path().apply {
            moveTo(w * 0.22f, h * 0.16f)
            cubicTo(w * 0.40f, h * 0.10f, w * 0.60f, h * 0.10f, w * 0.78f, h * 0.16f)
            cubicTo(w * 0.96f, h * 0.22f, w * 0.98f, h * 0.64f, w * 0.84f, h * 0.86f)
            cubicTo(w * 0.74f, h * 0.92f, w * 0.64f, h * 0.74f, w * 0.50f, h * 0.72f)
            cubicTo(w * 0.36f, h * 0.74f, w * 0.26f, h * 0.92f, w * 0.16f, h * 0.86f)
            cubicTo(w * 0.02f, h * 0.64f, w * 0.04f, h * 0.22f, w * 0.22f, h * 0.16f)
            close()
        }
    drawHardwarePath(body, s)
    drawOval(s.accentFill, Offset(w * 0.38f, h * 0.24f), Size(w * 0.24f, h * 0.28f), style = Stroke(width = s.strokeWidthPx))
    drawHardwareDot(Offset(w * 0.23f, h * 0.38f), size.minDimension * 0.06f, s)
    drawHardwareDot(Offset(w * 0.68f, h * 0.60f), size.minDimension * 0.055f, s)
    drawHardwareDot(Offset(w * 0.78f, h * 0.38f), size.minDimension * 0.052f, s, color = s.accentFill)
}

private fun DrawScope.drawXbox360Tower(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF4ADE80))
    // Concave Xbox 360 vertical tower silhouette
    val tower =
        Path().apply {
            moveTo(w * 0.28f, h * 0.08f)
            quadraticTo(w * 0.50f, h * 0.12f, w * 0.72f, h * 0.08f)
            quadraticTo(w * 0.66f, h * 0.50f, w * 0.72f, h * 0.92f)
            quadraticTo(w * 0.50f, h * 0.88f, w * 0.28f, h * 0.92f)
            quadraticTo(w * 0.34f, h * 0.50f, w * 0.28f, h * 0.08f)
            close()
        }
    drawHardwarePath(tower, s)
    // Disc tray slot
    drawLine(s.detailColor, Offset(w * 0.40f, h * 0.22f), Offset(w * 0.40f, h * 0.54f), s.strokeWidthPx * 0.7f, StrokeCap.Round)
    // Iconic glowing Ring of Light power button
    val ringColor = if (pack == SystemIconPack.EMBLEMS) Color(0xFF4ADE80) else s.accentFill
    drawCircle(
        color = ringColor,
        radius = size.minDimension * 0.105f,
        center = Offset(w * 0.52f, h * 0.66f),
        style = Stroke(width = s.strokeWidthPx * 0.95f),
    )
    drawHardwareDot(Offset(w * 0.52f, h * 0.66f), size.minDimension * 0.032f, s, color = ringColor)
}
