package dev.odindeck.launcher.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

internal val ConsoleNavStateSaver: Saver<ConsoleNavState, Any> =
    listSaver(
        save = { state ->
            listOf(
                state.showOnboarding,
                state.activeTab.name,
                state.showFilterBar,
                state.settingsSection,
                state.returnToSettingsSection,
                state.lastTransitionForward,
            )
        },
        restore = { list ->
            val showOnboarding = list.getOrNull(0) as? Boolean ?: false
            val tabName = list.getOrNull(1) as? String
            val activeTab = ConsoleTab.entries.firstOrNull { it.name == tabName } ?: ConsoleTab.HOME
            val showFilterBar = list.getOrNull(2) as? Boolean ?: false
            val settingsSection = list.getOrNull(3) as? String
            val returnToSettingsSection = list.getOrNull(4) as? String
            val lastTransitionForward = list.getOrNull(5) as? Boolean ?: true
            ConsoleNavState(
                showOnboarding = showOnboarding,
                activeTab = activeTab,
                showFilterBar = showFilterBar,
                settingsSection = settingsSection,
                returnToSettingsSection = returnToSettingsSection,
                lastTransitionForward = lastTransitionForward,
            )
        },
    )

@Immutable
sealed interface TabDestination {
    @Immutable
    data class Root(
        val tab: ConsoleTab,
    ) : TabDestination

    @Immutable
    data class SystemCatalog(
        val platformId: String,
    ) : TabDestination

    @Immutable
    data class GameDetail(
        val gameId: String,
    ) : TabDestination

    @Immutable
    data object StatsDashboard : TabDestination

    @Immutable
    data object BiosBrowser : TabDestination

    @Immutable
    data object GpuDriverManager : TabDestination
}

enum class BackEffect {
    DISMISS_MODAL,
    CLOSED_FILTER,
    CLOSED_SETTINGS,
    POPPED_SUBSCREEN,
    CONSUMED_AT_TAB_ROOT,
}

@Immutable
data class BackResult(
    val state: ConsoleNavState,
    val effect: BackEffect,
)

@Immutable
data class ConsoleNavState(
    val showOnboarding: Boolean = false,
    val activeTab: ConsoleTab = ConsoleTab.HOME,
    val tabStacks: Map<ConsoleTab, List<TabDestination>> = defaultTabStacks(),
    val showFilterBar: Boolean = false,
    val settingsSection: String? = null,
    val returnToSettingsSection: String? = null,
    val lastTransitionForward: Boolean = true,
    val isDownloadsBrowseActive: Boolean = false,
) {
    val currentTabStack: List<TabDestination>
        get() = tabStacks[activeTab] ?: listOf(TabDestination.Root(activeTab))

    val currentDestination: TabDestination
        get() = currentTabStack.last()

    val isSettingsOpen: Boolean
        get() = !showOnboarding && settingsSection != null

    val isHudVisible: Boolean
        get() =
            !showOnboarding &&
                settingsSection == null &&
                currentDestination !is TabDestination.GameDetail &&
                currentDestination !is TabDestination.StatsDashboard &&
                currentDestination !is TabDestination.BiosBrowser &&
                currentDestination !is TabDestination.GpuDriverManager

    val supportsFilterBar: Boolean
        get() =
            !showOnboarding &&
                settingsSection == null &&
                when (val dest = currentDestination) {
                    is TabDestination.Root ->
                        dest.tab == ConsoleTab.ALL_GAMES ||
                            dest.tab == ConsoleTab.MEDIA ||
                            (dest.tab == ConsoleTab.DOWNLOADS && isDownloadsBrowseActive)
                    is TabDestination.SystemCatalog -> true
                    is TabDestination.GameDetail -> false
                    TabDestination.StatsDashboard -> false
                    TabDestination.BiosBrowser -> false
                    TabDestination.GpuDriverManager -> false
                }

    val screenKey: String
        get() =
            when {
                showOnboarding -> "onboarding"
                settingsSection != null -> "settings"
                else ->
                    when (val dest = currentDestination) {
                        is TabDestination.Root -> "tab:${dest.tab.name}"
                        is TabDestination.SystemCatalog -> "system:${dest.platformId}"
                        is TabDestination.GameDetail -> "detail:${dest.gameId}"
                        TabDestination.StatsDashboard -> "stats_dashboard"
                        TabDestination.BiosBrowser -> "bios_browser"
                        TabDestination.GpuDriverManager -> "gpu_driver_manager"
                    }
            }

    companion object {
        const val SECTION_STORAGE = "STORAGE"
        const val SECTION_EMULATORS = "EMULATORS"
        const val SECTION_SCRAPERS = "SCRAPERS"
        const val SECTION_ROMM = "ROMM"
        const val SECTION_PC_STREAMING = "PC_STREAMING"
        const val SECTION_STREAMING_SERVICES = "STREAMING_SERVICES"
        const val SECTION_JELLYFIN = "JELLYFIN"
        const val SECTION_TAILSCALE = "TAILSCALE"
        const val SECTION_RETROACHIEVEMENTS = "RETROACHIEVEMENTS"
        const val SECTION_DUAL_SCREEN = "DUAL_SCREEN"
        const val SECTION_XR_DISPLAY = "XR_DISPLAY"
        const val SECTION_APPEARANCE = "APPEARANCE"
        const val SECTION_ROOT_SHIZUKU = "ROOT_SHIZUKU"
        const val SECTION_SYSTEM = "SYSTEM"
        const val SECTION_EXTERNAL_PLUGINS = "EXTERNAL_PLUGINS"
        const val SECTION_PLUGINS = SECTION_EXTERNAL_PLUGINS

        val SETTINGS_SECTIONS: List<String> =
            listOf(
                SECTION_STORAGE,
                SECTION_EMULATORS,
                SECTION_SCRAPERS,
                SECTION_ROMM,
                SECTION_PC_STREAMING,
                SECTION_STREAMING_SERVICES,
                SECTION_JELLYFIN,
                SECTION_TAILSCALE,
                SECTION_RETROACHIEVEMENTS,
                SECTION_DUAL_SCREEN,
                SECTION_XR_DISPLAY,
                SECTION_APPEARANCE,
                SECTION_ROOT_SHIZUKU,
                SECTION_SYSTEM,
                SECTION_EXTERNAL_PLUGINS,
            )

        fun defaultTabStacks(): Map<ConsoleTab, List<TabDestination>> =
            ConsoleTab.entries.associateWith { tab -> listOf(TabDestination.Root(tab)) }
    }
}

/**
 * Pure, deterministic, mathematically tab-isolated navigation reducer.
 * Every ConsoleTab owns its own isolated backstack; switching tabs NEVER stacks one tab on another.
 */
object ConsoleNavReducer {
    fun initial(
        onboardingCompleted: Boolean,
        defaultStartupTab: String,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    ): ConsoleNavState {
        val startupTab = resolveTab(defaultStartupTab, visibleTabs)
        return ConsoleNavState(
            showOnboarding = !onboardingCompleted,
            activeTab = startupTab,
            tabStacks = ConsoleNavState.defaultTabStacks(),
        )
    }

    fun resolveTab(
        rawName: String,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    ): ConsoleTab {
        val candidates = visibleTabs.ifEmpty { ConsoleTab.entries }
        return candidates.firstOrNull { it.name.equals(rawName, ignoreCase = true) }
            ?: candidates.firstOrNull()
            ?: ConsoleTab.HOME
    }

    fun finishOnboarding(
        state: ConsoleNavState,
        defaultStartupTab: String,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    ): ConsoleNavState {
        val targetTab = resolveTab(defaultStartupTab, visibleTabs)
        return state.copy(
            showOnboarding = false,
            activeTab = targetTab,
            settingsSection = null,
            showFilterBar = false,
            lastTransitionForward = true,
        )
    }

    fun selectTab(
        state: ConsoleNavState,
        target: ConsoleTab,
    ): ConsoleNavState {
        val forward = target.ordinal >= state.activeTab.ordinal
        return state.copy(
            showOnboarding = false,
            activeTab = target,
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = forward,
        )
    }

    fun goHome(state: ConsoleNavState): ConsoleNavState =
        state.copy(
            showOnboarding = false,
            activeTab = ConsoleTab.HOME,
            tabStacks = state.tabStacks + (ConsoleTab.HOME to listOf(TabDestination.Root(ConsoleTab.HOME))),
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = false,
        )

    fun cycleTab(
        state: ConsoleNavState,
        forward: Boolean,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    ): ConsoleNavState {
        val tabs = visibleTabs.ifEmpty { ConsoleTab.entries }
        val currentIdx = tabs.indexOf(state.activeTab)
        val next =
            if (currentIdx == -1) {
                tabs.first()
            } else {
                val delta = if (forward) 1 else -1
                tabs[(currentIdx + delta + tabs.size) % tabs.size]
            }
        return state.copy(
            activeTab = next,
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = forward,
        )
    }

    fun sanitizeActiveTab(
        state: ConsoleNavState,
        visibleTabs: List<ConsoleTab>,
    ): ConsoleNavState {
        val candidates = visibleTabs.ifEmpty { ConsoleTab.entries }
        if (state.activeTab in candidates) {
            return state
        }
        return state.copy(
            activeTab = candidates.firstOrNull() ?: ConsoleTab.HOME,
            showFilterBar = false,
        )
    }

    fun openSystemCatalog(
        state: ConsoleNavState,
        platformId: String,
    ): ConsoleNavState {
        val targetTab = ConsoleTab.SYSTEMS
        val existing = state.tabStacks[targetTab] ?: listOf(TabDestination.Root(targetTab))
        val target = TabDestination.SystemCatalog(platformId)
        val updatedStack =
            if (existing.lastOrNull() == target) {
                existing
            } else {
                listOf(TabDestination.Root(targetTab), target)
            }
        return state.copy(
            activeTab = targetTab,
            tabStacks = state.tabStacks + (targetTab to updatedStack),
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = true,
        )
    }

    fun openGameDetail(
        state: ConsoleNavState,
        gameId: String,
    ): ConsoleNavState {
        val existing = state.currentTabStack
        val target = TabDestination.GameDetail(gameId)
        val updatedStack = if (existing.lastOrNull() == target) existing else existing + target
        return state.copy(
            tabStacks = state.tabStacks + (state.activeTab to updatedStack),
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = true,
        )
    }

    fun openStatsDashboard(state: ConsoleNavState): ConsoleNavState {
        val existing = state.currentTabStack
        val target = TabDestination.StatsDashboard
        val updatedStack = if (existing.lastOrNull() == target) existing else existing + target
        return state.copy(
            tabStacks = state.tabStacks + (state.activeTab to updatedStack),
            showFilterBar = false,
            settingsSection = null,
            lastTransitionForward = true,
        )
    }

    fun openBiosBrowser(
        state: ConsoleNavState,
        returnToSettingsSection: String? = null,
    ): ConsoleNavState {
        val existing = state.currentTabStack
        val target = TabDestination.BiosBrowser
        val updatedStack = if (existing.lastOrNull() == target) existing else existing + target
        return state.copy(
            tabStacks = state.tabStacks + (state.activeTab to updatedStack),
            showFilterBar = false,
            settingsSection = null,
            returnToSettingsSection = returnToSettingsSection,
            lastTransitionForward = true,
        )
    }

    fun openGpuDriverManager(
        state: ConsoleNavState,
        returnToSettingsSection: String? = null,
    ): ConsoleNavState {
        val existing = state.currentTabStack
        val target = TabDestination.GpuDriverManager
        val updatedStack = if (existing.lastOrNull() == target) existing else existing + target
        return state.copy(
            tabStacks = state.tabStacks + (state.activeTab to updatedStack),
            showFilterBar = false,
            settingsSection = null,
            returnToSettingsSection = returnToSettingsSection,
            lastTransitionForward = true,
        )
    }

    fun openSettings(
        state: ConsoleNavState,
        section: String = ConsoleNavState.SECTION_STORAGE,
    ): ConsoleNavState =
        state.copy(
            settingsSection =
                dev.odindeck.launcher.ui.settings.SettingsFocusReducer
                    .normalizeCategory(section),
            returnToSettingsSection = null,
            showFilterBar = false,
            lastTransitionForward = true,
        )

    fun selectSettingsSection(
        state: ConsoleNavState,
        section: String,
    ): ConsoleNavState =
        state.copy(
            settingsSection =
                dev.odindeck.launcher.ui.settings.SettingsFocusReducer
                    .normalizeCategory(section),
        )

    fun cycleSettingsSection(
        state: ConsoleNavState,
        forward: Boolean,
        visibleSections: List<String> = ConsoleNavState.SETTINGS_SECTIONS,
    ): ConsoleNavState {
        val rawCurrent = state.settingsSection ?: return state
        val current =
            dev.odindeck.launcher.ui.settings.SettingsFocusReducer
                .normalizeCategory(rawCurrent)
        val sections = visibleSections.ifEmpty { ConsoleNavState.SETTINGS_SECTIONS }
        val idx = sections.indexOfFirst { it.equals(current, ignoreCase = true) }.coerceAtLeast(0)
        val delta = if (forward) 1 else -1
        val next = sections[(idx + delta + sections.size) % sections.size]
        return state.copy(settingsSection = next)
    }

    fun setDownloadsBrowseActive(
        state: ConsoleNavState,
        active: Boolean,
    ): ConsoleNavState {
        if (state.isDownloadsBrowseActive == active) return state
        return state.copy(
            isDownloadsBrowseActive = active,
            showFilterBar =
                if (!active && state.currentDestination == TabDestination.Root(ConsoleTab.DOWNLOADS)) {
                    false
                } else {
                    state.showFilterBar
                },
        )
    }

    fun toggleFilterBar(state: ConsoleNavState): ConsoleNavState =
        if (state.supportsFilterBar) {
            state.copy(showFilterBar = !state.showFilterBar)
        } else {
            state
        }

    /**
     * Guaranteed 5-Level Back Priority:
     * 1. Modal open -> DISMISS_MODAL
     * 2. Filter bar open -> CLOSED_FILTER (stays on screen)
     * 3. Settings open -> CLOSED_SETTINGS (returns to activeTab)
     * 4. Active tab stack depth > 1 -> POPPED_SUBSCREEN (pops active tab stack ONLY)
     * 5. Active tab root -> CONSUMED_AT_TAB_ROOT (NO-OP; never leaves activeTab or jumps to Home)
     */
    fun onBack(
        state: ConsoleNavState,
        hasModalOpen: Boolean,
    ): BackResult =
        when {
            hasModalOpen -> BackResult(state, BackEffect.DISMISS_MODAL)
            state.showFilterBar -> BackResult(state.copy(showFilterBar = false), BackEffect.CLOSED_FILTER)
            state.settingsSection != null ->
                BackResult(
                    state.copy(settingsSection = null, lastTransitionForward = false),
                    BackEffect.CLOSED_SETTINGS,
                )
            state.currentTabStack.size > 1 -> {
                val leaving = state.currentTabStack.lastOrNull()
                val popped = state.currentTabStack.dropLast(1)
                val restoreSettings =
                    if (leaving == TabDestination.BiosBrowser || leaving == TabDestination.GpuDriverManager) {
                        state.returnToSettingsSection
                    } else {
                        null
                    }
                BackResult(
                    state.copy(
                        tabStacks = state.tabStacks + (state.activeTab to popped),
                        settingsSection = restoreSettings,
                        returnToSettingsSection = if (restoreSettings != null) null else state.returnToSettingsSection,
                        lastTransitionForward = false,
                    ),
                    BackEffect.POPPED_SUBSCREEN,
                )
            }
            else -> BackResult(state, BackEffect.CONSUMED_AT_TAB_ROOT)
        }
}
