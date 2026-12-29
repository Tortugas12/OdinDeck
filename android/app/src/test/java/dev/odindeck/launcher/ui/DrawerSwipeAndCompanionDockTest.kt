package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.ui.components.isCompanionHostingDock
import dev.odindeck.launcher.ui.input.DrawerOverscrollTracker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DrawerSwipeAndCompanionDockTest {
    @Test
    fun `pulling past the end of a list closes top and bottom drawers toward their own edge`() {
        val apps = DrawerOverscrollTracker(ActiveDrawer.APPS, thresholdPx = 100f)
        apps.onPointerDown()
        assertFalse(apps.onScroll(consumedY = 0f, availableY = 60f))
        assertTrue(apps.onScroll(consumedY = 0f, availableY = 60f))
        assertFalse(apps.onScroll(consumedY = 0f, availableY = 200f))

        val menu = DrawerOverscrollTracker(ActiveDrawer.QUICK_CONSOLE, thresholdPx = 100f)
        menu.onPointerDown()
        assertFalse(menu.onScroll(consumedY = 0f, availableY = 150f))
        menu.onPointerDown()
        assertTrue(menu.onScroll(consumedY = 0f, availableY = -150f))
    }

    @Test
    fun `list scrolling, gamepad scrolling, and side drawers never close from overscroll`() {
        val apps = DrawerOverscrollTracker(ActiveDrawer.APPS, thresholdPx = 100f)
        assertFalse(apps.onScroll(consumedY = 0f, availableY = 500f))

        apps.onPointerDown()
        assertFalse(apps.onScroll(consumedY = 40f, availableY = 0f))
        assertFalse(apps.onScroll(consumedY = 0f, availableY = 500f))

        apps.onPointerDown()
        apps.onPointerUp()
        assertFalse(apps.onScroll(consumedY = 0f, availableY = 500f))

        val settings = DrawerOverscrollTracker(ActiveDrawer.SETTINGS, thresholdPx = 100f)
        settings.onPointerDown()
        assertFalse(settings.onScroll(consumedY = 0f, availableY = 500f))
        assertFalse(settings.onScroll(consumedY = 0f, availableY = -900f))
    }

    @Test
    fun `companion hosts the dock only while browsing with OdinDeck on an external display`() {
        val external = CompanionDisplayState(mode = CompanionMode.BROWSING, isExternalMainActivityShowing = true)
        assertTrue(isCompanionHostingDock(external))
        assertTrue(
            isCompanionHostingDock(external.copy(isExternalMainActivityShowing = false, isExternalMainPresentationShowing = true)),
        )
        assertFalse(isCompanionHostingDock(external.copy(mode = CompanionMode.IN_GAME)))
        assertFalse(isCompanionHostingDock(external.copy(mode = CompanionMode.BLACKOUT)))
        assertFalse(isCompanionHostingDock(external.copy(isExternalMainActivityShowing = false)))
    }

    @Test
    fun `tab swipe works inside a console folder but not in game details or behind a drawer`() {
        val catalog = ConsoleNavReducer.openSystemCatalog(ConsoleNavState(showOnboarding = false), "snes")
        assertTrue(shouldEnableCatalogTabSwipe(3, catalog, hasModalOpen = false, spatial3dActive = false))
        assertFalse(shouldEnableCatalogTabSwipe(1, catalog, hasModalOpen = false, spatial3dActive = false))
        assertFalse(shouldEnableCatalogTabSwipe(3, catalog, hasModalOpen = true, spatial3dActive = false))
        assertFalse(shouldEnableCatalogTabSwipe(3, catalog, hasModalOpen = false, spatial3dActive = true))
        val detail = ConsoleNavReducer.openGameDetail(catalog, "game")
        assertFalse(shouldEnableCatalogTabSwipe(3, detail, hasModalOpen = false, spatial3dActive = false))
    }

    @Test
    fun `dock selection opens, switches, and closes drawers`() {
        val opened = resolveDockSelection(HostModalState(), ActiveDrawer.APPS)
        assertEquals(ActiveDrawer.APPS, opened.activeDrawer)
        val switched = resolveDockSelection(opened, ActiveDrawer.SETTINGS)
        assertEquals(ActiveDrawer.SETTINGS, switched.activeDrawer)
        assertNull(resolveDockSelection(switched, ActiveDrawer.SETTINGS).activeDrawer)
    }
}
