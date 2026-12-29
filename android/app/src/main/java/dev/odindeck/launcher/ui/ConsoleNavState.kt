package dev.odindeck.launcher.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import dev.odindeck.launcher.ui.discover.DiscoverSubTab
import dev.odindeck.launcher.ui.downloads.DownloadsSubTab
import dev.odindeck.launcher.ui.jellyfin.MediaSubTab
import dev.odindeck.launcher.ui.xr.XrHomeCategory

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
                state.mediaSubTab.name,
                state.discoverSubTab.name,
                state.downloadsSubTab.name,
                state.xrHomeCategory.name,
                state.lastSubTabTransitionForward,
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
            val mediaSubTab =
                MediaSubTab.entries.firstOrNull { it.name == (list.getOrNull(6) as? String) } ?: MediaSubTab.DISCOVER
            val discoverSubTab =
                DiscoverSubTab.entries.firstOrNull { it.name == (list.getOrNull(7) as? String) } ?: DiscoverSubTab.MOVIES_TV
            val downloadsSubTab =
                DownloadsSubTab.entries.firstOrNull { it.name == (list.getOrNull(8) as? String) } ?: DownloadsSubTab.DEVICE
            val xrHomeCategory =
                XrHomeCategory.entries.firstOrNull { it.name == (list.getOrNull(9) as? String) } ?: XrHomeCategory.RECENT
            val lastSubTabTransitionForward = list.getOrNull(10) as? Boolean ?: true
            ConsoleNavState(
                showOnboarding = showOnboarding,
                activeTab = activeTab,
                showFilterBar = showFilterBar,
                settingsSection = settingsSection,
                returnToSettingsSection = returnToSettingsSection,
                lastTransitionForward = lastTransitionForward,
                mediaSubTab = mediaSubTab,
                discoverSubTab = discoverSubTab,
                downloadsSubTab = downloadsSubTab,
                xrHomeCategory = xrHomeCategory,
                lastSubTabTransitionForward = lastSubTabTransitionForward,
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
    val mediaSubTab: MediaSubTab = MediaSubTab.DISCOVER,
    val discoverSubTab: DiscoverSubTab = DiscoverSubTab.MOVIES_TV,
    val downloadsSubTab: DownloadsSubTab = DownloadsSubTab.DEVICE,
    val xrHomeCategory: XrHomeCategory = XrHomeCategory.RECENT,
    val lastSubTabTransitionForward: Boolean = true,
    val inlineFilterExpanded: Boolean = false,
    val inlineFilterFocusEpoch: Int = 0,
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
                            (dest.tab == ConsoleTab.DISCOVER && discoverSubTab != DiscoverSubTab.REQUESTS)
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

    fun resolveCircularTransitionForward(
        current: ConsoleTab,
        target: ConsoleTab,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    ): Boolean {
        if (target == current) return false
        val tabs = visibleTabs.ifEmpty { ConsoleTab.entries }
        val currentIdx = tabs.indexOf(current)
        val targetIdx = tabs.indexOf(target)
        if (currentIdx < 0 || targetIdx < 0 || tabs.size <= 1) {
            return target.ordinal >= current.ordinal
        }
        if (tabs.size == 2) return true
        val forwardDist = Math.floorMod(targetIdx - currentIdx, tabs.size)
        val backwardDist = Math.floorMod(currentIdx - targetIdx, tabs.size)
        return when {
            forwardDist < backwardDist -> true
            backwardDist < forwardDist -> false
            else -> targetIdx >= currentIdx
        }
    }

    fun selectTab(
        state: ConsoleNavState,
        target: ConsoleTab,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
        transitionForward: Boolean? = null,
    ): ConsoleNavState {
        val resetOutgoing = resetTabState(state, state.activeTab)
        val resetIncoming = resetTabState(resetOutgoing, target)
        val forward =
            if (target == state.activeTab) {
                false
            } else {
                transitionForward ?: resolveCircularTransitionForward(state.activeTab, target, visibleTabs)
            }
        return resetIncoming.copy(
            showOnboarding = false,
            activeTab = target,
            showFilterBar = false,
            inlineFilterExpanded = false,
            settingsSection = null,
            lastTransitionForward = forward,
        )
    }

    fun goHome(state: ConsoleNavState): ConsoleNavState {
        val resetOutgoing = resetTabState(state, state.activeTab)
        val resetHome = resetTabState(resetOutgoing, ConsoleTab.HOME)
        return resetHome.copy(
            showOnboarding = false,
            activeTab = ConsoleTab.HOME,
            showFilterBar = false,
            inlineFilterExpanded = false,
            settingsSection = null,
            lastTransitionForward = false,
        )
    }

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
        val resetOutgoing = resetTabState(state, state.activeTab)
        val resetIncoming = resetTabState(resetOutgoing, next)
        return resetIncoming.copy(
            activeTab = next,
            showFilterBar = false,
            inlineFilterExpanded = false,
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
        val fallback = candidates.firstOrNull() ?: ConsoleTab.HOME
        return resetTabState(state, state.activeTab).copy(
            activeTab = fallback,
            showFilterBar = false,
            inlineFilterExpanded = false,
        )
    }

    fun openSystemCatalog(
        state: ConsoleNavState,
        platformId: String,
    ): ConsoleNavState {
        val targetTab = ConsoleTab.SYSTEMS
        val base = if (state.activeTab != targetTab) resetTabState(state, state.activeTab) else state
        val existing = base.tabStacks[targetTab] ?: listOf(TabDestination.Root(targetTab))
        val target = TabDestination.SystemCatalog(platformId)
        val updatedStack =
            if (existing.lastOrNull() == target) {
                existing
            } else {
                listOf(TabDestination.Root(targetTab), target)
            }
        return base.copy(
            activeTab = targetTab,
            tabStacks = base.tabStacks + (targetTab to updatedStack),
            showFilterBar = false,
            inlineFilterExpanded = false,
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
            inlineFilterExpanded = false,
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
            inlineFilterExpanded = false,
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
            inlineFilterExpanded = false,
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
            inlineFilterExpanded = false,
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
            inlineFilterExpanded = false,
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

    fun toggleFilterBar(
        state: ConsoleNavState,
        isInlineFilterVisible: Boolean = false,
    ): ConsoleNavState {
        if (!state.supportsFilterBar) return state
        return when {
            state.showFilterBar -> state.copy(showFilterBar = false)
            isInlineFilterVisible && !state.inlineFilterExpanded ->
                state.copy(
                    inlineFilterExpanded = true,
                    inlineFilterFocusEpoch = state.inlineFilterFocusEpoch + 1,
                )
            isInlineFilterVisible -> state.copy(inlineFilterExpanded = false)
            else -> state.copy(showFilterBar = true, inlineFilterExpanded = false)
        }
    }

    /**
     * Guaranteed Back Priority:
     * 1. Modal open -> DISMISS_MODAL
     * 2. Filter popup open (or focused inline filter expanded) -> CLOSED_FILTER (stays on screen)
     * 3. Settings open -> CLOSED_SETTINGS (returns to activeTab)
     * 4. Active tab stack depth > 1 -> POPPED_SUBSCREEN (pops active tab stack ONLY)
     * 5. Active tab root -> CONSUMED_AT_TAB_ROOT (NO-OP; never leaves activeTab or jumps to Home)
     */
    fun onBack(
        state: ConsoleNavState,
        hasModalOpen: Boolean,
        isInlineFilterFocused: Boolean = false,
    ): BackResult =
        when {
            hasModalOpen -> BackResult(state, BackEffect.DISMISS_MODAL)
            state.showFilterBar -> BackResult(state.copy(showFilterBar = false), BackEffect.CLOSED_FILTER)
            isInlineFilterFocused && state.inlineFilterExpanded ->
                BackResult(state.copy(inlineFilterExpanded = false), BackEffect.CLOSED_FILTER)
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
                        inlineFilterExpanded = false,
                        lastTransitionForward = false,
                    ),
                    BackEffect.POPPED_SUBSCREEN,
                )
            }
            else -> BackResult(state, BackEffect.CONSUMED_AT_TAB_ROOT)
        }
}

private fun resetTabState(
    state: ConsoleNavState,
    tab: ConsoleTab,
): ConsoleNavState {
    val resetStacks = state.tabStacks + (tab to listOf(TabDestination.Root(tab)))
    return when (tab) {
        ConsoleTab.MEDIA -> state.copy(tabStacks = resetStacks, mediaSubTab = MediaSubTab.DISCOVER)
        ConsoleTab.DISCOVER -> state.copy(tabStacks = resetStacks, discoverSubTab = DiscoverSubTab.MOVIES_TV)
        ConsoleTab.DOWNLOADS -> state.copy(tabStacks = resetStacks, downloadsSubTab = DownloadsSubTab.DEVICE)
        ConsoleTab.HOME -> state.copy(tabStacks = resetStacks, xrHomeCategory = XrHomeCategory.RECENT)
        else -> state.copy(tabStacks = resetStacks)
    }
}

internal data class SubTabCycleContext(
    val spatial3dActive: Boolean = false,
    val visibleDiscoverSubTabs: List<DiscoverSubTab> = emptyList(),
    val visibleDownloadsSubTabs: List<DownloadsSubTab> = emptyList(),
    val visibleMediaSubTabs: List<MediaSubTab> = MediaSubTab.entries,
    val hasMediaAccess: Boolean = false,
)

internal object ConsoleSubTabReducer {
    fun selectMediaSubTab(
        state: ConsoleNavState,
        target: MediaSubTab,
    ): ConsoleNavState =
        state.copy(
            mediaSubTab = target,
            lastSubTabTransitionForward = target.ordinal >= state.mediaSubTab.ordinal,
            showFilterBar = false,
            inlineFilterExpanded = false,
        )

    fun selectDiscoverSubTab(
        state: ConsoleNavState,
        target: DiscoverSubTab,
    ): ConsoleNavState =
        state.copy(
            discoverSubTab = target,
            lastSubTabTransitionForward = target.ordinal >= state.discoverSubTab.ordinal,
            showFilterBar = false,
            inlineFilterExpanded = false,
        )

    fun selectDownloadsSubTab(
        state: ConsoleNavState,
        target: DownloadsSubTab,
    ): ConsoleNavState =
        state.copy(
            downloadsSubTab = target,
            lastSubTabTransitionForward = target.ordinal >= state.downloadsSubTab.ordinal,
            showFilterBar = false,
            inlineFilterExpanded = false,
        )

    fun selectXrHomeCategory(
        state: ConsoleNavState,
        target: XrHomeCategory,
    ): ConsoleNavState =
        state.copy(
            xrHomeCategory = target,
            lastSubTabTransitionForward = target.ordinal >= state.xrHomeCategory.ordinal,
            showFilterBar = false,
            inlineFilterExpanded = false,
        )

    fun hasVisibleSubTabs(
        state: ConsoleNavState,
        context: SubTabCycleContext,
    ): Boolean {
        if (!state.isHudVisible || state.currentDestination !is TabDestination.Root) return false
        return when (state.activeTab) {
            ConsoleTab.MEDIA -> context.hasMediaAccess && context.visibleMediaSubTabs.size > 1
            ConsoleTab.DISCOVER -> context.visibleDiscoverSubTabs.size > 1
            ConsoleTab.DOWNLOADS -> context.visibleDownloadsSubTabs.size > 1
            ConsoleTab.HOME -> context.spatial3dActive && XrHomeCategory.entries.size > 1
            else -> false
        }
    }

    fun cycleSubTab(
        state: ConsoleNavState,
        forward: Boolean,
        context: SubTabCycleContext,
    ): ConsoleNavState {
        if (!hasVisibleSubTabs(state, context)) return state
        return when (state.activeTab) {
            ConsoleTab.MEDIA -> {
                val tabs = context.visibleMediaSubTabs
                val current = if (state.mediaSubTab in tabs) state.mediaSubTab else tabs.first()
                val next = stepWrap(tabs, current, forward)
                state.copy(
                    mediaSubTab = next,
                    lastSubTabTransitionForward = forward,
                    showFilterBar = false,
                    inlineFilterExpanded = false,
                )
            }
            ConsoleTab.DISCOVER -> {
                val tabs = context.visibleDiscoverSubTabs
                val current = if (state.discoverSubTab in tabs) state.discoverSubTab else tabs.first()
                val next = stepWrap(tabs, current, forward)
                state.copy(
                    discoverSubTab = next,
                    lastSubTabTransitionForward = forward,
                    showFilterBar = false,
                    inlineFilterExpanded = false,
                )
            }
            ConsoleTab.DOWNLOADS -> {
                val tabs = context.visibleDownloadsSubTabs
                val current = if (state.downloadsSubTab in tabs) state.downloadsSubTab else tabs.first()
                val next = stepWrap(tabs, current, forward)
                state.copy(
                    downloadsSubTab = next,
                    lastSubTabTransitionForward = forward,
                    showFilterBar = false,
                    inlineFilterExpanded = false,
                )
            }
            ConsoleTab.HOME -> {
                val tabs = XrHomeCategory.entries
                val next = stepWrap(tabs, state.xrHomeCategory, forward)
                state.copy(
                    xrHomeCategory = next,
                    lastSubTabTransitionForward = forward,
                    showFilterBar = false,
                    inlineFilterExpanded = false,
                )
            }
            else -> state
        }
    }

    fun collapseInlineFilter(state: ConsoleNavState): ConsoleNavState =
        if (state.inlineFilterExpanded) state.copy(inlineFilterExpanded = false) else state

    private fun <T> stepWrap(
        items: List<T>,
        current: T,
        forward: Boolean,
    ): T {
        val idx = items.indexOf(current).let { if (it >= 0) it else 0 }
        val delta = if (forward) 1 else -1
        return items[(idx + delta + items.size) % items.size]
    }
}
