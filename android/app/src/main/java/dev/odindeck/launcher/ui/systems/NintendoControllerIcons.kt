package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.drawNintendoControllerGlyph(
    glyph: SystemIconGlyph,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.NES_PAD -> drawNesPad(primary, secondary, onSurface)
        SystemIconGlyph.SNES_PAD -> drawSnesPad(primary, secondary)
        SystemIconGlyph.N64_TRIDENT -> drawN64Trident(primary, secondary)
        SystemIconGlyph.GAMECUBE_PAD -> drawGameCubePad(primary, secondary)
        SystemIconGlyph.WII_REMOTE -> drawWiiRemote(primary, secondary)
        SystemIconGlyph.WIIU_GAMEPAD -> drawWiiUGamePad(primary, secondary, onSurface)
        SystemIconGlyph.SWITCH_JOYCONS -> drawSwitchJoyCons(primary, secondary, onSurface)
        SystemIconGlyph.GB_HANDHELD -> drawGameBoyHandheld(primary, secondary, onSurface)
        SystemIconGlyph.GBC_HANDHELD -> drawGameBoyColorHandheld(primary, secondary, onSurface)
        SystemIconGlyph.GBA_HANDHELD -> drawGbaHandheld(primary, secondary, onSurface)
        SystemIconGlyph.NDS_CLAMSHELL -> drawNdsClamshell(primary, secondary, onSurface)
        SystemIconGlyph.N3DS_CLAMSHELL -> drawN3dsClamshell(primary, secondary, onSurface)
        else -> drawNesPad(primary, secondary, onSurface)
    }
}

private fun DrawScope.drawNesPad(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Rectangular brick shell
    drawRoundRect(primary, Offset(w * 0.06f, h * 0.24f), Size(w * 0.88f, h * 0.52f), CornerRadius(w * 0.06f), style = stroke)
    // Inner faceplate band
    drawRect(onSurface.copy(alpha = 0.14f), Offset(w * 0.12f, h * 0.34f), Size(w * 0.76f, h * 0.34f))
    // Cross D-pad
    drawLine(secondary, Offset(w * 0.18f, h * 0.52f), Offset(w * 0.34f, h * 0.52f), stroke.width)
    drawLine(secondary, Offset(w * 0.26f, h * 0.44f), Offset(w * 0.26f, h * 0.60f), stroke.width)
    // Horizontal Select / Start pills
    drawLine(onSurface.copy(alpha = 0.7f), Offset(w * 0.41f, h * 0.57f), Offset(w * 0.48f, h * 0.57f), stroke.width * 0.7f)
    drawLine(onSurface.copy(alpha = 0.7f), Offset(w * 0.52f, h * 0.57f), Offset(w * 0.59f, h * 0.57f), stroke.width * 0.7f)
    // Twin recessed A / B buttons
    drawRoundRect(secondary.copy(alpha = 0.35f), Offset(w * 0.63f, h * 0.45f), Size(w * 0.11f, h * 0.15f), CornerRadius(w * 0.02f))
    drawRoundRect(secondary.copy(alpha = 0.35f), Offset(w * 0.76f, h * 0.45f), Size(w * 0.11f, h * 0.15f), CornerRadius(w * 0.02f))
    drawCircle(primary, radius = size.minDimension * 0.055f, center = Offset(w * 0.685f, h * 0.525f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.815f, h * 0.525f))
}

private fun DrawScope.drawSnesPad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // L / R shoulder arcs
    drawArc(secondary, 200f, 90f, false, Offset(w * 0.10f, h * 0.18f), Size(w * 0.28f, h * 0.22f), style = stroke)
    drawArc(secondary, 250f, 90f, false, Offset(w * 0.62f, h * 0.18f), Size(w * 0.28f, h * 0.22f), style = stroke)
    // Dogbone silhouette: two circular end lobes joined by center bridge
    val body =
        Path().apply {
            moveTo(w * 0.30f, h * 0.27f)
            lineTo(w * 0.70f, h * 0.27f)
            cubicTo(w * 0.96f, h * 0.27f, w * 0.96f, h * 0.76f, w * 0.70f, h * 0.76f)
            lineTo(w * 0.61f, h * 0.70f)
            lineTo(w * 0.39f, h * 0.70f)
            lineTo(w * 0.30f, h * 0.76f)
            cubicTo(w * 0.04f, h * 0.76f, w * 0.04f, h * 0.27f, w * 0.30f, h * 0.27f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Cross D-pad
    drawLine(secondary, Offset(w * 0.19f, h * 0.51f), Offset(w * 0.35f, h * 0.51f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.27f, h * 0.43f), Offset(w * 0.27f, h * 0.59f), stroke.width * 0.85f)
    // Angled Select / Start
    drawLine(primary, Offset(w * 0.42f, h * 0.57f), Offset(w * 0.48f, h * 0.51f), stroke.width * 0.65f)
    drawLine(primary, Offset(w * 0.51f, h * 0.57f), Offset(w * 0.57f, h * 0.51f), stroke.width * 0.65f)
    // 4-button diamond
    val r = size.minDimension * 0.046f
    drawCircle(secondary, r, Offset(w * 0.73f, h * 0.42f))
    drawCircle(primary, r, Offset(w * 0.73f, h * 0.60f))
    drawCircle(primary, r, Offset(w * 0.64f, h * 0.51f))
    drawCircle(secondary, r, Offset(w * 0.82f, h * 0.51f))
}

private fun DrawScope.drawN64Trident(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Authentic sculpted 3-prong N64 controller silhouette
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
    drawPath(trident, color = primary, style = stroke)
    // Left D-pad
    drawLine(secondary, Offset(w * 0.18f, h * 0.33f), Offset(w * 0.32f, h * 0.33f), stroke.width * 0.75f)
    drawLine(secondary, Offset(w * 0.25f, h * 0.26f), Offset(w * 0.25f, h * 0.40f), stroke.width * 0.75f)
    // Center Start button & prominent octagonal-feel analog stick ring
    drawCircle(primary, radius = size.minDimension * 0.042f, center = Offset(w * 0.50f, h * 0.28f))
    drawCircle(secondary, radius = size.minDimension * 0.085f, center = Offset(w * 0.50f, h * 0.52f), style = stroke)
    drawCircle(primary, radius = size.minDimension * 0.032f, center = Offset(w * 0.50f, h * 0.52f))
    // Right A/B + C-button cluster
    drawCircle(primary, radius = size.minDimension * 0.046f, center = Offset(w * 0.72f, h * 0.40f))
    drawCircle(secondary, radius = size.minDimension * 0.036f, center = Offset(w * 0.64f, h * 0.35f))
    drawCircle(secondary, radius = size.minDimension * 0.032f, center = Offset(w * 0.78f, h * 0.26f))
    drawCircle(secondary, radius = size.minDimension * 0.032f, center = Offset(w * 0.83f, h * 0.33f))
}

private fun DrawScope.drawGameCubePad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Swept GameCube wing grips silhouette
    val body =
        Path().apply {
            moveTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.74f, h * 0.16f)
            cubicTo(w * 0.93f, h * 0.16f, w * 0.96f, h * 0.44f, w * 0.88f, h * 0.78f)
            cubicTo(w * 0.84f, h * 0.90f, w * 0.72f, h * 0.88f, w * 0.68f, h * 0.72f)
            lineTo(w * 0.62f, h * 0.58f)
            lineTo(w * 0.38f, h * 0.58f)
            lineTo(w * 0.32f, h * 0.72f)
            cubicTo(w * 0.28f, h * 0.88f, w * 0.16f, h * 0.90f, w * 0.12f, h * 0.78f)
            cubicTo(w * 0.04f, h * 0.44f, w * 0.07f, h * 0.16f, w * 0.26f, h * 0.16f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Left analog stick + lower recessed cross D-pad
    drawCircle(secondary, radius = size.minDimension * 0.08f, center = Offset(w * 0.25f, h * 0.34f), style = stroke)
    drawLine(primary, Offset(w * 0.30f, h * 0.54f), Offset(w * 0.40f, h * 0.54f), stroke.width * 0.7f)
    drawLine(primary, Offset(w * 0.35f, h * 0.49f), Offset(w * 0.35f, h * 0.59f), stroke.width * 0.7f)
    // Iconic huge center-right A button flanked by curved X/Y kidney arcs & small B
    drawCircle(secondary, radius = size.minDimension * 0.085f, center = Offset(w * 0.74f, h * 0.37f))
    drawArc(primary, 210f, 110f, false, Offset(w * 0.60f, h * 0.21f), Size(w * 0.24f, h * 0.16f), style = stroke)
    drawCircle(primary, radius = size.minDimension * 0.042f, center = Offset(w * 0.62f, h * 0.43f))
    // Lower-right C-stick nub
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.63f, h * 0.56f))
}

private fun DrawScope.drawWiiRemote(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Tall slim Wiimote body
    drawRoundRect(primary, Offset(w * 0.31f, h * 0.06f), Size(w * 0.38f, h * 0.88f), CornerRadius(w * 0.08f), style = stroke)
    // Top cross D-pad
    drawLine(secondary, Offset(w * 0.42f, h * 0.21f), Offset(w * 0.58f, h * 0.21f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.50f, h * 0.13f), Offset(w * 0.50f, h * 0.29f), stroke.width * 0.85f)
    // Prominent circular A button
    drawCircle(secondary, radius = size.minDimension * 0.075f, center = Offset(w * 0.50f, h * 0.40f))
    // Horizontal - / Home / + row
    drawCircle(primary, radius = size.minDimension * 0.028f, center = Offset(w * 0.40f, h * 0.54f))
    drawCircle(secondary, radius = size.minDimension * 0.032f, center = Offset(w * 0.50f, h * 0.54f))
    drawCircle(primary, radius = size.minDimension * 0.028f, center = Offset(w * 0.60f, h * 0.54f))
    // Speaker dots
    drawCircle(primary.copy(alpha = 0.6f), radius = size.minDimension * 0.02f, center = Offset(w * 0.45f, h * 0.64f))
    drawCircle(primary.copy(alpha = 0.6f), radius = size.minDimension * 0.02f, center = Offset(w * 0.55f, h * 0.64f))
    // Bottom 1 and 2 buttons
    drawCircle(secondary, radius = size.minDimension * 0.042f, center = Offset(w * 0.50f, h * 0.75f))
    drawCircle(primary, radius = size.minDimension * 0.042f, center = Offset(w * 0.50f, h * 0.85f))
}

private fun DrawScope.drawWiiUGamePad(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Wide contoured tablet shell
    drawRoundRect(primary, Offset(w * 0.04f, h * 0.18f), Size(w * 0.92f, h * 0.64f), CornerRadius(w * 0.16f), style = stroke)
    // Large 16:9 center screen
    drawRoundRect(onSurface.copy(alpha = 0.22f), Offset(w * 0.25f, h * 0.27f), Size(w * 0.50f, h * 0.44f), CornerRadius(w * 0.04f))
    // Upper twin analog sticks
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.145f, h * 0.36f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.855f, h * 0.36f))
    // Lower left D-pad
    drawLine(primary, Offset(w * 0.10f, h * 0.58f), Offset(w * 0.19f, h * 0.58f), stroke.width * 0.7f)
    drawLine(primary, Offset(w * 0.145f, h * 0.535f), Offset(w * 0.145f, h * 0.625f), stroke.width * 0.7f)
    // Lower right 4-button diamond
    val r = size.minDimension * 0.026f
    drawCircle(primary, r, Offset(w * 0.855f, h * 0.53f))
    drawCircle(primary, r, Offset(w * 0.855f, h * 0.63f))
    drawCircle(secondary, r, Offset(w * 0.81f, h * 0.58f))
    drawCircle(secondary, r, Offset(w * 0.90f, h * 0.58f))
}

private fun DrawScope.drawSwitchJoyCons(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Left Joy-Con (rounded left outer edge, straight inner rail)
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
    drawPath(leftRail, color = primary, style = stroke)
    // Right Joy-Con (filled accent with rounded right outer edge)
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
    drawPath(rightRail, color = secondary, style = stroke)
    // Offset Joy-Con analog sticks (left high, right low)
    drawCircle(primary, radius = size.minDimension * 0.068f, center = Offset(w * 0.28f, h * 0.36f))
    drawCircle(secondary, radius = size.minDimension * 0.068f, center = Offset(w * 0.72f, h * 0.64f))
    // 4-button directional/face dots (left low, right high)
    val dot = size.minDimension * 0.025f
    drawCircle(onSurface.copy(alpha = 0.75f), dot, Offset(w * 0.28f, h * 0.60f))
    drawCircle(onSurface.copy(alpha = 0.75f), dot, Offset(w * 0.28f, h * 0.70f))
    drawCircle(onSurface.copy(alpha = 0.75f), dot, Offset(w * 0.72f, h * 0.30f))
    drawCircle(onSurface.copy(alpha = 0.75f), dot, Offset(w * 0.72f, h * 0.40f))
}

private fun DrawScope.drawGameBoyHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Chunky DMG vertical brick with bottom-right chamfer
    drawRoundRect(primary, Offset(w * 0.18f, h * 0.07f), Size(w * 0.64f, h * 0.86f), CornerRadius(w * 0.08f), style = stroke)
    // Square dot-matrix screen bezel
    drawRoundRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.27f, h * 0.16f), Size(w * 0.46f, h * 0.33f), CornerRadius(w * 0.04f))
    // Cross D-pad left
    drawLine(secondary, Offset(w * 0.26f, h * 0.66f), Offset(w * 0.42f, h * 0.66f), stroke.width * 0.8f)
    drawLine(secondary, Offset(w * 0.34f, h * 0.58f), Offset(w * 0.34f, h * 0.74f), stroke.width * 0.8f)
    // Diagonal B / A buttons
    drawCircle(primary, radius = size.minDimension * 0.052f, center = Offset(w * 0.59f, h * 0.69f))
    drawCircle(secondary, radius = size.minDimension * 0.052f, center = Offset(w * 0.71f, h * 0.62f))
    // Angled bottom speaker grille lines
    drawLine(onSurface.copy(alpha = 0.5f), Offset(w * 0.58f, h * 0.83f), Offset(w * 0.65f, h * 0.79f), stroke.width * 0.55f)
    drawLine(onSurface.copy(alpha = 0.5f), Offset(w * 0.66f, h * 0.83f), Offset(w * 0.73f, h * 0.79f), stroke.width * 0.55f)
}

private fun DrawScope.drawGameBoyColorHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Slimmer curved-bottom vertical GBC shell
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
    drawPath(body, color = primary, style = stroke)
    // Top IR port notch + color accent bar
    drawLine(secondary, Offset(w * 0.44f, h * 0.08f), Offset(w * 0.56f, h * 0.08f), stroke.width * 1.15f)
    drawRoundRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.28f, h * 0.17f), Size(w * 0.44f, h * 0.30f), CornerRadius(w * 0.04f))
    drawLine(secondary, Offset(w * 0.32f, h * 0.51f), Offset(w * 0.68f, h * 0.51f), stroke.width * 0.65f)
    // D-pad + A/B
    drawLine(secondary, Offset(w * 0.28f, h * 0.66f), Offset(w * 0.42f, h * 0.66f), stroke.width * 0.75f)
    drawLine(secondary, Offset(w * 0.35f, h * 0.59f), Offset(w * 0.35f, h * 0.73f), stroke.width * 0.75f)
    drawCircle(primary, radius = size.minDimension * 0.048f, center = Offset(w * 0.59f, h * 0.68f))
    drawCircle(secondary, radius = size.minDimension * 0.048f, center = Offset(w * 0.70f, h * 0.62f))
}

private fun DrawScope.drawGbaHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Shoulder bumpers
    drawLine(secondary, Offset(w * 0.14f, h * 0.20f), Offset(w * 0.30f, h * 0.17f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.70f, h * 0.17f), Offset(w * 0.86f, h * 0.20f), stroke.width * 0.85f)
    // Wide ergonomic curved GBA silhouette
    val body =
        Path().apply {
            moveTo(w * 0.20f, h * 0.23f)
            quadraticTo(w * 0.50f, h * 0.18f, w * 0.80f, h * 0.23f)
            cubicTo(w * 0.98f, h * 0.28f, w * 0.98f, h * 0.74f, w * 0.80f, h * 0.78f)
            quadraticTo(w * 0.50f, h * 0.83f, w * 0.20f, h * 0.78f)
            cubicTo(w * 0.02f, h * 0.74f, w * 0.02f, h * 0.28f, w * 0.20f, h * 0.23f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Centered wide screen
    drawRoundRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.30f, h * 0.31f), Size(w * 0.40f, h * 0.38f), CornerRadius(w * 0.04f))
    // Left D-pad
    drawLine(secondary, Offset(w * 0.11f, h * 0.47f), Offset(w * 0.23f, h * 0.47f), stroke.width * 0.75f)
    drawLine(secondary, Offset(w * 0.17f, h * 0.41f), Offset(w * 0.17f, h * 0.53f), stroke.width * 0.75f)
    // Tilted B / A buttons on right
    drawCircle(primary, radius = size.minDimension * 0.048f, center = Offset(w * 0.77f, h * 0.54f))
    drawCircle(secondary, radius = size.minDimension * 0.048f, center = Offset(w * 0.86f, h * 0.44f))
}

private fun DrawScope.drawNdsClamshell(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round)
    // Top lid + matching 4:3 screen
    drawRoundRect(primary, Offset(w * 0.12f, h * 0.06f), Size(w * 0.76f, h * 0.38f), CornerRadius(w * 0.07f), style = stroke)
    drawRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.29f, h * 0.13f), Size(w * 0.42f, h * 0.25f))
    // Center hinge bar
    drawLine(secondary, Offset(w * 0.16f, h * 0.49f), Offset(w * 0.84f, h * 0.49f), stroke.width * 0.9f)
    // Bottom deck + matching 4:3 touch screen
    drawRoundRect(primary, Offset(w * 0.12f, h * 0.55f), Size(w * 0.76f, h * 0.39f), CornerRadius(w * 0.07f), style = stroke)
    drawRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.29f, h * 0.62f), Size(w * 0.42f, h * 0.25f))
    // Left D-pad on bottom deck
    drawLine(secondary, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.25f, h * 0.74f), stroke.width * 0.65f)
    drawLine(secondary, Offset(w * 0.205f, h * 0.695f), Offset(w * 0.205f, h * 0.785f), stroke.width * 0.65f)
    // Right 4 face buttons
    val r = size.minDimension * 0.026f
    drawCircle(secondary, r, Offset(w * 0.795f, h * 0.69f))
    drawCircle(secondary, r, Offset(w * 0.795f, h * 0.79f))
    drawCircle(primary, r, Offset(w * 0.755f, h * 0.74f))
    drawCircle(primary, r, Offset(w * 0.835f, h * 0.74f))
}

private fun DrawScope.drawN3dsClamshell(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round)
    // Top lid with noticeably WIDER 16:9 screen + vertical 3D depth slider on top-right bezel
    drawRoundRect(primary, Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.39f), CornerRadius(w * 0.08f), style = stroke)
    drawRect(onSurface.copy(alpha = 0.28f), Offset(w * 0.18f, h * 0.13f), Size(w * 0.60f, h * 0.25f))
    drawLine(secondary, Offset(w * 0.85f, h * 0.15f), Offset(w * 0.85f, h * 0.35f), stroke.width * 0.85f)
    // Bottom deck with smaller centered touch screen
    drawRoundRect(secondary, Offset(w * 0.10f, h * 0.54f), Size(w * 0.80f, h * 0.40f), CornerRadius(w * 0.08f), style = stroke)
    drawRect(onSurface.copy(alpha = 0.22f), Offset(w * 0.31f, h * 0.61f), Size(w * 0.38f, h * 0.25f))
    // Prominent circular Circle Pad above lower D-pad on left
    drawCircle(primary, radius = size.minDimension * 0.06f, center = Offset(w * 0.20f, h * 0.65f))
    drawLine(primary, Offset(w * 0.16f, h * 0.81f), Offset(w * 0.24f, h * 0.81f), stroke.width * 0.6f)
    drawLine(primary, Offset(w * 0.20f, h * 0.77f), Offset(w * 0.20f, h * 0.85f), stroke.width * 0.6f)
    // Right 4 face buttons
    val r = size.minDimension * 0.028f
    drawCircle(primary, r, Offset(w * 0.80f, h * 0.66f))
    drawCircle(primary, r, Offset(w * 0.80f, h * 0.78f))
    drawCircle(secondary, r, Offset(w * 0.75f, h * 0.72f))
    drawCircle(secondary, r, Offset(w * 0.85f, h * 0.72f))
}
