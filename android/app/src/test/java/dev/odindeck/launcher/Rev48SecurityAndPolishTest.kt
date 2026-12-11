package dev.odindeck.launcher

import android.content.Context
import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.drivers.GpuDriverFeed
import dev.odindeck.launcher.data.drivers.GpuDriverFeedRepository
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverManifest
import dev.odindeck.launcher.data.drivers.GpuDriverManifestMatcher
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuFamily
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.RommConnectionUiState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Rev48SecurityAndPolishTest {
    @TempDir
    lateinit var tempDir: File

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `default server config and RomM UI state disable self-signed TLS trust`() {
        assertFalse(ServerConfigEntity(key = "romm").trustSelfSignedCerts)
        assertFalse(ServerConfigEntity(key = "apollo").trustSelfSignedCerts)
        assertFalse(RommConnectionUiState().trustSelfSigned)
    }

    @Test
    fun `TlsHelper isLanOrLocalHost allows private LAN and Tailscale and rejects public hosts`() {
        assertTrue(TlsHelper.isLanOrLocalHost("192.168.1.5"))
        assertTrue(TlsHelper.isLanOrLocalHost("10.0.0.42"))
        assertTrue(TlsHelper.isLanOrLocalHost("172.16.10.2"))
        assertTrue(TlsHelper.isLanOrLocalHost("127.0.0.1"))
        assertTrue(TlsHelper.isLanOrLocalHost("100.64.0.1"))
        assertTrue(TlsHelper.isLanOrLocalHost("localhost"))
        assertTrue(TlsHelper.isLanOrLocalHost("romm.local"))

        assertFalse(TlsHelper.isLanOrLocalHost("example.com"))
        assertFalse(TlsHelper.isLanOrLocalHost("8.8.8.8"))
        assertFalse(TlsHelper.isLanOrLocalHost("1.1.1.1"))
        assertFalse(TlsHelper.isLanOrLocalHost(""))
    }

    @Test
    fun `EmulatorRegistry uses Activity-scoped ClipData URI grants instead of persistent grantUriPermission`() {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/launcher/data/emulator/EmulatorRegistry.kt"),
                File("android/app/src/main/java/dev/odindeck/launcher/data/emulator/EmulatorRegistry.kt"),
            )
        val source = candidates.firstOrNull { it.exists() }?.readText() ?: error("EmulatorRegistry.kt not found")
        assertFalse(source.contains("context.grantUriPermission("))
        assertTrue(source.contains("Intent.FLAG_GRANT_READ_URI_PERMISSION"))
        assertTrue(source.contains("ClipData.newRawUri(null, contentUri)"))
    }

    @Test
    fun `GpuDriverInstaller rollbackRecord rejects unsafe Android data traversal paths`() =
        runTest {
            val zipFile = File(tempDir, "rollback.zip")
            ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("meta.json"))
                zos.write("""{"name":"turnip"}""".toByteArray())
                zos.closeEntry()
            }
            val context = mockk<Context>(relaxed = true)
            val rootAdapter = mockk<RootLibsuAdapter>(relaxed = true)
            val shizukuAdapter = mockk<ShizukuAdapter>(relaxed = true)
            val prefsRepo = mockk<ThemePackRepository>(relaxed = true)
            coEvery { rootAdapter.isAvailable() } returns true
            val installer = GpuDriverInstaller(context, rootAdapter, shizukuAdapter, prefsRepo, json)

            val unsafeRecord =
                GpuDriverInstallRecord(
                    releaseId = "r1",
                    feedId = "f1",
                    assetName = "turnip.zip",
                    tagName = "v1",
                    targetEmulatorPackage = "org.yuzu.yuzu_emu",
                    installedPath = "/storage/emulated/0/Android/data/../../etc/passwd",
                    rollbackZipPath = zipFile.absolutePath,
                    installedAtEpochMs = 1L,
                )

            assertFalse(installer.rollbackRecord(unsafeRecord))
        }

    @Test
    fun `GpuDriverFeedRepository validates ownerRepo and enforces HTTPS download URLs`() =
        runTest {
            assertTrue(GpuDriverFeedRepository.isValidOwnerRepo("K11MCH1/AdrenoToolsDrivers"))
            assertFalse(GpuDriverFeedRepository.isValidOwnerRepo("../../evil"))
            assertFalse(GpuDriverFeedRepository.isValidOwnerRepo("owner/repo?inject=1"))
            assertFalse(GpuDriverFeedRepository.isValidOwnerRepo("no-slash"))

            assertTrue(GpuDriverFeedRepository.isAllowedDriverUrl("https://github.com/org/repo/releases/download/v1/a.zip"))
            assertFalse(GpuDriverFeedRepository.isAllowedDriverUrl("http://github.com/org/repo/releases/download/v1/a.zip"))
            assertFalse(GpuDriverFeedRepository.isAllowedDriverUrl("file:///etc/passwd"))

            val server = MockWebServer()
            server.start()
            try {
                val invalidFeed =
                    GpuDriverFeed(
                        id = "bad",
                        displayName = "Bad",
                        ownerRepo = "../../evil/path",
                        enabled = true,
                    )
                val prefsState =
                    MutableStateFlow(
                        LauncherPreferences(
                            gpuDriverFeedsJson =
                                json.encodeToString(ListSerializer(GpuDriverFeed.serializer()), listOf(invalidFeed)),
                        ),
                    )
                val prefsRepo = mockk<ThemePackRepository>()
                every { prefsRepo.observePreferences() } returns prefsState
                coEvery { prefsRepo.updatePreferences(any()) } coAnswers {
                    val transform = firstArg<(LauncherPreferences) -> LauncherPreferences>()
                    prefsState.value = transform(prefsState.value)
                }
                val matcher = mockk<GpuDriverManifestMatcher>()
                every { matcher.loadBundledManifest() } returns GpuDriverManifest()
                every { matcher.classifyAll(any(), any(), any()) } answers { firstArg() }

                val repo = GpuDriverFeedRepository(OkHttpClient(), json, prefsRepo, matcher)
                val result =
                    repo.fetchAllReleases(
                        GpuHardwareInfo(renderer = "Adreno 830", family = GpuFamily.ADRENO_8XX),
                        server.url("/").toString().trimEnd('/'),
                    )
                assertTrue(result.releases.isEmpty())
                assertEquals(0, server.requestCount)

                val httpRelease =
                    GpuDriverRelease(
                        id = "r1",
                        feedId = "f1",
                        feedRepo = "K11MCH1/AdrenoToolsDrivers",
                        tagName = "v1",
                        title = "Turnip",
                        assetName = "turnip.zip",
                        downloadUrl = "http://example.com/turnip.zip",
                        sizeBytes = 10L,
                        publishedAt = "2026-01-01T00:00:00Z",
                    )
                val dlResult = repo.downloadDriverZip(httpRelease, File(tempDir, "turnip.zip"))
                assertTrue(dlResult.isFailure)
                assertTrue(dlResult.exceptionOrNull() is SecurityException)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `GpuDriverFeedRepository downloadDriverZip verifies SHA-256 checksum`() =
        runTest {
            val payload = "turnip-driver-payload".toByteArray()
            val payloadFile = File(tempDir, "expected.bin").apply { writeBytes(payload) }
            val expectedSha = GpuDriverFeedRepository.computeFileSha256(payloadFile)

            val server = MockWebServer()
            server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload)))
            server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload)))
            server.start()
            try {
                val prefsRepo = mockk<ThemePackRepository>(relaxed = true)
                val matcher = mockk<GpuDriverManifestMatcher>(relaxed = true)
                val repo = GpuDriverFeedRepository(OkHttpClient(), json, prefsRepo, matcher)
                val downloadUrl = server.url("/turnip.zip").toString()

                val mismatched =
                    GpuDriverRelease(
                        id = "r-bad",
                        feedId = "f1",
                        feedRepo = "K11MCH1/AdrenoToolsDrivers",
                        tagName = "v1",
                        title = "Turnip",
                        assetName = "turnip.zip",
                        downloadUrl = downloadUrl,
                        sizeBytes = payload.size.toLong(),
                        publishedAt = "2026-01-01T00:00:00Z",
                        sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
                    )
                val badDest = File(tempDir, "bad_turnip.zip")
                val badResult = repo.downloadDriverZip(mismatched, badDest, allowLoopbackHttp = true)
                assertTrue(badResult.isFailure)
                assertTrue(badResult.exceptionOrNull() is SecurityException)
                assertFalse(badDest.exists())
                assertFalse(File(tempDir, "bad_turnip.zip.tmp").exists())

                val matched = mismatched.copy(id = "r-ok", sha256 = expectedSha.uppercase())
                val okDest = File(tempDir, "ok_turnip.zip")
                val okResult = repo.downloadDriverZip(matched, okDest, allowLoopbackHttp = true)
                assertTrue(okResult.isSuccess)
                assertTrue(okDest.exists())
            } finally {
                server.shutdown()
            }
        }
}
