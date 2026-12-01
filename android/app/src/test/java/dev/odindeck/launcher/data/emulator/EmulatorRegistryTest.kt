package dev.odindeck.launcher.data.emulator

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EmulatorRegistryTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @Test
    fun `bundled emulators json parses all 17 verified emulators`() {
        val assetFile = File("src/main/assets/emulators.json")
        assertTrue(assetFile.exists(), "Expected emulators.json at ${assetFile.absolutePath}")

        val specs = EmulatorRegistryRepository.parseSpecs(assetFile.readText(), json)
        assertTrue(specs.size >= 17, "Expected at least 17 emulators, got ${specs.size}")

        val ids = specs.map { it.id }.toSet()
        val required =
            setOf(
                "dolphin",
                "melonds",
                "retroarch",
                "azahar",
                "duckstation",
                "ppsspp",
                "armsx2",
                "armsx3",
                "xendroid",
                "xendroid_plus",
                "nethersx2",
                "eden",
                "sudachi",
                "flycast",
                "m64plus_fz",
                "vita3k",
                "cemu",
            )
        assertTrue(ids.containsAll(required), "Missing emulators: ${required - ids}")

        val dolphin = specs.first { it.id == "dolphin" }
        assertEquals("AutoStartFile", dolphin.extraKey)
        assertEquals(RomArgType.EXTRA_URI, dolphin.romArgType)

        val armsx3 = specs.first { it.id == "armsx3" }
        assertEquals("title_id", armsx3.extraKey)
        assertEquals(RomArgType.TITLE_ID, armsx3.romArgType)

        val xendroid = specs.first { it.id == "xendroid" }
        assertEquals(RomArgType.APP_ONLY, xendroid.romArgType)
    }
}
