package dev.odindeck.launcher.data.apps

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Phase4AppCategoriesTest {
    @Test
    fun `auto-categorizes apps with precedence user override over emulator registry over CATEGORY_GAME over APP`() {
        val emulatorPackages =
            setOf(
                "com.retroarch.aarch64",
                "xyz.aethersx2.android",
                "org.dolphinemu.dolphinemu",
            )
        val overrides =
            mapOf(
                "org.dolphinemu.dolphinemu" to AppCategory.APP,
                "com.example.utility" to AppCategory.GAME,
            )

        assertEquals(
            AppCategory.EMULATOR,
            InstalledAppsRepository.resolveCategory(
                packageName = "xyz.aethersx2.android",
                isAndroidGame = true,
                emulatorPackages = emulatorPackages,
                overrides = overrides,
            ),
        )
        assertEquals(
            AppCategory.APP,
            InstalledAppsRepository.resolveCategory(
                packageName = "org.dolphinemu.dolphinemu",
                isAndroidGame = true,
                emulatorPackages = emulatorPackages,
                overrides = overrides,
            ),
        )
        assertEquals(
            AppCategory.GAME,
            InstalledAppsRepository.resolveCategory(
                packageName = "com.example.utility",
                isAndroidGame = false,
                emulatorPackages = emulatorPackages,
                overrides = overrides,
            ),
        )
        assertEquals(
            AppCategory.GAME,
            InstalledAppsRepository.resolveCategory(
                packageName = "com.miHoYo.GenshinImpact",
                isAndroidGame = true,
                emulatorPackages = emulatorPackages,
                overrides = overrides,
            ),
        )
        assertEquals(
            AppCategory.APP,
            InstalledAppsRepository.resolveCategory(
                packageName = "com.spotify.music",
                isAndroidGame = false,
                emulatorPackages = emulatorPackages,
                overrides = overrides,
            ),
        )
    }

    @Test
    fun `filters Android apps by folder category and hidden state`() {
        val sample =
            listOf(
                InstalledAppItem("com.game.hades", "Hades", null, AppCategory.GAME, isPinned = true),
                InstalledAppItem("com.retroarch.aarch64", "RetroArch", null, AppCategory.EMULATOR),
                InstalledAppItem("com.discord", "Discord", null, AppCategory.APP),
                InstalledAppItem("com.hidden.tool", "Hidden Tool", null, AppCategory.APP, isHidden = true),
            )

        assertEquals(listOf("Hades"), InstalledAppsRepository.filterApps(sample, AppCategory.GAME).map { it.label })
        assertEquals(listOf("RetroArch"), InstalledAppsRepository.filterApps(sample, AppCategory.EMULATOR).map { it.label })
        assertEquals(listOf("Discord"), InstalledAppsRepository.filterApps(sample, AppCategory.APP).map { it.label })
        assertEquals(
            listOf("Discord", "Hidden Tool"),
            InstalledAppsRepository.filterApps(sample, AppCategory.APP, includeHidden = true).map { it.label },
        )
        assertEquals(3, InstalledAppsRepository.filterApps(sample, null).size)
    }
}
