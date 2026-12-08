package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.shouldReturnToBrowsingOnResume
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.pc.PlayniteGameDto
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.romm.ScannedLocalFile
import dev.odindeck.launcher.ui.ConsoleNavState
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev15FixesRegressionTest {
    private fun gameEntity(
        id: String,
        title: String,
        sourceType: SourceType = SourceType.LOCAL,
        completionStatus: CompletionStatus = CompletionStatus.NONE,
        playCount: Int = 0,
        playtimeSeconds: Long = 0L,
    ) = GameEntity(
        id = id,
        remoteId = id,
        platformId = "${sourceType.name.lowercase()}_gba",
        platformSlug = "gba",
        sourceType = sourceType.name,
        title = title,
        sortTitle = title,
        completionStatus = completionStatus.name,
        playCount = playCount,
        playtimeSeconds = playtimeSeconds,
    )

    @Test
    fun `shouldReturnToBrowsingOnResume guards active external-display game unless forced`() {
        val sampleGame = gameEntity("g1", "Metroid").toDomain()
        val externalActive =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                activeGame = sampleGame,
            )
        assertFalse(shouldReturnToBrowsingOnResume(externalActive, forceEndExternalSession = false))
        assertTrue(shouldReturnToBrowsingOnResume(externalActive, forceEndExternalSession = true))

        val idle = CompanionDisplayState(activeExternalDisplayId = 2, activeGame = null)
        assertTrue(shouldReturnToBrowsingOnResume(idle, forceEndExternalSession = false))
    }

    @Test
    fun `detectExternalDisplayKind distinguishes monitors, 4k or named TVs, and VITURE Beast`() {
        val descriptor = { name: String, w: Int, h: Int ->
            DisplayDescriptor(2, name, w, h, 60f, 0, null, null)
        }
        assertEquals(
            ExternalDisplayKind.MONITOR,
            UsbDisplayDetector.detectExternalDisplayKind(descriptor("USB-C Display", 1920, 1080), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.MONITOR,
            UsbDisplayDetector.detectExternalDisplayKind(descriptor("Dell Monitor", 2560, 1440), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.TV_COUCH,
            UsbDisplayDetector.detectExternalDisplayKind(descriptor("4K Panel", 3840, 2160), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.TV_COUCH,
            UsbDisplayDetector.detectExternalDisplayKind(descriptor("LG TV", 1920, 1080), emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.VITURE_BEAST,
            UsbDisplayDetector.detectExternalDisplayKind(
                descriptor("External", 1920, 1080),
                setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201),
            ),
        )
    }

    @Test
    fun `visibleSettingsSections keeps Dual-Screen and XR permanently visible`() {
        val visible = PluginRegistry.visibleSettingsSections(emptySet())
        assertTrue(ConsoleNavState.SECTION_DUAL_SCREEN in visible)
        assertTrue(ConsoleNavState.SECTION_XR_DISPLAY in visible)
    }

    @Test
    fun `LocalRomScanner buildReconciliationPlan preserves completionStatus on rescan`() {
        val title = "Golden Sun"
        val localId = "local_gba_${ParsingUtils.normalizeMatchKey(title)}"
        val existing = gameEntity(localId, title, SourceType.LOCAL, CompletionStatus.PLAYING)
        val plan =
            LocalRomScanner.buildReconciliationPlan(
                scannedFiles =
                    listOf(
                        ScannedLocalFile(
                            platformFolder = "gba",
                            canonicalSlug = "gba",
                            displayName = "$title.gba",
                            documentUri = "content://rom/gs.gba",
                            sizeBytes = 1024L,
                        ),
                    ),
                existingRommGames = emptyList(),
                existingLocalGames = mapOf(localId to existing),
                now = 1_000L,
            )
        assertEquals(1, plan.localGames.size)
        assertEquals(CompletionStatus.PLAYING.name, plan.localGames.first().completionStatus)
    }

    @Test
    fun `PlayniteBridgeClient mapPlayniteGame preserves completionStatus and higher local playtime`() {
        val client =
            PlayniteBridgeClient(
                lanClient = mockk(relaxed = true),
                json = mockk(relaxed = true),
                secretStore = mockk(relaxed = true),
                serverConfigDao = mockk(relaxed = true),
                platformDao = mockk(relaxed = true),
                gameDao = mockk(relaxed = true),
                apolloClient = mockk(relaxed = true),
            )
        val existing =
            gameEntity(
                id = "pc_abc",
                title = "Hades",
                sourceType = SourceType.PLAYNITE_PC,
                completionStatus = CompletionStatus.BEATEN,
                playCount = 12,
                playtimeSeconds = 7200L,
            )
        val mapped =
            client.mapPlayniteGame(
                dto = PlayniteGameDto(id = "abc", name = "Hades", isInstalled = true, playCount = 4, playtimeSeconds = 1800L),
                baseUrl = "http://192.168.1.10:54321",
                apolloByUuid = emptyMap(),
                apolloByName = emptyMap(),
                existing = existing,
                now = 2_000L,
            )
        assertEquals(CompletionStatus.BEATEN.name, mapped.completionStatus)
        assertEquals(12, mapped.playCount)
        assertEquals(7200L, mapped.playtimeSeconds)
    }
}
