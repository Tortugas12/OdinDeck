package dev.odindeck.launcher.ui

import android.content.Context
import android.view.KeyEvent
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.components.resolveTileVisualState
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiAndThemeTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    @Test
    fun `maps installed games to full color and uninstalled games to desaturated semi-transparent`() {
        val installed = resolveTileVisualState(isInstalled = true)
        assertEquals(1f, installed.saturation)
        assertEquals(1f, installed.alpha)
        assertFalse(installed.showCloudBadge)

        val uninstalled = resolveTileVisualState(isInstalled = false)
        assertEquals(0f, uninstalled.saturation)
        assertEquals(0.48f, uninstalled.alpha)
        assertTrue(uninstalled.showCloudBadge)
    }

    @Test
    fun `parses valid custom ThemePack JSON and rejects invalid JSON safely`() {
        val repo = ThemePackRepository(mockk(relaxed = true), json)
        val valid =
            repo.parseThemePackJson(
                """
                {
                  "id": "neon_cyber",
                  "name": "Neon Cyber",
                  "isDark": true,
                  "accentHex": "#00FFAA",
                  "gridColumns": 6
                }
                """.trimIndent(),
            )
        assertTrue(valid.isSuccess)
        assertEquals("Neon Cyber", valid.getOrThrow().name)
        assertEquals(6, valid.getOrThrow().gridColumns)

        val invalid = repo.parseThemePackJson("{ invalid json")
        assertTrue(invalid.isFailure)
    }

    @Test
    fun `maps gamepad buttons with Xbox and Nintendo A-B swap`() {
        assertEquals(GamepadAction.CONFIRM, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_A, false))
        assertEquals(GamepadAction.BACK, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_B, false))

        assertEquals(GamepadAction.BACK, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_A, true))
        assertEquals(GamepadAction.CONFIRM, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_B, true))
        assertEquals(GamepadAction.FILTER_BAR, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_Y, false))
        assertEquals(GamepadAction.SETTINGS_DRAWER, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_SELECT, false))
        assertEquals(GamepadAction.APP_DRAWER, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_THUMBL, false))
        assertEquals(GamepadAction.QUICK_MENU, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_START, false))
        assertEquals(GamepadAction.GO_HOME, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_MODE, false))
    }

    @Test
    fun `builds sanitized Libretro boxart URL and retries SteamGridDB after HTTP 429`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val secretStore = mockk<SecretStore>(relaxed = true)
                every { secretStore.get(SecretStore.KEY_SGDB_API_KEY) } returns "sgdb_key_test"
                val repo =
                    ArtworkScraperRepository(
                        context = mockk<Context>(relaxed = true),
                        okHttpClient = OkHttpClient(),
                        json = json,
                        secretStore = secretStore,
                        gameDao = mockk<GameDao>(relaxed = true),
                    )

                val libretro = repo.buildLibretroBoxartUrl("snes", "Zelda: A Link to the Past")
                val expectedLibretro =
                    "https://thumbnails.libretro.com/" +
                        "Nintendo%20-%20Super%20Nintendo%20Entertainment%20System/" +
                        "Named_Boxarts/Zelda_%20A%20Link%20to%20the%20Past.png"
                assertEquals(expectedLibretro, libretro)

                server.enqueue(MockResponse().setResponseCode(429))
                server.enqueue(
                    MockResponse().setResponseCode(200).setBody("""{"success":true,"data":[{"id":555,"name":"Hades II"}]}"""),
                )
                val gridJson =
                    """{"success":true,"data":[""" +
                        """{"id":1,"url":"https://cdn.example/hades_sq.png",""" +
                        """"thumb":"https://cdn.example/hades_sq_t.png","width":1024,"height":1024}]}"""
                server.enqueue(MockResponse().setResponseCode(200).setBody(gridJson))

                val game =
                    GameItem(
                        id = "pc_1",
                        remoteId = "1",
                        platformId = "pc_artemis",
                        platformSlug = "pc_artemis",
                        sourceType = SourceType.PLAYNITE_PC,
                        title = "Hades II",
                        sortTitle = "Hades II",
                        isInstalled = true,
                    )
                val candidates =
                    repo.searchArtworkCandidates(
                        game = game,
                        kind = ArtworkKind.SQUARE_COVER,
                        sgdbBaseUrl = server.url("/api/v2").toString().trimEnd('/'),
                    )
                assertTrue(candidates.any { it.source == "SteamGridDB" && it.url.endsWith("hades_sq.png") })
            } finally {
                server.shutdown()
            }
        }
}
