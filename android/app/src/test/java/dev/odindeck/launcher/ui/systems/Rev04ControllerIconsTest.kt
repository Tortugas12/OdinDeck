package dev.odindeck.launcher.ui.systems

import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class Rev04ControllerIconsTest {
    @Test
    fun `every one of the 29 canonical systems has a strictly unique controller or hardware glyph`() {
        val specs = SystemIconCatalog.allCanonicalSpecs
        assertEquals(29, specs.size)
        assertEquals(PlatformCanonicalizer.CANONICAL_SLUGS, specs.map { it.canonicalSlug }.toSet())

        val uniqueGlyphs = specs.map { it.glyph }.toSet()
        assertEquals(29, uniqueGlyphs.size, "Zero shared glyphs allowed across canonical systems")
        assertNotEquals(SystemIconGlyph.GENERIC_CONTROLLER, specs.first().glyph)
        specs.forEach { spec ->
            assertNotEquals(SystemIconGlyph.GENERIC_CONTROLLER, spec.glyph, "Canonical '${spec.canonicalSlug}' must not use fallback")
        }
    }

    @Test
    fun `previously merged console pairs and PC platforms now resolve to distinct glyphs`() {
        assertNotEquals(SystemIconCatalog.resolveSpec("nds").glyph, SystemIconCatalog.resolveSpec("3ds").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("gb").glyph, SystemIconCatalog.resolveSpec("gbc").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("gbc").glyph, SystemIconCatalog.resolveSpec("gba").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("nes").glyph, SystemIconCatalog.resolveSpec("snes").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("psx").glyph, SystemIconCatalog.resolveSpec("ps2").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("ps2").glyph, SystemIconCatalog.resolveSpec("ps3").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("psp").glyph, SystemIconCatalog.resolveSpec("psvita").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("xbox").glyph, SystemIconCatalog.resolveSpec("xbox360").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("saturn").glyph, SystemIconCatalog.resolveSpec("dreamcast").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("genesis").glyph, SystemIconCatalog.resolveSpec("sms").glyph)
        assertNotEquals(SystemIconCatalog.resolveSpec("arcade").glyph, SystemIconCatalog.resolveSpec("atari2600").glyph)
        assertNotEquals(SystemIconGlyph.LOCAL_PC, SystemIconGlyph.PC_STREAMING)
        assertEquals(SystemIconGlyph.LOCAL_PC, SystemIconCatalog.resolveSpec("pc").glyph)
        assertEquals(SystemIconGlyph.PC_STREAMING, SystemIconCatalog.resolveSpec("pc_artemis").glyph)
        assertEquals(SystemIconGlyph.N64_TRIDENT, SystemIconCatalog.resolveSpec("n64").glyph)
    }

    @Test
    fun `resolves every platform alias cleanly to its canonical controller or hardware icon`() {
        assertEquals(SystemIconGlyph.GAMECUBE_PAD, SystemIconCatalog.resolveSpec("gc").glyph)
        assertEquals(SystemIconGlyph.GAMECUBE_PAD, SystemIconCatalog.resolveSpec("ngc").glyph)
        assertEquals(SystemIconGlyph.GAMECUBE_PAD, SystemIconCatalog.resolveSpec("local_gamecube").glyph)
        assertEquals(SystemIconGlyph.NDS_CLAMSHELL, SystemIconCatalog.resolveSpec("ds").glyph)
        assertEquals(SystemIconGlyph.N3DS_CLAMSHELL, SystemIconCatalog.resolveSpec("n3ds").glyph)
        assertEquals(SystemIconGlyph.PS1_PAD, SystemIconCatalog.resolveSpec("ps1").glyph)
        assertEquals(SystemIconGlyph.VITA_HANDHELD, SystemIconCatalog.resolveSpec("vita").glyph)
        assertEquals(SystemIconGlyph.GENESIS_PAD, SystemIconCatalog.resolveSpec("md").glyph)
        assertEquals(SystemIconGlyph.DREAMCAST_PAD, SystemIconCatalog.resolveSpec("dc").glyph)
        assertEquals(SystemIconGlyph.XBOX360_PAD, SystemIconCatalog.resolveSpec("x360").glyph)
        assertEquals(SystemIconGlyph.PCE_PAD, SystemIconCatalog.resolveSpec("tg16").glyph)
        assertEquals(SystemIconGlyph.PC_STREAMING, SystemIconCatalog.resolveSpec("pc_streaming").glyph)
    }
}
