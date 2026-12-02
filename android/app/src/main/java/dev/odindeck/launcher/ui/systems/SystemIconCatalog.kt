package dev.odindeck.launcher.ui.systems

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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.ui.input.LocalSystemIconPack
import dev.odindeck.launcher.ui.theme.ConsoleColorPalettes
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

enum class SystemIconPack(
    val id: String,
    val label: String,
    val assetDir: String,
) {
    SILHOUETTE("SILHOUETTE", "Hardware Silhouettes", "silhouette"),
    EMBLEMS("EMBLEMS", "Modern Console Emblems", "emblems"),
    BLUEPRINT("BLUEPRINT", "Technical Blueprint", "blueprint"),
    OLED_NEON("OLED_NEON", "OLED Pure Neon", "oled_neon"),
    ;

    companion object {
        fun fromId(raw: String?): SystemIconPack = entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: SILHOUETTE
    }
}

fun resolveBundledIconAssetUri(
    pack: SystemIconPack,
    canonicalSlug: String,
): String = "file:///android_asset/icon_packs/${pack.assetDir}/$canonicalSlug.webp"

enum class SystemIconGlyph {
    // Nintendo (12 unique controller/handheld/console icons)
    NES_PAD,
    SNES_PAD,
    N64_TRIDENT,
    GAMECUBE_PAD,
    WII_REMOTE,
    WIIU_GAMEPAD,
    SWITCH_JOYCONS,
    GB_HANDHELD,
    GBC_HANDHELD,
    GBA_HANDHELD,
    NDS_CLAMSHELL,
    N3DS_CLAMSHELL,

    // Sony & Microsoft (7 unique hardware/controller icons)
    PS1_PAD,
    PS2_DUALSHOCK2,
    PS3_DUALSHOCK3,
    PSP_HANDHELD,
    VITA_HANDHELD,
    XBOX_DUKE,
    XBOX360_PAD,

    // Sega, PC, Arcade & Retro (10 unique + 1 fallback)
    GENESIS_PAD,
    SMS_PAD,
    GAMEGEAR_HANDHELD,
    SATURN_PAD,
    DREAMCAST_PAD,
    LOCAL_PC,
    PC_STREAMING,
    ARCADE_FIGHTSTICK,
    PCE_PAD,
    ATARI_JOYSTICK,
    GENERIC_CONTROLLER,
}

data class SystemIconSpec(
    val canonicalSlug: String,
    val badgeLabel: String,
    val family: SystemFamily,
    val glyph: SystemIconGlyph,
)

data class SystemMiniBadgeStyle(
    val primaryColor: Color,
    val secondaryColor: Color,
    val containerColor: Color,
    val alpha: Float,
)

private val MutedBadgeColor = Color(0xFF94A3B8)

fun resolveSystemMiniBadgeStyle(
    slug: String,
    isInstalled: Boolean,
): SystemMiniBadgeStyle {
    val spec = SystemIconCatalog.resolveSpec(slug)
    return if (isInstalled) {
        val mainColor = ConsoleColorPalettes.resolve(spec.canonicalSlug).primary
        SystemMiniBadgeStyle(
            primaryColor = mainColor,
            secondaryColor = mainColor.copy(alpha = 0.72f),
            containerColor = Color.Black.copy(alpha = 0.74f),
            alpha = 1f,
        )
    } else {
        SystemMiniBadgeStyle(
            primaryColor = MutedBadgeColor,
            secondaryColor = MutedBadgeColor.copy(alpha = 0.72f),
            containerColor = Color.Black.copy(alpha = 0.54f),
            alpha = 0.48f,
        )
    }
}

object SystemIconCatalog {
    private val specsByCanonicalSlug: Map<String, SystemIconSpec> =
        listOf(
            // Nintendo (12)
            SystemIconSpec("nes", "NES", SystemFamily.NINTENDO, SystemIconGlyph.NES_PAD),
            SystemIconSpec("snes", "SNES", SystemFamily.NINTENDO, SystemIconGlyph.SNES_PAD),
            SystemIconSpec("n64", "N64", SystemFamily.NINTENDO, SystemIconGlyph.N64_TRIDENT),
            SystemIconSpec("ngc", "GC", SystemFamily.NINTENDO, SystemIconGlyph.GAMECUBE_PAD),
            SystemIconSpec("wii", "WII", SystemFamily.NINTENDO, SystemIconGlyph.WII_REMOTE),
            SystemIconSpec("wiiu", "WII U", SystemFamily.NINTENDO, SystemIconGlyph.WIIU_GAMEPAD),
            SystemIconSpec("switch", "NSW", SystemFamily.NINTENDO, SystemIconGlyph.SWITCH_JOYCONS),
            SystemIconSpec("gb", "GB", SystemFamily.NINTENDO, SystemIconGlyph.GB_HANDHELD),
            SystemIconSpec("gbc", "GBC", SystemFamily.NINTENDO, SystemIconGlyph.GBC_HANDHELD),
            SystemIconSpec("gba", "GBA", SystemFamily.NINTENDO, SystemIconGlyph.GBA_HANDHELD),
            SystemIconSpec("nds", "NDS", SystemFamily.NINTENDO, SystemIconGlyph.NDS_CLAMSHELL),
            SystemIconSpec("3ds", "3DS", SystemFamily.NINTENDO, SystemIconGlyph.N3DS_CLAMSHELL),
            // Sony (5)
            SystemIconSpec("psx", "PS1", SystemFamily.SONY, SystemIconGlyph.PS1_PAD),
            SystemIconSpec("ps2", "PS2", SystemFamily.SONY, SystemIconGlyph.PS2_DUALSHOCK2),
            SystemIconSpec("ps3", "PS3", SystemFamily.SONY, SystemIconGlyph.PS3_DUALSHOCK3),
            SystemIconSpec("psp", "PSP", SystemFamily.SONY, SystemIconGlyph.PSP_HANDHELD),
            SystemIconSpec("psvita", "VITA", SystemFamily.SONY, SystemIconGlyph.VITA_HANDHELD),
            // Microsoft (2)
            SystemIconSpec("xbox", "XBOX", SystemFamily.MICROSOFT, SystemIconGlyph.XBOX_DUKE),
            SystemIconSpec("xbox360", "360", SystemFamily.MICROSOFT, SystemIconGlyph.XBOX360_PAD),
            // Sega (5)
            SystemIconSpec("genesis", "MD", SystemFamily.SEGA, SystemIconGlyph.GENESIS_PAD),
            SystemIconSpec("sms", "SMS", SystemFamily.SEGA, SystemIconGlyph.SMS_PAD),
            SystemIconSpec("gg", "GG", SystemFamily.SEGA, SystemIconGlyph.GAMEGEAR_HANDHELD),
            SystemIconSpec("saturn", "SAT", SystemFamily.SEGA, SystemIconGlyph.SATURN_PAD),
            SystemIconSpec("dreamcast", "DC", SystemFamily.SEGA, SystemIconGlyph.DREAMCAST_PAD),
            // PC, Streaming, Arcade & Retro (5)
            SystemIconSpec("pc", "PC", SystemFamily.PC, SystemIconGlyph.LOCAL_PC),
            SystemIconSpec("pc_streaming", "STR", SystemFamily.PC, SystemIconGlyph.PC_STREAMING),
            SystemIconSpec("arcade", "ARC", SystemFamily.ARCADE, SystemIconGlyph.ARCADE_FIGHTSTICK),
            SystemIconSpec("pce", "PCE", SystemFamily.ARCADE, SystemIconGlyph.PCE_PAD),
            SystemIconSpec("atari2600", "2600", SystemFamily.ARCADE, SystemIconGlyph.ATARI_JOYSTICK),
        ).associateBy { it.canonicalSlug }

    private val defaultSpec = SystemIconSpec("default", "SYS", SystemFamily.GENERIC, SystemIconGlyph.GENERIC_CONTROLLER)

    val allCanonicalSpecs: List<SystemIconSpec> = specsByCanonicalSlug.values.toList()

    fun normalizeSlug(rawSlug: String): String = PlatformCanonicalizer.canonicalSlug(rawSlug)

    fun resolveSpec(rawSlug: String): SystemIconSpec = specsByCanonicalSlug[normalizeSlug(rawSlug)] ?: defaultSpec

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
    iconPack: SystemIconPack = LocalSystemIconPack.current,
) {
    val spec = SystemIconCatalog.resolveSpec(slug)
    val consolePalette = ConsoleColorPalettes.resolve(spec.canonicalSlug)
    val primary = if (iconPack == SystemIconPack.OLED_NEON) consolePalette.primary else MaterialTheme.colorScheme.primary
    val secondary = if (iconPack == SystemIconPack.OLED_NEON) consolePalette.secondary else MaterialTheme.colorScheme.secondary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val customFile =
        remember(customIconPath) {
            customIconPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
        }
    var assetFailed by remember(iconPack, spec.canonicalSlug) { mutableStateOf(false) }
    val useBundledWebP = customFile == null && !assetFailed
    val shape = RoundedCornerShape(12.dp)
    val badgeModifier =
        when {
            iconPack == SystemIconPack.OLED_NEON ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(Color.Black)
                    .border(BorderStroke(1.dp, consolePalette.primary.copy(alpha = 0.45f)), shape)
            useBundledWebP ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(Color.Transparent)
            else ->
                modifier
                    .size(size)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                primary.copy(alpha = 0.22f),
                                secondary.copy(alpha = 0.14f),
                            ),
                        ),
                    )
        }

    Box(
        modifier = badgeModifier,
        contentAlignment = Alignment.Center,
    ) {
        when {
            customFile != null ->
                AsyncImage(
                    model = customFile,
                    contentDescription = spec.badgeLabel,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            !assetFailed ->
                AsyncImage(
                    model = resolveBundledIconAssetUri(iconPack, spec.canonicalSlug),
                    contentDescription = spec.badgeLabel,
                    contentScale = ContentScale.Crop,
                    onError = { assetFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            else ->
                Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    drawSystemGlyph(spec, iconPack, primary, secondary, onSurface)
                }
        }
    }
}

@Composable
fun SystemMiniBadge(
    slug: String,
    isInstalled: Boolean,
    modifier: Modifier = Modifier,
    iconPack: SystemIconPack = LocalSystemIconPack.current,
) {
    val spec = SystemIconCatalog.resolveSpec(slug)
    val style = resolveSystemMiniBadgeStyle(slug, isInstalled)
    val miniPack = if (iconPack == SystemIconPack.BLUEPRINT) SystemIconPack.BLUEPRINT else SystemIconPack.SILHOUETTE
    Box(
        modifier =
            modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(style.containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .alpha(style.alpha),
        ) {
            drawSystemGlyph(spec, miniPack, style.primaryColor, style.secondaryColor, style.primaryColor)
        }
    }
}

private fun DrawScope.drawSystemGlyph(
    spec: SystemIconSpec,
    iconPack: SystemIconPack,
    primary: Color,
    secondary: Color,
    onSurface: Color,
) {
    when (spec.family) {
        SystemFamily.NINTENDO -> drawNintendoControllerGlyph(spec.glyph, iconPack, primary, secondary, onSurface)
        SystemFamily.SONY, SystemFamily.MICROSOFT ->
            drawSonyMicrosoftControllerGlyph(spec.glyph, iconPack, primary, secondary, onSurface)
        else -> drawSegaRetroControllerGlyph(spec.glyph, iconPack, primary, secondary, onSurface)
    }
}
