package dev.odindeck.launcher

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.media.MediaTrackSession
import dev.odindeck.launcher.core.media.PinnedMediaApp
import dev.odindeck.launcher.ui.companion.cardLabelsFor
import dev.odindeck.launcher.ui.companion.shouldShowCompanionMiniPlayer
import dev.odindeck.launcher.ui.components.QuickConsoleSection
import dev.odindeck.launcher.ui.components.buildEditableMediaSources
import dev.odindeck.launcher.ui.components.buildMediaSourcePills
import dev.odindeck.launcher.ui.components.formatMediaDuration
import dev.odindeck.launcher.ui.components.moveMediaSourceOrder
import dev.odindeck.launcher.ui.components.resolveMediaCardBadgeText
import dev.odindeck.launcher.ui.components.resolveQuickConsoleSections
import dev.odindeck.launcher.ui.components.resolveSkipIcons
import dev.odindeck.launcher.ui.components.shouldShowQuickConsoleMediaStrip
import dev.odindeck.launcher.ui.components.toggleMediaSourceEnabled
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

    @Test
    fun `MediaOverlayCard builds source pills, resolves wake badges, and formats durations`() {
        val snapshot =
            MediaSessionSnapshot(
                hasNotificationAccess = true,
                activeSession = MediaTrackSession("com.spotify.music", "Spotify", "Track", "Artist", "Album", isPlaying = true),
                availableSessions =
                    listOf(
                        MediaTrackSession("com.spotify.music", "Spotify", "Track", "Artist", "Album", isPlaying = true),
                    ),
                pinnedApps =
                    listOf(
                        PinnedMediaApp("com.spotify.music", "Spotify"),
                        PinnedMediaApp("com.overdrive.mobile.android.libby", "Libby"),
                    ),
            )
        val pills = buildMediaSourcePills(snapshot, selectedPackageName = "com.spotify.music")
        assertEquals(listOf("com.spotify.music", "com.overdrive.mobile.android.libby"), pills.map { it.packageName })
        assertTrue(pills[0].isSelected)
        assertTrue(pills[0].isPlaying)
        assertFalse(pills[1].hasLiveSession)

        assertEquals(
            "Waking Libby…",
            resolveMediaCardBadgeText(
                activeSession = snapshot.activeSession,
                wakingPackage = "com.overdrive.mobile.android.libby",
                wakingLabel = "Libby",
                wakeTimedOutForPackage = null,
                targetLabel = "Libby",
            ),
        )
        assertEquals("Playing", resolveMediaCardBadgeText(snapshot.activeSession, null, null, null, "Spotify"))
        assertEquals("Tap Open Libby", resolveMediaCardBadgeText(null, null, null, "com.overdrive.mobile.android.libby", "Libby"))
        assertEquals("1:05", formatMediaDuration(65_000L))
        assertEquals("1:02:03", formatMediaDuration(3_723_000L))
    }

    @Test
    fun `EditMediaSourcesPopup reorders, resolves dynamic skip badges, and guards last enabled source`() {
        val installed =
            mapOf(
                "com.spotify.music" to "Spotify",
                "com.overdrive.mobile.android.libby" to "Libby",
            )
        val rows =
            buildEditableMediaSources(
                storedPinnedPackages = listOf("com.spotify.music"),
                installedLabels = installed,
                skipIntervalsByPackage = mapOf("com.overdrive.mobile.android.libby" to 60),
            )
        assertEquals(30, rows.first { it.packageName == "com.spotify.music" }.skipSeconds)
        assertEquals(60, rows.first { it.packageName == "com.overdrive.mobile.android.libby" }.skipSeconds)

        val reordered = moveMediaSourceOrder(listOf("a", "b", "c"), "c", -1)
        assertEquals(listOf("a", "c", "b"), reordered)

        val (afterDisable, blockedSingle) = toggleMediaSourceEnabled(listOf("com.spotify.music"), "com.spotify.music", false)
        assertTrue(blockedSingle)
        assertEquals(listOf("com.spotify.music"), afterDisable)

        val (afterDisableTwo, blockedTwo) =
            toggleMediaSourceEnabled(listOf("com.spotify.music", "com.overdrive.mobile.android.libby"), "com.spotify.music", false)
        assertFalse(blockedTwo)
        assertEquals(listOf("com.overdrive.mobile.android.libby"), afterDisableTwo)
    }

    @Test
    fun `resolveSkipIcons maps 10, 30, and 15 or 60 to matching replay and forward icons`() {
        assertEquals(Icons.Rounded.Replay10 to Icons.Rounded.Forward10, resolveSkipIcons(10))
        assertEquals(Icons.Rounded.Replay30 to Icons.Rounded.Forward30, resolveSkipIcons(30))
        assertEquals(Icons.Rounded.Replay to Icons.AutoMirrored.Rounded.Forward, resolveSkipIcons(15))
        assertEquals(Icons.Rounded.Replay to Icons.AutoMirrored.Rounded.Forward, resolveSkipIcons(60))
    }
}
