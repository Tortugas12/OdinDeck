package dev.odindeck.launcher.data.romm

import android.net.Uri
import android.provider.DocumentsContract
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Storage that was removed, or access that was revoked, must not look like an empty folder. */
class LocalScanDataSafetyTest {
    private val table = mutableMapOf<String, GameEntity>()
    private val platforms = mockk<PlatformDao>(relaxed = true)
    private val saf = mockk<SafDirectoryHelper>()

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        listOf("Kept" to "gba", "Other" to "ps2").forEach { (title, slug) ->
            val id = "local_${slug}_${title.lowercase()}"
            table[id] =
                GameEntity(
                    id = id,
                    remoteId = id,
                    platformId = "local_$slug",
                    platformSlug = slug,
                    sourceType = "LOCAL",
                    title = title,
                    sortTitle = title,
                    playtimeSeconds = 60L,
                    developer = "Studio",
                    summary = "Scraped text",
                )
        }
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    private fun dir(name: String) = SafEntry(name, "content://$name", name, DocumentsContract.Document.MIME_TYPE_DIR, 0L, 0L)

    private fun file(name: String) = SafEntry(name, "content://$name", name, "application/octet-stream", 1L, 0L)

    private fun scanner(): LocalRomScanner {
        val themes = mockk<ThemePackRepository>()
        every { themes.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = "content://tree/roms"))
        val registry = mockk<EmulatorRegistryRepository>()
        every { registry.getAllSpecs() } returns emptyList()
        val games = mockk<GameDao>(relaxed = true)
        coEvery { games.getBySourceType("ROMM") } returns emptyList()
        coEvery { games.getBySourceType("LOCAL") } answers { table.values.toList() }
        coEvery { games.upsertAll(any()) } answers { firstArg<List<GameEntity>>().forEach { table[it.id] = it } }
        coEvery { games.deleteByIds(any()) } answers { firstArg<List<String>>().forEach { table.remove(it) } }
        coEvery { games.saveListing(any(), any(), any(), any()) } coAnswers { callOriginal() }
        coEvery { platforms.getAll() } returns emptyList()
        return LocalRomScanner(saf, registry, themes, platforms, games)
    }

    @Test
    fun `an unreadable ROM folder fails the scan and deletes nothing`() =
        runTest {
            every { saf.readChildren(any(), any()) } returns null
            assertTrue(scanner().scanBaseRomFolder().isFailure)
            assertEquals(2, table.size)
            coVerify(exactly = 0) { platforms.deleteBySourceType(any()) }
            coVerify(exactly = 0) { platforms.pruneMissingBySource(any(), any()) }
        }

    @Test
    fun `an unreadable subfolder adds what was found and deletes nothing`() =
        runTest {
            every { saf.readChildren(any(), null) } returns listOf(dir("gba"), dir("ps2"))
            every { saf.readChildren(any(), "gba") } returns listOf(file("New.gba"))
            every { saf.readChildren(any(), "ps2") } returns null
            assertTrue(scanner().scanBaseRomFolder().isSuccess)
            assertEquals(setOf("local_gba_kept", "local_ps2_other", "local_gba_new"), table.keys)
        }

    @Test
    fun `a readable folder still drops games whose files are gone and keeps details of the rest`() =
        runTest {
            every { saf.readChildren(any(), null) } returns listOf(dir("gba"))
            every { saf.readChildren(any(), "gba") } returns listOf(file("Kept.gba"))
            assertTrue(scanner().scanBaseRomFolder().isSuccess)
            assertEquals(setOf("local_gba_kept"), table.keys)
            val kept = table.getValue("local_gba_kept")
            assertEquals(listOf("Studio", "Scraped text", 60L), listOf(kept.developer, kept.summary, kept.playtimeSeconds))
        }
}
