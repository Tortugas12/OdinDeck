package dev.odindeck.launcher.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlatformCanonicalizerTest {
    @Test
    fun `normalizes all alias variants including prefixes and separators`() {
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("gc"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("ngc"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("GameCube"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("local_ngc"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("canonical_gc"))
        assertEquals("ngc", PlatformCanonicalizer.canonicalSlug("Nintendo_GameCube"))

        assertEquals("nds", PlatformCanonicalizer.canonicalSlug("ds"))
        assertEquals("nds", PlatformCanonicalizer.canonicalSlug("nds"))
        assertEquals("3ds", PlatformCanonicalizer.canonicalSlug("n3ds"))
        assertEquals("psx", PlatformCanonicalizer.canonicalSlug("ps1"))
        assertEquals("psx", PlatformCanonicalizer.canonicalSlug("PlayStation"))
        assertEquals("psvita", PlatformCanonicalizer.canonicalSlug("vita"))
        assertEquals("genesis", PlatformCanonicalizer.canonicalSlug("Mega_Drive"))
        assertEquals("genesis", PlatformCanonicalizer.canonicalSlug("md"))
        assertEquals("dreamcast", PlatformCanonicalizer.canonicalSlug("DC"))
        assertEquals("xbox", PlatformCanonicalizer.canonicalSlug("ogxbox"))
        assertEquals("xbox360", PlatformCanonicalizer.canonicalSlug("x360"))
        assertEquals("switch", PlatformCanonicalizer.canonicalSlug("nsw"))
        assertEquals("snes", PlatformCanonicalizer.canonicalSlug("sfc"))
        assertEquals("nes", PlatformCanonicalizer.canonicalSlug("famicom"))
        assertEquals("pc_streaming", PlatformCanonicalizer.canonicalSlug("pc_artemis"))
        assertEquals("pc", PlatformCanonicalizer.canonicalSlug("local_pc"))
        assertEquals("Local PC" to "PC", PlatformCanonicalizer.displayNameAndAbbreviation("pc"))
        assertEquals("PC Streaming" to "STR", PlatformCanonicalizer.displayNameAndAbbreviation("pc_streaming"))
    }

    @Test
    fun `merges duplicate ngc and gc platforms across RomM and Local into one unified system`() {
        val platforms = sampleGameCubePlatforms()
        val games = sampleGameCubeGames()

        val merged = PlatformCanonicalizer.mergePlatforms(platforms, games)
        assertEquals(2, merged.size)
        assertEquals(SourceType.PLAYNITE_PC, merged[0].sourceType)

        val gc = merged[1]
        assertEquals("canonical_ngc", gc.id)
        assertEquals("ngc", gc.slug)
        assertEquals("Nintendo GameCube", gc.name)
        assertEquals("GC", gc.abbreviation)
        assertEquals(3, gc.romCount)
        assertEquals(2, gc.installedCount)
        assertEquals(6_000L, gc.totalSizeBytes)
        assertEquals("/data/user/0/icons/ngc.png", gc.customIconPath)
        assertEquals(16, gc.raPlatformId)

        val mergedGames = PlatformCanonicalizer.mergeGamesForCanonicalPlatform("gc", games)
        assertEquals(3, mergedGames.size)
        val metroid = mergedGames.first { it.title == "Metroid Prime" }
        assertTrue(metroid.isInstalled)
        assertEquals("content://roms/ngc/metroid_prime.rvz", metroid.localPath)
        assertEquals("https://romm.local/covers/mp.png", metroid.coverUrl)
        assertEquals(9001, metroid.raGameId)
        assertEquals(7200L, metroid.playtimeSeconds)
    }

    private fun sampleGameCubePlatforms(): List<PlatformItem> =
        listOf(
            PlatformItem(
                id = "romm_10",
                slug = "ngc",
                fsSlug = "ngc",
                name = "GameCube",
                abbreviation = "NGC",
                sourceType = SourceType.ROMM,
                romCount = 2,
                installedCount = 0,
                totalSizeBytes = 2_000L,
                raPlatformId = 16,
            ),
            PlatformItem(
                id = "romm_11",
                slug = "gc",
                fsSlug = "gc",
                name = "Nintendo GameCube",
                abbreviation = "GC",
                sourceType = SourceType.ROMM,
                romCount = 1,
                installedCount = 0,
                totalSizeBytes = 1_000L,
                customIconPath = "/data/user/0/icons/ngc.png",
            ),
            PlatformItem(
                id = "local_ngc",
                slug = "local_ngc",
                fsSlug = "ngc",
                name = "Nintendo GameCube",
                abbreviation = "GC",
                sourceType = SourceType.LOCAL,
                romCount = 2,
                installedCount = 2,
                totalSizeBytes = 3_000L,
            ),
            PlatformItem(
                id = "pc_artemis",
                slug = "pc_artemis",
                fsSlug = "pc",
                name = "PC Streaming",
                abbreviation = "PC",
                sourceType = SourceType.PLAYNITE_PC,
                romCount = 5,
                installedCount = 5,
                totalSizeBytes = 0L,
                isPcHostOnline = true,
            ),
        )

    private fun sampleGameCubeGames(): List<GameItem> =
        listOf(
            GameItem(
                id = "romm_101",
                remoteId = "101",
                platformId = "romm_10",
                platformSlug = "ngc",
                sourceType = SourceType.ROMM,
                title = "Metroid Prime",
                sortTitle = "Metroid Prime",
                isInstalled = false,
                coverUrl = "https://romm.local/covers/mp.png",
                raGameId = 9001,
                playtimeSeconds = 7200L,
            ),
            GameItem(
                id = "local_ngc_metroidprime",
                remoteId = "local_ngc_metroidprime",
                platformId = "local_ngc",
                platformSlug = "ngc",
                sourceType = SourceType.LOCAL,
                title = "Metroid Prime",
                sortTitle = "Metroid Prime",
                isInstalled = true,
                localPath = "content://roms/ngc/metroid_prime.rvz",
            ),
            GameItem(
                id = "romm_102",
                remoteId = "102",
                platformId = "romm_11",
                platformSlug = "gc",
                sourceType = SourceType.ROMM,
                title = "Super Smash Bros. Melee",
                sortTitle = "Super Smash Bros. Melee",
                isInstalled = false,
            ),
            GameItem(
                id = "local_ngc_windwaker",
                remoteId = "local_ngc_windwaker",
                platformId = "local_ngc",
                platformSlug = "gc",
                sourceType = SourceType.LOCAL,
                title = "The Legend of Zelda: The Wind Waker",
                sortTitle = "The Legend of Zelda: The Wind Waker",
                isInstalled = true,
                localPath = "content://roms/gc/wind_waker.rvz",
            ),
        )

    @Test
    fun `resolves canonical slug from canonical and legacy platform IDs`() {
        val rawPlatforms =
            listOf(
                PlatformItem(
                    id = "romm_42",
                    slug = "gc",
                    fsSlug = "gc",
                    name = "GameCube",
                    abbreviation = "GC",
                    sourceType = SourceType.ROMM,
                    romCount = 1,
                    installedCount = 0,
                    totalSizeBytes = 0L,
                ),
            )
        assertEquals("ngc", PlatformCanonicalizer.resolveCanonicalSlugForPlatformId("canonical_ngc", rawPlatforms))
        assertEquals("ngc", PlatformCanonicalizer.resolveCanonicalSlugForPlatformId("romm_42", rawPlatforms))
        assertEquals("ngc", PlatformCanonicalizer.resolveCanonicalSlugForPlatformId("local_gc", rawPlatforms))
    }

    @Test
    fun `normalizes PLAYNITE_PC platform name to PC Streaming and counts visible PC games accurately`() {
        val pcPlatform =
            PlatformItem(
                id = "pc_artemis",
                slug = "pc_artemis",
                fsSlug = "pc_artemis",
                name = "PC / Artemis",
                abbreviation = "PC",
                sourceType = SourceType.PLAYNITE_PC,
                romCount = 1,
                installedCount = 0,
                totalSizeBytes = 0L,
                isPcHostOnline = true,
            )
        val games =
            listOf(
                GameItem(
                    id = "pc_1",
                    remoteId = "1",
                    platformId = "pc_artemis",
                    platformSlug = "pc_artemis",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hades II",
                    sortTitle = "Hades II",
                    isInstalled = true,
                ),
                GameItem(
                    id = "pc_2",
                    remoteId = "2",
                    platformId = "pc_artemis",
                    platformSlug = "pc_artemis",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Elden Ring",
                    sortTitle = "Elden Ring",
                    isInstalled = false,
                ),
                GameItem(
                    id = "pc_3",
                    remoteId = "3",
                    platformId = "pc_artemis",
                    platformSlug = "pc_artemis",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hidden PC Game",
                    sortTitle = "Hidden PC Game",
                    isInstalled = true,
                    isHidden = true,
                ),
            )
        val merged = PlatformCanonicalizer.mergePlatforms(listOf(pcPlatform), games)
        assertEquals(1, merged.size)
        val streaming = merged.first()
        assertEquals("PC Streaming", streaming.name)
        assertEquals("STR", streaming.abbreviation)
        assertEquals(2, streaming.romCount)
        assertEquals(1, streaming.installedCount)
    }
}
