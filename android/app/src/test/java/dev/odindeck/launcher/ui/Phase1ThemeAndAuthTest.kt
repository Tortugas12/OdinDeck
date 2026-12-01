package dev.odindeck.launcher.ui

import androidx.compose.ui.graphics.luminance
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.theme.buildOdinDeckColorScheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Phase1ThemeAndAuthTest {
    private class InMemorySecretStore : SecretStore {
        private val data = mutableMapOf<String, String>()

        override fun get(key: String): String? = data[key]

        override fun put(
            key: String,
            value: String?,
        ) {
            if (value == null) data.remove(key) else data[key] = value
        }

        override fun remove(key: String) {
            data.remove(key)
        }

        override fun clearAll() {
            data.clear()
        }
    }

    @Test
    fun `formats playtime and relative timestamps accurately`() {
        assertEquals("Unplayed", ParsingUtils.formatPlaytime(0L))
        assertEquals("< 1m", ParsingUtils.formatPlaytime(45L))
        assertEquals("42m", ParsingUtils.formatPlaytime(42 * 60L))
        assertEquals("2h", ParsingUtils.formatPlaytime(2 * 3600L))
        assertEquals("18h 24m", ParsingUtils.formatPlaytime(18 * 3600L + 24 * 60L))

        val now = 1_700_000_000_000L
        assertEquals("Never", ParsingUtils.formatRelativeTime(null, now))
        assertEquals("Just now", ParsingUtils.formatRelativeTime(now - 15_000L, now))
        assertEquals("12m ago", ParsingUtils.formatRelativeTime(now - 12 * 60_000L, now))
        assertEquals("3h ago", ParsingUtils.formatRelativeTime(now - 3 * 3_600_000L, now))
        assertEquals("5d ago", ParsingUtils.formatRelativeTime(now - 5 * 86_400_000L, now))
    }

    @Test
    fun `dark theme color scheme provides high-contrast glacier text on obsidian surfaces`() {
        val darkScheme = buildOdinDeckColorScheme(ThemePack(id = "odindeck_dark", name = "OdinDeck Dark", isDark = true))
        assertTrue(darkScheme.background.luminance() < 0.05f, "Background should be deep obsidian")
        assertTrue(darkScheme.onBackground.luminance() > 0.85f, "onBackground text must be crisp glacier white")
        assertTrue(darkScheme.onSurface.luminance() > 0.85f, "onSurface text must be crisp glacier white")
        assertTrue(darkScheme.onSurfaceVariant.luminance() > 0.55f, "Secondary text must be legible cool silver")
        assertTrue(darkScheme.onPrimaryContainer.luminance() > 0.80f, "Tonal container text must be bright")
        assertTrue(darkScheme.onErrorContainer.luminance() > 0.70f, "Error container text must be readable")
    }

    @Test
    fun `selectLatestBanner always picks newest timestamped banner and avoids shadowing`() {
        val staleLauncherError = StatusBanner(id = 100L, message = "RomM server is not configured.", isError = true)
        val freshSettingsSuccess = StatusBanner(id = 200L, message = "Connected to RomM as player", isError = false)
        assertEquals(freshSettingsSuccess, selectLatestBanner(staleLauncherError, freshSettingsSuccess))
        assertEquals(freshSettingsSuccess, selectLatestBanner(null, freshSettingsSuccess))
        assertNull(selectLatestBanner(null, null))
    }

    @Test
    fun `RommAuthManager verifies connection after pairing and updates username and disconnects cleanly`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val baseUrl = server.url("/").toString().trimEnd('/')
                val secrets = InMemorySecretStore()
                var storedConfig: ServerConfigEntity? = null
                val configDao = mockk<ServerConfigDao>(relaxed = true)
                coEvery { configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } answers { storedConfig }
                coEvery { configDao.upsert(any()) } answers {
                    storedConfig = firstArg()
                }

                val json =
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        coerceInputValues = true
                    }
                val client = OkHttpClient()
                val authManager = RommAuthManager(client, client, json, secrets, configDao)

                // 1. Exchange 8-digit pairing code
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"raw_token":"rmm_paired_999"}"""))
                val paired = authManager.exchangePairingCode(baseUrl, "1234-5678", trustSelfSigned = false)
                assertTrue(paired.isSuccess)
                assertEquals("rmm_paired_999", secrets.get(SecretStore.KEY_ROMM_TOKEN))

                // 2. Verify /api/users/me updates username in ServerConfigEntity
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":7,"username":"odin_player","role":"admin"}"""))
                val check = authManager.verifyCurrentConnection()
                assertTrue(check is RommAuthManager.AuthCheckResult.Authenticated)
                assertEquals("odin_player", storedConfig?.username)
                assertTrue(storedConfig?.isEnabled == true)

                // 3. Disconnect wipes token and disables config
                authManager.disconnect()
                assertNull(secrets.get(SecretStore.KEY_ROMM_TOKEN))
                assertTrue(storedConfig?.isEnabled == false)
                coVerify(atLeast = 2) { configDao.upsert(any()) }
            } finally {
                server.shutdown()
            }
        }
}
