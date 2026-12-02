package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.drawNintendoControllerGlyph(
    glyph: SystemIconGlyph,
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.NES_PAD -> drawNesPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.SNES_PAD -> drawSnesPad(pack, primary, secondary, onSurface)
        SystemIconGlyph.N64_TRIDENT -> drawN64Trident(pack, primary, secondary, onSurface)
        SystemIconGlyph.GAMECUBE_PAD -> drawGameCubeConsole(pack, primary, secondary, onSurface)
        SystemIconGlyph.WII_REMOTE -> drawWiiRemote(pack, primary, secondary, onSurface)
        SystemIconGlyph.WIIU_GAMEPAD -> drawWiiUGamePad(pack, primary, secondary, onSurface)
        SystemIconGlyph.SWITCH_JOYCONS -> drawSwitchJoyCons(pack, primary, secondary, onSurface)
        SystemIconGlyph.GB_HANDHELD -> drawGameBoyHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.GBC_HANDHELD -> drawGameBoyColorHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.GBA_HANDHELD -> drawGbaHandheld(pack, primary, secondary, onSurface)
        SystemIconGlyph.NDS_CLAMSHELL -> drawNdsClamshell(pack, primary, secondary, onSurface)
        SystemIconGlyph.N3DS_CLAMSHELL -> drawN3dsClamshell(pack, primary, secondary, onSurface)
        else -> drawNesPad(pack, primary, secondary, onSurface)
    }
}

private fun DrawScope.drawNesPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFD1D5DB), Color(0xFFE63946))
    drawHardwareRoundRect(Offset(w * 0.06f, h * 0.24f), Size(w * 0.88f, h * 0.52f), CornerRadius(w * 0.06f), s)
    drawHardwareScreen(Offset(w * 0.12f, h * 0.34f), Size(w * 0.76f, h * 0.35f), CornerRadius(w * 0.03f), s)
    drawHardwareCross(Offset(w * 0.25f, h * 0.52f), w * 0.085f, s, color = if (s.isBlueprint) s.accentFill else s.bodyFill)
    val startCol = if (s.isBlueprint) s.strokeColor else s.highlightColor.copy(alpha = 0.75f)
    drawLine(startCol, Offset(w * 0.41f, h * 0.58f), Offset(w * 0.47f, h * 0.58f), s.strokeWidthPx * 0.7f, StrokeCap.Round)
    drawLine(startCol, Offset(w * 0.51f, h * 0.58f), Offset(w * 0.57f, h * 0.58f), s.strokeWidthPx * 0.7f, StrokeCap.Round)
    val btnColor = if (pack == SystemIconPack.EMBLEMS) Color(0xFFE63946) else s.accentFill
    drawHardwareDot(Offset(w * 0.68f, h * 0.52f), size.minDimension * 0.06f, s, color = btnColor)
    drawHardwareDot(Offset(w * 0.81f, h * 0.52f), size.minDimension * 0.06f, s, color = btnColor)
}

private fun DrawScope.drawSnesPad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFCBD5E1), Color(0xFF8B7AE8))
    val body =
        Path().apply {
            moveTo(w * 0.29f, h * 0.27f)
            lineTo(w * 0.71f, h * 0.27f)
            cubicTo(w * 0.96f, h * 0.27f, w * 0.96f, h * 0.76f, w * 0.71f, h * 0.76f)
            lineTo(w * 0.61f, h * 0.70f)
            lineTo(w * 0.39f, h * 0.70f)
            lineTo(w * 0.29f, h * 0.76f)
            cubicTo(w * 0.04f, h * 0.76f, w * 0.04f, h * 0.27f, w * 0.29f, h * 0.27f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareCross(Offset(w * 0.26f, h * 0.51f), w * 0.08f, s)
    val dotCol1 =
        when {
            pack == SystemIconPack.EMBLEMS -> Color(0xFF8B7AE8)
            s.isBlueprint -> s.accentFill
            else -> s.detailColor
        }
    val dotCol2 =
        when {
            pack == SystemIconPack.EMBLEMS -> Color(0xFF6366F1)
            s.isBlueprint -> s.strokeColor
            else -> s.accentFill
        }
    val r = size.minDimension * 0.048f
    drawHardwareDot(Offset(w * 0.73f, h * 0.41f), r, s, color = dotCol1)
    drawHardwareDot(Offset(w * 0.73f, h * 0.61f), r, s, color = dotCol2)
    drawHardwareDot(Offset(w * 0.63f, h * 0.51f), r, s, color = dotCol1)
    drawHardwareDot(Offset(w * 0.83f, h * 0.51f), r, s, color = dotCol2)
}

private fun DrawScope.drawN64Trident(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF94A3B8), Color(0xFFFACC15))
    val trident =
        Path().apply {
            moveTo(w * 0.22f, h * 0.12f)
            cubicTo(w * 0.38f, h * 0.08f, w * 0.62f, h * 0.08f, w * 0.78f, h * 0.12f)
            cubicTo(w * 0.92f, h * 0.16f, w * 0.94f, h * 0.38f, w * 0.88f, h * 0.66f)
            cubicTo(w * 0.85f, h * 0.82f, w * 0.74f, h * 0.84f, w * 0.70f, h * 0.68f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.60f, h * 0.50f)
            lineTo(w * 0.58f, h * 0.84f)
            cubicTo(w * 0.56f, h * 0.94f, w * 0.44f, h * 0.94f, w * 0.42f, h * 0.84f)
            lineTo(w * 0.40f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.50f)
            lineTo(w * 0.30f, h * 0.68f)
            cubicTo(w * 0.26f, h * 0.84f, w * 0.15f, h * 0.82f, w * 0.12f, h * 0.66f)
            cubicTo(w * 0.06f, h * 0.38f, w * 0.08f, h * 0.16f, w * 0.22f, h * 0.12f)
            close()
        }
    drawHardwarePath(trident, s)
    drawHardwareCross(Offset(w * 0.24f, h * 0.33f), w * 0.065f, s)
    drawHardwareDot(Offset(w * 0.50f, h * 0.52f), size.minDimension * 0.075f, s)
    val startCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFFEF4444) else s.accentFill
    drawHardwareDot(Offset(w * 0.50f, h * 0.27f), size.minDimension * 0.042f, s, color = startCol)
    val aCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFF2563EB) else s.detailColor
    val bCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFF16A34A) else s.detailColor
    val cCol = if (pack == SystemIconPack.EMBLEMS) Color(0xFFFACC15) else s.accentFill
    drawHardwareDot(Offset(w * 0.72f, h * 0.40f), size.minDimension * 0.044f, s, color = aCol)
    drawHardwareDot(Offset(w * 0.64f, h * 0.35f), size.minDimension * 0.036f, s, color = bCol)
    drawHardwareDot(Offset(w * 0.80f, h * 0.28f), size.minDimension * 0.032f, s, color = cCol)
}

private fun DrawScope.drawGameCubeConsole(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF5B4CE6), Color(0xFF22D3EE))
    val cube =
        Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.25f)
            lineTo(w * 0.88f, h * 0.74f)
            lineTo(w * 0.50f, h * 0.92f)
            lineTo(w * 0.12f, h * 0.74f)
            lineTo(w * 0.12f, h * 0.25f)
            close()
        }
    drawHardwarePath(cube, s)
    val edgeColor = if (s.isBlueprint) s.strokeColor else s.detailColor
    drawLine(edgeColor, Offset(w * 0.12f, h * 0.25f), Offset(w * 0.50f, h * 0.42f), s.strokeWidthPx * 0.7f)
    drawLine(edgeColor, Offset(w * 0.88f, h * 0.25f), Offset(w * 0.50f, h * 0.42f), s.strokeWidthPx * 0.7f)
    drawLine(edgeColor, Offset(w * 0.50f, h * 0.42f), Offset(w * 0.50f, h * 0.92f), s.strokeWidthPx * 0.7f)
    // Top circular disc lid
    drawOval(
        color = if (s.isBlueprint) s.accentFill else s.detailColor,
        topLeft = Offset(w * 0.34f, h * 0.17f),
        size = Size(w * 0.32f, h * 0.17f),
        style = Stroke(width = s.strokeWidthPx * 0.8f),
    )
    // Four front controller ports on left front face
    val portColor = if (s.isBlueprint) s.accentFill else s.detailColor
    for (i in 0..3) {
        val px = w * (0.18f + i * 0.068f)
        val py = h * (0.48f + i * 0.032f)
        drawHardwareDot(Offset(px, py), size.minDimension * 0.025f, s, color = portColor)
    }
}

private fun DrawScope.drawWiiRemote(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFF1F5F9), Color(0xFF38BDF8))
    drawHardwareRoundRect(Offset(w * 0.30f, h * 0.06f), Size(w * 0.40f, h * 0.88f), CornerRadius(w * 0.09f), s)
    drawHardwareCross(Offset(w * 0.50f, h * 0.21f), w * 0.08f, s)
    drawHardwareDot(Offset(w * 0.50f, h * 0.40f), size.minDimension * 0.072f, s)
    drawHardwareDot(Offset(w * 0.50f, h * 0.55f), size.minDimension * 0.036f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.50f, h * 0.74f), size.minDimension * 0.042f, s)
    drawHardwareDot(Offset(w * 0.50f, h * 0.85f), size.minDimension * 0.042f, s)
}

private fun DrawScope.drawWiiUGamePad(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF1E293B), Color(0xFF00B4D8))
    drawHardwareRoundRect(Offset(w * 0.04f, h * 0.18f), Size(w * 0.92f, h * 0.64f), CornerRadius(w * 0.16f), s)
    drawHardwareScreen(Offset(w * 0.25f, h * 0.27f), Size(w * 0.50f, h * 0.44f), CornerRadius(w * 0.04f), s)
    drawHardwareDot(Offset(w * 0.145f, h * 0.36f), size.minDimension * 0.055f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.855f, h * 0.36f), size.minDimension * 0.055f, s, color = s.accentFill)
    drawHardwareCross(Offset(w * 0.145f, h * 0.58f), w * 0.045f, s, color = s.accentFill)
    drawHardwareDot(Offset(w * 0.855f, h * 0.58f), size.minDimension * 0.045f, s, color = s.accentFill)
}

private fun DrawScope.drawSwitchJoyCons(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF00C3E3), Color(0xFFFF4554))
    val leftRail =
        Path().apply {
            moveTo(w * 0.44f, h * 0.12f)
            lineTo(w * 0.28f, h * 0.12f)
            cubicTo(w * 0.12f, h * 0.12f, w * 0.12f, h * 0.30f, w * 0.12f, h * 0.34f)
            lineTo(w * 0.12f, h * 0.66f)
            cubicTo(w * 0.12f, h * 0.88f, w * 0.28f, h * 0.88f, w * 0.28f, h * 0.88f)
            lineTo(w * 0.44f, h * 0.88f)
            close()
        }
    drawHardwarePath(leftRail, s, useAccent = false)
    val rightRail =
        Path().apply {
            moveTo(w * 0.56f, h * 0.12f)
            lineTo(w * 0.72f, h * 0.12f)
            cubicTo(w * 0.88f, h * 0.12f, w * 0.88f, h * 0.30f, w * 0.88f, h * 0.34f)
            lineTo(w * 0.88f, h * 0.66f)
            cubicTo(w * 0.88f, h * 0.88f, w * 0.72f, h * 0.88f, w * 0.72f, h * 0.88f)
            lineTo(w * 0.56f, h * 0.88f)
            close()
        }
    val rightStyle = if (pack == SystemIconPack.EMBLEMS) s else s.copy(accentFill = s.bodyFill)
    drawHardwarePath(rightRail, rightStyle, useAccent = pack == SystemIconPack.EMBLEMS || s.isBlueprint)
    drawHardwareDot(Offset(w * 0.28f, h * 0.36f), size.minDimension * 0.068f, s)
    drawHardwareDot(Offset(w * 0.72f, h * 0.64f), size.minDimension * 0.068f, s)
    val dot = size.minDimension * 0.028f
    drawHardwareDot(Offset(w * 0.28f, h * 0.62f), dot, s)
    drawHardwareDot(Offset(w * 0.72f, h * 0.36f), dot, s)
}

private fun DrawScope.drawGameBoyHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFCBD5E1), Color(0xFF8BAC0F))
    drawHardwareRoundRect(Offset(w * 0.18f, h * 0.07f), Size(w * 0.64f, h * 0.86f), CornerRadius(w * 0.08f), s)
    drawHardwareScreen(Offset(w * 0.27f, h * 0.16f), Size(w * 0.46f, h * 0.33f), CornerRadius(w * 0.04f), s)
    drawHardwareCross(Offset(w * 0.34f, h * 0.66f), w * 0.075f, s)
    val btnColor =
        when {
            pack == SystemIconPack.EMBLEMS -> Color(0xFF991B1B)
            s.isBlueprint -> s.accentFill
            else -> s.detailColor
        }
    drawHardwareDot(Offset(w * 0.59f, h * 0.69f), size.minDimension * 0.052f, s, color = btnColor)
    drawHardwareDot(Offset(w * 0.70f, h * 0.62f), size.minDimension * 0.052f, s, color = btnColor)
}

private fun DrawScope.drawGameBoyColorHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF7C3AED), Color(0xFF2DD4BF))
    val body =
        Path().apply {
            moveTo(w * 0.26f, h * 0.08f)
            lineTo(w * 0.74f, h * 0.08f)
            quadraticTo(w * 0.80f, h * 0.08f, w * 0.80f, h * 0.16f)
            lineTo(w * 0.80f, h * 0.78f)
            cubicTo(w * 0.80f, h * 0.94f, w * 0.20f, h * 0.94f, w * 0.20f, h * 0.78f)
            lineTo(w * 0.20f, h * 0.16f)
            quadraticTo(w * 0.20f, h * 0.08f, w * 0.26f, h * 0.08f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareScreen(Offset(w * 0.28f, h * 0.17f), Size(w * 0.44f, h * 0.31f), CornerRadius(w * 0.04f), s)
    drawHardwareCross(Offset(w * 0.35f, h * 0.66f), w * 0.07f, s)
    drawHardwareDot(Offset(w * 0.59f, h * 0.68f), size.minDimension * 0.048f, s)
    drawHardwareDot(Offset(w * 0.70f, h * 0.62f), size.minDimension * 0.048f, s)
}

private fun DrawScope.drawGbaHandheld(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF6B5CE7), Color(0xFFA5B4FC))
    val body =
        Path().apply {
            moveTo(w * 0.20f, h * 0.22f)
            quadraticTo(w * 0.50f, h * 0.17f, w * 0.80f, h * 0.22f)
            cubicTo(w * 0.98f, h * 0.28f, w * 0.98f, h * 0.74f, w * 0.80f, h * 0.78f)
            quadraticTo(w * 0.50f, h * 0.84f, w * 0.20f, h * 0.78f)
            cubicTo(w * 0.02f, h * 0.74f, w * 0.02f, h * 0.28f, w * 0.20f, h * 0.22f)
            close()
        }
    drawHardwarePath(body, s)
    drawHardwareScreen(Offset(w * 0.30f, h * 0.30f), Size(w * 0.40f, h * 0.39f), CornerRadius(w * 0.04f), s)
    drawHardwareCross(Offset(w * 0.17f, h * 0.47f), w * 0.06f, s)
    drawHardwareDot(Offset(w * 0.77f, h * 0.54f), size.minDimension * 0.046f, s)
    drawHardwareDot(Offset(w * 0.86f, h * 0.44f), size.minDimension * 0.046f, s)
}

private fun DrawScope.drawNdsClamshell(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFFCBD5E1), Color(0xFF60A5FA))
    drawHardwareRoundRect(Offset(w * 0.12f, h * 0.06f), Size(w * 0.76f, h * 0.38f), CornerRadius(w * 0.07f), s)
    drawHardwareScreen(Offset(w * 0.29f, h * 0.12f), Size(w * 0.42f, h * 0.26f), CornerRadius(w * 0.03f), s)
    drawLine(s.accentFill, Offset(w * 0.18f, h * 0.49f), Offset(w * 0.82f, h * 0.49f), s.strokeWidthPx * 0.9f, StrokeCap.Round)
    drawHardwareRoundRect(Offset(w * 0.12f, h * 0.55f), Size(w * 0.76f, h * 0.39f), CornerRadius(w * 0.07f), s)
    drawHardwareScreen(Offset(w * 0.29f, h * 0.61f), Size(w * 0.42f, h * 0.26f), CornerRadius(w * 0.03f), s)
    drawHardwareCross(Offset(w * 0.205f, h * 0.74f), w * 0.045f, s)
    drawHardwareDot(Offset(w * 0.795f, h * 0.74f), size.minDimension * 0.042f, s)
}

private fun DrawScope.drawN3dsClamshell(
    pack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val s = resolveHardwareStyle(pack, primary, secondary, onSurface, Color(0xFF14B8A6), Color(0xFFFB7185))
    drawHardwareRoundRect(Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.39f), CornerRadius(w * 0.08f), s)
    drawHardwareScreen(Offset(w * 0.19f, h * 0.12f), Size(w * 0.62f, h * 0.26f), CornerRadius(w * 0.03f), s)
    drawHardwareRoundRect(Offset(w * 0.10f, h * 0.54f), Size(w * 0.80f, h * 0.40f), CornerRadius(w * 0.08f), s)
    drawHardwareScreen(Offset(w * 0.31f, h * 0.60f), Size(w * 0.38f, h * 0.26f), CornerRadius(w * 0.03f), s)
    drawHardwareDot(Offset(w * 0.20f, h * 0.65f), size.minDimension * 0.058f, s)
    drawHardwareCross(Offset(w * 0.20f, h * 0.81f), w * 0.04f, s)
    drawHardwareDot(Offset(w * 0.80f, h * 0.72f), size.minDimension * 0.046f, s)
}
