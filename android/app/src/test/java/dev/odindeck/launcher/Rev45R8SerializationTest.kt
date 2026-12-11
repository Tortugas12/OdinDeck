package dev.odindeck.launcher

import dev.odindeck.launcher.data.drivers.GpuFamily
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.EmulatorSpec
import dev.odindeck.launcher.data.emulator.RomArgType
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class Rev45R8SerializationTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `GpuHardwareInfo round-trips every GpuFamily entry`() {
        for (family in GpuFamily.entries) {
            val info =
                GpuHardwareInfo(
                    vendor = "Qualcomm",
                    renderer = "Adreno (TM) 830",
                    glVersion = "OpenGL ES 3.2",
                    vulkanApiVersion = "1.3.279",
                    vulkanDriverName = "Turnip",
                    family = family,
                )
            val encoded = json.encodeToString(GpuHardwareInfo.serializer(), info)
            val decoded = json.decodeFromString(GpuHardwareInfo.serializer(), encoded)
            assertEquals(info, decoded)
        }
    }

    @Test
    fun `EmulatorRegistryRepository parseSpecs decodes explicit ListSerializer`() {
        val specs =
            listOf(
                EmulatorSpec(
                    id = "retroarch",
                    displayName = "RetroArch",
                    platformSlugs = listOf("snes", "nes"),
                    packageNames = listOf("com.retroarch"),
                    romArgType = RomArgType.RETROARCH,
                ),
            )
        val raw = json.encodeToString(ListSerializer(EmulatorSpec.serializer()), specs)
        val decoded = EmulatorRegistryRepository.parseSpecs(raw, json)
        assertEquals(specs, decoded)
    }

    @Test
    fun `explicit MapSerializer round-trips category overrides`() {
        val serializer = MapSerializer(String.serializer(), String.serializer())
        val overrides =
            mapOf(
                "com.example.emu" to "EMULATOR",
                "com.example.game" to "GAME",
            )
        val encoded = json.encodeToString(serializer, overrides)
        val decoded = json.decodeFromString(serializer, encoded)
        assertEquals(overrides, decoded)
    }
}
