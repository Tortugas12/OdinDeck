package dev.odindeck.launcher.ui.systems

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import java.io.File
import java.io.InputStream

enum class SystemFamily {
    NINTENDO,
    SONY,
    MICROSOFT,
    SEGA,
    PC,
    ARCADE,
    GENERIC,
}

enum class SystemIconGlyph {
    CARTRIDGE_RETRO,
    TRIDENT_PAD,
    CUBE_CONSOLE,
    MOTION_WAND,
    GAMEPAD_TABLET,
    JOYCON_HYBRID,
    VERTICAL_HANDHELD,
    WIDE_HANDHELD,
    DUAL_SCREEN,
    DISC_PLAYSTATION,
    X_ORB,
    SEGA_SPIRAL,
    PC_MONITOR,
    ARCADE_CABINET,
    GENERIC_CONSOLE,
}

data class SystemIconSpec(
    val canonicalSlug: String,
    val badgeLabel: String,
    val family: SystemFamily,
    val glyph: SystemIconGlyph,
)

object SystemIconCatalog {
    private val specsBySlug: Map<String, SystemIconSpec> =
        buildMap {
            fun register(
                spec: SystemIconSpec,
                vararg aliases: String,
            ) {
                put(spec.canonicalSlug, spec)
                aliases.forEach { put(it, spec) }
            }

            // Nintendo
            register(SystemIconSpec("nes", "NES", SystemFamily.NINTENDO, SystemIconGlyph.CARTRIDGE_RETRO), "fc", "famicom")
            register(SystemIconSpec("snes", "SNES", SystemFamily.NINTENDO, SystemIconGlyph.CARTRIDGE_RETRO), "sfc", "superfamicom")
            register(SystemIconSpec("n64", "N64", SystemFamily.NINTENDO, SystemIconGlyph.TRIDENT_PAD))
            register(SystemIconSpec("ngc", "GC", SystemFamily.NINTENDO, SystemIconGlyph.CUBE_CONSOLE), "gc", "gamecube")
            register(SystemIconSpec("wii", "WII", SystemFamily.NINTENDO, SystemIconGlyph.MOTION_WAND))
            register(SystemIconSpec("wiiu", "WII U", SystemFamily.NINTENDO, SystemIconGlyph.GAMEPAD_TABLET))
            register(SystemIconSpec("switch", "NSW", SystemFamily.NINTENDO, SystemIconGlyph.JOYCON_HYBRID), "nsw")
            register(SystemIconSpec("gb", "GB", SystemFamily.NINTENDO, SystemIconGlyph.VERTICAL_HANDHELD))
            register(SystemIconSpec("gbc", "GBC", SystemFamily.NINTENDO, SystemIconGlyph.VERTICAL_HANDHELD))
            register(SystemIconSpec("gba", "GBA", SystemFamily.NINTENDO, SystemIconGlyph.WIDE_HANDHELD))
            register(SystemIconSpec("nds", "NDS", SystemFamily.NINTENDO, SystemIconGlyph.DUAL_SCREEN), "ds")
            register(SystemIconSpec("3ds", "3DS", SystemFamily.NINTENDO, SystemIconGlyph.DUAL_SCREEN), "n3ds")

            // Sony
            register(SystemIconSpec("psx", "PS1", SystemFamily.SONY, SystemIconGlyph.DISC_PLAYSTATION), "ps1", "ps", "playstation")
            register(SystemIconSpec("ps2", "PS2", SystemFamily.SONY, SystemIconGlyph.DISC_PLAYSTATION))
            register(SystemIconSpec("ps3", "PS3", SystemFamily.SONY, SystemIconGlyph.DISC_PLAYSTATION))
            register(SystemIconSpec("psp", "PSP", SystemFamily.SONY, SystemIconGlyph.WIDE_HANDHELD))
            register(SystemIconSpec("vita", "VITA", SystemFamily.SONY, SystemIconGlyph.WIDE_HANDHELD), "psvita")

            // Microsoft
            register(SystemIconSpec("xbox", "XBOX", SystemFamily.MICROSOFT, SystemIconGlyph.X_ORB), "ogxbox")
            register(SystemIconSpec("xbox360", "360", SystemFamily.MICROSOFT, SystemIconGlyph.X_ORB), "x360")

            // Sega
            register(
                SystemIconSpec("genesis", "MD", SystemFamily.SEGA, SystemIconGlyph.CARTRIDGE_RETRO),
                "md",
                "megadrive",
                "segacd",
                "32x",
            )
            register(SystemIconSpec("sms", "SMS", SystemFamily.SEGA, SystemIconGlyph.CARTRIDGE_RETRO), "mastersystem")
            register(SystemIconSpec("gg", "GG", SystemFamily.SEGA, SystemIconGlyph.WIDE_HANDHELD), "gamegear")
            register(SystemIconSpec("saturn", "SAT", SystemFamily.SEGA, SystemIconGlyph.SEGA_SPIRAL))
            register(SystemIconSpec("dreamcast", "DC", SystemFamily.SEGA, SystemIconGlyph.SEGA_SPIRAL), "dc")

            // PC & Arcade
            register(
                SystemIconSpec("pc", "PC", SystemFamily.PC, SystemIconGlyph.PC_MONITOR),
                "steam",
                "windows",
                "pcartemis",
                "gamenative",
                "droiddeck",
            )
            register(
                SystemIconSpec("arcade", "ARC", SystemFamily.ARCADE, SystemIconGlyph.ARCADE_CABINET),
                "fbneo",
                "mame",
                "neogeo",
                "naomi",
                "atomiswave",
            )
            register(SystemIconSpec("pce", "PCE", SystemFamily.ARCADE, SystemIconGlyph.CARTRIDGE_RETRO), "tg16", "pcengine")
            register(SystemIconSpec("atari2600", "2600", SystemFamily.ARCADE, SystemIconGlyph.ARCADE_CABINET), "atari7800", "lynx")
        }

    private val defaultSpec = SystemIconSpec("default", "SYS", SystemFamily.GENERIC, SystemIconGlyph.GENERIC_CONSOLE)

    fun normalizeSlug(rawSlug: String): String {
        val stripped = rawSlug.trim().lowercase().removePrefix("local_")
        return stripped.replace(Regex("""[\s_-]+"""), "")
    }

    fun resolveSpec(rawSlug: String): SystemIconSpec = specsBySlug[normalizeSlug(rawSlug)] ?: defaultSpec

    fun saveCustomIconStream(
        filesDir: File,
        slug: String,
        inputStream: InputStream,
    ): File {
        val iconsDir = File(filesDir, "system_icons").apply { mkdirs() }
        val safeName = normalizeSlug(slug).ifBlank { "custom" }
        val target = File(iconsDir, "$safeName.png")
        inputStream.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return target
    }

    fun deleteCustomIconFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        return file.exists() && file.delete()
    }
}

@Composable
fun SystemIconBadge(
    slug: String,
    customIconPath: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val spec = SystemIconCatalog.resolveSpec(slug)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val customFile = customIconPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }

    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            primary.copy(alpha = 0.22f),
                            secondary.copy(alpha = 0.14f),
                        ),
                    ),
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (customFile != null) {
            AsyncImage(
                model = customFile,
                contentDescription = spec.badgeLabel,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                drawSystemGlyph(spec.glyph, primary, secondary, onSurface)
            }
        }
    }
}

private fun DrawScope.drawSystemGlyph(
    glyph: SystemIconGlyph,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (glyph) {
        SystemIconGlyph.CARTRIDGE_RETRO -> drawCartridgeRetro(primary, secondary)
        SystemIconGlyph.TRIDENT_PAD -> drawTridentPad(primary, secondary)
        SystemIconGlyph.CUBE_CONSOLE -> drawCubeConsole(primary, secondary)
        SystemIconGlyph.MOTION_WAND -> drawMotionWand(primary, secondary)
        SystemIconGlyph.GAMEPAD_TABLET -> drawGamepadTablet(primary, secondary, onSurface)
        SystemIconGlyph.JOYCON_HYBRID -> drawJoyconHybrid(primary, secondary, onSurface)
        SystemIconGlyph.VERTICAL_HANDHELD -> drawVerticalHandheld(primary, secondary, onSurface)
        SystemIconGlyph.WIDE_HANDHELD -> drawWideHandheld(primary, secondary, onSurface)
        SystemIconGlyph.DUAL_SCREEN -> drawDualScreen(primary, secondary, onSurface)
        SystemIconGlyph.DISC_PLAYSTATION -> drawDiscPlayStation(primary, secondary)
        SystemIconGlyph.X_ORB -> drawXOrb(primary, secondary)
        SystemIconGlyph.SEGA_SPIRAL -> drawSegaSpiral(primary, secondary)
        SystemIconGlyph.PC_MONITOR -> drawPcMonitor(primary, secondary)
        SystemIconGlyph.ARCADE_CABINET -> drawArcadeCabinet(primary, secondary)
        SystemIconGlyph.GENERIC_CONSOLE -> drawGenericConsole(primary, secondary)
    }
}

private fun DrawScope.drawCartridgeRetro(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.08f, size.height * 0.24f),
        size = Size(size.width * 0.84f, size.height * 0.52f),
        cornerRadius = CornerRadius(size.minDimension * 0.14f),
        style = stroke,
    )
    // D-pad cross
    drawLine(secondary, Offset(size.width * 0.24f, size.height * 0.5f), Offset(size.width * 0.42f, size.height * 0.5f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.33f, size.height * 0.41f), Offset(size.width * 0.33f, size.height * 0.59f), stroke.width)
    // Action buttons
    drawCircle(primary, radius = size.minDimension * 0.07f, center = Offset(size.width * 0.66f, size.height * 0.54f))
    drawCircle(secondary, radius = size.minDimension * 0.07f, center = Offset(size.width * 0.77f, size.height * 0.46f))
}

private fun DrawScope.drawTridentPad(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.12f, size.height * 0.18f),
        size = Size(size.width * 0.76f, size.height * 0.34f),
        cornerRadius = CornerRadius(size.minDimension * 0.18f),
        style = stroke,
    )
    drawLine(primary, Offset(size.width * 0.22f, size.height * 0.52f), Offset(size.width * 0.18f, size.height * 0.84f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.50f, size.height * 0.52f), Offset(size.width * 0.50f, size.height * 0.88f), stroke.width)
    drawLine(primary, Offset(size.width * 0.78f, size.height * 0.52f), Offset(size.width * 0.82f, size.height * 0.84f), stroke.width)
}

private fun DrawScope.drawCubeConsole(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round)
    val hex =
        Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.08f)
            lineTo(size.width * 0.88f, size.height * 0.28f)
            lineTo(size.width * 0.88f, size.height * 0.72f)
            lineTo(size.width * 0.5f, size.height * 0.92f)
            lineTo(size.width * 0.12f, size.height * 0.72f)
            lineTo(size.width * 0.12f, size.height * 0.28f)
            close()
        }
    drawPath(hex, color = primary, style = stroke)
    drawLine(secondary, Offset(size.width * 0.12f, size.height * 0.28f), Offset(size.width * 0.5f, size.height * 0.5f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.88f, size.height * 0.28f), Offset(size.width * 0.5f, size.height * 0.5f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width * 0.5f, size.height * 0.92f), stroke.width)
}

private fun DrawScope.drawMotionWand(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.32f, size.height * 0.08f),
        size = Size(size.width * 0.36f, size.height * 0.84f),
        cornerRadius = CornerRadius(size.minDimension * 0.1f),
        style = stroke,
    )
    drawCircle(secondary, radius = size.minDimension * 0.08f, center = Offset(size.width * 0.5f, size.height * 0.36f))
    drawCircle(primary, radius = size.minDimension * 0.04f, center = Offset(size.width * 0.5f, size.height * 0.68f))
    drawCircle(secondary, radius = size.minDimension * 0.04f, center = Offset(size.width * 0.5f, size.height * 0.80f))
}

private fun DrawScope.drawGamepadTablet(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.085f)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.06f, size.height * 0.20f),
        size = Size(size.width * 0.88f, size.height * 0.60f),
        cornerRadius = CornerRadius(size.minDimension * 0.16f),
        style = stroke,
    )
    drawRoundRect(
        color = onSurface.copy(alpha = 0.22f),
        topLeft = Offset(size.width * 0.24f, size.height * 0.30f),
        size = Size(size.width * 0.52f, size.height * 0.40f),
        cornerRadius = CornerRadius(size.minDimension * 0.06f),
    )
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(size.width * 0.15f, size.height * 0.42f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(size.width * 0.85f, size.height * 0.42f))
}

private fun DrawScope.drawJoyconHybrid(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.06f, size.height * 0.20f),
        size = Size(size.width * 0.20f, size.height * 0.60f),
        cornerRadius = CornerRadius(size.minDimension * 0.12f),
    )
    drawRoundRect(
        color = secondary,
        topLeft = Offset(size.width * 0.74f, size.height * 0.20f),
        size = Size(size.width * 0.20f, size.height * 0.60f),
        cornerRadius = CornerRadius(size.minDimension * 0.12f),
    )
    drawRoundRect(
        color = onSurface.copy(alpha = 0.28f),
        topLeft = Offset(size.width * 0.30f, size.height * 0.22f),
        size = Size(size.width * 0.40f, size.height * 0.56f),
        cornerRadius = CornerRadius(size.minDimension * 0.06f),
    )
}

private fun DrawScope.drawVerticalHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.085f)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.20f, size.height * 0.08f),
        size = Size(size.width * 0.60f, size.height * 0.84f),
        cornerRadius = CornerRadius(size.minDimension * 0.10f),
        style = stroke,
    )
    drawRoundRect(
        color = onSurface.copy(alpha = 0.26f),
        topLeft = Offset(size.width * 0.29f, size.height * 0.18f),
        size = Size(size.width * 0.42f, size.height * 0.32f),
        cornerRadius = CornerRadius(size.minDimension * 0.04f),
    )
    drawCircle(secondary, radius = size.minDimension * 0.06f, center = Offset(size.width * 0.36f, size.height * 0.70f))
    drawCircle(primary, radius = size.minDimension * 0.055f, center = Offset(size.width * 0.64f, size.height * 0.68f))
}

private fun DrawScope.drawWideHandheld(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.085f)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.05f, size.height * 0.22f),
        size = Size(size.width * 0.90f, size.height * 0.56f),
        cornerRadius = CornerRadius(size.minDimension * 0.24f),
        style = stroke,
    )
    drawRoundRect(
        color = onSurface.copy(alpha = 0.24f),
        topLeft = Offset(size.width * 0.26f, size.height * 0.31f),
        size = Size(size.width * 0.48f, size.height * 0.38f),
        cornerRadius = CornerRadius(size.minDimension * 0.05f),
    )
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(size.width * 0.16f, size.height * 0.50f))
    drawCircle(secondary, radius = size.minDimension * 0.055f, center = Offset(size.width * 0.84f, size.height * 0.50f))
}

private fun DrawScope.drawDualScreen(
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.08f)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.14f, size.height * 0.08f),
        size = Size(size.width * 0.72f, size.height * 0.38f),
        cornerRadius = CornerRadius(size.minDimension * 0.08f),
        style = stroke,
    )
    drawRoundRect(
        color = secondary,
        topLeft = Offset(size.width * 0.14f, size.height * 0.54f),
        size = Size(size.width * 0.72f, size.height * 0.38f),
        cornerRadius = CornerRadius(size.minDimension * 0.08f),
        style = stroke,
    )
    drawRect(
        color = onSurface.copy(alpha = 0.22f),
        topLeft = Offset(size.width * 0.26f, size.height * 0.15f),
        size = Size(size.width * 0.48f, size.height * 0.24f),
    )
    drawRect(
        color = onSurface.copy(alpha = 0.22f),
        topLeft = Offset(size.width * 0.26f, size.height * 0.61f),
        size = Size(size.width * 0.48f, size.height * 0.24f),
    )
}

private fun DrawScope.drawDiscPlayStation(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f)
    drawCircle(color = primary, radius = size.minDimension * 0.40f, style = stroke)
    drawCircle(color = secondary, radius = size.minDimension * 0.14f, style = stroke)
    drawLine(
        color = secondary,
        start = Offset(size.width * 0.5f, size.height * 0.10f),
        end = Offset(size.width * 0.5f, size.height * 0.36f),
        strokeWidth = stroke.width * 0.8f,
    )
}

private fun DrawScope.drawXOrb(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawCircle(color = primary, radius = size.minDimension * 0.41f, style = stroke)
    drawLine(secondary, Offset(size.width * 0.26f, size.height * 0.26f), Offset(size.width * 0.74f, size.height * 0.74f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.74f, size.height * 0.26f), Offset(size.width * 0.26f, size.height * 0.74f), stroke.width)
}

private fun DrawScope.drawSegaSpiral(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round)
    drawArc(
        color = primary,
        startAngle = 20f,
        sweepAngle = 290f,
        useCenter = false,
        topLeft = Offset(size.width * 0.10f, size.height * 0.10f),
        size = Size(size.width * 0.80f, size.height * 0.80f),
        style = stroke,
    )
    drawArc(
        color = secondary,
        startAngle = 140f,
        sweepAngle = 250f,
        useCenter = false,
        topLeft = Offset(size.width * 0.26f, size.height * 0.26f),
        size = Size(size.width * 0.48f, size.height * 0.48f),
        style = stroke,
    )
    drawCircle(primary, radius = size.minDimension * 0.07f)
}

private fun DrawScope.drawPcMonitor(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.10f, size.height * 0.14f),
        size = Size(size.width * 0.80f, size.height * 0.54f),
        cornerRadius = CornerRadius(size.minDimension * 0.09f),
        style = stroke,
    )
    drawLine(secondary, Offset(size.width * 0.50f, size.height * 0.68f), Offset(size.width * 0.50f, size.height * 0.86f), stroke.width)
    drawLine(secondary, Offset(size.width * 0.30f, size.height * 0.86f), Offset(size.width * 0.70f, size.height * 0.86f), stroke.width)
}

private fun DrawScope.drawArcadeCabinet(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.10f, size.height * 0.54f),
        size = Size(size.width * 0.80f, size.height * 0.34f),
        cornerRadius = CornerRadius(size.minDimension * 0.08f),
        style = stroke,
    )
    drawLine(secondary, Offset(size.width * 0.34f, size.height * 0.54f), Offset(size.width * 0.34f, size.height * 0.26f), stroke.width)
    drawCircle(primary, radius = size.minDimension * 0.11f, center = Offset(size.width * 0.34f, size.height * 0.22f))
    drawCircle(secondary, radius = size.minDimension * 0.065f, center = Offset(size.width * 0.64f, size.height * 0.71f))
    drawCircle(primary, radius = size.minDimension * 0.065f, center = Offset(size.width * 0.78f, size.height * 0.66f))
}

private fun DrawScope.drawGenericConsole(
    primary: Color,
    secondary: Color,
) {
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
    drawRoundRect(
        color = primary,
        topLeft = Offset(size.width * 0.10f, size.height * 0.24f),
        size = Size(size.width * 0.80f, size.height * 0.52f),
        cornerRadius = CornerRadius(size.minDimension * 0.22f),
        style = stroke,
    )
    drawCircle(secondary, radius = size.minDimension * 0.075f, center = Offset(size.width * 0.32f, size.height * 0.50f))
    drawCircle(secondary, radius = size.minDimension * 0.075f, center = Offset(size.width * 0.68f, size.height * 0.50f))
}
