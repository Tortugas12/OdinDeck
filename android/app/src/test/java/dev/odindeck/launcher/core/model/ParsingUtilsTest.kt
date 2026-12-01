package dev.odindeck.launcher.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParsingUtilsTest {
    @Serializable
    private data class LargeRomPayload(
        val id: Long,
        val name: String,
        @SerialName("fs_size_bytes") val fsSizeBytes: Long,
    )

    @Test
    fun `parses multi-disc filenames with varied delimiters`() {
        val ff7 = ParsingUtils.parseMultiDiscName("Final Fantasy VII (USA) (Disc 1).chd")
        assertTrue(ff7.isMultiDisc)
        assertEquals(1, ff7.discNumber)
        assertEquals("Final Fantasy VII (USA)", ff7.baseTitle)

        val mgs = ParsingUtils.parseMultiDiscName("Metal_Gear_Solid_CD2.bin")
        assertTrue(mgs.isMultiDisc)
        assertEquals(2, mgs.discNumber)

        val single = ParsingUtils.parseMultiDiscName("Chrono Trigger (USA).sfc")
        assertFalse(single.isMultiDisc)
        assertNull(single.discNumber)
        assertEquals("Chrono Trigger (USA)", single.baseTitle)
    }

    @Test
    fun `normalizes Playnite controller support features accurately`() {
        assertEquals(
            ControllerSupport.FULL,
            ParsingUtils.normalizeControllerSupport(listOf("Single Player", "Full Controller Support")),
        )
        assertEquals(
            ControllerSupport.FULL,
            ParsingUtils.normalizeControllerSupport(listOf("Controller Support")),
        )
        assertEquals(
            ControllerSupport.PARTIAL,
            ParsingUtils.normalizeControllerSupport(listOf("Cloud Saves", "Partial Controller Support")),
        )
        assertEquals(
            ControllerSupport.UNKNOWN,
            ParsingUtils.normalizeControllerSupport(listOf("Single Player", "VR")),
        )
    }

    @Test
    fun `sanitizes Libretro thumbnail filenames`() {
        val raw = "The Legend of Zelda: A Link to the Past / Four Swords & More?"
        val sanitized = ParsingUtils.sanitizeLibretroTitle(raw)
        assertEquals("The Legend of Zelda_ A Link to the Past _ Four Swords _ More_", sanitized)
    }

    @Test
    fun `deserializes greater than 2 GiB Long file sizes and ignores unknown JSON fields`() {
        val json =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
            }
        val payload =
            """
            {
                "id": 9901,
                "name": "Gran Turismo 4",
                "fs_size_bytes": 5497558138,
                "brand_new_romm_v6_field": {"nested": true}
            }
            """.trimIndent()
        val parsed = json.decodeFromString<LargeRomPayload>(payload)
        assertEquals(5_497_558_138L, parsed.fsSizeBytes)
        assertTrue(parsed.fsSizeBytes > Int.MAX_VALUE.toLong())
    }

    @Test
    fun `filters and sorts games by name install status recent and controller support`() {
        val games =
            listOf(
                GameItem(
                    id = "1",
                    remoteId = "1",
                    platformId = "pc",
                    platformSlug = "pc",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hades II",
                    sortTitle = "Hades II",
                    isInstalled = true,
                    lastPlayedAt = 200L,
                    controllerSupport = ControllerSupport.FULL,
                ),
                GameItem(
                    id = "2",
                    remoteId = "2",
                    platformId = "pc",
                    platformSlug = "pc",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Factorio",
                    sortTitle = "Factorio",
                    isInstalled = true,
                    lastPlayedAt = 300L,
                    controllerSupport = ControllerSupport.PARTIAL,
                ),
                GameItem(
                    id = "3",
                    remoteId = "3",
                    platformId = "pc",
                    platformSlug = "pc",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hollow Knight",
                    sortTitle = "Hollow Knight",
                    isInstalled = false,
                    lastPlayedAt = 100L,
                    controllerSupport = ControllerSupport.FULL,
                ),
            )

        val installedFull =
            ParsingUtils.applyFilterAndSort(
                games,
                FilterState(
                    query = "h",
                    installFilter = InstallFilter.INSTALLED,
                    controllerFilter = ControllerFilter.FULL_ONLY,
                    sortMode = SortMode.RECENT,
                ),
            )
        assertEquals(listOf("1"), installedFull.map { it.id })

        val partialOrFullRecent =
            ParsingUtils.applyFilterAndSort(
                games,
                FilterState(
                    installFilter = InstallFilter.ALL,
                    controllerFilter = ControllerFilter.PARTIAL_OR_FULL,
                    sortMode = SortMode.RECENT,
                ),
            )
        assertEquals(listOf("2", "1", "3"), partialOrFullRecent.map { it.id })
    }
}
