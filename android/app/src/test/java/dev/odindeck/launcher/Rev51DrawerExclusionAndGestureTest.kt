package dev.odindeck.launcher

import android.view.KeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.HintBarAnchors
import dev.odindeck.launcher.ui.HostFocusState
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.input.EdgeSwipeOutcome
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.SystemBackAction
import dev.odindeck.launcher.ui.input.classifyEdgeSwipe
import dev.odindeck.launcher.ui.input.isEdgeSwipePointerBlocked
import dev.odindeck.launcher.ui.input.resolveEdgeSwipePass
import dev.odindeck.launcher.ui.input.resolveSystemBackAction
import dev.odindeck.launcher.ui.resolveSettingsCategoryForSection
import dev.odindeck.launcher.ui.settings.SettingsCategory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev51DrawerExclusionAndGestureTest {
    @Test
    fun `4-edge drawer toggles strictly replace active drawer and clear nested sub-overlays`() {
        var modal = HostModalState()

        modal = HostNavCoordinator.toggleMediaDrawerModal(modal)
        assertEquals(ActiveDrawer.MEDIA, modal.activeDrawer)
        assertTrue(modal.showMediaDrawer)
        assertFalse(modal.showAppsOrOthers(ActiveDrawer.MEDIA))

        modal = modal.copy(showEditMediaSources = true)
        modal = HostNavCoordinator.toggleSettingsDrawerModal(modal, SettingsCategory.APPEARANCE)
        assertEquals(ActiveDrawer.SETTINGS, modal.activeDrawer)
        assertTrue(modal.showSettingsDrawer)
        assertFalse(modal.showEditMediaSources)
        assertEquals(SettingsCategory.APPEARANCE, modal.settingsSubmenuCategory)

        modal = HostNavCoordinator.toggleQuickDrawerModal(modal)
        assertEquals(ActiveDrawer.QUICK_CONSOLE, modal.activeDrawer)
        assertTrue(modal.showQuickDrawer)
        assertNull(modal.settingsSubmenuCategory)

        modal = HostNavCoordinator.toggleAppDrawerModal(modal)
        assertEquals(ActiveDrawer.APPS, modal.activeDrawer)
        assertTrue(modal.showAppDrawer)

        modal = HostNavCoordinator.toggleAppDrawerModal(modal)
        assertNull(modal.activeDrawer)
        assertFalse(modal.hasDrawerOpen)
    }

    @Test
    fun `toggleSettingsDrawerModal updates initialCategory when already open or closes when null`() {
        val openRail = HostNavCoordinator.toggleSettingsDrawerModal(HostModalState())
        assertEquals(ActiveDrawer.SETTINGS, openRail.activeDrawer)
        assertNull(openRail.settingsSubmenuCategory)

        val openSubmenu = HostNavCoordinator.toggleSettingsDrawerModal(openRail, SettingsCategory.XR_DISPLAY)
        assertEquals(ActiveDrawer.SETTINGS, openSubmenu.activeDrawer)
        assertEquals(SettingsCategory.XR_DISPLAY, openSubmenu.settingsSubmenuCategory)

        val closed = HostNavCoordinator.toggleSettingsDrawerModal(openSubmenu)
        assertNull(closed.activeDrawer)
        assertNull(closed.settingsSubmenuCategory)
    }

    @Test
    fun `dismissTopModalLayer peels nested sub-overlays before primary activeDrawer`() {
        val appItem = InstalledAppItem(packageName = "com.example.app", label = "Example", icon = null)
        val mediaWithSubmenu =
            HostModalState(
                activeDrawer = ActiveDrawer.MEDIA,
                showEditMediaSources = true,
                menuApp = appItem,
            )

        val afterMenuApp = HostNavCoordinator.dismissTopModalLayer(mediaWithSubmenu)
        assertNull(afterMenuApp.menuApp)
        assertTrue(afterMenuApp.showEditMediaSources)
        assertEquals(ActiveDrawer.MEDIA, afterMenuApp.activeDrawer)

        val afterEditSources = HostNavCoordinator.dismissTopModalLayer(afterMenuApp)
        assertFalse(afterEditSources.showEditMediaSources)
        assertEquals(ActiveDrawer.MEDIA, afterEditSources.activeDrawer)

        val afterMediaDrawer = HostNavCoordinator.dismissTopModalLayer(afterEditSources)
        assertNull(afterMediaDrawer.activeDrawer)
        assertFalse(afterMediaDrawer.hasAnyOpen)

        val settingsWithSubmenu =
            HostModalState(
                activeDrawer = ActiveDrawer.SETTINGS,
                settingsSubmenuCategory = SettingsCategory.JELLYFIN,
            )
        val afterSubmenu = HostNavCoordinator.dismissTopModalLayer(settingsWithSubmenu)
        assertNull(afterSubmenu.settingsSubmenuCategory)
        assertEquals(ActiveDrawer.SETTINGS, afterSubmenu.activeDrawer)

        val afterSettingsDrawer = HostNavCoordinator.dismissTopModalLayer(afterSubmenu)
        assertNull(afterSettingsDrawer.activeDrawer)
    }

    @Test
    fun `L3 and R3 map to APP_DRAWER and MEDIA_OVERLAY and toggle drawers`() {
        assertEquals(GamepadAction.APP_DRAWER, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_THUMBL, false))
        assertEquals(GamepadAction.MEDIA_OVERLAY, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_THUMBR, false))
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.APP_DRAWER, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.MEDIA_OVERLAY, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.ACTION_DOWN, 0, false),
        )

        var modal = HostModalState()
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.MEDIA_OVERLAY,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = modal,
            onUpdateNav = {},
            onUpdateModal = { modal = it },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertEquals(ActiveDrawer.MEDIA, modal.activeDrawer)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.SETTINGS_DRAWER,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = modal,
            onUpdateNav = {},
            onUpdateModal = { modal = it },
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
        )
        assertEquals(ActiveDrawer.SETTINGS, modal.activeDrawer)

        val buttons = HintBarAnchors.globalRight.map { it.button }
        assertTrue(listOf("L3", "R3", "Select", "Start", "Home").all { it in buttons })
    }

    @Test
    fun `L1 and R1 route to media tracks when Media drawer is active without Edit popup`() {
        val mediaModal = HostModalState(activeDrawer = ActiveDrawer.MEDIA)
        var prevCount = 0
        var nextCount = 0

        listOf(GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB).forEach { action ->
            HostNavCoordinator.handleGlobalGamepadAction(
                action = action,
                navState = ConsoleNavState(showOnboarding = false),
                focusState = HostFocusState(),
                modalState = mediaModal,
                onUpdateNav = {},
                onUpdateModal = {},
                onResetSettingsFocus = {},
                onBack = {},
                onTabFeedback = {},
                onConfirmFeedback = {},
                onMediaPrevTrack = { prevCount++ },
                onMediaNextTrack = { nextCount++ },
            )
        }
        assertEquals(1, prevCount)
        assertEquals(1, nextCount)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.PREV_TAB,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = mediaModal.copy(showEditMediaSources = true),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = {},
            onConfirmFeedback = {},
            onMediaPrevTrack = { prevCount++ },
            onMediaNextTrack = { nextCount++ },
        )
        assertEquals(1, prevCount)
    }

    @Test
    fun `classifyEdgeSwipe opens from 4 edge bands and ignores center slider or list drags`() {
        val w = 1920f
        val h = 1080f
        val band = 88f
        val threshold = 112f

        assertEquals(
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.MEDIA),
            classifyEdgeSwipe(500f, 20f, 10f, 140f, w, h, band, threshold, null),
        )
        assertEquals(
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.APPS),
            classifyEdgeSwipe(500f, h - 20f, 5f, -150f, w, h, band, threshold, null),
        )
        assertEquals(
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.QUICK_CONSOLE),
            classifyEdgeSwipe(w - 20f, 500f, -150f, 10f, w, h, band, threshold, null),
        )
        assertEquals(
            EdgeSwipeOutcome.OpenDrawer(ActiveDrawer.SETTINGS),
            classifyEdgeSwipe(20f, 500f, 150f, 10f, w, h, band, threshold, null),
        )

        // Center drags must never open drawers (protects sliders, carousels, and lists)
        assertNull(classifyEdgeSwipe(500f, 500f, 200f, 0f, w, h, band, threshold, null))
        assertNull(classifyEdgeSwipe(500f, 500f, 0f, 200f, w, h, band, threshold, null))

        // Diagonal / non-dominant or below-threshold swipes are ignored
        assertNull(classifyEdgeSwipe(20f, 500f, 150f, 130f, w, h, band, threshold, null))
        assertNull(classifyEdgeSwipe(20f, 500f, 80f, 0f, w, h, band, threshold, null))
        assertNull(classifyEdgeSwipe(20f, 500f, 150f, 0f, 0f, h, band, threshold, null))
    }

    @Test
    fun `classifyEdgeSwipe dismisses active drawer only on opposite directional swipe`() {
        val w = 1920f
        val h = 1080f
        val band = 88f
        val threshold = 112f

        assertEquals(
            EdgeSwipeOutcome.DismissDrawer,
            classifyEdgeSwipe(500f, 300f, 0f, -140f, w, h, band, threshold, ActiveDrawer.MEDIA),
        )
        assertNull(classifyEdgeSwipe(500f, 300f, 0f, 140f, w, h, band, threshold, ActiveDrawer.MEDIA))

        assertEquals(
            EdgeSwipeOutcome.DismissDrawer,
            classifyEdgeSwipe(500f, 600f, 0f, 140f, w, h, band, threshold, ActiveDrawer.APPS),
        )
        assertNull(classifyEdgeSwipe(500f, 600f, 0f, -140f, w, h, band, threshold, ActiveDrawer.APPS))

        assertEquals(
            EdgeSwipeOutcome.DismissDrawer,
            classifyEdgeSwipe(1200f, 500f, 140f, 0f, w, h, band, threshold, ActiveDrawer.QUICK_CONSOLE),
        )
        assertNull(classifyEdgeSwipe(1200f, 500f, -140f, 0f, w, h, band, threshold, ActiveDrawer.QUICK_CONSOLE))

        assertEquals(
            EdgeSwipeOutcome.DismissDrawer,
            classifyEdgeSwipe(300f, 500f, -140f, 0f, w, h, band, threshold, ActiveDrawer.SETTINGS),
        )
        assertNull(classifyEdgeSwipe(300f, 500f, 140f, 0f, w, h, band, threshold, ActiveDrawer.SETTINGS))
    }

    @Test
    fun `resolveSettingsCategoryForSection maps deep-link section keys to SettingsCategory`() {
        assertEquals(SettingsCategory.JELLYFIN, resolveSettingsCategoryForSection(ConsoleNavState.SECTION_JELLYFIN))
        assertEquals(SettingsCategory.ROMM, resolveSettingsCategoryForSection(ConsoleNavState.SECTION_ROMM))
        assertEquals(
            SettingsCategory.STREAMING_SERVICES,
            resolveSettingsCategoryForSection(ConsoleNavState.SECTION_PC_STREAMING),
        )
        assertEquals(
            SettingsCategory.STREAMING_SERVICES,
            resolveSettingsCategoryForSection(ConsoleNavState.SECTION_STREAMING_SERVICES),
        )
    }

    @Test
    fun `edge swipe pointer guard always blocks consumed or released pointers and uses Initial pass on bottom edge`() {
        // F-01: consumed pointer events (sliders, scrollable lists) are always blocked
        assertTrue(isEdgeSwipePointerBlocked(pressed = true, isConsumed = true))
        assertTrue(isEdgeSwipePointerBlocked(pressed = false, isConsumed = false))
        assertTrue(isEdgeSwipePointerBlocked(pressed = false, isConsumed = true))
        assertFalse(isEdgeSwipePointerBlocked(pressed = true, isConsumed = false))

        // F-15: bottom-edge open uses Initial pass so LazyColumn does not swallow upward swipe
        val h = 1080f
        val band = 88f
        assertEquals(
            PointerEventPass.Initial,
            resolveEdgeSwipePass(activeDrawer = null, startY = h - 20f, heightPx = h, edgeBandPx = band),
        )
        assertEquals(
            PointerEventPass.Main,
            resolveEdgeSwipePass(activeDrawer = null, startY = 20f, heightPx = h, edgeBandPx = band),
        )
        assertEquals(
            PointerEventPass.Main,
            resolveEdgeSwipePass(activeDrawer = null, startY = h / 2f, heightPx = h, edgeBandPx = band),
        )
        assertEquals(
            PointerEventPass.Main,
            resolveEdgeSwipePass(activeDrawer = ActiveDrawer.APPS, startY = h - 20f, heightPx = h, edgeBandPx = band),
        )
    }

    @Test
    fun `KEYCODE_BACK is dedicated back while L3+R3 recenter fires even over open drawers`() {
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true, hasOpenModal = true),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true, hasOpenModal = true),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true, hasOpenModal = false),
        )

        var backCount = 0
        var recenterCount = 0
        val openModal = HostModalState(activeDrawer = ActiveDrawer.MEDIA, showEditMediaSources = true)
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = openModal,
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCount++ },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCount++ },
        )
        assertEquals(0, backCount)
        assertEquals(1, recenterCount)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.BACK,
            navState = ConsoleNavState(showOnboarding = false),
            focusState = HostFocusState(),
            modalState = openModal,
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCount++ },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCount++ },
        )
        assertEquals(1, backCount)
        assertEquals(1, recenterCount)
    }

    private fun HostModalState.showAppsOrOthers(expected: ActiveDrawer): Boolean =
        when (expected) {
            ActiveDrawer.MEDIA -> showAppDrawer || showQuickDrawer || showSettingsDrawer
            ActiveDrawer.APPS -> showMediaDrawer || showQuickDrawer || showSettingsDrawer
            ActiveDrawer.QUICK_CONSOLE -> showMediaDrawer || showAppDrawer || showSettingsDrawer
            ActiveDrawer.SETTINGS -> showMediaDrawer || showAppDrawer || showQuickDrawer
        }
}
