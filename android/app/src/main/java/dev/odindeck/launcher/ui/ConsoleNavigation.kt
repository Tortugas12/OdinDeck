package dev.odindeck.launcher.ui

import dev.odindeck.launcher.data.apps.AppCategory

object ConsoleRoutes {
    const val HOME = "home"
    const val ALL_GAMES = "all_games"
    const val SYSTEMS = "systems"
    const val SYSTEM_CATALOG = "system/{platformId}"
    const val STREAMING = "streaming"
    const val APPS = "apps?category={category}"
    const val BIOS = "bios"
    const val DOWNLOADS = "downloads"
    const val DETAIL = "detail/{gameId}"
    const val SETTINGS = "settings?section={section}"
    const val ONBOARDING = "onboarding"
    const val SECTION_ROMM = "ROMM"
    const val SECTION_STORAGE = "STORAGE"
    const val SECTION_PC_STREAMING = "PC_STREAMING"
    const val SECTION_STREAMING_SERVICES = "STREAMING_SERVICES"
    const val SECTION_TAILSCALE = "TAILSCALE"
    const val SECTION_EMULATORS = "EMULATORS"
    const val SECTION_SCRAPERS = "SCRAPERS"
    const val SECTION_RETROACHIEVEMENTS = "RETROACHIEVEMENTS"
    const val SECTION_APPEARANCE = "APPEARANCE"
    const val SECTION_SYSTEM = "SYSTEM"
    const val SECTION_ROMM_BIOS = SECTION_ROMM

    fun systemCatalogRoute(platformId: String): String = "system/$platformId"

    fun appsRoute(category: AppCategory? = null): String = if (category == null) "apps?category=ALL" else "apps?category=${category.name}"

    fun settingsRoute(section: String? = null): String =
        if (section.isNullOrBlank()) "settings?section=$SECTION_ROMM" else "settings?section=$section"

    fun routePatternForTab(tab: ConsoleTab): String =
        when (tab) {
            ConsoleTab.HOME -> HOME
            ConsoleTab.ALL_GAMES -> ALL_GAMES
            ConsoleTab.SYSTEMS -> SYSTEMS
            ConsoleTab.STREAMING -> STREAMING
            ConsoleTab.APPS -> APPS
            ConsoleTab.BIOS -> BIOS
            ConsoleTab.DOWNLOADS -> DOWNLOADS
        }

    fun navigationRouteForTab(tab: ConsoleTab): String =
        when (tab) {
            ConsoleTab.HOME -> HOME
            ConsoleTab.ALL_GAMES -> ALL_GAMES
            ConsoleTab.SYSTEMS -> SYSTEMS
            ConsoleTab.STREAMING -> STREAMING
            ConsoleTab.APPS -> appsRoute(null)
            ConsoleTab.BIOS -> BIOS
            ConsoleTab.DOWNLOADS -> DOWNLOADS
        }

    val TOP_LEVEL_TAB_ROUTES =
        setOf(HOME, ALL_GAMES, SYSTEMS, STREAMING, APPS, BIOS, DOWNLOADS)

    val HUD_VISIBLE_ROUTES = TOP_LEVEL_TAB_ROUTES + SYSTEM_CATALOG
}

enum class BackResolution {
    DISMISS_QUICK_ACTIONS,
    CLOSE_FILTER_BAR,
    POP_BACK_STACK,
    CONSUME_ON_TAB_ROOT,
}

object ConsoleNavigation {
    fun resolveActiveTab(currentRoute: String): ConsoleTab =
        when (currentRoute) {
            ConsoleRoutes.HOME -> ConsoleTab.HOME
            ConsoleRoutes.ALL_GAMES -> ConsoleTab.ALL_GAMES
            ConsoleRoutes.SYSTEMS, ConsoleRoutes.SYSTEM_CATALOG -> ConsoleTab.SYSTEMS
            ConsoleRoutes.STREAMING -> ConsoleTab.STREAMING
            ConsoleRoutes.APPS -> ConsoleTab.APPS
            ConsoleRoutes.BIOS -> ConsoleTab.BIOS
            ConsoleRoutes.DOWNLOADS -> ConsoleTab.DOWNLOADS
            else -> ConsoleTab.HOME
        }

    fun cycleTab(
        activeTab: ConsoleTab,
        forward: Boolean,
    ): ConsoleTab {
        val tabs = ConsoleTab.entries
        val delta = if (forward) 1 else -1
        return tabs[(activeTab.ordinal + delta + tabs.size) % tabs.size]
    }

    fun resolveStartDestination(
        onboardingCompleted: Boolean,
        defaultStartupTab: String,
    ): String {
        if (!onboardingCompleted) return ConsoleRoutes.ONBOARDING
        val tab =
            ConsoleTab.entries.firstOrNull { it.name.equals(defaultStartupTab, ignoreCase = true) }
                ?: ConsoleTab.HOME
        return ConsoleRoutes.routePatternForTab(tab)
    }

    fun resolveBackAction(
        hasQuickActionsOpen: Boolean,
        showFilterBar: Boolean,
        currentRoute: String,
    ): BackResolution =
        when {
            hasQuickActionsOpen -> BackResolution.DISMISS_QUICK_ACTIONS
            showFilterBar -> BackResolution.CLOSE_FILTER_BAR
            currentRoute !in ConsoleRoutes.TOP_LEVEL_TAB_ROUTES -> BackResolution.POP_BACK_STACK
            else -> BackResolution.CONSUME_ON_TAB_ROOT
        }
}
