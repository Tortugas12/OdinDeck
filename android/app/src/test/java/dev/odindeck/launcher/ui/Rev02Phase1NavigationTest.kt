package dev.odindeck.launcher.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Rev02Phase1NavigationTest {
    @Test
    fun `console tab order matches exact 7-tab rev_02 specification`() {
        val labels = ConsoleTab.entries.map { it.label }
        assertEquals(
            listOf("Home", "All Games", "Systems", "Streaming", "Apps", "BIOS", "Downloads"),
            labels,
        )
    }

    @Test
    fun `R1 and L1 cycle through all 7 tabs with wrap-around without getting stuck on Streaming`() {
        var current = ConsoleTab.HOME
        val visitedForward = mutableListOf(current)
        repeat(ConsoleTab.entries.size) {
            current = ConsoleNavigation.cycleTab(current, forward = true)
            visitedForward.add(current)
        }
        assertEquals(
            listOf(
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                ConsoleTab.STREAMING,
                ConsoleTab.APPS,
                ConsoleTab.BIOS,
                ConsoleTab.DOWNLOADS,
                ConsoleTab.HOME,
            ),
            visitedForward,
        )

        // Reverse (L1) from APPS lands directly on STREAMING, then SYSTEMS, and wraps from HOME to DOWNLOADS
        assertEquals(ConsoleTab.STREAMING, ConsoleNavigation.cycleTab(ConsoleTab.APPS, forward = false))
        assertEquals(ConsoleTab.SYSTEMS, ConsoleNavigation.cycleTab(ConsoleTab.STREAMING, forward = false))
        assertEquals(ConsoleTab.DOWNLOADS, ConsoleNavigation.cycleTab(ConsoleTab.HOME, forward = false))
    }

    @Test
    fun `active tab resolves strictly from route including system catalog under Systems`() {
        assertEquals(ConsoleTab.HOME, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.HOME))
        assertEquals(ConsoleTab.ALL_GAMES, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.ALL_GAMES))
        assertEquals(ConsoleTab.SYSTEMS, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.SYSTEMS))
        assertEquals(ConsoleTab.SYSTEMS, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.SYSTEM_CATALOG))
        assertEquals(ConsoleTab.STREAMING, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.STREAMING))
        assertEquals(ConsoleTab.APPS, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.APPS))
        assertEquals(ConsoleTab.BIOS, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.BIOS))
        assertEquals(ConsoleTab.DOWNLOADS, ConsoleNavigation.resolveActiveTab(ConsoleRoutes.DOWNLOADS))
    }

    @Test
    fun `back priority closes quick actions then filter bar then pops subroutes and consumes on tab roots`() {
        // 1. QuickActionsModal has highest priority
        assertEquals(
            BackResolution.DISMISS_QUICK_ACTIONS,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = true,
                showFilterBar = true,
                currentRoute = ConsoleRoutes.SYSTEM_CATALOG,
            ),
        )

        // 2. Filter bar closes before popping or leaving screen
        assertEquals(
            BackResolution.CLOSE_FILTER_BAR,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = false,
                showFilterBar = true,
                currentRoute = ConsoleRoutes.ALL_GAMES,
            ),
        )
        assertEquals(
            BackResolution.CLOSE_FILTER_BAR,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = false,
                showFilterBar = true,
                currentRoute = ConsoleRoutes.SYSTEM_CATALOG,
            ),
        )

        // 3. Sub-routes pop back to active tab root
        assertEquals(
            BackResolution.POP_BACK_STACK,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = false,
                showFilterBar = false,
                currentRoute = ConsoleRoutes.DETAIL,
            ),
        )
        assertEquals(
            BackResolution.POP_BACK_STACK,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = false,
                showFilterBar = false,
                currentRoute = ConsoleRoutes.SYSTEM_CATALOG,
            ),
        )
        assertEquals(
            BackResolution.POP_BACK_STACK,
            ConsoleNavigation.resolveBackAction(
                hasQuickActionsOpen = false,
                showFilterBar = false,
                currentRoute = ConsoleRoutes.SETTINGS,
            ),
        )

        // 4. Every top-level tab root consumes Back without jumping to Home
        ConsoleRoutes.TOP_LEVEL_TAB_ROUTES.forEach { tabRoot ->
            assertEquals(
                BackResolution.CONSUME_ON_TAB_ROOT,
                ConsoleNavigation.resolveBackAction(
                    hasQuickActionsOpen = false,
                    showFilterBar = false,
                    currentRoute = tabRoot,
                ),
            )
        }
    }

    @Test
    fun `default startup tab resolves onboarding and all 7 tabs with Home fallback`() {
        assertEquals(
            ConsoleRoutes.ONBOARDING,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = false, defaultStartupTab = "SYSTEMS"),
        )
        assertEquals(
            ConsoleRoutes.ALL_GAMES,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "ALL_GAMES"),
        )
        assertEquals(
            ConsoleRoutes.SYSTEMS,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "SYSTEMS"),
        )
        assertEquals(
            ConsoleRoutes.STREAMING,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "STREAMING"),
        )
        assertEquals(
            ConsoleRoutes.APPS,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "APPS"),
        )
        assertEquals(
            ConsoleRoutes.BIOS,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "BIOS"),
        )
        assertEquals(
            ConsoleRoutes.DOWNLOADS,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "DOWNLOADS"),
        )
        assertEquals(
            ConsoleRoutes.HOME,
            ConsoleNavigation.resolveStartDestination(onboardingCompleted = true, defaultStartupTab = "UNKNOWN_TAB"),
        )
    }
}
