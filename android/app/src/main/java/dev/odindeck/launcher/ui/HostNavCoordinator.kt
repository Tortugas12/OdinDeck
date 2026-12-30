package dev.odindeck.launcher.ui

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem
import dev.odindeck.launcher.ui.settings.SettingsBackOutcome
import dev.odindeck.launcher.ui.settings.SettingsCategory
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.plugin.Xr3DofMode

@Immutable
internal data class HostModalState(
    val assignCollectionsGame: GameItem? = null,
    val showManageCollections: Boolean = false,
    val activeDrawer: ActiveDrawer? = null,
    val appDrawerCategory: AppCategory? = null,
    val showEditMediaSources: Boolean = false,
    val settingsSubmenuCategory: SettingsCategory? = null,
    val isSettingsDrawerEditing: Boolean = false,
    val editingPlatform: PlatformItem? = null,
    val menuApp: InstalledAppItem? = null,
    val showGlobalSearch: Boolean = false,
    val isGlobalSearchEditing: Boolean = false,
    val hasPendingLaunchDialog: Boolean = false,
    val hasActiveConflict: Boolean = false,
    val hasActiveMediaPlayer: Boolean = false,
    val hasMediaDetailOpen: Boolean = false,
    val hasMediaDetailDialogOpen: Boolean = false,
) {
    val showAppDrawer: Boolean get() = activeDrawer == ActiveDrawer.APPS
    val showQuickDrawer: Boolean get() = activeDrawer == ActiveDrawer.QUICK_CONSOLE
    val showMediaDrawer: Boolean get() = activeDrawer == ActiveDrawer.MEDIA
    val showSettingsDrawer: Boolean get() = activeDrawer == ActiveDrawer.SETTINGS

    val hasBlockingDialog: Boolean
        get() =
            listOf(assignCollectionsGame, editingPlatform, menuApp).any { it != null } ||
                showManageCollections ||
                showGlobalSearch ||
                hasPendingLaunchDialog ||
                hasActiveConflict ||
                hasActiveMediaPlayer

    val hasDrawerOpen: Boolean get() = activeDrawer != null
    val hasAnyOpen: Boolean get() = hasBlockingDialog || hasDrawerOpen

    fun clearDrawers(): HostModalState =
        copy(
            activeDrawer = null,
            appDrawerCategory = null,
            showEditMediaSources = false,
            settingsSubmenuCategory = null,
            isSettingsDrawerEditing = false,
            menuApp = null,
        )
}

@Immutable
internal data class HostFocusState(
    val focusedGame: GameItem? = null,
    val focusedPlatform: PlatformItem? = null,
    val focusedApp: InstalledAppItem? = null,
    val focusedMedia: UnifiedMediaItem? = null,
)

@Immutable
internal data class ShellUiState(
    val navState: ConsoleNavState,
    val isSyncing: Boolean,
    val activeDownloadCount: Int,
    val swapNintendoButtons: Boolean,
    val activeBanner: StatusBanner?,
    val activeConflict: SaveConflict?,
    val modalState: HostModalState,
    val settingsFocusState: SettingsFocusState,
    val filterEditingFieldKey: String?,
    val tailscaleConnected: Boolean = false,
    val visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    val showTailscaleBadge: Boolean = true,
    val freeStorageBytes: Long = 0L,
    val effectiveGridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
    val hasDownloadTasks: Boolean = false,
    val isRedumpImporterConfigured: Boolean = false,
    val hasJellyfinDownloads: Boolean = false,
    val isXrAnchorActive: Boolean = false,
    val subTabContext: SubTabCycleContext = SubTabCycleContext(),
    val isInlineFilterVisible: Boolean = false,
    val isInlineFilterFocused: Boolean = false,
    val isOskOpen: Boolean = false,
    val streamingOnlyActive: Boolean = false,
)

internal object HostNavCoordinator {
    fun syncSettingsFocus(
        previous: ConsoleNavState,
        updated: ConsoleNavState,
        currentSettingsFocus: SettingsFocusState,
    ): SettingsFocusState =
        when {
            updated.isSettingsOpen && !previous.isSettingsOpen -> SettingsFocusReducer.initial(updated.settingsSection)
            updated.isSettingsOpen && updated.settingsSection != previous.settingsSection -> {
                val target = SettingsFocusReducer.normalizeCategory(updated.settingsSection)
                if (currentSettingsFocus.selectedCategoryName.equals(target, ignoreCase = true)) {
                    currentSettingsFocus
                } else {
                    SettingsFocusReducer.onCategoryCycled(currentSettingsFocus, target)
                }
            }
            else -> currentSettingsFocus
        }

    fun dispatchBack(
        state: ShellUiState,
        onClearFilterEdit: () -> Unit,
        onUpdateSettingsFocus: (SettingsFocusState) -> Unit,
        onDismissModal: () -> Unit,
        onApplyNav: (ConsoleNavState) -> Unit,
        onBackFeedback: () -> Unit,
    ) {
        val navState = state.navState
        val hasModalOpen = state.modalState.hasAnyOpen
        if (!hasModalOpen && state.modalState.hasMediaDetailOpen) {
            onBackFeedback()
            onDismissModal()
            return
        }
        if (!hasModalOpen && state.filterEditingFieldKey != null) {
            onClearFilterEdit()
            onBackFeedback()
            return
        }
        if (!hasModalOpen && navState.isSettingsOpen) {
            val settingsBack = SettingsFocusReducer.onBack(state.settingsFocusState)
            onUpdateSettingsFocus(settingsBack.state)
            onBackFeedback()
            if (settingsBack.outcome == SettingsBackOutcome.EXIT_SETTINGS) {
                onApplyNav(ConsoleNavReducer.onBack(navState, false).state)
            }
            return
        }
        val result = ConsoleNavReducer.onBack(navState, hasModalOpen, isInlineFilterFocused = state.isInlineFilterFocused)
        if (result.effect != BackEffect.CONSUMED_AT_TAB_ROOT) onBackFeedback()
        if (result.effect == BackEffect.DISMISS_MODAL) onDismissModal() else onApplyNav(result.state)
    }

    fun dismissTopOverlay(
        activeConflict: SaveConflict?,
        pending3dGame: GameItem?,
        onClear3dPrompt: () -> Unit,
        modalState: HostModalState,
    ): HostModalState =
        when {
            activeConflict != null -> modalState
            pending3dGame != null -> modalState.also { onClear3dPrompt() }
            else -> dismissTopModalLayer(modalState)
        }

    fun resolveActiveConsoleSlug(
        navState: ConsoleNavState,
        platforms: List<PlatformItem>,
        detailGamePlatformSlug: String?,
        focusedPlatform: PlatformItem?,
        focusedGameSlug: String?,
        lastResolved: String?,
    ): String? =
        when (val dest = navState.currentDestination) {
            is TabDestination.SystemCatalog -> PlatformCanonicalizer.resolveCanonicalSlugForPlatformId(dest.platformId, platforms)
            is TabDestination.GameDetail -> detailGamePlatformSlug
            TabDestination.StatsDashboard,
            TabDestination.BiosBrowser,
            TabDestination.GpuDriverManager,
            -> null
            is TabDestination.Root -> focusedPlatform?.let { it.fsSlug.ifBlank { it.slug } } ?: focusedGameSlug
        }?.takeIf(String::isNotBlank)?.let(PlatformCanonicalizer::canonicalSlug) ?: lastResolved

    fun dismissTopModalLayer(modal: HostModalState): HostModalState =
        when {
            modal.menuApp != null -> modal.copy(menuApp = null)
            modal.showEditMediaSources -> modal.copy(showEditMediaSources = false)
            modal.settingsSubmenuCategory != null && modal.isSettingsDrawerEditing ->
                modal.copy(isSettingsDrawerEditing = false)
            modal.settingsSubmenuCategory != null -> modal.copy(settingsSubmenuCategory = null)
            modal.showGlobalSearch && modal.isGlobalSearchEditing -> modal.copy(isGlobalSearchEditing = false)
            modal.hasBlockingDialog ->
                modal.copy(
                    assignCollectionsGame = null,
                    showManageCollections = false,
                    editingPlatform = null,
                    menuApp = null,
                    showGlobalSearch = false,
                    isGlobalSearchEditing = false,
                    hasPendingLaunchDialog = false,
                )
            modal.activeDrawer != null -> modal.clearDrawers()
            modal.hasMediaDetailDialogOpen -> modal.copy(hasMediaDetailDialogOpen = false)
            modal.hasMediaDetailOpen -> modal.copy(hasMediaDetailOpen = false)
            else -> HostModalState()
        }

    fun shouldShowShellHud(
        navState: ConsoleNavState,
        modalState: HostModalState,
    ): Boolean = navState.isHudVisible && !modalState.hasMediaDetailOpen

    fun shouldClearMediaDetailOnDismiss(
        previous: HostModalState,
        updated: HostModalState,
    ): Boolean = previous.hasMediaDetailOpen && !updated.hasMediaDetailOpen

    fun toggleAppDrawerModal(modal: HostModalState): HostModalState =
        if (modal.activeDrawer == ActiveDrawer.APPS) {
            modal.clearDrawers()
        } else {
            modal.clearDrawers().copy(activeDrawer = ActiveDrawer.APPS)
        }

    fun toggleQuickDrawerModal(modal: HostModalState): HostModalState =
        if (modal.activeDrawer == ActiveDrawer.QUICK_CONSOLE) {
            modal.clearDrawers()
        } else {
            modal.clearDrawers().copy(activeDrawer = ActiveDrawer.QUICK_CONSOLE)
        }

    fun toggleMediaDrawerModal(modal: HostModalState): HostModalState =
        if (modal.activeDrawer == ActiveDrawer.MEDIA) {
            modal.clearDrawers()
        } else {
            modal.clearDrawers().copy(activeDrawer = ActiveDrawer.MEDIA)
        }

    fun toggleSettingsDrawerModal(
        modal: HostModalState,
        initialCategory: SettingsCategory? = null,
    ): HostModalState =
        if (modal.activeDrawer == ActiveDrawer.SETTINGS && initialCategory == null) {
            modal.clearDrawers()
        } else {
            modal.clearDrawers().copy(
                activeDrawer = ActiveDrawer.SETTINGS,
                settingsSubmenuCategory = initialCategory,
            )
        }

    fun openDrawer(
        modal: HostModalState,
        drawer: ActiveDrawer,
    ): HostModalState = modal.clearDrawers().copy(activeDrawer = drawer)

    fun toggleGlobalSearchModal(modal: HostModalState): HostModalState {
        if (modal.showGlobalSearch) return modal.copy(showGlobalSearch = false, isGlobalSearchEditing = false)
        if (modal.hasBlockingDialog) return modal
        return modal.clearDrawers().copy(showGlobalSearch = true, isGlobalSearchEditing = false)
    }

    fun handleGlobalGamepadAction(
        action: GamepadAction,
        navState: ConsoleNavState,
        focusState: HostFocusState,
        modalState: HostModalState,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
        visibleSettingsSections: List<String> = ConsoleNavState.SETTINGS_SECTIONS,
        onUpdateNav: (ConsoleNavState) -> Unit,
        onUpdateModal: (HostModalState) -> Unit,
        onResetSettingsFocus: () -> Unit,
        onBack: () -> Unit,
        onTabFeedback: () -> Unit,
        onConfirmFeedback: () -> Unit,
        onRecenterXrAnchor: () -> Unit = {},
        onMediaPrevTrack: () -> Unit = {},
        onMediaNextTrack: () -> Unit = {},
        onOpenGameDetails: (GameItem) -> Unit = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onOpenMediaDetails: (UnifiedMediaItem) -> Unit = {},
        onSkipOnboarding: () -> Unit = {},
        isXrAnchorActive: Boolean = true,
        hasInTreeDialog: Boolean = false,
        subTabContext: SubTabCycleContext = SubTabCycleContext(),
        isInlineFilterVisible: Boolean = false,
    ) {
        if (action == GamepadAction.RECENTER_XR_ANCHOR) {
            if (isXrAnchorActive) onRecenterXrAnchor()
            return
        }
        if (modalState.hasActiveMediaPlayer) return
        if (hasInTreeDialog) {
            if (action == GamepadAction.BACK) onBack()
            return
        }
        if (navState.showOnboarding) {
            handleOnboardingGamepadAction(action, modalState, onBack, onSkipOnboarding)
            return
        }
        when (action) {
            GamepadAction.GO_HOME -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState())
                onResetSettingsFocus()
                onUpdateNav(ConsoleNavReducer.goHome(navState))
            }
            GamepadAction.APP_DRAWER,
            GamepadAction.QUICK_MENU,
            GamepadAction.MEDIA_OVERLAY,
            GamepadAction.SETTINGS_DRAWER,
            GamepadAction.GLOBAL_SEARCH,
            -> handleOverlayToggle(action, modalState, onConfirmFeedback, onUpdateModal)
            GamepadAction.QUICK_ACTIONS ->
                triggerContextAction(
                    navState = navState,
                    focusState = focusState,
                    modalState = modalState,
                    onConfirmFeedback = onConfirmFeedback,
                    onUpdateModal = onUpdateModal,
                    onOpenGameDetails = onOpenGameDetails,
                    onOpenMediaDetails = onOpenMediaDetails,
                )
            GamepadAction.BACK -> onBack()
            GamepadAction.RECENTER_XR_ANCHOR -> Unit
            GamepadAction.FILTER_BAR ->
                handleFilterBarToggle(navState, modalState, isInlineFilterVisible, onConfirmFeedback, onUpdateNav)
            GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB ->
                handleTabOrMediaTrackCycle(
                    forward = action == GamepadAction.NEXT_TAB,
                    navState = navState,
                    modalState = modalState,
                    visibleTabs = visibleTabs,
                    visibleSettingsSections = visibleSettingsSections,
                    onTabFeedback = onTabFeedback,
                    onUpdateNav = onUpdateNav,
                    onMediaPrevTrack = onMediaPrevTrack,
                    onMediaNextTrack = onMediaNextTrack,
                )
            GamepadAction.PREV_SUB_TAB, GamepadAction.NEXT_SUB_TAB ->
                handleSubTabCycle(
                    forward = action == GamepadAction.NEXT_SUB_TAB,
                    navState = navState,
                    modalState = modalState,
                    subTabContext = subTabContext,
                    onTabFeedback = onTabFeedback,
                    onUpdateNav = onUpdateNav,
                )
            GamepadAction.CONFIRM -> Unit
        }
    }

    private fun handleTabOrMediaTrackCycle(
        forward: Boolean,
        navState: ConsoleNavState,
        modalState: HostModalState,
        visibleTabs: List<ConsoleTab>,
        visibleSettingsSections: List<String>,
        onTabFeedback: () -> Unit,
        onUpdateNav: (ConsoleNavState) -> Unit,
        onMediaPrevTrack: () -> Unit,
        onMediaNextTrack: () -> Unit,
    ) {
        when {
            modalState.activeDrawer == ActiveDrawer.MEDIA && !modalState.showEditMediaSources && !modalState.hasBlockingDialog -> {
                onTabFeedback()
                if (forward) onMediaNextTrack() else onMediaPrevTrack()
            }
            !modalState.hasAnyOpen && !modalState.hasMediaDetailOpen ->
                handleTabCycle(
                    navState = navState,
                    forward = forward,
                    visibleTabs = visibleTabs,
                    visibleSettingsSections = visibleSettingsSections,
                    onTabFeedback = onTabFeedback,
                    onUpdateNav = onUpdateNav,
                )
        }
    }

    fun recenterXrAnchorIfAnchored(
        deps: HostDeps,
        xrSession: XrSessionController,
    ): Boolean {
        val xr = deps.launcherViewModel.companionRuntime.sessionBus.state.value.xrState
        return if (xr?.isConnected == true && xr.threeDofMode == Xr3DofMode.ANCHOR) {
            xrSession.recenterAnchor()
            true
        } else {
            false
        }
    }

    private fun handleOverlayToggle(
        action: GamepadAction,
        modalState: HostModalState,
        onConfirmFeedback: () -> Unit,
        onUpdateModal: (HostModalState) -> Unit,
    ) {
        val updated =
            when (action) {
                GamepadAction.APP_DRAWER ->
                    if (!modalState.hasBlockingDialog) toggleAppDrawerModal(modalState) else modalState
                GamepadAction.QUICK_MENU ->
                    if (!modalState.hasBlockingDialog) toggleQuickDrawerModal(modalState) else modalState
                GamepadAction.MEDIA_OVERLAY ->
                    if (!modalState.hasBlockingDialog) toggleMediaDrawerModal(modalState) else modalState
                GamepadAction.SETTINGS_DRAWER ->
                    if (!modalState.hasBlockingDialog) toggleSettingsDrawerModal(modalState) else modalState
                GamepadAction.GLOBAL_SEARCH -> toggleGlobalSearchModal(modalState)
                else -> modalState
            }
        if (updated != modalState) {
            onConfirmFeedback()
            onUpdateModal(updated)
        }
    }

    private fun handleTabCycle(
        navState: ConsoleNavState,
        forward: Boolean,
        visibleTabs: List<ConsoleTab>,
        visibleSettingsSections: List<String>,
        onTabFeedback: () -> Unit,
        onUpdateNav: (ConsoleNavState) -> Unit,
    ) {
        when {
            navState.isSettingsOpen -> {
                onTabFeedback()
                onUpdateNav(ConsoleNavReducer.cycleSettingsSection(navState, forward, visibleSettingsSections))
            }
            navState.isHudVisible -> {
                onTabFeedback()
                onUpdateNav(ConsoleNavReducer.cycleTab(navState, forward, visibleTabs))
            }
        }
    }

    private fun triggerContextAction(
        navState: ConsoleNavState,
        focusState: HostFocusState,
        modalState: HostModalState,
        onConfirmFeedback: () -> Unit,
        onUpdateModal: (HostModalState) -> Unit,
        onOpenGameDetails: (GameItem) -> Unit,
        onOpenMediaDetails: (UnifiedMediaItem) -> Unit,
    ) {
        if (modalState.showAppDrawer && !modalState.hasBlockingDialog && focusState.focusedApp != null) {
            onConfirmFeedback()
            onUpdateModal(modalState.copy(menuApp = focusState.focusedApp))
            return
        }
        val isDetailOpen =
            modalState.hasMediaDetailOpen || navState.currentDestination is TabDestination.GameDetail
        if (modalState.hasAnyOpen || navState.isSettingsOpen || isDetailOpen) return
        val dest = navState.currentDestination
        when {
            dest == TabDestination.Root(ConsoleTab.SYSTEMS) && focusState.focusedPlatform != null -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState(editingPlatform = focusState.focusedPlatform))
            }
            dest == TabDestination.Root(ConsoleTab.MEDIA) && focusState.focusedMedia != null -> {
                onConfirmFeedback()
                onOpenMediaDetails(focusState.focusedMedia)
            }
            focusState.focusedMedia != null && dest == TabDestination.Root(ConsoleTab.HOME) -> {
                onConfirmFeedback()
                onOpenMediaDetails(focusState.focusedMedia)
            }
            focusState.focusedGame != null -> {
                onConfirmFeedback()
                onOpenGameDetails(focusState.focusedGame)
            }
        }
    }
}

private fun handleOnboardingGamepadAction(
    action: GamepadAction,
    modalState: HostModalState,
    onBack: () -> Unit,
    onSkipOnboarding: () -> Unit,
) {
    if (action != GamepadAction.BACK) return
    if (modalState.hasAnyOpen) onBack() else onSkipOnboarding()
}

private fun handleFilterBarToggle(
    navState: ConsoleNavState,
    modalState: HostModalState,
    isInlineFilterVisible: Boolean,
    onConfirmFeedback: () -> Unit,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    if (!modalState.hasAnyOpen && !modalState.hasMediaDetailOpen && navState.supportsFilterBar) {
        onConfirmFeedback()
        onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState, isInlineFilterVisible))
    }
}

private fun handleSubTabCycle(
    forward: Boolean,
    navState: ConsoleNavState,
    modalState: HostModalState,
    subTabContext: SubTabCycleContext,
    onTabFeedback: () -> Unit,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val overlayBlocked = modalState.hasAnyOpen || modalState.hasMediaDetailOpen
    val navBlocked = navState.isSettingsOpen || !navState.isHudVisible
    if (overlayBlocked || navBlocked) return
    val updated = ConsoleSubTabReducer.cycleSubTab(navState, forward, subTabContext)
    if (updated != navState) {
        onTabFeedback()
        onUpdateNav(updated)
    }
}
