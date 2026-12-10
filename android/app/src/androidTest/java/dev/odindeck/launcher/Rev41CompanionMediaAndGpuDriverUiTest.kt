package dev.odindeck.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.PinnedMediaApp
import dev.odindeck.launcher.data.drivers.DriverCompatibility
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.EmulatorDriverTarget
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuFamily
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.DriverFilterTab
import dev.odindeck.launcher.ui.GpuDriverActions
import dev.odindeck.launcher.ui.GpuDriverUiState
import dev.odindeck.launcher.ui.companion.CompanionMediaTab
import dev.odindeck.launcher.ui.companion.CompanionMiniPlayerStrip
import dev.odindeck.launcher.ui.drivers.GpuDriverManagerScreen
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Rev41CompanionMediaAndGpuDriverUiTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val testTheme = ThemePack(id = "dark", name = "Dark")

    private fun activeMediaSnapshot(): MediaSessionSnapshot {
        val track =
            MediaTrackSession(
                packageName = "com.spotify.music",
                appLabel = "Spotify",
                title = "Midnight City",
                artist = "M83",
                album = "Hurry Up",
                isPlaying = true,
                positionMs = 45_000L,
                durationMs = 243_000L,
            )
        return MediaSessionSnapshot(
            hasNotificationAccess = true,
            activeSession = track,
            availableSessions = listOf(track),
            pinnedApps = listOf(PinnedMediaApp("com.spotify.music", "Spotify", isInstalled = true)),
        )
    }

    @Test
    fun companionMediaTab_hasZeroFocusableNodes() {
        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                CompanionMediaTab(
                    snapshot = activeMediaSnapshot(),
                    mediaController = null,
                )
            }
        }
        composeTestRule.onNodeWithText("Midnight City").assertIsDisplayed()
        composeTestRule.onAllNodes(isFocusable(), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun companionMiniPlayerStrip_hasZeroFocusableNodes() {
        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                CompanionMiniPlayerStrip(
                    snapshot = activeMediaSnapshot(),
                    mediaController = null,
                    onOpenFullMedia = {},
                )
            }
        }
        composeTestRule.onNodeWithText("Midnight City").assertIsDisplayed()
        composeTestRule.onAllNodes(isFocusable(), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun gpuDriverManager_filtersUntaggedToggleAndSafHandoffDialog() {
        val recommended =
            GpuDriverRelease(
                id = "rec",
                feedId = "k11mch1",
                feedRepo = "K11MCH1/AdrenoToolsDrivers",
                tagName = "v26.0",
                title = "Turnip a8xx",
                assetName = "turnip_a8xx_v26.zip",
                downloadUrl = "https://example.test/turnip_a8xx_v26.zip",
                sizeBytes = 2_097_152L,
                publishedAt = "2026-12-10T00:00:00Z",
                compatibility = DriverCompatibility.RECOMMENDED,
            )
        val untagged =
            recommended.copy(
                id = "untagged",
                tagName = "exp-1",
                assetName = "experimental_driver.zip",
                compatibility = DriverCompatibility.UNTAGGED,
            )
        var uiState by mutableStateOf(
            GpuDriverUiState(
                hardware =
                    GpuHardwareInfo(
                        vendor = "Qualcomm",
                        renderer = "Adreno (TM) 830",
                        vulkanApiVersion = "1.3.280",
                        family = GpuFamily.ADRENO_8XX,
                    ),
                releases = listOf(recommended, untagged),
                selectedFilter = DriverFilterTab.RECOMMENDED,
                showUntaggedExperimental = false,
            ),
        )

        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                GpuDriverManagerScreen(
                    state = uiState,
                    actions =
                        GpuDriverActions(
                            onSelectFilter = { uiState = uiState.copy(selectedFilter = it) },
                            onToggleUntagged = {
                                uiState = uiState.copy(showUntaggedExperimental = !uiState.showUntaggedExperimental)
                            },
                            onRequestInstall = {
                                uiState =
                                    uiState.copy(
                                        pendingSafHandoff =
                                            DriverInstallResult.SafFallbackRequired(
                                                safFileName = it.assetName,
                                                safUri = null,
                                                targetEmulator =
                                                    EmulatorDriverTarget(
                                                        id = "eden",
                                                        displayName = "Eden",
                                                        packageNames = listOf("dev.eden.eden_emulator"),
                                                        relativeDriverDir = "gpu_drivers",
                                                    ),
                                            ),
                                    )
                            },
                            onDismissSafHandoff = { uiState = uiState.copy(pendingSafHandoff = null) },
                        ),
                )
            }
        }

        composeTestRule.onNodeWithText("Adreno (TM) 830").assertIsDisplayed()
        composeTestRule.onNodeWithText("turnip_a8xx_v26.zip").assertIsDisplayed()
        composeTestRule.onNodeWithText("Show Untagged / Experimental").performClick()
        composeTestRule.onNodeWithText("experimental_driver.zip").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Install").onFirst().performClick()
        composeTestRule.onNodeWithText("Saved to Drivers/").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Eden").assertIsDisplayed()
    }
}
