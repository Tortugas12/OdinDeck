package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.PinnedMediaApp
import dev.odindeck.launcher.ui.companion.cardLabelsFor
import dev.odindeck.launcher.ui.companion.shouldShowCompanionMiniPlayer
import dev.odindeck.launcher.ui.components.QuickConsoleSection
import dev.odindeck.launcher.ui.components.resolveQuickConsoleSections
import dev.odindeck.launcher.ui.components.shouldShowQuickConsoleMediaStrip
import dev.odindeck.plugin.XrDeviceStateDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev41CompanionAndQuickConsoleMediaTest {
    @Test
    fun `cardLabelsFor inserts Media after Artwork and CompanionSessionBus clamps to lastIndex`() {
        assertEquals(
            listOf("VITURE Beast", "Artwork", "Media", "Telemetry", "RA", "Controls"),
            cardLabelsFor(hasXrBeast = true),
        )
        assertEquals(
            listOf("Artwork", "Media", "Telemetry", "RA", "Controls"),
            cardLabelsFor(hasXrBeast = false),
        )

        val bus = CompanionSessionBus()
        bus.updateActiveCardIndex(99)
        assertEquals(4, bus.state.value.activeCardIndex)

        bus.updateState { it.copy(xrState = XrDeviceStateDto(isConnected = true)) }
        bus.updateActiveCardIndex(99)
        assertEquals(5, bus.state.value.activeCardIndex)
    }

    @Test
    fun `resolveQuickConsoleSections places MEDIA_NOW_PLAYING right after QUICK_TOGGLES when shown`() {
        assertEquals(
            listOf(
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.MEDIA_NOW_PLAYING,
                QuickConsoleSection.PC_STREAMING,
                QuickConsoleSection.DISPLAYS,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            resolveQuickConsoleSections(
                isScraping = false,
                showPcStreaming = true,
                showDisplays = true,
                showMedia = true,
            ),
        )
        assertEquals(
            listOf(
                QuickConsoleSection.QUICK_TOGGLES,
                QuickConsoleSection.DISPLAY_AUDIO,
            ),
            resolveQuickConsoleSections(
                isScraping = false,
                showPcStreaming = false,
                showDisplays = false,
            ),
        )
    }

    @Test
    fun `shouldShowCompanionMiniPlayer hides on Media tab, idle, blackout, yielded, and disconnected`() {
        assertTrue(shouldShowCompanionMiniPlayer(CompanionMode.IN_GAME, hasActiveSession = true, isOnMediaTab = false))
        assertTrue(shouldShowCompanionMiniPlayer(CompanionMode.BROWSING, hasActiveSession = true, isOnMediaTab = false))
        assertFalse(shouldShowCompanionMiniPlayer(CompanionMode.IN_GAME, hasActiveSession = true, isOnMediaTab = true))
        assertFalse(shouldShowCompanionMiniPlayer(CompanionMode.IN_GAME, hasActiveSession = false, isOnMediaTab = false))
        assertFalse(shouldShowCompanionMiniPlayer(CompanionMode.BLACKOUT, hasActiveSession = true, isOnMediaTab = false))
        assertFalse(shouldShowCompanionMiniPlayer(CompanionMode.YIELDED, hasActiveSession = true, isOnMediaTab = false))
        assertFalse(shouldShowCompanionMiniPlayer(CompanionMode.DISCONNECTED, hasActiveSession = true, isOnMediaTab = false))
    }

    @Test
    fun `shouldShowQuickConsoleMediaStrip respects enabled toggle across permission, idle, and active states`() {
        assertTrue(shouldShowQuickConsoleMediaStrip(MediaSessionSnapshot(), enabled = true))
        assertFalse(shouldShowQuickConsoleMediaStrip(MediaSessionSnapshot(), enabled = false))
        assertTrue(
            shouldShowQuickConsoleMediaStrip(
                MediaSessionSnapshot(
                    activeSession = MediaTrackSession("com.spotify.music", "Spotify", "Song", "Artist", "Album", isPlaying = true),
                ),
                enabled = true,
            ),
        )
        assertFalse(
            shouldShowQuickConsoleMediaStrip(
                MediaSessionSnapshot(
                    activeSession = MediaTrackSession("com.spotify.music", "Spotify", "Song", "Artist", "Album", isPlaying = true),
                ),
                enabled = false,
            ),
        )
        assertTrue(
            shouldShowQuickConsoleMediaStrip(
                MediaSessionSnapshot(headlessFallbackApp = PinnedMediaApp("com.spotify.music", "Spotify")),
            ),
        )
        assertTrue(
            shouldShowQuickConsoleMediaStrip(
                MediaSessionSnapshot(
                    hasNotificationAccess = true,
                    pinnedApps = listOf(PinnedMediaApp("com.spotify.music", "Spotify")),
                ),
            ),
        )
    }
}
