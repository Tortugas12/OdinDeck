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

internal fun DrawScope.drawSonyMicrosoftControllerGlyph(
    glyph: SystemIconGlyph,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.PS1_PAD -> drawPs1Pad(primary, secondary)
        SystemIconGlyph.PS2_DUALSHOCK2 -> drawPs2DualShock2(primary, secondary, onSurface)
        SystemIconGlyph.PS3_DUALSHOCK3 -> drawPs3DualShock3(primary, secondary, onSurface)
        SystemIconGlyph.PSP_HANDHELD -> drawPspHandheld(primary, secondary, onSurface)
        SystemIconGlyph.VITA_HANDHELD -> drawVitaHandheld(primary, secondary, onSurface)
        SystemIconGlyph.XBOX_DUKE -> drawXboxDuke(primary, secondary)
        SystemIconGlyph.XBOX360_PAD -> drawXbox360Pad(primary, secondary)
        else -> drawPs1Pad(primary, secondary)
    }
}

private fun DrawScope.drawPs1Pad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Classic digital PlayStation pad: two flared grips, twin shoulder tabs, NO analog sticks
    drawLine(secondary, Offset(w * 0.16f, h * 0.18f), Offset(w * 0.32f, h * 0.18f), stroke.width * 0.85f)
    drawLine(secondary, Offset(w * 0.68f, h * 0.18f), Offset(w * 0.84f, h * 0.18f), stroke.width * 0.85f)
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.24f)
            lineTo(w * 0.76f, h * 0.24f)
            cubicTo(w * 0.90f, h * 0.24f, w * 0.95f, h * 0.56f, w * 0.88f, h * 0.82f)
            cubicTo(w * 0.84f, h * 0.90f, w * 0.73f, h * 0.88f, w * 0.69f, h * 0.70f)
            lineTo(w * 0.65f, h * 0.56f)
            lineTo(w * 0.35f, h * 0.56f)
            lineTo(w * 0.31f, h * 0.70f)
            cubicTo(w * 0.27f, h * 0.88f, w * 0.16f, h * 0.90f, w * 0.12f, h * 0.82f)
            cubicTo(w * 0.05f, h * 0.56f, w * 0.10f, h * 0.24f, w * 0.24f, h * 0.24f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Segmented 4-way PlayStation D-pad
    val d = size.minDimension * 0.036f
    drawCircle(secondary, d, Offset(w * 0.25f, h * 0.34f))
    drawCircle(secondary, d, Offset(w * 0.25f, h * 0.48f))
    drawCircle(secondary, d, Offset(w * 0.18f, h * 0.41f))
    drawCircle(secondary, d, Offset(w * 0.32f, h * 0.41f))
    // Horizontal Select / Start pills
    drawLine(primary, Offset(w * 0.41f, h * 0.42f), Offset(w * 0.47f, h * 0.42f), stroke.width * 0.65f)
    drawLine(primary, Offset(w * 0.53f, h * 0.42f), Offset(w * 0.59f, h * 0.42f), stroke.width * 0.65f)
    // 4-symbol face cluster
    drawCircle(secondary, d, Offset(w * 0.75f, h * 0.34f))
    drawCircle(primary, d, Offset(w * 0.75f, h * 0.48f))
    drawCircle(primary, d, Offset(w * 0.68f, h * 0.41f))
    drawCircle(secondary, d, Offset(w * 0.82f, h * 0.41f))
}

private fun DrawScope.drawPs2DualShock2(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val body =
        Path().apply {
            moveTo(w * 0.24f, h * 0.18f)
            lineTo(w * 0.76f, h * 0.18f)
            cubicTo(w * 0.90f, h * 0.18f, w * 0.95f, h * 0.56f, w * 0.88f, h * 0.84f)
            cubicTo(w * 0.84f, h * 0.92f, w * 0.73f, h * 0.90f, w * 0.68f, h * 0.68f)
            lineTo(w * 0.32f, h * 0.68f)
            cubicTo(w * 0.27f, h * 0.90f, w * 0.16f, h * 0.92f, w * 0.12f, h * 0.84f)
            cubicTo(w * 0.05f, h * 0.56f, w * 0.10f, h * 0.18f, w * 0.24f, h * 0.18f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Segmented D-pad & face buttons
    drawLine(secondary, Offset(w * 0.18f, h * 0.37f), Offset(w * 0.31f, h * 0.37f), stroke.width * 0.7f)
    drawLine(secondary, Offset(w * 0.245f, h * 0.305f), Offset(w * 0.245f, h * 0.435f), stroke.width * 0.7f)
    val d = size.minDimension * 0.034f
    drawCircle(secondary, d, Offset(w * 0.75f, h * 0.30f))
    drawCircle(primary, d, Offset(w * 0.75f, h * 0.44f))
    drawCircle(primary, d, Offset(w * 0.68f, h * 0.37f))
    drawCircle(secondary, d, Offset(w * 0.82f, h * 0.37f))
    // Twin prominent lower DualShock analog sticks + center Analog LED bar
    drawCircle(secondary, radius = size.minDimension * 0.088f, center = Offset(w * 0.37f, h * 0.61f), style = stroke)
    drawCircle(secondary, radius = size.minDimension * 0.088f, center = Offset(w * 0.63f, h * 0.61f), style = stroke)
    drawLine(onSurface.copy(alpha = 0.85f), Offset(w * 0.46f, h * 0.49f), Offset(w * 0.54f, h * 0.49f), stroke.width * 0.75f)
}

private fun DrawScope.drawPs3DualShock3(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Top curved L2 / R2 trigger arcs
    drawArc(secondary, 195f, 110f, false, Offset(w * 0.14f, h * 0.08f), Size(w * 0.24f, h * 0.16f), style = stroke)
    drawArc(secondary, 235f, 110f, false, Offset(w * 0.62f, h * 0.08f), Size(w * 0.24f, h * 0.16f), style = stroke)
    // Sleek rounded DualShock 3 body
    val body =
        Path().apply {
            moveTo(w * 0.25f, h * 0.20f)
            quadraticTo(w * 0.50f, h * 0.16f, w * 0.75f, h * 0.20f)
            cubicTo(w * 0.92f, h * 0.24f, w * 0.94f, h * 0.58f, w * 0.86f, h * 0.84f)
            cubicTo(w * 0.82f, h * 0.92f, w * 0.72f, h * 0.88f, w * 0.66f, h * 0.68f)
            lineTo(w * 0.34f, h * 0.68f)
            cubicTo(w * 0.28f, h * 0.88f, w * 0.18f, h * 0.92f, w * 0.14f, h * 0.84f)
            cubicTo(w * 0.06f, h * 0.58f, w * 0.08f, h * 0.24f, w * 0.25f, h * 0.20f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Prominent glowing circular PS Home button in center
    drawCircle(onSurface.copy(alpha = 0.22f), radius = size.minDimension * 0.095f, center = Offset(w * 0.50f, h * 0.42f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.50f, h * 0.42f))
    // Twin lower analog sticks (solid filled caps)
    drawCircle(primary, radius = size.minDimension * 0.078f, center = Offset(w * 0.36f, h * 0.62f))
    drawCircle(primary, radius = size.minDimension * 0.078f, center = Offset(w * 0.64f, h * 0.62f))
    // Compact side indicators for D-pad & buttons
    drawCircle(secondary, radius = size.minDimension * 0.045f, center = Offset(w * 0.22f, h * 0.39f))
    drawCircle(secondary, radius = size.minDimension * 0.045f, center = Offset(w * 0.78f, h * 0.39f))
}

private fun DrawScope.drawPspHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round)
    // Elongated oval Sony PSP chassis
    drawRoundRect(primary, Offset(w * 0.04f, h * 0.22f), Size(w * 0.92f, h * 0.56f), CornerRadius(h * 0.28f), style = stroke)
    // Wide center 16:9 screen
    drawRoundRect(onSurface.copy(alpha = 0.24f), Offset(w * 0.25f, h * 0.30f), Size(w * 0.50f, h * 0.34f), CornerRadius(w * 0.03f))
    // Curved bottom utility bar
    drawLine(onSurface.copy(alpha = 0.6f), Offset(w * 0.30f, h * 0.70f), Offset(w * 0.70f, h * 0.70f), stroke.width * 0.6f)
    // Left D-pad + SINGLE lower-left analog nub
    drawLine(secondary, Offset(w * 0.10f, h * 0.42f), Offset(w * 0.20f, h * 0.42f), stroke.width * 0.7f)
    drawLine(secondary, Offset(w * 0.15f, h * 0.37f), Offset(w * 0.15f, h * 0.47f), stroke.width * 0.7f)
    drawCircle(primary, radius = size.minDimension * 0.052f, center = Offset(w * 0.16f, h * 0.60f))
    // Right 4 face buttons
    val d = size.minDimension * 0.028f
    drawCircle(secondary, d, Offset(w * 0.85f, h * 0.39f))
    drawCircle(secondary, d, Offset(w * 0.85f, h * 0.51f))
    drawCircle(primary, d, Offset(w * 0.80f, h * 0.45f))
    drawCircle(primary, d, Offset(w * 0.90f, h * 0.45f))
}

private fun DrawScope.drawVitaHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round)
    // Pill-shaped PlayStation Vita chassis
    drawRoundRect(primary, Offset(w * 0.04f, h * 0.20f), Size(w * 0.92f, h * 0.60f), CornerRadius(h * 0.30f), style = stroke)
    // Large edge-to-edge OLED screen
    drawRoundRect(onSurface.copy(alpha = 0.26f), Offset(w * 0.26f, h * 0.28f), Size(w * 0.48f, h * 0.44f), CornerRadius(w * 0.04f))
    // Upper D-pad & 4 face buttons
    drawLine(secondary, Offset(w * 0.11f, h * 0.40f), Offset(w * 0.20f, h * 0.40f), stroke.width * 0.65f)
    drawLine(secondary, Offset(w * 0.155f, h * 0.355f), Offset(w * 0.155f, h * 0.445f), stroke.width * 0.65f)
    drawCircle(secondary, radius = size.minDimension * 0.036f, center = Offset(w * 0.845f, h * 0.40f))
    // TWIN symmetric lower analog sticks (distinguishing Vita from PSP!)
    drawCircle(secondary, radius = size.minDimension * 0.062f, center = Offset(w * 0.17f, h * 0.61f), style = stroke)
    drawCircle(secondary, radius = size.minDimension * 0.062f, center = Offset(w * 0.83f, h * 0.61f), style = stroke)
}

private fun DrawScope.drawXboxDuke(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.074f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Chunky wide OG Xbox "Duke" body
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
    drawPath(body, color = primary, style = stroke)
    // Large central oval X-jewel
    drawOval(secondary, Offset(w * 0.38f, h * 0.24f), Size(w * 0.24f, h * 0.30f), style = stroke)
    drawLine(secondary, Offset(w * 0.44f, h * 0.32f), Offset(w * 0.56f, h * 0.46f), stroke.width * 0.7f)
    drawLine(secondary, Offset(w * 0.56f, h * 0.32f), Offset(w * 0.44f, h * 0.46f), stroke.width * 0.7f)
    // Offset left stick + lower D-pad disc
    drawCircle(primary, radius = size.minDimension * 0.065f, center = Offset(w * 0.22f, h * 0.38f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(w * 0.31f, h * 0.60f))
    // Right stick + 6-button cluster (A/B/X/Y + Black/White)
    drawCircle(primary, radius = size.minDimension * 0.055f, center = Offset(w * 0.68f, h * 0.60f))
    val b = size.minDimension * 0.03f
    drawCircle(secondary, b, Offset(w * 0.73f, h * 0.36f))
    drawCircle(secondary, b, Offset(w * 0.82f, h * 0.32f))
    drawCircle(primary, b, Offset(w * 0.77f, h * 0.45f))
    drawCircle(primary, b, Offset(w * 0.85f, h * 0.42f))
}

private fun DrawScope.drawXbox360Pad(
    primary: Color,
    secondary: Color,
) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Sculpted ergonomic Xbox 360 silhouette
    val body =
        Path().apply {
            moveTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.74f, h * 0.16f)
            cubicTo(w * 0.92f, h * 0.20f, w * 0.95f, h * 0.58f, w * 0.86f, h * 0.84f)
            cubicTo(w * 0.80f, h * 0.92f, w * 0.70f, h * 0.84f, w * 0.64f, h * 0.66f)
            lineTo(w * 0.36f, h * 0.66f)
            cubicTo(w * 0.30f, h * 0.84f, w * 0.20f, h * 0.92f, w * 0.14f, h * 0.84f)
            cubicTo(w * 0.05f, h * 0.58f, w * 0.08f, h * 0.20f, w * 0.26f, h * 0.16f)
            close()
        }
    drawPath(body, color = primary, style = stroke)
    // Top-center Ring-of-Light Guide button (4-quadrant segmented ring)
    val guideSize = Size(w * 0.18f, h * 0.18f)
    val guideTopLeft = Offset(w * 0.41f, h * 0.24f)
    drawArc(secondary, 10f, 70f, false, guideTopLeft, guideSize, style = stroke)
    drawArc(secondary, 100f, 70f, false, guideTopLeft, guideSize, style = stroke)
    drawArc(secondary, 190f, 70f, false, guideTopLeft, guideSize, style = stroke)
    drawArc(secondary, 280f, 70f, false, guideTopLeft, guideSize, style = stroke)
    // Asymmetric offset left stick (high) + lower D-pad
    drawCircle(primary, radius = size.minDimension * 0.068f, center = Offset(w * 0.24f, h * 0.38f))
    drawCircle(secondary, radius = size.minDimension * 0.052f, center = Offset(w * 0.36f, h * 0.56f), style = stroke)
    // Right 4-button diamond (high) + lower right stick
    val r = size.minDimension * 0.032f
    drawCircle(secondary, r, Offset(w * 0.77f, h * 0.31f))
    drawCircle(primary, r, Offset(w * 0.77f, h * 0.45f))
    drawCircle(primary, r, Offset(w * 0.70f, h * 0.38f))
    drawCircle(secondary, r, Offset(w * 0.84f, h * 0.38f))
    drawCircle(primary, radius = size.minDimension * 0.065f, center = Offset(w * 0.64f, h * 0.56f))
}
