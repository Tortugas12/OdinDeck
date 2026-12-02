package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class UsbAnywhereClientTest {
    private lateinit var server: MockWebServer

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `buildHandoffUrl constructs valid do and undo paths and falls back invalid ports to 3242`() {
        assertEquals(
            "http://127.0.0.1:3242/do",
            UsbAnywhereClient.buildHandoffUrl("127.0.0.1", 3242, "do"),
        )
        assertEquals(
            "http://100.64.1.25:4400/undo",
            UsbAnywhereClient.buildHandoffUrl("http://100.64.1.25:9999/ignored", 4400, "/undo"),
        )
        assertEquals(
            "http://127.0.0.1:3242/do",
            UsbAnywhereClient.buildHandoffUrl("127.0.0.1", 80, "do"),
        )
        assertEquals(
            "http://127.0.0.1:3242/undo",
            UsbAnywhereClient.buildHandoffUrl("127.0.0.1", 70000, "undo"),
        )
    }

    @Test
    fun `selectBestInstalledPackage prefers canonical package IDs and matches forks containing usbanywhere`() {
        assertEquals(
            "com.usbanywhere",
            UsbAnywhereClient.selectBestInstalledPackage(
                listOf("org.example.usbanywhere.custom", "com.usbanywhere", "com.oscarlosu.usbanywhere"),
            ),
        )
        assertEquals(
            "org.fork.usbanywhere.beta",
            UsbAnywhereClient.selectBestInstalledPackage(
                listOf("com.android.chrome", "org.fork.usbanywhere.beta"),
            ),
        )
        assertNull(UsbAnywhereClient.selectBestInstalledPackage(listOf("com.limelight.noir", "com.valvesoftware.steamlink")))
    }

    @Test
    fun `buildCandidateHandoffUrls prioritizes loopback then respects LAN vs Tailscale routing mode`() {
        val forceTs =
            UsbAnywhereClient.buildCandidateHandoffUrls(
                port = 3242,
                action = "do",
                lanIp = "192.168.1.40",
                tailscaleIp = "100.88.12.5",
                routingMode = "FORCE_TAILSCALE",
                isOnWifi = true,
            )
        assertEquals(
            listOf(
                "http://127.0.0.1:3242/do",
                "http://100.88.12.5:3242/do",
                "http://192.168.1.40:3242/do",
            ),
            forceTs,
        )

        val autoWifi =
            UsbAnywhereClient.buildCandidateHandoffUrls(
                port = 3242,
                action = "undo",
                lanIp = "192.168.1.40",
                tailscaleIp = "100.88.12.5",
                routingMode = "AUTO",
                isOnWifi = true,
            )
        assertEquals(
            listOf(
                "http://127.0.0.1:3242/undo",
                "http://192.168.1.40:3242/undo",
                "http://100.88.12.5:3242/undo",
            ),
            autoWifi,
        )
    }

    @Test
    fun `triggerHandoffDoIfEnabled skips network when disabled and never throws when unreachable`() =
        runTest {
            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(usbAnywhereEnabled = false))
            val client =
                UsbAnywhereClient(
                    context = mockk(relaxed = true),
                    okHttpClient = OkHttpClient(),
                    themePackRepository = themeRepo,
                    tailscaleManager = mockk(relaxed = true),
                )
            assertFalse(client.triggerHandoffDoIfEnabled())

            every { themeRepo.observePreferences() } returns
                flowOf(
                    LauncherPreferences(
                        usbAnywhereEnabled = true,
                        usbAnywhereAutoHandoff = true,
                        usbAnywherePort = 65432,
                    ),
                )
            assertFalse(client.triggerHandoffDoIfEnabled())
            assertFalse(client.triggerHandoffUndoIfEnabled())
        }

    @Test
    fun `local MockWebServer responds cleanly to handoff path format`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val url = UsbAnywhereClient.buildHandoffUrl(server.hostName, server.port, "do")
        val request =
            okhttp3.Request
                .Builder()
                .url(url)
                .get()
                .build()
        val response = OkHttpClient().newCall(request).execute()
        assertTrue(response.isSuccessful)
        assertEquals("/do", server.takeRequest().path)
    }
}
