package dev.odindeck.launcher.data.emulator

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EmulatorFallbackAndTitleIdTest {
    @Test
    fun `extractTitleId detects Vita3K and PS3 title IDs from path or title`() {
        val vitaGame =
            GameItem(
                id = "vita_1",
                remoteId = "1",
                platformId = "vita",
                platformSlug = "vita",
                sourceType = SourceType.LOCAL,
                title = "Persona 4 Golden [PCSE00120]",
                sortTitle = "Persona 4 Golden",
                isInstalled = true,
                localPath = "/storage/emulated/0/ROMs/vita/PCSE00120.zip",
            )
        assertEquals("PCSE00120", GameLaunchCoordinator.extractTitleId(vitaGame))

        val ps3Game =
            GameItem(
                id = "ps3_1",
                remoteId = "2",
                platformId = "ps3",
                platformSlug = "ps3",
                sourceType = SourceType.LOCAL,
                title = "Demon's Souls",
                sortTitle = "Demon's Souls",
                isInstalled = true,
                localPath = "/storage/emulated/0/ROMs/ps3/BLUS30443/PS3_GAME",
            )
        assertEquals("BLUS30443", GameLaunchCoordinator.extractTitleId(ps3Game))

        val snesGame =
            GameItem(
                id = "snes_1",
                remoteId = "3",
                platformId = "snes",
                platformSlug = "snes",
                sourceType = SourceType.LOCAL,
                title = "Super Metroid",
                sortTitle = "Super Metroid",
                isInstalled = true,
                localPath = "/storage/emulated/0/ROMs/snes/Super Metroid.sfc",
            )
        assertNull(GameLaunchCoordinator.extractTitleId(snesGame))
    }

    @Test
    fun `resolveTargetActivity falls back when primary activity cannot resolve`() {
        val resolved =
            EmulatorIntentBuilder.resolveTargetActivityName(
                pkg = "org.example.emu",
                primaryActivity = ".PrimaryActivity",
                fallbackActivities = listOf(".LegacyActivity", "org.example.emu.CompatActivity"),
                canResolve = { fqClass -> fqClass == "org.example.emu.LegacyActivity" },
            )
        assertEquals("org.example.emu.LegacyActivity", resolved)
    }

    @Test
    fun `resolveTargetActivity keeps primary activity when none resolve in mock environment`() {
        val resolved =
            EmulatorIntentBuilder.resolveTargetActivityName(
                pkg = "org.example.emu",
                primaryActivity = ".PrimaryActivity",
                fallbackActivities = listOf(".LegacyActivity"),
                canResolve = { false },
            )
        assertEquals("org.example.emu.PrimaryActivity", resolved)
    }
}
