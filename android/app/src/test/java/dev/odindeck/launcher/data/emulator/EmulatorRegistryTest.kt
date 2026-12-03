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

    @Test
    fun `resolvePosixPathFromSafUri converts primary tree document uri`() {
        val safUri =
            "content://com.android.externalstorage.documents/tree/primary%3AROMs%2FSNES/document/primary%3AROMs%2FSNES%2FSuperMetroid.sfc"
        assertEquals(
            "/storage/emulated/0/ROMs/SNES/SuperMetroid.sfc",
            EmulatorIntentBuilder.resolvePosixPathFromSafUri(safUri),
        )
    }

    @Test
    fun `resolvePosixPathFromSafUri converts external sd volume and url encoded spaces`() {
        val safUri =
            "content://com.android.externalstorage.documents/document/9C33-6BBD%3AROMs%2FN64%2FSuper%20Mario%2064.z64"
        assertEquals(
            "/storage/9C33-6BBD/ROMs/N64/Super Mario 64.z64",
            EmulatorIntentBuilder.resolvePosixPathFromSafUri(safUri),
        )
    }

    @Test
    fun `resolvePosixPathFromSafUri preserves existing posix paths`() {
        val posix = "/storage/emulated/0/ROMs/GBA/Minish Cap.gba"
        assertEquals(posix, EmulatorIntentBuilder.resolvePosixPathFromSafUri(posix))
    }
}
