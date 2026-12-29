package dev.odindeck.launcher.data.romm

import dev.odindeck.launcher.core.storage.SafEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LocalMultiDiscScannerTest {
    @Test
    fun `groups flat multi-disc files into a single game with accurate discCount and summed size`() {
        val scanned =
            listOf(
                ScannedLocalFile("psx", "psx", "Final Fantasy VII (USA) (Disc 2).chd", "content://d2", 520_000L),
                ScannedLocalFile("psx", "psx", "Final Fantasy VII (USA) (Disc 1).chd", "content://d1", 500_000L),
                ScannedLocalFile("psx", "psx", "Final Fantasy VII (USA) (Disc 3).chd", "content://d3", 530_000L),
            )

        val plan =
            LocalRomScanner.buildReconciliationPlan(
                scannedFiles = scanned,
                existingRommGames = emptyList(),
                existingLocalGames = emptyMap(),
                now = 1_000L,
            )

        assertEquals(1, plan.localGames.size)
        val ff7 = plan.localGames.single()
        assertEquals(3, ff7.discCount)
        assertEquals("content://d1", ff7.localPath)
        assertEquals(1_550_000L, ff7.fileSizeBytes)
        assertEquals(1, plan.localPlatforms.single().romCount)
    }

    @Test
    fun `prefers m3u playlist over individual discs when present in group`() {
        val scanned =
            listOf(
                ScannedLocalFile("psx", "psx", "Metal Gear Solid (Disc 1).chd", "content://mgs1", 400_000L),
                ScannedLocalFile("psx", "psx", "Metal Gear Solid (Disc 2).chd", "content://mgs2", 420_000L),
                ScannedLocalFile("psx", "psx", "Metal Gear Solid.m3u", "content://mgs_m3u", 64L),
            )

        val plan = LocalRomScanner.buildReconciliationPlan(scanned, emptyList(), emptyMap(), now = 1_000L)
        val mgs = plan.localGames.single()
        assertEquals("content://mgs_m3u", mgs.localPath)
        assertEquals("Metal Gear Solid.m3u", mgs.fileName)
        assertEquals(2, mgs.discCount)
        assertEquals(820_000L, mgs.fileSizeBytes)
    }

    @Test
    fun `pickPreferredSubfolderEntry prioritizes m3u then cue then chd then iso then bin`() {
        val allowed = setOf("m3u", "cue", "chd", "iso", "bin")
        val entries =
            listOf(
                SafEntry("1", "content://bin", "Track 01.bin", "application/octet-stream", 100L, 0L),
                SafEntry("2", "content://iso", "Game.iso", "application/octet-stream", 100L, 0L),
                SafEntry("3", "content://cue", "Game.cue", "text/plain", 10L, 0L),
            )
        assertEquals("Game.cue", LocalRomScanner.pickPreferredSubfolderEntry(entries, allowed)?.name)

        val withM3u = entries + SafEntry("4", "content://m3u", "Game.m3u", "audio/x-mpegurl", 10L, 0L)
        assertEquals("Game.m3u", LocalRomScanner.pickPreferredSubfolderEntry(withM3u, allowed)?.name)
    }
}
