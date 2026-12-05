package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDisplayAspectMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VitureBeastProtocolMapperTest {
    @Test
    fun `display size percent maps to Beast presets`() {
        assertEquals(VitureBeastProtocolMapper.DISPLAY_SIZE_SMALL, VitureBeastProtocolMapper.percentToDisplaySizePreset(75))
        assertEquals(VitureBeastProtocolMapper.DISPLAY_SIZE_MEDIUM, VitureBeastProtocolMapper.percentToDisplaySizePreset(85))
        assertEquals(VitureBeastProtocolMapper.DISPLAY_SIZE_LARGE, VitureBeastProtocolMapper.percentToDisplaySizePreset(100))
        assertEquals(VitureBeastProtocolMapper.DISPLAY_SIZE_EXTRA, VitureBeastProtocolMapper.percentToDisplaySizePreset(110))
        assertEquals(VitureBeastProtocolMapper.DISPLAY_SIZE_ULTRA, VitureBeastProtocolMapper.percentToDisplaySizePreset(120))
    }

    @Test
    fun `distance level clamps to 1 through 10`() {
        assertEquals(1, VitureBeastProtocolMapper.clampDisplayDistance(0))
        assertEquals(1, VitureBeastProtocolMapper.clampDisplayDistance(1))
        assertEquals(10, VitureBeastProtocolMapper.clampDisplayDistance(10))
        assertEquals(10, VitureBeastProtocolMapper.clampDisplayDistance(11))
    }

    @Test
    fun `dimming level maps to 0_0 through 1_0 film voltage across 0 through 8`() {
        assertEquals(0.0f, VitureBeastProtocolMapper.dimmingToFilmVoltage(0))
        assertEquals(0.5f, VitureBeastProtocolMapper.dimmingToFilmVoltage(4))
        assertEquals(1.0f, VitureBeastProtocolMapper.dimmingToFilmVoltage(8))
        assertEquals(1.0f, VitureBeastProtocolMapper.dimmingToFilmVoltage(9))
    }

    @Test
    fun `beast stays in native operating mode across 0DoF, Anchor, Follow, and UltraWide`() {
        assertTrue(VitureBeastProtocolMapper.isNativeOperatingMode(Xr3DofMode.ZERO_DOF, XrDisplayAspectMode.STANDARD))
        assertTrue(VitureBeastProtocolMapper.isNativeOperatingMode(Xr3DofMode.ANCHOR, XrDisplayAspectMode.STANDARD))
        assertTrue(VitureBeastProtocolMapper.isNativeOperatingMode(Xr3DofMode.SMOOTH_FOLLOW, XrDisplayAspectMode.STANDARD))
        assertTrue(VitureBeastProtocolMapper.isNativeOperatingMode(Xr3DofMode.ZERO_DOF, XrDisplayAspectMode.ULTRAWIDE_32_9))
    }

    @Test
    fun `native display mode prioritizes 3D SBS then UltraWide then 1200p`() {
        assertEquals(
            VitureBeastProtocolMapper.NATIVE_3D_SBS_1080P_60HZ,
            VitureBeastProtocolMapper.resolveNativeDisplayMode(true, XrDisplayAspectMode.ULTRAWIDE_32_9, Xr3DofMode.ULTRAWIDE),
        )
        assertEquals(
            VitureBeastProtocolMapper.NATIVE_ULTRAWIDE_1080P_60HZ,
            VitureBeastProtocolMapper.resolveNativeDisplayMode(false, XrDisplayAspectMode.ULTRAWIDE_32_9, Xr3DofMode.ANCHOR),
        )
        assertEquals(
            VitureBeastProtocolMapper.NATIVE_2D_1200P_60HZ,
            VitureBeastProtocolMapper.resolveNativeDisplayMode(false, XrDisplayAspectMode.STANDARD, Xr3DofMode.ANCHOR),
        )
    }
}
