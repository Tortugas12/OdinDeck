package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.config.StreamingOnlyMode
import dev.odindeck.launcher.core.config.StreamingOnlyPolicy
import dev.odindeck.launcher.ui.components.FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP
import dev.odindeck.launcher.ui.components.FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP
import dev.odindeck.launcher.ui.components.FloatingDockEntries
import dev.odindeck.launcher.ui.components.OdinWindowWidthClass
import dev.odindeck.launcher.ui.components.resolveAdaptiveGridColumns
import dev.odindeck.launcher.ui.components.resolveAdaptiveHorizontalPaddingDp
import dev.odindeck.launcher.ui.components.resolveAdaptiveMaxContentWidthDp
import dev.odindeck.launcher.ui.components.resolveAdaptiveWindowWidthClass
import dev.odindeck.launcher.ui.components.resolveFloatingDockItemHeightDp
import dev.odindeck.launcher.ui.components.shouldShowFloatingBottomDock
import dev.odindeck.launcher.ui.input.InputModality
import dev.odindeck.launcher.ui.input.InputModalityTracker
import dev.odindeck.launcher.ui.input.resolveMinInteractiveTargetDp
import dev.odindeck.launcher.ui.jellyfin.PlayerDoubleTapZone
import dev.odindeck.launcher.ui.jellyfin.PlayerVerticalSwipeZone
import dev.odindeck.launcher.ui.jellyfin.classifyPlayerDoubleTapZone
import dev.odindeck.launcher.ui.jellyfin.classifyPlayerVerticalSwipeZone
import dev.odindeck.launcher.ui.jellyfin.computeAdjustedNormalizedLevel
import dev.odindeck.launcher.ui.jellyfin.formatGesturePercentLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletAndTouchControlsHeliumTest {
    @Test
    fun `adaptive width classes and grid columns scale across handheld and tablet sizes`() {
        assertEquals(OdinWindowWidthClass.COMPACT, resolveAdaptiveWindowWidthClass(412))
        assertEquals(OdinWindowWidthClass.MEDIUM, resolveAdaptiveWindowWidthClass(720))
        assertEquals(OdinWindowWidthClass.EXPANDED, resolveAdaptiveWindowWidthClass(1024))
        assertEquals(OdinWindowWidthClass.LARGE, resolveAdaptiveWindowWidthClass(1440))

        // Portrait phone / narrow split-screen
        assertEquals(3, resolveAdaptiveGridColumns(412, isLandscape = false, preferredColumns = 6))
        assertEquals(2, resolveAdaptiveGridColumns(412, isLandscape = false, preferredColumns = 6, isSystemsScreen = true))

        // Portrait / split-screen tablet
        assertEquals(3, resolveAdaptiveGridColumns(720, isLandscape = false, preferredColumns = 6))
        assertEquals(3, resolveAdaptiveGridColumns(720, isLandscape = false, preferredColumns = 6, isSystemsScreen = true))

        // Wide landscape tablet
        assertEquals(6, resolveAdaptiveGridColumns(1024, isLandscape = true, preferredColumns = 6))
        assertEquals(5, resolveAdaptiveGridColumns(1024, isLandscape = true, preferredColumns = 6, isSystemsScreen = true))
        assertTrue(resolveAdaptiveGridColumns(1440, isLandscape = true, preferredColumns = 5) >= 6)

        // Centered max width and proportional padding
        assertNull(resolveAdaptiveMaxContentWidthDp(OdinWindowWidthClass.COMPACT))
        assertEquals(1360, resolveAdaptiveMaxContentWidthDp(OdinWindowWidthClass.LARGE))
        assertEquals(14, resolveAdaptiveHorizontalPaddingDp(OdinWindowWidthClass.COMPACT))
        assertEquals(32, resolveAdaptiveHorizontalPaddingDp(OdinWindowWidthClass.LARGE))
    }

    @Test
    fun `input modality tracker bumps hit targets to 48dp for touch`() {
        InputModalityTracker.resetForTest(InputModality.GAMEPAD)
        assertEquals(40, resolveMinInteractiveTargetDp(InputModalityTracker.lastModality.value))

        InputModalityTracker.onTouchInput()
        assertEquals(InputModality.TOUCH, InputModalityTracker.lastModality.value)
        assertEquals(48, resolveMinInteractiveTargetDp(InputModalityTracker.lastModality.value))

        InputModalityTracker.onGamepadInput()
        assertEquals(InputModality.GAMEPAD, InputModalityTracker.lastModality.value)
        assertEquals(40, resolveMinInteractiveTargetDp(InputModalityTracker.lastModality.value))
    }

    @Test
    fun `streaming only policy hides empty rom tabs and preserves jellyfin and artemis`() {
        assertTrue(
            StreamingOnlyPolicy.isStreamingOnlyActive(
                mode = StreamingOnlyMode.AUTO,
                hasRommConfigured = false,
                hasLocalRoms = false,
                hasEmulatorsConfigured = false,
            ),
        )
        assertFalse(
            StreamingOnlyPolicy.isStreamingOnlyActive(
                mode = StreamingOnlyMode.AUTO,
                hasRommConfigured = true,
                hasLocalRoms = false,
                hasEmulatorsConfigured = false,
            ),
        )
        assertTrue(
            StreamingOnlyPolicy.isStreamingOnlyActive(
                mode = StreamingOnlyMode.FORCE_STREAMING_ONLY,
                hasRommConfigured = true,
                hasLocalRoms = true,
                hasEmulatorsConfigured = true,
            ),
        )
        assertFalse(
            StreamingOnlyPolicy.isStreamingOnlyActive(
                mode = StreamingOnlyMode.FORCE_SHOW_ALL,
                hasRommConfigured = false,
                hasLocalRoms = false,
                hasEmulatorsConfigured = false,
            ),
        )

        val filtered =
            StreamingOnlyPolicy.filterTabs(
                baseTabs =
                    listOf(
                        ConsoleTab.HOME,
                        ConsoleTab.ALL_GAMES,
                        ConsoleTab.SYSTEMS,
                        ConsoleTab.STREAMING,
                        ConsoleTab.MEDIA,
                        ConsoleTab.DOWNLOADS,
                    ),
                streamingOnlyActive = true,
                hasJellyfinDownloads = false,
                hasSeerrActive = false,
                hasRedumpActive = false,
            )
        assertEquals(listOf(ConsoleTab.HOME, ConsoleTab.STREAMING, ConsoleTab.MEDIA), filtered)

        val fallback =
            StreamingOnlyPolicy.filterTabs(
                baseTabs = listOf(ConsoleTab.ALL_GAMES, ConsoleTab.SYSTEMS),
                streamingOnlyActive = true,
                hasJellyfinDownloads = false,
                hasSeerrActive = false,
                hasRedumpActive = false,
            )
        assertEquals(listOf(ConsoleTab.HOME), fallback)

        assertFalse(StreamingOnlyPolicy.shouldShowDownloadQueueBadge(2, streamingOnlyActive = true, hasJellyfinDownloads = false))
        assertTrue(StreamingOnlyPolicy.shouldShowDownloadQueueBadge(2, streamingOnlyActive = true, hasJellyfinDownloads = true))
        assertTrue(StreamingOnlyPolicy.shouldShowDownloadQueueBadge(1, streamingOnlyActive = false, hasJellyfinDownloads = false))
    }

    @Test
    fun `floating bottom dock has 4 entries and hides in active playback or blocking views`() {
        assertEquals(4, FloatingDockEntries.size)
        assertEquals(
            setOf(ActiveDrawer.MEDIA, ActiveDrawer.APPS, ActiveDrawer.QUICK_CONSOLE, ActiveDrawer.SETTINGS),
            FloatingDockEntries.map { it.drawer }.toSet(),
        )
        assertEquals(FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP, resolveFloatingDockItemHeightDp(InputModality.TOUCH))
        assertEquals(FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP, resolveFloatingDockItemHeightDp(InputModality.GAMEPAD))
        assertTrue(resolveFloatingDockItemHeightDp(InputModality.TOUCH) >= 48)

        assertTrue(
            shouldShowFloatingBottomDock(
                showOnboarding = false,
                isSettingsOpen = false,
                isMediaPlayerActive = false,
                isOskOpen = false,
                hasBlockingDialog = false,
                spatial3dActive = false,
            ),
        )
        assertFalse(
            shouldShowFloatingBottomDock(
                showOnboarding = false,
                isSettingsOpen = false,
                isMediaPlayerActive = true,
                isOskOpen = false,
                hasBlockingDialog = false,
                spatial3dActive = false,
            ),
        )
        assertFalse(
            shouldShowFloatingBottomDock(
                showOnboarding = true,
                isSettingsOpen = false,
                isMediaPlayerActive = false,
                isOskOpen = false,
                hasBlockingDialog = false,
                spatial3dActive = false,
            ),
        )
    }

    @Test
    fun `tab carousel pager clamps dynamic tab shrinkage safely`() {
        val shrunk = listOf(ConsoleTab.HOME, ConsoleTab.STREAMING, ConsoleTab.MEDIA)
        assertEquals(0, resolveSafePagerPage(ConsoleTab.SYSTEMS, shrunk, fallbackPage = 0))
        assertEquals(2, resolveSafePagerPage(ConsoleTab.SYSTEMS, shrunk, fallbackPage = 9))
        assertEquals(1, resolveSafePagerPage(ConsoleTab.STREAMING, shrunk, fallbackPage = 0))
        assertEquals(0, resolveSafePagerPage(ConsoleTab.HOME, emptyList(), fallbackPage = 3))

        val rootNav = ConsoleNavState(activeTab = ConsoleTab.HOME)
        assertTrue(shouldEnableTabPagerSwipe(visibleTabCount = 3, navState = rootNav, hasModalOpen = false, spatial3dActive = false))
        assertFalse(shouldEnableTabPagerSwipe(visibleTabCount = 1, navState = rootNav, hasModalOpen = false, spatial3dActive = false))
        assertFalse(shouldEnableTabPagerSwipe(visibleTabCount = 3, navState = rootNav, hasModalOpen = true, spatial3dActive = false))
    }

    @Test
    fun `player touch gestures exclude system edges and clamp brightness and volume`() {
        val w = 1200f
        val h = 720f
        val edge = 80f

        assertNull(classifyPlayerVerticalSwipeZone(startX = 20f, startY = 300f, widthPx = w, heightPx = h, edgeExclusionPx = edge))
        assertNull(classifyPlayerVerticalSwipeZone(startX = w - 20f, startY = 300f, widthPx = w, heightPx = h, edgeExclusionPx = edge))
        assertNull(classifyPlayerVerticalSwipeZone(startX = 300f, startY = 20f, widthPx = w, heightPx = h, edgeExclusionPx = edge))
        assertNull(classifyPlayerVerticalSwipeZone(startX = 300f, startY = h - 20f, widthPx = w, heightPx = h, edgeExclusionPx = edge))

        assertEquals(
            PlayerVerticalSwipeZone.BRIGHTNESS,
            classifyPlayerVerticalSwipeZone(startX = 250f, startY = 360f, widthPx = w, heightPx = h, edgeExclusionPx = edge),
        )
        assertEquals(
            PlayerVerticalSwipeZone.VOLUME,
            classifyPlayerVerticalSwipeZone(startX = 900f, startY = 360f, widthPx = w, heightPx = h, edgeExclusionPx = edge),
        )

        assertEquals(PlayerDoubleTapZone.LEFT_SEEK, classifyPlayerDoubleTapZone(200f, w, edge))
        assertEquals(PlayerDoubleTapZone.CENTER_TOGGLE, classifyPlayerDoubleTapZone(600f, w, edge))
        assertEquals(PlayerDoubleTapZone.RIGHT_SEEK, classifyPlayerDoubleTapZone(1000f, w, edge))
        assertNull(classifyPlayerDoubleTapZone(10f, w, edge))

        val raised = computeAdjustedNormalizedLevel(0.4f, dragDeltaY = -200f, heightPx = h)
        assertTrue(raised > 0.4f)
        assertEquals(1f, computeAdjustedNormalizedLevel(0.9f, dragDeltaY = -1000f, heightPx = h), 0.0001f)
        assertEquals(0f, computeAdjustedNormalizedLevel(0.1f, dragDeltaY = 1000f, heightPx = h), 0.0001f)

        assertEquals("Brightness 75%", formatGesturePercentLabel(PlayerVerticalSwipeZone.BRIGHTNESS, 0.75f))
        assertEquals("Volume 40%", formatGesturePercentLabel(PlayerVerticalSwipeZone.VOLUME, 0.4f))
        assertNotNull(formatGesturePercentLabel(PlayerVerticalSwipeZone.VOLUME, 1.5f))
    }
}
