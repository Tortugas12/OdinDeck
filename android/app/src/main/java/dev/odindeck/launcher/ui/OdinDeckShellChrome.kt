package dev.odindeck.launcher.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.config.FloatingDockPrefsStore
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.storage.SecretStoreFallbackNotice
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinStorageFallbackNotice
import dev.odindeck.launcher.ui.components.FloatingBottomDock
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.components.resolveFloatingDockBottomOffsetDp
import dev.odindeck.launcher.ui.components.resolveFloatingDockClearanceDp
import dev.odindeck.launcher.ui.components.shouldShowDockOnMainDisplay
import dev.odindeck.launcher.ui.components.shouldShowFloatingBottomDock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun RenderStageForNavState(
    stageNavState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
    setters: HostStateSetters,
    spatial3dActive: Boolean,
) {
    val inlineFilter =
        InlineFilterCallbacks(
            isExpanded = stageNavState.inlineFilterExpanded,
            focusRequestEpoch = stageNavState.inlineFilterFocusEpoch,
            onExpandedChange = { exp -> cb.onUpdateNav(stageNavState.copy(inlineFilterExpanded = exp)) },
            onVisibleChanged = setters.onInlineFilterVisibleChanged,
            onFocusedChanged = setters.onInlineFilterFocusedChanged,
        )
    ConsoleScreenStage(
        state.copy(navState = stageNavState),
        deps,
        cb.onUpdateNav,
        setters.onModalChanged,
        setters.onSettingsFocusChanged,
        setters.onFilterEditingChanged,
        setters.onFocusPlatform,
        cb.onBack,
        cb.onExitSettings,
        spatial3dActive,
        inlineFilter,
    )
}

/** Tapping the dock button of the open drawer closes it. */
internal fun resolveDockSelection(
    modalState: HostModalState,
    drawer: ActiveDrawer,
): HostModalState =
    if (modalState.activeDrawer == drawer) {
        modalState.clearDrawers()
    } else {
        HostNavCoordinator.openDrawer(modalState, drawer)
    }

@Composable
internal fun BoxScope.ShellFloatingBottomDock(
    visible: Boolean,
    modalState: HostModalState,
    onModalChanged: (HostModalState) -> Unit,
    bottomOffsetDp: Int = 0,
) {
    FloatingBottomDock(
        visible = visible,
        activeDrawer = modalState.activeDrawer,
        bottomOffsetDp = bottomOffsetDp,
        onSelectDrawer = { drawer -> onModalChanged(resolveDockSelection(modalState, drawer)) },
        modifier = Modifier.align(Alignment.BottomCenter),
    )
}

internal fun shouldShowShellFloatingDock(
    navState: ConsoleNavState,
    modalState: HostModalState,
    isMediaPlayerActive: Boolean,
    isOskOpen: Boolean,
    spatial3dActive: Boolean,
    dockEnabled: Boolean = true,
    hasCompanionDisplay: Boolean = false,
): Boolean =
    shouldShowDockOnMainDisplay(
        baseVisible =
            shouldShowFloatingBottomDock(
                showOnboarding = navState.showOnboarding,
                isSettingsOpen = navState.isSettingsOpen,
                isMediaPlayerActive = isMediaPlayerActive,
                isOskOpen = isOskOpen,
                hasBlockingDialog = modalState.hasBlockingDialog,
                spatial3dActive = spatial3dActive,
                hasActiveDrawer = modalState.activeDrawer != null,
            ),
        dockEnabled = dockEnabled,
        hasCompanionDisplay = hasCompanionDisplay,
    )

internal fun resolveFallbackNoticeMessages(
    secretFallbackActive: Boolean,
    safFallbackWarning: String?,
): List<String> =
    buildList {
        if (secretFallbackActive) {
            add("Secure credential storage unavailable; tokens are stored temporarily in memory for this session.")
        }
        if (!safFallbackWarning.isNullOrBlank()) {
            add(safFallbackWarning)
        }
    }

@Composable
internal fun NonFocusableFallbackNotices() {
    val secretFallback by SecretStoreFallbackNotice.isActive.collectAsStateWithLifecycle()
    val safWarning by JellyfinStorageFallbackNotice.warningMessage.collectAsStateWithLifecycle()
    val notices = resolveFallbackNoticeMessages(secretFallback, safWarning)
    if (notices.isEmpty()) return
    Column(
        modifier =
            Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusProperties { canFocus = false },
    ) {
        notices.forEach { message ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.padding(vertical = 2.dp).focusProperties { canFocus = false },
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).focusProperties { canFocus = false },
                )
            }
        }
    }
}

@Composable
internal fun ShellBackdrop(
    heroUrlFlow: StateFlow<String?>,
    spatial3dActive: Boolean,
) {
    if (!spatial3dActive) {
        HeroBackdrop(heroUrlFlow = heroUrlFlow)
    }
}

internal data class ShellDockMetrics(
    val showDock: Boolean,
    val bottomOffsetDp: Int,
    val clearanceDp: Int,
)

@Composable
internal fun rememberShellDockMetrics(
    deps: HostDeps,
    navState: ConsoleNavState,
    modalState: HostModalState,
    isMediaPlayerActive: Boolean,
    isOskOpen: Boolean,
    spatial3dActive: Boolean,
    showHintBarOnMain: Boolean,
    onModalChanged: (HostModalState) -> Unit,
): ShellDockMetrics {
    val dockContext = LocalContext.current
    LaunchedEffect(dockContext) { FloatingDockPrefsStore.ensureLoaded(dockContext) }
    val dockEnabled by FloatingDockPrefsStore.enabled.collectAsStateWithLifecycle()
    val hasCompanionDisplay by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.companionRuntime.sessionBus.state
                .map { it.isExternalMainActive }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false)
    // Drawers still work in the 3D layout, where only the dock itself is hidden.
    val canOpenDrawer =
        shouldShowFloatingBottomDock(
            showOnboarding = navState.showOnboarding,
            isSettingsOpen = navState.isSettingsOpen,
            isMediaPlayerActive = isMediaPlayerActive,
            isOskOpen = isOskOpen,
            hasBlockingDialog = modalState.hasBlockingDialog,
            spatial3dActive = false,
        )
    val latestOnDockCommand by
        rememberUpdatedState { drawer: ActiveDrawer ->
            if (canOpenDrawer) onModalChanged(resolveDockSelection(modalState, drawer))
        }
    LaunchedEffect(deps.launcherViewModel) {
        val sessionBus = deps.launcherViewModel.companionRuntime.sessionBus
        sessionBus.commands.collect { cmd ->
            if (cmd is CompanionCommand.OpenDockDrawer && sessionBus.isCommandHost(deps.launcherViewModel.commandHostId)) {
                ActiveDrawer.entries.firstOrNull { it.name == cmd.drawer }?.let { latestOnDockCommand(it) }
            }
        }
    }
    val showFloatingDock =
        shouldShowShellFloatingDock(
            navState = navState,
            modalState = modalState,
            isMediaPlayerActive = isMediaPlayerActive,
            isOskOpen = isOskOpen,
            spatial3dActive = spatial3dActive,
            dockEnabled = dockEnabled,
            hasCompanionDisplay = hasCompanionDisplay,
        )
    return ShellDockMetrics(
        showDock = showFloatingDock,
        bottomOffsetDp = resolveFloatingDockBottomOffsetDp(showHintBarOnMain),
        clearanceDp = resolveFloatingDockClearanceDp(showFloatingDock, showHintBarOnMain),
    )
}
