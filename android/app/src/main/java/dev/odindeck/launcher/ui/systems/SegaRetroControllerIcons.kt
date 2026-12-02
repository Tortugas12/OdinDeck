package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.drawSegaRetroControllerGlyph(
    glyph: SystemIconGlyph,
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.GENESIS_PAD -> drawGenesisPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.SMS_PAD -> drawSmsPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.GAMEGEAR_HANDHELD -> drawGameGearHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.SATURN_PAD -> drawSaturnPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.DREAMCAST_PAD -> drawDreamcastPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.LOCAL_PC -> drawLocalPcDesktop(pack, primary, secondary, onSurface)
        SystemIconGlyph.PC_STREAMING -> drawPcStreamingSetup(pack, primary, secondary, onSurface)
        SystemIconGlyph.ARCADE_FIGHTSTICK -> drawArcadeFightstick(pack, primary, secondary, onSurface)
        SystemIconGlyph.PCE_PAD -> drawPcePad(pack, primary, secondary, onSurface)
        SystemIconGlyph.ATARI_JOYSTICK -> drawAtariJoystick(pack, primary, secondary, onSurface)
        else -> drawGenericController(pack, primary, secondary, onSurface)
    }
}

private fun DrawScope.drawGenesisPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFFF43F5E))
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.22f)
            quadraticTo(w * 0.50f, h * 0.14f, w * 0.76f, h * 0.22f)
            cubicTo(w * 0.96f, h * 0.28f, w * 0.96f, h * 0.78f, w * 0.74f, h * 0.80f)
            quadraticTo(w * 0.50f, h * 0.66f, w * 0.26f, h * 0.80f)
            cubicTo(w * 0.04f, h * 0.78f, w * 0.04f, h * 0.28f, w * 0.24f, h * 0.22f)
            close()
        }
    drawHardwarePath(body, s)
    drawCircle(s.accentFill, size.minDimension * 0.105f, Offset(w * 0.27f, h * 0.49f), style = Stroke(width = s.strokeWidthPx))
    val r = size.minDimension * 0.048f
    drawHardwareDot(Offset(w * 0.60f, h * 0.57f), r, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.71f, h * 0.49f), r, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.82f, h * 0.43f), r, s, color = s.accentFill)
}

private fun DrawScope.drawSmsPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFFEF4444))
    drawHardwareRoundRect(Offset(w * 0.07f, h * 0.24f), Size(w * 0.86f, h * 0.52f), CornerRadius(w * 0.04f), s)
    drawLine(s.accentFill, Offset(w * 0.14f, h * 0.35f), Offset(w * 0.86f, h * 0.35f), s.strokeWidthPx * 0.65f, StrokeCap.Round)
    drawHardwareCross(Offset(w * 0.26f, h * 0.56f), w * 0.07f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.62f, h * 0.56f), size.minDimension * 0.056f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.79f, h * 0.56f), size.minDimension * 0.056f, s, color = s.accentFill)
}

private fun DrawScope.drawGameGearHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF3B82F6))
    drawHardwareRoundRect(Offset(w * 0.05f, h * 0.18f), Size(w * 0.90f, h * 0.64f), CornerRadius(h * 0.28f), s)
    drawHardwareScreen(Offset(w * 0.30f, h * 0.28f), Size(w * 0.40f, h * 0.44f), CornerRadius(w * 0.05f), s)
    drawHardwareCross(Offset(w * 0.175f, h * 0.52f), w * 0.055f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.77f, h * 0.58f), size.minDimension * 0.05f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.86f, h * 0.48f), size.minDimension * 0.05f, s, color = s.accentFill)
}

private fun DrawScope.drawSaturnPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF334155), Color(0xFF38BDF8))
    val body =
        Path().apply {
            moveTo(w * 0.22f, h * 0.20f)
            quadraticTo(w * 0.50f, h * 0.14f, w * 0.78f, h * 0.20f)
            cubicTo(w * 0.96f, h * 0.28f, w * 0.96f, h * 0.80f, w * 0.72f, h * 0.82f)
            lineTo(w * 0.58f, h * 0.72f)
            lineTo(w * 0.42f, h * 0.72f)
            lineTo(w * 0.28f, h * 0.82f)
            cubicTo(w * 0.04f, h * 0.80f, w * 0.04f, h * 0.28f, w * 0.22f, h * 0.20f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareCross(Offset(w * 0.26f, h * 0.48f), w * 0.075f, s, color = s.accentFill)
    val b = size.minDimension * 0.038f
    drawHardwareDot(Offset(w * 0.59f, h * 0.44f), b, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.70f, h * 0.39f), b, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.81f, h * 0.36f), b, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.61f, h * 0.59f), b, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.72f, h * 0.54f), b, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.83f, h * 0.51f), b, s, color = s.accentFill)
}

private fun DrawScope.drawDreamcastPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFE2E8F0), Color(0xFFFF7A1A))
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.12f)
            lineTo(w * 0.76f, h * 0.12f)
            cubicTo(w * 0.94f, h * 0.16f, w * 0.94f, h * 0.56f, w * 0.82f, h * 0.86f)
            cubicTo(w * 0.76f, h * 0.92f, w * 0.66f, h * 0.86f, w * 0.64f, h * 0.66f)
            lineTo(w * 0.36f, h * 0.66f)
            cubicTo(w * 0.34f, h * 0.86f, w * 0.24f, h * 0.92f, w * 0.18f, h * 0.86f)
            cubicTo(w * 0.06f, h * 0.56f, w * 0.06f, h * 0.16f, w * 0.24f, h * 0.12f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareScreen(Offset(w * 0.38f, h * 0.19f), Size(w * 0.24f, h * 0.22f), CornerRadius(w * 0.03f), s)
    drawHardwareDot(Offset(w * 0.23f, h * 0.34f), size.minDimension * 0.06f, s)
    drawHardwareCross(Offset(w * 0.23f, h * 0.52f), w * 0.05f, s)
    val swirl = if (pack == SystemIconPack.EMBLEMS) Color(0xFFFF7A1A) else s.accentFill
    drawHardwareDot(Offset(w * 0.50f, h * 0.54f), size.minDimension * 0.038f, s, color = swirl)
    drawHardwareDot(Offset(w * 0.77f, h * 0.40f), size.minDimension * 0.056f, s, color = swirl)
}

private fun DrawScope.drawLocalPcDesktop(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF38BDF8))
    // Desktop PC tower on left (zero controller!)
    drawHardwareRoundRect(Offset(w * 0.08f, h * 0.16f), Size(w * 0.24f, h * 0.66f), CornerRadius(w * 0.04f), s)
    drawLine(s.accentFill, Offset(w * 0.14f, h * 0.26f), Offset(w * 0.26f, h * 0.26f), s.strokeWidthPx * 0.7f, StrokeCap.Round)
    drawHardwareDot(Offset(w * 0.20f, h * 0.70f), size.minDimension * 0.032f, s, color = s.accentFill)
    // Widescreen monitor + stand + keyboard bar on right
    drawHardwareRoundRect(Offset(w * 0.37f, h * 0.18f), Size(w * 0.56f, h * 0.42f), CornerRadius(w * 0.04f), s)
    drawHardwareScreen(Offset(w * 0.41f, h * 0.22f), Size(w * 0.48f, h * 0.32f), CornerRadius(w * 0.02f), s)
    drawLine(s.bodyFill, Offset(w * 0.65f, h * 0.60f), Offset(w * 0.65f, h * 0.72f), s.strokeWidthPx * 1.1f)
    drawHardwareRoundRect(Offset(w * 0.40f, h * 0.76f), Size(w * 0.50f, h * 0.09f), CornerRadius(w * 0.03f), s, useAccent = true)
}

private fun DrawScope.drawPcStreamingSetup(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF34D399), Color(0xFF38BDF8))
    // Host widescreen monitor on top-left
    drawHardwareRoundRect(Offset(w * 0.06f, h * 0.12f), Size(w * 0.46f, h * 0.34f), CornerRadius(w * 0.04f), s)
    drawHardwareScreen(Offset(w * 0.10f, h * 0.16f), Size(w * 0.38f, h * 0.24f), CornerRadius(w * 0.02f), s)
    drawLine(s.strokeColor, Offset(w * 0.29f, h * 0.46f), Offset(w * 0.29f, h * 0.54f), s.strokeWidthPx * 0.9f)
    // 3 diagonal wireless streaming arcs
    val waveCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFF34D399) else s.accentFill
    for (step in 1..3) {
        val pad = step * 0.07f
        drawArc(
            color = waveCol,
            startAngle = -55f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(w * (0.48f - pad), h * (0.36f - pad)),
            size = Size(w * (pad * 2f + 0.14f), h * (pad * 2f + 0.14f)),
            style = Stroke(width = s.strokeWidthPx * 0.75f, cap = StrokeCap.Round),
        )
    }
    // Handheld streaming receiver on bottom-right
    drawHardwareRoundRect(Offset(w * 0.42f, h * 0.56f), Size(w * 0.52f, h * 0.30f), CornerRadius(w * 0.08f), s, useAccent = true)
    drawHardwareScreen(Offset(w * 0.52f, h * 0.61f), Size(w * 0.32f, h * 0.20f), CornerRadius(w * 0.02f), s)
}

private fun DrawScope.drawArcadeFightstick(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFFF59E0B))
    drawHardwareRoundRect(Offset(w * 0.06f, h * 0.48f), Size(w * 0.88f, h * 0.40f), CornerRadius(w * 0.08f), s)
    drawLine(s.accentFill, Offset(w * 0.26f, h * 0.48f), Offset(w * 0.26f, h * 0.22f), s.strokeWidthPx * 1.0f, StrokeCap.Round)
    val ballColor = if (pack == SystemIconPack.EMBLEMS) Color(0xFFEF4444) else s.accentFill
    drawHardwareDot(Offset(w * 0.26f, h * 0.20f), size.minDimension * 0.12f, s, color = ballColor)
    val r = size.minDimension * 0.044f
    for (col in 0..2) {
        val bx = w * (0.52f + col * 0.14f)
        drawHardwareDot(Offset(bx, h * 0.61f), r, s, color = s.accentFill)
        drawHardwareDot(Offset(bx, h * 0.76f), r, s, color = s.accentFill)
    }
}

private fun DrawScope.drawPcePad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFE2E8F0), Color(0xFFFB923C))
    drawHardwareRoundRect(Offset(w * 0.07f, h * 0.22f), Size(w * 0.86f, h * 0.56f), CornerRadius(w * 0.09f), s)
    drawHardwareCross(Offset(w * 0.26f, h * 0.51f), w * 0.08f, s)
    drawHardwareDot(Offset(w * 0.64f, h * 0.56f), size.minDimension * 0.06f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.80f, h * 0.56f), size.minDimension * 0.06f, s, color = s.accentFill)
}

private fun DrawScope.drawAtariJoystick(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFFD97706))
    drawHardwareRoundRect(Offset(w * 0.16f, h * 0.46f), Size(w * 0.68f, h * 0.44f), CornerRadius(w * 0.06f), s)
    val fireCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFFEF4444) else s.accentFill
    drawHardwareDot(Offset(w * 0.30f, h * 0.60f), size.minDimension * 0.072f, s, color = fireCol)
    drawLine(s.accentFill, Offset(w * 0.53f, h * 0.67f), Offset(w * 0.62f, h * 0.16f), s.strokeWidthPx * 1.25f, StrokeCap.Round)
    drawHardwareDot(Offset(w * 0.62f, h * 0.16f), size.minDimension * 0.056f, s, color = s.accentFill)
}

private fun DrawScope.drawGenericController(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface)
    drawHardwareRoundRect(Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.52f), CornerRadius(w * 0.22f), s)
    drawHardwareCross(Offset(w * 0.32f, h * 0.50f), w * 0.08f, s)
    drawHardwareDot(Offset(w * 0.66f, h * 0.55f), size.minDimension * 0.062f, s)
    drawHardwareDot(Offset(w * 0.77f, h * 0.45f), size.minDimension * 0.062f, s)
}
