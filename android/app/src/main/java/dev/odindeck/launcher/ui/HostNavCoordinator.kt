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
import dev.odindeck.launcher.ui.settings.SettingsBackOutcome
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.plugin.Xr3DofMode

@Immutable
internal data class HostModalState(
    val quickActionsGame: GameItem? = null,
    val assignCollectionsGame: GameItem? = null,
    val showManageCollections: Boolean = false,
    val showAppDrawer: Boolean = false,
    val appDrawerCategory: AppCategory? = null,
    val showQuickDrawer: Boolean = false,
    val lastOpenedDrawer: ActiveDrawer? = null,
    val editingPlatform: PlatformItem? = null,
    val menuApp: InstalledAppItem? = null,
    val showGlobalSearch: Boolean = false,
    val isGlobalSearchEditing: Boolean = false,
    val hasPending3dDialog: Boolean = false,
    val hasActiveConflict: Boolean = false,
    val hasActiveMediaPlayer: Boolean = false,
) {
    val hasBlockingDialog: Boolean
        get() =
            listOf(quickActionsGame, assignCollectionsGame, editingPlatform, menuApp).any { it != null } ||
                showManageCollections ||
                showGlobalSearch ||
                hasPending3dDialog ||
                hasActiveConflict ||
                hasActiveMediaPlayer

    val hasDrawerOpen: Boolean get() = showAppDrawer || showQuickDrawer
    val hasAnyOpen: Boolean get() = hasBlockingDialog || hasDrawerOpen

    fun clearDrawers(): HostModalState =
        copy(showAppDrawer = false, appDrawerCategory = null, showQuickDrawer = false, lastOpenedDrawer = null, menuApp = null)
}

@Immutable
internal data class HostFocusState(
    val focusedGame: GameItem? = null,
    val focusedPlatform: PlatformItem? = null,
    val focusedApp: InstalledAppItem? = null,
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
        if (!hasModalOpen && navState.showFilterBar && state.filterEditingFieldKey != null) {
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
        val result = ConsoleNavReducer.onBack(navState, hasModalOpen)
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
            modal.showGlobalSearch && modal.isGlobalSearchEditing -> modal.copy(isGlobalSearchEditing = false)
            modal.hasBlockingDialog ->
                modal.copy(
                    quickActionsGame = null,
                    assignCollectionsGame = null,
                    showManageCollections = false,
                    editingPlatform = null,
                    menuApp = null,
                    showGlobalSearch = false,
                    isGlobalSearchEditing = false,
                    hasPending3dDialog = false,
                )
            modal.showAppDrawer && modal.showQuickDrawer ->
                if (modal.lastOpenedDrawer == ActiveDrawer.APPS) {
                    modal.copy(showAppDrawer = false, appDrawerCategory = null, lastOpenedDrawer = ActiveDrawer.QUICK_CONSOLE)
                } else {
                    modal.copy(showQuickDrawer = false, lastOpenedDrawer = ActiveDrawer.APPS)
                }
            modal.showAppDrawer -> modal.copy(showAppDrawer = false, appDrawerCategory = null, lastOpenedDrawer = null)
            modal.showQuickDrawer -> modal.copy(showQuickDrawer = false, lastOpenedDrawer = null)
            else -> HostModalState()
        }

    fun toggleAppDrawerModal(modal: HostModalState): HostModalState {
        val opening = !modal.showAppDrawer
        val nextLast = ActiveDrawer.APPS.takeIf { opening } ?: ActiveDrawer.QUICK_CONSOLE.takeIf { modal.showQuickDrawer }
        return modal.copy(
            showAppDrawer = opening,
            appDrawerCategory = if (opening) modal.appDrawerCategory else null,
            lastOpenedDrawer = nextLast,
        )
    }

    fun toggleQuickDrawerModal(modal: HostModalState): HostModalState {
        val opening = !modal.showQuickDrawer
        val nextLast = ActiveDrawer.QUICK_CONSOLE.takeIf { opening } ?: ActiveDrawer.APPS.takeIf { modal.showAppDrawer }
        return modal.copy(showQuickDrawer = opening, lastOpenedDrawer = nextLast)
    }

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
    ) {
        if (navState.showOnboarding || modalState.hasActiveMediaPlayer) return
        when (action) {
            GamepadAction.GO_HOME -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState())
                onResetSettingsFocus()
                onUpdateNav(ConsoleNavReducer.goHome(navState))
            }
            GamepadAction.APP_DRAWER, GamepadAction.QUICK_MENU, GamepadAction.GLOBAL_SEARCH ->
                handleOverlayToggle(action, modalState, onConfirmFeedback, onUpdateModal)
            GamepadAction.QUICK_ACTIONS ->
                triggerContextAction(navState, focusState, modalState, onConfirmFeedback, onUpdateModal)
            GamepadAction.BACK -> onBack()
            GamepadAction.RECENTER_XR_ANCHOR -> onRecenterXrAnchor()
            GamepadAction.FILTER_BAR ->
                if (!modalState.hasAnyOpen && navState.supportsFilterBar) {
                    onConfirmFeedback()
                    onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState))
                }
            GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB ->
                if (!modalState.hasAnyOpen) {
                    handleTabCycle(
                        navState = navState,
                        forward = action == GamepadAction.NEXT_TAB,
                        visibleTabs = visibleTabs,
                        visibleSettingsSections = visibleSettingsSections,
                        onTabFeedback = onTabFeedback,
                        onUpdateNav = onUpdateNav,
                    )
                }
            GamepadAction.CONFIRM -> Unit
        }
    }

    fun recenterXrAnchorIfAnchored(
        deps: HostDeps,
        xrSession: XrSessionController,
    ) {
        val xr = deps.launcherViewModel.companionRuntime.sessionBus.state.value.xrState
        if (xr?.isConnected == true && xr.threeDofMode == Xr3DofMode.ANCHOR) {
            xrSession.recenterAnchor()
            deps.launcherViewModel.postBanner("VITURE Anchor recentered")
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
    ) {
        if (modalState.showAppDrawer && !modalState.hasBlockingDialog && focusState.focusedApp != null) {
            onConfirmFeedback()
            onUpdateModal(modalState.copy(menuApp = focusState.focusedApp))
            return
        }
        if (modalState.hasAnyOpen || navState.isSettingsOpen || navState.currentDestination is TabDestination.GameDetail) return
        val dest = navState.currentDestination
        when {
            dest == TabDestination.Root(ConsoleTab.SYSTEMS) && focusState.focusedPlatform != null -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState(editingPlatform = focusState.focusedPlatform))
            }
            focusState.focusedGame != null -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState(quickActionsGame = focusState.focusedGame))
            }
        }
    }
}
