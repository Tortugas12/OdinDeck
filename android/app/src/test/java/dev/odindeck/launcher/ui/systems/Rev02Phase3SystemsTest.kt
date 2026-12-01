package dev.odindeck.launcher.ui.systems

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class Rev02Phase3SystemsTest {
    @Test
    fun `system icon catalog covers all Nintendo, Sony, Microsoft, Sega, PC, Arcade slugs and fallback`() {
        val requiredSlugs =
            listOf(
                // Nintendo
                "nes",
                "snes",
                "n64",
                "gc",
                "gamecube",
                "wii",
                "wiiu",
                "switch",
                "gb",
                "gbc",
                "gba",
                "nds",
                "3ds",
                // Sony
                "psx",
                "ps1",
                "ps2",
                "ps3",
                "psp",
                "vita",
                // Microsoft
                "xbox",
                "xbox360",
                "x360",
                // Sega
                "genesis",
                "md",
                "sms",
                "gg",
                "saturn",
                "dreamcast",
                // PC & Arcade
                "pc",
                "steam",
                "windows",
                "arcade",
                "fbneo",
                "mame",
                "neogeo",
                "pce",
                "tg16",
                "atari2600",
            )

        requiredSlugs.forEach { slug ->
            val spec = SystemIconCatalog.resolveSpec(slug)
            assertNotEquals(
                SystemFamily.GENERIC,
                spec.family,
                "Expected dedicated themed icon family for slug '$slug'",
            )
            assertNotEquals(
                SystemIconGlyph.GENERIC_CONTROLLER,
                spec.glyph,
                "Expected dedicated glyph for slug '$slug'",
            )
        }

        // Local prefix normalization works cleanly (e.g. local_ps2, local_pc)
        assertEquals(SystemFamily.SONY, SystemIconCatalog.resolveSpec("local_ps2").family)
        assertEquals(SystemIconGlyph.PC_GAMEPAD, SystemIconCatalog.resolveSpec("local_pc").glyph)
        assertEquals(SystemIconGlyph.XBOX360_PAD, SystemIconCatalog.resolveSpec("local_xbox360").glyph)

        // Unknown slug falls back cleanly to default
        val fallback = SystemIconCatalog.resolveSpec("mystery_console_99")
        assertEquals(SystemFamily.GENERIC, fallback.family)
        assertEquals(SystemIconGlyph.GENERIC_CONTROLLER, fallback.glyph)
    }

    @Test
    fun `custom system icon persists to internal system_icons folder and deletes cleanly on reset`() {
        val tempDir = Files.createTempDirectory("odindeck_icons_test").toFile()
        try {
            val payload = byteArrayOf(1, 2, 3, 4, 5, 6)
            val saved =
                SystemIconCatalog.saveCustomIconStream(
                    filesDir = tempDir,
                    slug = "local_ps2",
                    inputStream = ByteArrayInputStream(payload),
                )
            assertTrue(saved.exists())
            assertEquals("ps2.png", saved.name)
            assertEquals("system_icons", saved.parentFile?.name)
            assertEquals(payload.size.toLong(), saved.length())

            // Reset / delete removes the persisted file
            assertTrue(SystemIconCatalog.deleteCustomIconFile(saved.absolutePath))
            assertFalse(saved.exists())
            assertFalse(SystemIconCatalog.deleteCustomIconFile(saved.absolutePath))
            assertFalse(SystemIconCatalog.deleteCustomIconFile(null))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
