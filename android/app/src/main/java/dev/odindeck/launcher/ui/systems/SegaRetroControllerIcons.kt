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

internal fun DrawScope.drawSegaRetroControllerGlyph(
    glyph: SystemIconGlyph,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.GENESIS_PAD -> drawGenesisPad(primary, secondary)
        SystemIconGlyph.SMS_PAD -> drawSmsPad(primary, secondary)
        SystemIconGlyph.GAMEGEAR_HANDHELD -> drawGameGearHandheld(primary, secondary, onSurface)
        SystemIconGlyph.SATURN_PAD -> drawSaturnPad(primary, secondary)
        SystemIconGlyph.DREAMCAST_PAD -> drawDreamcastPad(primary, secondary, onSurface)
        SystemIconGlyph.PC_GAMEPAD -> drawPcGamepad(primary, secondary)
        SystemIconGlyph.ARCADE_FIGHTSTICK -> drawArcadeFightstick(primary, secondary)
        SystemIconGlyph.PCE_PAD -> drawPcePad(primary, secondary)
        SystemIconGlyph.ATARI_JOYSTICK -> drawAtariJoystick(primary, secondary)
        else -> drawGenericController(primary, secondary)
    }
}

private fun DrawScope.drawGenesisPad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.074f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Iconic crescent / boomerang Mega Drive / Genesis silhouette
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.22f)
            quadraticTo(w * 0.50f, h * 0.14f, w * 0.76f, h * 0.22f)
            cubicTo(w * 0.96f, h * 0.28f, w * 0.96f, h * 0.78f, w * 0.74f, h * 0.80f)
            quadraticTo(w * 0.50f, h * 0.66f, w * 0.26f, h * 0.80f)
            cubicTo(w * 0.04f, h * 0.78f, w * 0.04f, h * 0.28f, w * 0.24f, h * 0.22f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Circular 8-way floating D-pad left
    drawCircle(secondary, radius = size.minDimension * 0.11f, center = Offset(w * 0.27f, h * 0.49f), style = stroke)
    drawCircle(primary, radius = size.minDimension * 0.035f, center = Offset(w * 0.27f, h * 0.49f))
    // Curved Start pill
    drawLine(primary, Offset(w * 0.46f, h * 0.34f), Offset(w * 0.54f, h * 0.34f), stroke.width * 0.75f)
    // Angled 3-button A / B / C arc
    val r = size.minDimension * 0.052f
    drawCircle(secondary, r, Offset(w * 0.60f, h * 0.57f))
    drawCircle(primary, r, Offset(w * 0.71f, h * 0.49f))
    drawCircle(secondary, r, Offset(w * 0.82f, h * 0.43f))
}

private fun DrawScope.drawSmsPad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Crisp angular rectangular Master System pad
    drawRoundRect(primary, Offset(w * 0.07f, h * 0.24f), Size(w * 0.86f, h * 0.52f), CornerRadius(w * 0.04f), style = stroke)
    // Top grid stripe accent
    drawLine(secondary, Offset(w * 0.14f, h * 0.35f), Offset(w * 0.86f, h * 0.35f), stroke.width * 0.55f)
    // Square directional pad on left
    drawRoundRect(secondary, Offset(w * 0.16f, h * 0.44f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.03f), style = stroke)
    drawCircle(primary, radius = size.minDimension * 0.032f, center = Offset(w * 0.28f, h * 0.56f))
    // Twin square 1 / 2 action buttons on right
    drawRoundRect(primary, Offset(w * 0.56f, h * 0.48f), Size(w * 0.12f, h * 0.16f), CornerRadius(w * 0.02f))
    drawRoundRect(secondary, Offset(w * 0.73f, h * 0.48f), Size(w * 0.12f, h * 0.16f), CornerRadius(w * 0.02f))
}

private fun DrawScope.drawGameGearHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Thick rounded-oval Sega Game Gear shell
    drawRoundRect(primary, Offset(w * 0.05f, h * 0.18f), Size(w * 0.90f, h * 0.64f), CornerRadius(h * 0.28f), style = stroke)
    // Centered backlit LCD screen
    drawRoundRect(onSurface.copy(alpha = 0.25f), Offset(w * 0.30f, h * 0.28f), Size(w * 0.40f, h * 0.44f), CornerRadius(w * 0.05f))
    // Circular D-pad left
    drawCircle(secondary, radius = size.minDimension * 0.088f, center = Offset(w * 0.175f, h * 0.52f), style = stroke)
    // Blue/accent Start button + twin large diagonal 1 / 2 buttons right
    drawCircle(secondary, radius = size.minDimension * 0.034f, center = Offset(w * 0.78f, h * 0.34f))
    drawCircle(primary, radius = size.minDimension * 0.055f, center = Offset(w * 0.77f, h * 0.58f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.86f, h * 0.49f))
}

private fun DrawScope.drawSaturnPad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Sculpted Sega Saturn 6-button pad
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
    drawPath(body, color = primary, style = stroke)
    // Prominent round Saturn D-pad
    drawCircle(secondary, radius = size.minDimension * 0.115f, center = Offset(w * 0.26f, h * 0.48f), style = stroke)
    drawLine(secondary, Offset(w * 0.20f, h * 0.48f), Offset(w * 0.32f, h * 0.48f), stroke.width * 0.65f)
    drawLine(secondary, Offset(w * 0.26f, h * 0.42f), Offset(w * 0.26f, h * 0.54f), stroke.width * 0.65f)
    // Two stacked 3-button arcs: X Y Z (top) / A B C (bottom)
    val small = size.minDimension * 0.036f
    val big = size.minDimension * 0.046f
    drawCircle(primary, small, Offset(w * 0.58f, h * 0.43f))
    drawCircle(primary, small, Offset(w * 0.69f, h * 0.38f))
    drawCircle(primary, small, Offset(w * 0.80f, h * 0.35f))
    drawCircle(secondary, big, Offset(w * 0.60f, h * 0.59f))
    drawCircle(secondary, big, Offset(w * 0.71f, h * 0.54f))
    drawCircle(secondary, big, Offset(w * 0.82f, h * 0.51f))
}

private fun DrawScope.drawDreamcastPad(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Unmistakable wide Dreamcast pad with twin bottom grips and top center VMU bay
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
    drawPath(body, color = primary, style = stroke)
    // Center rectangular VMU screen window
    drawRoundRect(onSurface.copy(alpha = 0.26f), Offset(w * 0.38f, h * 0.19f), Size(w * 0.24f, h * 0.22f), CornerRadius(w * 0.03f))
    drawRoundRect(secondary, Offset(w * 0.38f, h * 0.19f), Size(w * 0.24f, h * 0.22f), CornerRadius(w * 0.03f), style = stroke)
    // Single left analog stick + cross D-pad below
    drawCircle(secondary, radius = size.minDimension * 0.065f, center = Offset(w * 0.23f, h * 0.33f))
    drawLine(primary, Offset(w * 0.18f, h * 0.52f), Offset(w * 0.28f, h * 0.52f), stroke.width * 0.7f)
    drawLine(primary, Offset(w * 0.23f, h * 0.47f), Offset(w * 0.23f, h * 0.57f), stroke.width * 0.7f)
    // Right 4 face buttons + center Start triangle
    val r = size.minDimension * 0.036f
    drawCircle(secondary, r, Offset(w * 0.77f, h * 0.31f))
    drawCircle(primary, r, Offset(w * 0.77f, h * 0.47f))
    drawCircle(primary, r, Offset(w * 0.69f, h * 0.39f))
    drawCircle(secondary, r, Offset(w * 0.85f, h * 0.39f))
    drawCircle(secondary, radius = size.minDimension * 0.035f, center = Offset(w * 0.50f, h * 0.54f))
}

private fun DrawScope.drawPcGamepad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Modern sleek dual-stick PC gamepad with curved triggers and center chevron
    drawLine(secondary, Offset(w * 0.18f, h * 0.15f), Offset(w * 0.36f, h * 0.12f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.64f, h * 0.12f), Offset(w * 0.82f, h * 0.15f), stroke.width * 0.85f)
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.20f)
            lineTo(w * 0.76f, h * 0.20f)
            cubicTo(w * 0.94f, h * 0.24f, w * 0.94f, h * 0.62f, w * 0.84f, h * 0.84f)
            cubicTo(w * 0.78f, h * 0.90f, w * 0.68f, h * 0.82f, w * 0.62f, h * 0.64f)
            lineTo(w * 0.38f, h * 0.64f)
            cubicTo(w * 0.32f, h * 0.82f, w * 0.22f, h * 0.90f, w * 0.16f, h * 0.84f)
            cubicTo(w * 0.06f, h * 0.62f, w * 0.06f, h * 0.24f, w * 0.24f, h * 0.20f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Center chevron badge
    drawLine(secondary, Offset(w * 0.43f, h * 0.35f), Offset(w * 0.50f, h * 0.43f), stroke.width * 0.8f)
    drawLine(secondary, Offset(w * 0.50f, h * 0.43f), Offset(w * 0.57f, h * 0.35f), stroke.width * 0.8f)
    // Dual symmetric sticks + trigger accent bars
    drawCircle(secondary, radius = size.minDimension * 0.07f, center = Offset(w * 0.27f, h * 0.42f))
    drawCircle(secondary, radius = size.minDimension * 0.07f, center = Offset(w * 0.73f, h * 0.42f))
    drawCircle(primary, radius = size.minDimension * 0.045f, center = Offset(w * 0.39f, h * 0.55f))
    drawCircle(primary, radius = size.minDimension * 0.045f, center = Offset(w * 0.61f, h * 0.55f))
}

private fun DrawScope.drawArcadeFightstick(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Tabletop fightstick deck
    drawRoundRect(primary, Offset(w * 0.06f, h * 0.48f), Size(w * 0.88f, h * 0.40f), CornerRadius(w * 0.08f), style = stroke)
    // Tall ball-top joystick on left
    drawLine(secondary, Offset(w * 0.26f, h * 0.48f), Offset(w * 0.26f, h * 0.24f), stroke.width * 0.95f)
    drawCircle(primary, radius = size.minDimension * 0.12f, center = Offset(w * 0.26f, h * 0.20f))
    drawLine(primary, Offset(w * 0.17f, h * 0.48f), Offset(w * 0.35f, h * 0.48f), stroke.width * 1.1f)
    // 6-button 2x3 curved arcade layout on right
    val r = size.minDimension * 0.046f
    drawCircle(secondary, r, Offset(w * 0.51f, h * 0.62f))
    drawCircle(secondary, r, Offset(w * 0.66f, h * 0.59f))
    drawCircle(secondary, r, Offset(w * 0.81f, h * 0.60f))
    drawCircle(primary, r, Offset(w * 0.51f, h * 0.77f))
    drawCircle(primary, r, Offset(w * 0.66f, h * 0.74f))
    drawCircle(primary, r, Offset(w * 0.81f, h * 0.75f))
}

private fun DrawScope.drawPcePad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round)
    // Compact rectangular PC Engine / TurboGrafx-16 pad
    drawRoundRect(primary, Offset(w * 0.07f, h * 0.22f), Size(w * 0.86f, h * 0.56f), CornerRadius(w * 0.09f), style = stroke)
    // Cross D-pad left
    drawLine(secondary, Offset(w * 0.17f, h * 0.51f), Offset(w * 0.35f, h * 0.51f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.26f, h * 0.42f), Offset(w * 0.26f, h * 0.60f), stroke.width * 0.85f)
    // Select / Run pills
    drawLine(primary, Offset(w * 0.42f, h * 0.64f), Offset(w * 0.48f, h * 0.64f), stroke.width * 0.65f)
    drawLine(primary, Offset(w * 0.52f, h * 0.64f), Offset(w * 0.58f, h * 0.64f), stroke.width * 0.65f)
    // Twin turbo slide switches above II / I buttons
    drawLine(secondary, Offset(w * 0.64f, h * 0.36f), Offset(w * 0.64f, h * 0.44f), stroke.width * 0.75f)
    drawLine(secondary, Offset(w * 0.80f, h * 0.36f), Offset(w * 0.80f, h * 0.44f), stroke.width * 0.75f)
    drawCircle(primary, radius = size.minDimension * 0.06f, center = Offset(w * 0.64f, h * 0.58f))
    drawCircle(secondary, radius = size.minDimension * 0.06f, center = Offset(w * 0.80f, h * 0.58f))
}

private fun DrawScope.drawAtariJoystick(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Iconic Atari 2600 square base (angled perspective)
    drawRoundRect(primary, Offset(w * 0.16f, h * 0.46f), Size(w * 0.68f, h * 0.44f), CornerRadius(w * 0.06f), style = stroke)
    // Top-left red-style fire button
    drawCircle(secondary, radius = size.minDimension * 0.072f, center = Offset(w * 0.30f, h * 0.60f))
    // Center boot collar + tall angled single joystick shaft
    drawOval(primary, Offset(w * 0.38f, h * 0.58f), Size(w * 0.30f, h * 0.20f), style = stroke)
    drawLine(secondary, Offset(w * 0.53f, h * 0.67f), Offset(w * 0.62f, h * 0.16f), stroke.width * 1.25f)
    drawCircle(primary, radius = size.minDimension * 0.055f, center = Offset(w * 0.62f, h * 0.16f))
}

private fun DrawScope.drawGenericController(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.08f, cap = StrokeCap.Round)
    drawRoundRect(primary, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.52f), CornerRadius(w * 0.22f), style = stroke)
    drawLine(secondary, Offset(w * 0.24f, h * 0.50f), Offset(w * 0.40f, h * 0.50f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.32f, h * 0.42f), Offset(w * 0.32f, h * 0.58f), stroke.width * 0.85f)
    drawCircle(secondary, radius = size.minDimension * 0.065f, center = Offset(w * 0.66f, h * 0.55f))
    drawCircle(primary, radius = size.minDimension * 0.065f, center = Offset(w * 0.77f, h * 0.45f))
}
