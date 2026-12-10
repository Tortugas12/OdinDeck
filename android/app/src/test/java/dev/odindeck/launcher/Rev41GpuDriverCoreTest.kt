package dev.odindeck.launcher

import android.content.Context
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.drivers.DriverCompatibility
import dev.odindeck.launcher.data.drivers.GpuDriverFeed
import dev.odindeck.launcher.data.drivers.GpuDriverFeedRepository
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverManifest
import dev.odindeck.launcher.data.drivers.GpuDriverManifestMatcher
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuFamily
import dev.odindeck.launcher.data.drivers.GpuHardwareDetector
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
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

class Rev41GpuDriverCoreTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `classifies Adreno 830, 740, 650, Mali, and unknown renderers`() {
        assertEquals(GpuFamily.ADRENO_8XX, GpuHardwareDetector.classifyRenderer("Adreno (TM) 830"))
        assertEquals(GpuFamily.ADRENO_7XX, GpuHardwareDetector.classifyRenderer("Adreno (TM) 740"))
        assertEquals(GpuFamily.ADRENO_6XX, GpuHardwareDetector.classifyRenderer("Adreno (TM) 650"))
        assertEquals(GpuFamily.MALI, GpuHardwareDetector.classifyRenderer("Mali-G715-Immortalis MC11"))
        assertEquals(GpuFamily.MALI, GpuHardwareDetector.classifyRenderer("Immortalis-G720"))
        assertEquals(GpuFamily.UNKNOWN, GpuHardwareDetector.classifyRenderer("PowerVR Rogue"))
    }

    @Test
    fun `manifest matcher tags recommended, compatible, incompatible, and untagged releases`() {
        val manifestFile = File("src/main/assets/gpu_driver_manifest.json")
        val raw =
            if (manifestFile.exists()) {
                manifestFile.readText()
            } else {
                File("android/app/src/main/assets/gpu_driver_manifest.json").readText()
            }
        val manifest = json.decodeFromString(GpuDriverManifest.serializer(), raw)
        val matcher = GpuDriverManifestMatcher(mockk(relaxed = true), json)
        val adreno830 =
            GpuHardwareInfo(
                vendor = "Qualcomm",
                renderer = "Adreno (TM) 830",
                family = GpuFamily.ADRENO_8XX,
            )

        val recommended =
            sampleRelease("turnip_a8xx_gen8_v1.zip", "v1-a8xx", "Adreno 830 Elite")
        val compatible =
            sampleRelease("turnip_26.0.0_r1.zip", "v26.0.0", "Turnip 26")
        val incompatible =
            sampleRelease("turnip_v24.3.0.zip", "v24.3.0", "Old Turnip")
        val untagged =
            sampleRelease("custom_vulkan_experimental.zip", "exp-1", "Experimental")

        assertEquals(
            DriverCompatibility.RECOMMENDED,
            matcher.classifyRelease(recommended, adreno830, manifest),
        )
        assertEquals(
            DriverCompatibility.COMPATIBLE,
            matcher.classifyRelease(compatible, adreno830, manifest),
        )
        assertEquals(
            DriverCompatibility.INCOMPATIBLE,
            matcher.classifyRelease(incompatible, adreno830, manifest),
        )
        assertEquals(
            DriverCompatibility.UNTAGGED,
            matcher.classifyRelease(untagged, adreno830, manifest),
        )
    }

    @Test
    fun `feed repository sends If-None-Match and reuses cached JSON on 304 Not Modified`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val payload =
                    """
                    [
                      {
                        "tag_name": "v26.0.0",
                        "name": "Turnip 26.0.0 a8xx",
                        "published_at": "2026-12-09T12:00:00Z",
                        "body": "Adreno 830 support",
                        "assets": [
                          {
                            "name": "turnip_a8xx_26.0.0.zip",
                            "size": 1048576,
                            "browser_download_url": "https://example.test/turnip_a8xx_26.0.0.zip"
                          }
                        ]
                      }
                    ]
                    """.trimIndent()
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .addHeader("ETag", "\"etag-rev41\"")
                        .setBody(payload),
                )
                server.enqueue(MockResponse().setResponseCode(304))

                val feed = GpuDriverFeed("k11mch1", "K11MCH1/AdrenoToolsDrivers", "K11MCH1", enabled = true)
                val prefsState =
                    MutableStateFlow(
                        LauncherPreferences(
                            gpuDriverFeedsJson =
                                json.encodeToString(
                                    kotlinx.serialization.builtins.ListSerializer(GpuDriverFeed.serializer()),
                                    listOf(feed),
                                ),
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
                val hardware = GpuHardwareInfo(renderer = "Adreno (TM) 830", family = GpuFamily.ADRENO_8XX)
                val baseUrl = server.url("/").toString().trimEnd('/')

                val first = repo.fetchAllReleases(hardware, baseUrl)
                assertEquals(1, first.releases.size)
                assertFalse(first.usedCacheOnly)

                val second = repo.fetchAllReleases(hardware, baseUrl)
                assertEquals(1, second.releases.size)
                assertTrue(second.usedCacheOnly)

                server.takeRequest()
                val secondReq = server.takeRequest()
                assertEquals("\"etag-rev41\"", secondReq.getHeader("If-None-Match"))
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `shouldUseSafFallback returns true only when neither root nor shizuku is active`() {
        assertTrue(GpuDriverInstaller.shouldUseSafFallback(hasRoot = false, hasShizuku = false))
        assertFalse(GpuDriverInstaller.shouldUseSafFallback(hasRoot = true, hasShizuku = false))
        assertFalse(GpuDriverInstaller.shouldUseSafFallback(hasRoot = false, hasShizuku = true))
        assertFalse(GpuDriverInstaller.shouldUseSafFallback(hasRoot = true, hasShizuku = true))
    }

    @Test
    fun `pruneOldDownloads keeps newest 3 zips per feed and deletes older ones`(
        @TempDir tempDir: File,
    ) {
        val context = mockk<Context>(relaxed = true)
        val rootAdapter = mockk<RootLibsuAdapter>(relaxed = true)
        val shizukuAdapter = mockk<ShizukuAdapter>(relaxed = true)
        val prefsRepo = mockk<ThemePackRepository>(relaxed = true)
        val installer = GpuDriverInstaller(context, rootAdapter, shizukuAdapter, prefsRepo, json)

        val feedA = File(tempDir, "feed_a").apply { mkdirs() }
        val feedB = File(tempDir, "feed_b").apply { mkdirs() }
        val createdA =
            (1..5).map { idx ->
                File(feedA, "driver_$idx.zip").apply {
                    writeText("zip-$idx")
                    setLastModified(idx * 1_000L)
                }
            }
        (1..2).forEach { idx ->
            File(feedB, "driver_b_$idx.zip").apply {
                writeText("zip-b-$idx")
                setLastModified(idx * 1_000L)
            }
        }

        val deleted = installer.pruneOldDownloads(keepPerFeed = 3, rootDir = tempDir)
        assertEquals(2, deleted)
        assertFalse(createdA[0].exists())
        assertFalse(createdA[1].exists())
        assertTrue(createdA[2].exists())
        assertTrue(createdA[3].exists())
        assertTrue(createdA[4].exists())
        assertEquals(2, feedB.listFiles()?.size)
    }

    private fun sampleRelease(
        assetName: String,
        tagName: String,
        title: String,
    ): GpuDriverRelease =
        GpuDriverRelease(
            id = "feed:$tagName:$assetName",
            feedId = "feed",
            feedRepo = "owner/repo",
            tagName = tagName,
            title = title,
            assetName = assetName,
            downloadUrl = "https://example.test/$assetName",
            sizeBytes = 1024L,
            publishedAt = "2026-12-10T00:00:00Z",
        )
}
