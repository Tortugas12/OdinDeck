package dev.odindeck.launcher.ui.settings

import dev.odindeck.launcher.data.emulator.ResolvedEmulator

enum class EmulatorConsoleCategory(
    val title: String,
    val order: Int,
) {
    SWITCH("Nintendo Switch", 0),
    DUAL_SCREEN_NINTENDO("Nintendo DS & 3DS", 1),
    NINTENDO_HOME("Nintendo Home Consoles", 2),
    PLAYSTATION("PlayStation", 3),
    SEGA("Sega", 4),
    XBOX("Xbox", 5),
    PC("PC & Windows", 6),
    MULTI_SYSTEM("Multi-System", 7),
}

data class EmulatorConsoleGroup(
    val category: EmulatorConsoleCategory,
    val emulators: List<ResolvedEmulator>,
) {
    val installedCount: Int get() = emulators.count { it.isInstalled }
}

private val SWITCH_SLUGS = setOf("switch", "nsw")
private val DUAL_SCREEN_SLUGS = setOf("nds", "ds", "3ds", "n3ds")
private val NINTENDO_HOME_SLUGS = setOf("wiiu", "wii", "gc", "ngc", "gamecube", "n64")
private val PLAYSTATION_SLUGS = setOf("ps1", "psx", "ps", "ps2", "ps3", "psp", "psvita", "vita")
private val SEGA_SLUGS = setOf("dc", "dreamcast", "naomi", "atomiswave", "saturn")
private val XBOX_SLUGS = setOf("xbox", "ogxbox", "xbox360", "x360")
private val PC_SLUGS = setOf("pc", "steam", "windows")

fun classifyEmulatorCategory(emulator: ResolvedEmulator): EmulatorConsoleCategory {
    if (emulator.spec.id.equals("retroarch", ignoreCase = true) || emulator.spec.platformSlugs.size > 6) {
        return EmulatorConsoleCategory.MULTI_SYSTEM
    }
    val slugs = emulator.spec.platformSlugs.mapTo(mutableSetOf()) { it.lowercase() }
    return when {
        slugs.any { it in SWITCH_SLUGS } -> EmulatorConsoleCategory.SWITCH
        slugs.any { it in DUAL_SCREEN_SLUGS } -> EmulatorConsoleCategory.DUAL_SCREEN_NINTENDO
        slugs.any { it in NINTENDO_HOME_SLUGS } -> EmulatorConsoleCategory.NINTENDO_HOME
        slugs.any { it in PLAYSTATION_SLUGS } -> EmulatorConsoleCategory.PLAYSTATION
        slugs.any { it in SEGA_SLUGS } -> EmulatorConsoleCategory.SEGA
        slugs.any { it in XBOX_SLUGS } -> EmulatorConsoleCategory.XBOX
        slugs.any { it in PC_SLUGS } -> EmulatorConsoleCategory.PC
        else -> EmulatorConsoleCategory.MULTI_SYSTEM
    }
}

fun groupEmulatorsByConsole(emulators: List<ResolvedEmulator>): List<EmulatorConsoleGroup> =
    emulators
        .groupBy { classifyEmulatorCategory(it) }
        .entries
        .filter { it.value.isNotEmpty() }
        .sortedBy { it.key.order }
        .map { (category, list) -> EmulatorConsoleGroup(category = category, emulators = list) }
