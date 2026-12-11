package dev.odindeck.launcher

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Environment
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.core.storage.ShizukuFileServiceClient
import dev.odindeck.launcher.core.storage.ShizukuFileUserService
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.EmulatorDriverTarget
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Rev43ShizukuAndDriverFallbackTest {
    @Test
    fun `ShizukuFileUserService handles exists lastModified and deleteRecursively on TempDir`(
        @TempDir tempDir: File,
    ) {
        val service = ShizukuFileUserService()
        val nestedDir = File(tempDir, "emu/driver_v1").apply { mkdirs() }
        val file = File(nestedDir, "meta.json").apply { writeText("""{"name":"turnip"}""") }
        val missingPath = File(tempDir, "does_not_exist").absolutePath

        assertTrue(service.exists(file.absolutePath))
        assertTrue(service.lastModified(file.absolutePath) > 0L)
        assertFalse(service.exists(missingPath))
        assertEquals(0L, service.lastModified(missingPath))

        assertTrue(service.deleteRecursively(missingPath))
        assertTrue(service.deleteRecursively(nestedDir.absolutePath))
        assertFalse(nestedDir.exists())
        assertFalse(service.exists(file.absolutePath))
    }

    @Test
    fun `ShizukuAdapter delegates to fileClient when available and skips calls when unavailable`() {
        val fileClient = mockk<ShizukuFileServiceClient>()
        val path = "/storage/emulated/0/Android/data/org.citron.emu/files/save.bin"
        val payload = byteArrayOf(1, 2, 3, 4)

        every { fileClient.exists(path) } returns true
        every { fileClient.lastModified(path) } returns 42_000L
        every { fileClient.readBytes(path) } returns payload
        every { fileClient.writeBytesAtomically(path, payload) } returns true

        val availableAdapter = spyk(ShizukuAdapter(fileClient))
        every { availableAdapter.isAvailable() } returns true

        assertTrue(availableAdapter.exists(path))
        assertEquals(42_000L, availableAdapter.lastModified(path))
        assertArrayEquals(payload, availableAdapter.readBytes(path))
        assertTrue(availableAdapter.writeBytesAtomically(path, payload))

        verify(exactly = 1) { fileClient.exists(path) }
        verify(exactly = 1) { fileClient.lastModified(path) }
        verify(exactly = 1) { fileClient.readBytes(path) }
        verify(exactly = 1) { fileClient.writeBytesAtomically(path, payload) }

        val unavailableClient = mockk<ShizukuFileServiceClient>()
        val unavailableAdapter = spyk(ShizukuAdapter(unavailableClient))
        every { unavailableAdapter.isAvailable() } returns false

        assertFalse(unavailableAdapter.exists(path))
        assertEquals(0L, unavailableAdapter.lastModified(path))
        assertNull(unavailableAdapter.readBytes(path))
        assertFalse(unavailableAdapter.writeBytesAtomically(path, payload))

        verify(exactly = 0) { unavailableClient.exists(any()) }
        verify(exactly = 0) { unavailableClient.lastModified(any()) }
        verify(exactly = 0) { unavailableClient.readBytes(any()) }
        verify(exactly = 0) { unavailableClient.writeBytesAtomically(any(), any()) }
    }

    @Test
    fun `GpuDriverInstaller falls back to SAF export when Shizuku write fails`(
        @TempDir tempDir: File,
    ) = runTest {
        val zipFile = createValidDriverZip(File(tempDir, "turnip_v25.zip"))
        val context = mockk<Context>(relaxed = true)
        val pm = mockk<PackageManager>(relaxed = true)
        every { context.packageManager } returns pm
        every { context.filesDir } returns File(tempDir, "files").apply { mkdirs() }
        every { context.cacheDir } returns File(tempDir, "cache").apply { mkdirs() }
        every { context.getExternalFilesDir("Drivers") } returns File(tempDir, "Drivers").apply { mkdirs() }
        every { pm.getPackageInfo("org.citron.emu", 0) } returns PackageInfo()

        val rootAdapter = mockk<RootLibsuAdapter>()
        every { rootAdapter.isAvailable() } returns false

        val fileClient = mockk<ShizukuFileServiceClient>()
        every { fileClient.writeBytesAtomically(any(), any()) } returns false
        val shizukuAdapter = spyk(ShizukuAdapter(fileClient))
        every { shizukuAdapter.isAvailable() } returns true

        val prefs = mockk<LauncherPreferences>(relaxed = true)
        every { prefs.gpuDriverSafTreeUri } returns null
        every { prefs.gpuDriverHistoryJson } returns null
        val prefsRepo = mockk<ThemePackRepository>(relaxed = true)
        every { prefsRepo.observePreferences() } returns flowOf(prefs)

        val installer =
            GpuDriverInstaller(
                context = context,
                rootAdapter = rootAdapter,
                shizukuAdapter = shizukuAdapter,
                prefsRepo = prefsRepo,
                json = Json { ignoreUnknownKeys = true },
            )

        val release =
            GpuDriverRelease(
                id = "rel-1",
                feedId = "feed-turnip",
                feedRepo = "K11MCH1/AdrenoToolsDrivers",
                tagName = "v25.0.0",
                title = "Turnip v25",
                assetName = "turnip_v25.zip",
                downloadUrl = "https://example.invalid/turnip_v25.zip",
                sizeBytes = zipFile.length(),
                publishedAt = "2026-12-01T00:00:00Z",
            )
        val target =
            EmulatorDriverTarget(
                id = "citron",
                displayName = "Citron",
                packageNames = listOf("org.citron.emu"),
                relativeDriverDir = "gpu_drivers",
                useExternalStorageRoot = false,
            )

        mockkStatic(Environment::class)
        try {
            every { Environment.getExternalStorageDirectory() } returns tempDir
            val result = installer.installDriver(release, zipFile, listOf(target))
            assertTrue(
                result is DriverInstallResult.SafFallbackRequired,
                "Expected SafFallbackRequired when Shizuku write fails, got $result",
            )
            val saf = result as DriverInstallResult.SafFallbackRequired
            assertEquals("turnip_v25.zip", saf.safFileName)
            assertEquals(target, saf.targetEmulator)
            assertTrue(File(tempDir, "Drivers/turnip_v25.zip").exists())
        } finally {
            unmockkStatic(Environment::class)
        }
    }

    @Test
    fun `GpuDriverInstaller uninstallRecord delegates Android data cleanup to Shizuku fileClient`() =
        runTest {
            val context = mockk<Context>(relaxed = true)
            val rootAdapter = mockk<RootLibsuAdapter>()
            every { rootAdapter.isAvailable() } returns false

            val installedPath = "/storage/emulated/0/Android/data/org.citron.emu/files/gpu_drivers/turnip_v25"
            val fileClient = mockk<ShizukuFileServiceClient>()
            every { fileClient.deleteRecursively(installedPath) } returns true
            val shizukuAdapter = spyk(ShizukuAdapter(fileClient))
            every { shizukuAdapter.isAvailable() } returns true

            val prefs = mockk<LauncherPreferences>(relaxed = true)
            every { prefs.gpuDriverHistoryJson } returns null
            val prefsRepo = mockk<ThemePackRepository>(relaxed = true)
            every { prefsRepo.observePreferences() } returns flowOf(prefs)

            val installer =
                GpuDriverInstaller(
                    context = context,
                    rootAdapter = rootAdapter,
                    shizukuAdapter = shizukuAdapter,
                    prefsRepo = prefsRepo,
                    json = Json { ignoreUnknownKeys = true },
                )

            val record =
                GpuDriverInstallRecord(
                    releaseId = "rel-1",
                    feedId = "feed-turnip",
                    assetName = "turnip_v25.zip",
                    tagName = "v25.0.0",
                    targetEmulatorPackage = "org.citron.emu",
                    installedPath = installedPath,
                    rollbackZipPath = null,
                    installedAtEpochMs = 1_000L,
                )

            val removed = installer.uninstallRecord(record)
            assertTrue(removed)
            verify(exactly = 1) { fileClient.deleteRecursively(installedPath) }
        }

    private fun createValidDriverZip(dest: File): File {
        ZipOutputStream(dest.outputStream().buffered()).use { zos ->
            zos.putNextEntry(ZipEntry("meta.json"))
            zos.write("""{"name":"Turnip"}""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("libvulkan_freedreno.so"))
            zos.write(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
            zos.closeEntry()
        }
        return dest
    }
}
