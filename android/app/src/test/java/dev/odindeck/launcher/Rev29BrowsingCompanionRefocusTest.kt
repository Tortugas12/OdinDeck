package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.buildRootDisplayFocusCommand
import dev.odindeck.launcher.core.display.resolveRefocusTargetDisplayId
import dev.odindeck.launcher.core.display.shouldPreserveExternalSessionOnHomeIntent
import dev.odindeck.launcher.core.display.shouldRefocusExternalDisplayOnHostResume
import dev.odindeck.launcher.core.display.shouldShowExternalMainActivity
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.companion.shouldFinishExternalMainActivity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev29BrowsingCompanionRefocusTest {
    private val sampleGame =
        GameItem(
            id = "ps2_1",
            title = "Gran Turismo 4",
            sortTitle = "Gran Turismo 4",
            platformId = "ps2",
            platformSlug = "ps2",
            sourceType = SourceType.LOCAL,
            remoteId = "",
            isInstalled = true,
        )

    @Test
    fun `shouldShowExternalMainActivity requires external display, auto-route, and no active game`() {
        assertTrue(shouldShowExternalMainActivity(externalDisplayId = 13, autoRouteEnabled = true, hasActiveGame = false))
        assertFalse(shouldShowExternalMainActivity(externalDisplayId = 13, autoRouteEnabled = true, hasActiveGame = true))
        assertFalse(shouldShowExternalMainActivity(externalDisplayId = null, autoRouteEnabled = true, hasActiveGame = false))
        assertFalse(shouldShowExternalMainActivity(externalDisplayId = 13, autoRouteEnabled = false, hasActiveGame = false))
    }

    @Test
    fun `shouldFinishExternalMainActivity preserves browsing during companion app and finishes on mismatch or game`() {
        val browsingWithCompanionApp =
            CompanionDisplayState(
                activeExternalDisplayId = 13,
                isExternalMainActivityShowing = true,
                activeCompanionAppPackage = "com.spotify.music",
                activeCompanionAppDisplayId = 0,
            )
        assertFalse(shouldFinishExternalMainActivity(browsingWithCompanionApp, hostedDisplayId = 13, autoRouteEnabled = true))
        assertTrue(shouldFinishExternalMainActivity(browsingWithCompanionApp, hostedDisplayId = 13, autoRouteEnabled = false))
        assertTrue(shouldFinishExternalMainActivity(browsingWithCompanionApp, hostedDisplayId = 14, autoRouteEnabled = true))
        assertTrue(
            shouldFinishExternalMainActivity(
                browsingWithCompanionApp.copy(activeExternalDisplayId = null),
                hostedDisplayId = 13,
                autoRouteEnabled = true,
            ),
        )
        assertTrue(
            shouldFinishExternalMainActivity(
                browsingWithCompanionApp.copy(activeGame = sampleGame),
                hostedDisplayId = 13,
                autoRouteEnabled = true,
            ),
        )
    }

    @Test
    fun `resolveRefocusTargetDisplayId covers Beast in-game, Beast browsing, Thor Pro browsing, and single-screen`() {
        val beastInGame =
            CompanionDisplayState(
                activeExternalDisplayId = 13,
                activeGame = sampleGame,
            )
        val beastBrowsing =
            CompanionDisplayState(
                activeExternalDisplayId = 13,
                isExternalMainActivityShowing = true,
            )
        val thorProBrowsing =
            CompanionDisplayState(
                activeCompanionDisplayId = 1,
            )
        assertEquals(13, resolveRefocusTargetDisplayId(beastInGame))
        assertEquals(13, resolveRefocusTargetDisplayId(beastBrowsing))
        assertEquals(0, resolveRefocusTargetDisplayId(thorProBrowsing))
        assertNull(resolveRefocusTargetDisplayId(CompanionDisplayState()))
    }

    @Test
    fun `buildRootDisplayFocusCommand supports Thor Pro display 0 and rejects negative ids`() {
        assertEquals(
            "input -d 0 motionevent DOWN 960 1079 && input -d 0 motionevent CANCEL 960 1079",
            buildRootDisplayFocusCommand(0, 1920, 1080),
        )
        assertNull(buildRootDisplayFocusCommand(-1, 1920, 1080))
    }

    @Test
    fun `shouldPreserveExternalSessionOnHomeIntent and shouldRefocusExternalDisplayOnHostResume cover browsing and in-game`() {
        val inGameWithCompanion =
            CompanionDisplayState(
                activeExternalDisplayId = 13,
                activeGame = sampleGame,
                activeEmulatorPackage = "com.armsx2",
                activeCompanionAppPackage = "com.android.chrome",
            )
        val browsingWithCompanion =
            CompanionDisplayState(
                activeExternalDisplayId = 13,
                isExternalMainActivityShowing = true,
                activeCompanionAppPackage = "com.spotify.music",
            )
        assertTrue(shouldPreserveExternalSessionOnHomeIntent(inGameWithCompanion))
        assertTrue(shouldPreserveExternalSessionOnHomeIntent(browsingWithCompanion))
        assertFalse(shouldPreserveExternalSessionOnHomeIntent(browsingWithCompanion.copy(activeCompanionAppPackage = null)))

        assertTrue(shouldRefocusExternalDisplayOnHostResume(inGameWithCompanion))
        assertTrue(shouldRefocusExternalDisplayOnHostResume(browsingWithCompanion))
        assertFalse(shouldRefocusExternalDisplayOnHostResume(CompanionDisplayState()))
    }

    @Test
    fun `CompanionSessionBus command host ownership hands off cleanly between main and external hosts`() {
        val bus = CompanionSessionBus()
        assertTrue(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_MAIN))
        assertFalse(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL))

        bus.claimCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
        assertFalse(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_MAIN))
        assertTrue(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL))

        bus.releaseCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
        assertTrue(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_MAIN))
        assertFalse(bus.isCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL))
    }
}
