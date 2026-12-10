package dev.odindeck.launcher

import android.content.Context
import android.content.pm.PackageManager
import dev.odindeck.launcher.core.display.DualScreenAutoYieldPolicy
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.GpuDriverDefaults
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Rev42EmulatorAndDriverCoreTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @Test
    fun `emulators json parses all 33 specs including rev_42 additions`() {
        val assetFile =
            File("src/main/assets/emulators.json").takeIf { it.exists() }
                ?: File("android/app/src/main/assets/emulators.json")
        assertTrue(assetFile.exists(), "Expected emulators.json at ${assetFile.absolutePath}")

        val specs = EmulatorRegistryRepository.parseSpecs(assetFile.readText(), json)
        assertEquals(33, specs.size)

        val ids = specs.map { it.id }.toSet()
        val rev42Ids =
            setOf(
                "watermelonds",
                "seedlessds",
                "drastic",
                "azaharplus",
                "citra",
                "citron",
                "kenjinx",
                "yuzu",
                "aps3e",
                "rpcsx",
                "winlator",
                "gamehub",
            )
        assertTrue(ids.containsAll(rev42Ids), "Missing rev_42 emulators: ${rev42Ids - ids}")
    }

    @Test
    fun `dual screen auto yield policy yields for WatermelonDS, SeedlessDS, AzaharPlus, and Citra MMJ`() {
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "me.magnum.melondualds"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "me.magnum.melondualds.nightly"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "com.seedlessds.app"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "org.azahar_emu.azaharplus"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "io.github.azaharplus.azaharplus"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield(null, "org.citra.emu"))
    }

    @Test
    fun `validateDriverZip accepts meta json or so and rejects invalid or zip slip archives`(
        @TempDir tempDir: File,
    ) {
        val validMeta = createZip(File(tempDir, "valid_meta.zip"), mapOf("meta.json" to "{}"))
        val validSo = createZip(File(tempDir, "valid_so.zip"), mapOf("lib/vulkan.adreno.so" to "elf"))
        val invalidHtml = File(tempDir, "html_error.zip").apply { writeText("<html>404</html>") }
        val noDriverFiles = createZip(File(tempDir, "readme_only.zip"), mapOf("README.txt" to "hello"))
        val zipSlip = createZip(File(tempDir, "slip.zip"), mapOf("../meta.json" to "{}"))

        assertTrue(GpuDriverInstaller.validateDriverZip(validMeta))
        assertTrue(GpuDriverInstaller.validateDriverZip(validSo))
        assertFalse(GpuDriverInstaller.validateDriverZip(invalidHtml))
        assertFalse(GpuDriverInstaller.validateDriverZip(noDriverFiles))
        assertFalse(GpuDriverInstaller.validateDriverZip(zipSlip))
    }

    @Test
    fun `buildDriverSlug and resolveTargetDriverDir respect external storage root flag`() {
        assertEquals("turnip_v26_0_0_R1", GpuDriverInstaller.buildDriverSlug("turnip-v26.0.0-R1.zip"))

        val azahar = GpuDriverDefaults.EMULATOR_TARGETS.first { it.id == "azahar" }
        val eden = GpuDriverDefaults.EMULATOR_TARGETS.first { it.id == "eden" }
        assertTrue(azahar.useExternalStorageRoot)
        assertFalse(eden.useExternalStorageRoot)

        assertEquals(
            "/storage/emulated/0/Azahar/gpu_drivers/turnip_v26",
            GpuDriverInstaller.resolveTargetDriverDir("/storage/emulated/0", "org.azahar_emu.azahar", azahar, "turnip_v26"),
        )
        assertEquals(
            "/storage/emulated/0/Android/data/dev.eden.eden_emulator/files/gpu_drivers/turnip_v26",
            GpuDriverInstaller.resolveTargetDriverDir("/storage/emulated/0", "dev.eden.eden_emulator", eden, "turnip_v26"),
        )
    }

    @Test
    fun `downloadToDriversFolder exports valid zip and records saf history even when rooted`(
        @TempDir tempDir: File,
    ) = runTest {
        val context = mockk<Context>(relaxed = true)
        val pm = mockk<PackageManager>(relaxed = true)
        every { context.packageManager } returns pm
        every { pm.getPackageInfo(any<String>(), any<Int>()) } throws PackageManager.NameNotFoundException()
        every { context.getExternalFilesDir("Drivers") } returns File(tempDir, "exported_drivers")
        every { context.filesDir } returns tempDir

        val rootAdapter = mockk<RootLibsuAdapter>()
        every { rootAdapter.isAvailable() } returns true
        val shizukuAdapter = mockk<ShizukuAdapter>()
        every { shizukuAdapter.isAvailable() } returns false

        val prefsState = MutableStateFlow(LauncherPreferences())
        val prefsRepo = mockk<ThemePackRepository>()
        every { prefsRepo.observePreferences() } returns prefsState
        coEvery { prefsRepo.updatePreferences(any()) } coAnswers {
            val transform = firstArg<(LauncherPreferences) -> LauncherPreferences>()
            prefsState.value = transform(prefsState.value)
        }

        val installer = GpuDriverInstaller(context, rootAdapter, shizukuAdapter, prefsRepo, json)
        val zip = createZip(File(tempDir, "turnip_a8xx.zip"), mapOf("meta.json" to "{}", "libvulkan.so" to "bin"))
        val release =
            GpuDriverRelease(
                id = "k11mch1:v26:turnip_a8xx.zip",
                feedId = "k11mch1",
                feedRepo = "K11MCH1/AdrenoToolsDrivers",
                tagName = "v26",
                title = "Turnip v26",
                assetName = "turnip_a8xx.zip",
                downloadUrl = "https://example.test/turnip_a8xx.zip",
                sizeBytes = zip.length(),
                publishedAt = "2026-12-10T00:00:00Z",
            )

        val result = installer.downloadToDriversFolder(release, zip)
        assertTrue(result is DriverInstallResult.DownloadedToFolder)
        val downloaded = result as DriverInstallResult.DownloadedToFolder
        assertEquals("turnip_a8xx.zip", downloaded.safFileName)
        assertTrue(File(tempDir, "exported_drivers/turnip_a8xx.zip").exists())

        val history = installer.getInstallHistory()
        assertEquals(1, history.size)
        assertEquals(GpuDriverInstaller.SAF_TARGET_PACKAGE, history.first().targetEmulatorPackage)
    }

    private fun createZip(
        target: File,
        entries: Map<String, String>,
    ): File {
        ZipOutputStream(target.outputStream()).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
        }
        return target
    }
}
