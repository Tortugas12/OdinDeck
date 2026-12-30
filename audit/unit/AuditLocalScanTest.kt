package dev.odindeck.launcher.data.romm

import android.net.Uri
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.GameDao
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
import org.junit.jupiter.api.Test

/** Audit probe: SafDirectoryHelper.listChildren returns an empty list when storage is missing or access was revoked. */
class AuditLocalScanTest {
    @Test
    fun `unreadable ROM folder must not delete local games`() =
        runTest {
            mockkStatic(Uri::class)
            every { Uri.parse(any()) } returns mockk(relaxed = true)
            val saf = mockk<SafDirectoryHelper>()
            every { saf.listChildren(any(), any()) } returns emptyList()
            val themes = mockk<ThemePackRepository>()
            every { themes.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = "content://tree/roms"))
            val registry = mockk<EmulatorRegistryRepository>()
            every { registry.getAllSpecs() } returns emptyList()
            val games = mockk<GameDao>(relaxed = true)
            coEvery { games.getBySourceType(any()) } returns emptyList()
            val platforms = mockk<PlatformDao>(relaxed = true)
            coEvery { platforms.getAll() } returns emptyList()
            LocalRomScanner(
                safHelper = saf,
                emulatorRegistry = registry,
                themeRepository = themes,
                platformDao = platforms,
                gameDao = games,
            ).scanBaseRomFolder()
            unmockkStatic(Uri::class)
            coVerify(exactly = 0) { games.deleteBySourceType("LOCAL") }
        }
}
