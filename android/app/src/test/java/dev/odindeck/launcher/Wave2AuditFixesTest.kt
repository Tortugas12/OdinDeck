package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.ClassifiedDisplay
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.shouldAllowBuiltInCompanion
import dev.odindeck.launcher.core.display.shouldHoldExternalDisplayDuringDisconnect
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.HostFocusState
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.InTreeDialogBackStack
import dev.odindeck.launcher.ui.components.isCompactPortraitWidth
import dev.odindeck.launcher.ui.components.isCompactWidth
import dev.odindeck.launcher.ui.components.resolveContextualHintBudget
import dev.odindeck.launcher.ui.components.resolveDisplaySafeZonePaddingDp
import dev.odindeck.launcher.ui.components.resolveRightPinnedHints
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.settings.SettingsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave2AuditFixesTest {
    @Test
    fun `GF-05 InTreeDialogBackStack dismisses LIFO and blocks global shortcuts while open`() {
        val stack = InTreeDialogBackStack()
        val dismissed = mutableListOf<String>()
        val t1 = stack.register { dismissed += "first" }
        val t2 = stack.register { dismissed += "second" }
        assertTrue(stack.hasOpenDialog)
        assertTrue(stack.dismissTop())
        assertEquals(listOf("second"), dismissed)
        stack.unregister(t2)
        assertTrue(stack.dismissTop())
        assertEquals(listOf("second", "first"), dismissed)
        stack.unregister(t1)
        assertFalse(stack.hasOpenDialog)

        var backCalled = false
        var tabSwitched = false
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.NEXT_TAB,
            navState = ConsoleNavState(),
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = { tabSwitched = true },
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCalled = true },
            onTabFeedback = {},
            onConfirmFeedback = {},
            hasInTreeDialog = true,
        )
        assertFalse("Global tab switch should be blocked behind in-tree SBS dialog", tabSwitched)
        assertFalse(backCalled)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.BACK,
            navState = ConsoleNavState(),
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCalled = true },
            onTabFeedback = {},
            onConfirmFeedback = {},
            hasInTreeDialog = true,
        )
        assertTrue("BACK should dismiss in-tree SBS dialog", backCalled)
    }

    @Test
    fun `GF-06 RECENTER_XR_ANCHOR calls onBack when XR anchor inactive or on nested screen`() {
        val nestedDetail = ConsoleNavReducer.openGameDetail(ConsoleNavState(), "game-1")
        var backCount = 0
        var recenterCount = 0

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = nestedDetail,
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCount++ },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCount++ },
            isXrAnchorActive = true,
        )
        assertEquals(1, backCount)
        assertEquals(0, recenterCount)

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = ConsoleNavState(),
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCount++ },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCount++ },
            isXrAnchorActive = false,
        )
        assertEquals(2, backCount)
        assertEquals(0, recenterCount)
    }

    @Test
    fun `GF-08 dismissTopModalLayer exits SettingsDrawerOverlay text edit before collapsing submenu`() {
        val editingModal =
            HostModalState(
                activeDrawer = ActiveDrawer.SETTINGS,
                settingsSubmenuCategory = SettingsCategory.ROMM,
                isSettingsDrawerEditing = true,
            )
        val afterFirstBack = HostNavCoordinator.dismissTopModalLayer(editingModal)
        assertFalse(afterFirstBack.isSettingsDrawerEditing)
        assertEquals(SettingsCategory.ROMM, afterFirstBack.settingsSubmenuCategory)

        val afterSecondBack = HostNavCoordinator.dismissTopModalLayer(afterFirstBack)
        assertEquals(null, afterSecondBack.settingsSubmenuCategory)
        assertEquals(ActiveDrawer.SETTINGS, afterSecondBack.activeDrawer)
    }

    @Test
    fun `UI-05 UI-08 UI-09 UI-11 safe-zone padding, Couch Mode 1_18x hint budget, and compact landscape width`() {
        assertEquals(32 to 20, resolveDisplaySafeZonePaddingDp(couchModeActive = true, isXr2dActive = false))
        assertEquals(24 to 16, resolveDisplaySafeZonePaddingDp(couchModeActive = false, isXr2dActive = true))
        assertEquals(0 to 0, resolveDisplaySafeZonePaddingDp(couchModeActive = false, isXr2dActive = false))

        assertEquals(3, resolveContextualHintBudget(screenWidthDp = 1280, fontScale = 1.18f))
        val rightPinned =
            listOf(
                GamepadHint("HOME", "Home", GamepadAction.GO_HOME),
                GamepadHint("START", "Quick", GamepadAction.QUICK_MENU),
            )
        val filtered = resolveRightPinnedHints(rightPinned, screenWidthDp = 1280, fontScale = 1.18f, hasActiveMedia = false)
        assertEquals(listOf(GamepadAction.QUICK_MENU), filtered.map { it.action })

        assertTrue(isCompactWidth(560))
        assertFalse(isCompactPortraitWidth(560, 360))
    }

    @Test
    fun `MD-02 MD-03 3-display companion override coexists with external and XR beats monitor`() {
        val main = DisplayDescriptor(0, "Built-in", 1920, 1080, 60f, 0, true, null)
        val companionOverride = DisplayDescriptor(2, "Custom Panel", 1280, 720, 60f, 8, null, null)
        val monitor = DisplayDescriptor(3, "Dell Monitor", 1920, 1080, 60f, 8, null, true)
        val xreal = DisplayDescriptor(4, "XREAL Air 2", 1920, 1080, 120f, 8, null, true)

        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(main, companionOverride, monitor, xreal),
                overrideDisplayId = 2,
            )
        assertEquals(2, inventory.selectedCompanion?.descriptor?.displayId)
        assertEquals(4, inventory.selectedExternal?.descriptor?.displayId)
        assertEquals(ExternalDisplayKind.XR_GLASSES, inventory.externalKind)

        assertTrue(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = inventory.selectedCompanion,
                selectedExternal = inventory.selectedExternal,
                hasExplicitCompanionOverride = true,
            ),
        )
    }

    @Test
    fun `MD-05 MD-06 non-XR monitor unplug skips grace and TCL RayNeo or XREAL classifies as XR_GLASSES`() {
        assertFalse(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 3,
                inventoryExternalDisplayId = null,
                bypassGrace = false,
                isXrSessionActive = false,
            ),
        )
        assertTrue(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 3,
                inventoryExternalDisplayId = null,
                bypassGrace = false,
                isXrSessionActive = true,
            ),
        )

        val rayNeo = DisplayDescriptor(5, "TCL RayNeo Air 2", 1920, 1080, 120f, 8, null, true)
        val xrealByUsb = DisplayDescriptor(6, "HDMI Output", 1920, 1080, 60f, 8, null, true)
        assertEquals(
            ExternalDisplayKind.XR_GLASSES,
            UsbDisplayDetector.detectExternalDisplayKind(rayNeo, emptySet()),
        )
        assertEquals(
            ExternalDisplayKind.XR_GLASSES,
            UsbDisplayDetector.detectExternalDisplayKind(xrealByUsb, setOf(UsbDisplayDetector.XREAL_USB_VENDOR_ID to 0x0428)),
        )
        assertEquals(
            ExternalDisplayKind.XR_GLASSES,
            UsbDisplayDetector.detectExternalDisplayKind(xrealByUsb, setOf(UsbDisplayDetector.ROKID_USB_VENDOR_ID to 0x1001)),
        )
    }
}
