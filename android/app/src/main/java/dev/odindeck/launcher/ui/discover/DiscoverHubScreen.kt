package dev.odindeck.launcher.ui.discover

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.ui.InlineFilterCallbacks
import dev.odindeck.launcher.ui.downloads.RedumpBrowseTabContent
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import kotlinx.coroutines.delay

data class SeerrHubCallbacks(
    val onRefreshSession: () -> Unit = {},
    val onRefreshBrowse: (Boolean) -> Unit = {},
    val onLoadMoreBrowse: (Int) -> Unit = {},
    val onSetViewMode: (SeerrMoviesTvViewMode) -> Unit = {},
    val onSetRequestFilter: (SeerrRequestFilter) -> Unit = {},
    val onRefreshRequests: () -> Unit = {},
    val onLoadMoreRequests: (Int) -> Unit = {},
    val onUpdateSearch: (String, SeerrSearchTypeFilter) -> Unit = { _, _ -> },
    val onSetSearchTypeFilter: (SeerrSearchTypeFilter) -> Unit = {},
    val onSetSearchPage: (Int) -> Unit = {},
    val onClearSearch: () -> Unit = {},
    val onOpenDetail: (SeerrMediaType, Int, SeerrMediaCardUi?) -> Unit = { _, _, _ -> },
    val onCancelRequest: (Int, String) -> Unit = { _, _ -> },
    val onApproveRequest: (Int, String) -> Unit = { _, _ -> },
    val onDeclineRequest: (Int, String) -> Unit = { _, _ -> },
    val onOpenSettings: () -> Unit = {},
)

data class DiscoverRomsCallbacks(
    val onRefreshSession: () -> Unit = {},
    val onRefreshBrowse: () -> Unit = {},
    val onRefreshLive: () -> Unit = {},
    val onPollLive: () -> Unit = {},
    val onUpdateBrowseFilters: (query: String, system: String, status: String, letter: String) -> Unit = { _, _, _, _ -> },
    val onSetBrowsePage: (Int) -> Unit = {},
    val onQueueGame: (RedumpCatalogGameDto) -> Unit = {},
    val onCancelPriority: (RedumpLiveQueueItemUi) -> Unit = {},
)

data class DiscoverFilterUiState(
    val showFilterBar: Boolean = false,
    val onToggleFilterBar: () -> Unit = {},
    val activeEditingFieldKey: String? = null,
    val onEditingFieldChange: ((String?) -> Unit)? = null,
    val isActiveLayer: Boolean = true,
)

private const val DISCOVER_REQUESTS_POLL_MS = 3_000L

/**
 * Config-driven Discover Hub hosting Movies/TV (Seerr), ROMs (Redump Importer),
 * and unified Requests (Seerr + downloading/queued ROMs).
 * Sub-tab chrome lives in the unified top DockedSubBar.
 */
@Composable
fun DiscoverHubScreen(
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    redumpState: RedumpImporterUiState,
    romsCallbacks: DiscoverRomsCallbacks,
    gridColumns: Int,
    filterUi: DiscoverFilterUiState,
    modifier: Modifier = Modifier,
    selectedSubTabOverride: DiscoverSubTab? = null,
    subTabTransitionForward: Boolean = true,
    onSelectSubTabOverride: ((DiscoverSubTab) -> Unit)? = null,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val visibleTabs = remember(isSeerrActive, isRedumpActive) { resolveVisibleDiscoverSubTabs(isSeerrActive, isRedumpActive) }
    if (visibleTabs.isEmpty()) return

    var localSubTabName by rememberSaveable { mutableStateOf(visibleTabs.first().name) }
    val selectedSubTab =
        remember(selectedSubTabOverride, localSubTabName, visibleTabs) {
            val parsed =
                selectedSubTabOverride
                    ?: DiscoverSubTab.entries.firstOrNull { it.name == localSubTabName }
                    ?: visibleTabs.first()
            sanitizeSelectedDiscoverSubTab(parsed, visibleTabs)
        }
    LaunchedEffect(selectedSubTab, selectedSubTabOverride) {
        if (selectedSubTabOverride == null && localSubTabName != selectedSubTab.name) {
            localSubTabName = selectedSubTab.name
        }
    }

    val redumpRequestedRoms =
        remember(isRedumpActive, redumpState.liveItems, redumpState.browseItems) {
            if (isRedumpActive) buildRedumpRequestedRoms(redumpState.liveItems, redumpState.browseItems) else emptyList()
        }

    DiscoverLifecycleEffects(selectedSubTab, isSeerrActive, seerrState, seerrCallbacks, isRedumpActive, redumpState, romsCallbacks)

    val headerFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val contentFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(selectedSubTab, contentFirstFocus) {
        if (!filterUi.showFilterBar) {
            withFrameNanos { }
            acquireFocusWithRetry(contentFirstFocus, inputMode)
        }
    }

    val onSwitchSubTab: (DiscoverSubTab) -> Unit = { target ->
        if (onSelectSubTabOverride != null) {
            onSelectSubTabOverride(target)
        } else if (target.name != localSubTabName) {
            localSubTabName = target.name
        }
    }
    AnimatedContent(
        targetState = selectedSubTab,
        transitionSpec = {
            val sign = if (subTabTransitionForward) 1 else -1
            (
                slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { sign * (it / 8) } +
                    fadeIn(tween(170))
            ) togetherWith (
                slideOutHorizontally(tween(150, easing = FastOutSlowInEasing)) { -sign * (it / 8) } +
                    fadeOut(tween(120))
            )
        },
        modifier = modifier,
        label = "discover_subtab_body",
    ) { activeTab ->
        DiscoverHubTabBody(
            selectedSubTab = activeTab,
            isSeerrActive = isSeerrActive,
            isRedumpActive = isRedumpActive,
            seerrState = seerrState,
            seerrCallbacks = seerrCallbacks,
            redumpState = redumpState,
            redumpRequestedRoms = redumpRequestedRoms,
            romsCallbacks = romsCallbacks,
            gridColumns = gridColumns,
            filterUi = filterUi,
            inlineFilter = inlineFilter,
            focusRequesters = headerFirstFocus to contentFirstFocus,
            subTabHeader = null,
            onSwitchSubTab = onSwitchSubTab,
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun DiscoverHubTabBody(
    selectedSubTab: DiscoverSubTab,
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    redumpState: RedumpImporterUiState,
    redumpRequestedRoms: List<RedumpRequestedRomUi>,
    romsCallbacks: DiscoverRomsCallbacks,
    gridColumns: Int,
    filterUi: DiscoverFilterUiState,
    inlineFilter: InlineFilterCallbacks,
    focusRequesters: Pair<FocusRequester, FocusRequester>,
    subTabHeader: (@Composable () -> Unit)?,
    onSwitchSubTab: (DiscoverSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (headerFirstFocus, contentFirstFocus) = focusRequesters
    when (selectedSubTab) {
        DiscoverSubTab.MOVIES_TV ->
            SeerrMoviesTvContent(
                state = seerrState,
                callbacks = seerrCallbacks,
                gridColumns = gridColumns,
                filterUi = filterUi,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                subTabHeader = subTabHeader,
                inlineFilter = inlineFilter,
                modifier = modifier,
            )
        DiscoverSubTab.ROMS ->
            RedumpBrowseTabContent(
                state = redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onUpdateFilters = romsCallbacks.onUpdateBrowseFilters,
                onSetPage = romsCallbacks.onSetBrowsePage,
                onQueueGame = romsCallbacks.onQueueGame,
                showFilterBar = filterUi.showFilterBar,
                onToggleFilterBar = filterUi.onToggleFilterBar,
                activeEditingFieldKey = filterUi.activeEditingFieldKey,
                onEditingFieldChange = filterUi.onEditingFieldChange,
                isActiveLayer = filterUi.isActiveLayer,
                headerContent = subTabHeader,
                inlineFilter = inlineFilter,
                onRefresh = romsCallbacks.onRefreshBrowse,
                modifier = modifier,
            )
        DiscoverSubTab.REQUESTS ->
            DiscoverRequestsContent(
                inputs =
                    DiscoverRequestsUiInputs(
                        isSeerrActive = isSeerrActive,
                        isRedumpActive = isRedumpActive,
                        seerrState = seerrState,
                        redumpState = redumpState,
                        redumpRequestedRoms = redumpRequestedRoms,
                    ),
                callbacks =
                    DiscoverRequestsCallbacks(
                        seerrCallbacks = seerrCallbacks,
                        onCancelRomPriority = romsCallbacks.onCancelPriority,
                        onBrowseMoviesTv = if (isSeerrActive) ({ onSwitchSubTab(DiscoverSubTab.MOVIES_TV) }) else null,
                        onBrowseRoms = if (isRedumpActive) ({ onSwitchSubTab(DiscoverSubTab.ROMS) }) else null,
                    ),
                headerContent = subTabHeader,
                focusRequesters = focusRequesters,
                modifier = modifier,
            )
    }
}

@Composable
private fun DiscoverLifecycleEffects(
    selectedSubTab: DiscoverSubTab,
    isSeerrActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    isRedumpActive: Boolean,
    redumpState: RedumpImporterUiState,
    romsCallbacks: DiscoverRomsCallbacks,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, selectedSubTab, isSeerrActive, isRedumpActive) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            when (selectedSubTab) {
                DiscoverSubTab.MOVIES_TV ->
                    refreshDiscoverMoviesTvTab(isSeerrActive, seerrState, seerrCallbacks, isRedumpActive, redumpState, romsCallbacks)
                DiscoverSubTab.ROMS ->
                    refreshDiscoverRomsTab(isRedumpActive, redumpState, romsCallbacks, isSeerrActive, seerrState, seerrCallbacks)
                DiscoverSubTab.REQUESTS ->
                    pollDiscoverRequestsTab(isSeerrActive, seerrState, seerrCallbacks, isRedumpActive, redumpState, romsCallbacks)
            }
        }
    }
}

private fun refreshDiscoverMoviesTvTab(
    isSeerrActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    isRedumpActive: Boolean,
    redumpState: RedumpImporterUiState,
    romsCallbacks: DiscoverRomsCallbacks,
) {
    if (isSeerrActive) {
        if (!seerrState.isConnected) seerrCallbacks.onRefreshSession()
        if (!seerrState.hasBrowseShelves) seerrCallbacks.onRefreshBrowse(false)
        if (seerrState.requests.isEmpty()) seerrCallbacks.onRefreshRequests()
    }
    if (isRedumpActive && redumpState.liveItems.isEmpty()) {
        romsCallbacks.onPollLive()
    }
}

private fun refreshDiscoverRomsTab(
    isRedumpActive: Boolean,
    redumpState: RedumpImporterUiState,
    romsCallbacks: DiscoverRomsCallbacks,
    isSeerrActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
) {
    if (isRedumpActive) {
        if (!redumpState.isConnected) romsCallbacks.onRefreshSession()
        romsCallbacks.onRefreshBrowse()
        romsCallbacks.onPollLive()
    }
    if (isSeerrActive && seerrState.requests.isEmpty()) {
        seerrCallbacks.onRefreshRequests()
    }
}

private suspend fun pollDiscoverRequestsTab(
    isSeerrActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    isRedumpActive: Boolean,
    redumpState: RedumpImporterUiState,
    romsCallbacks: DiscoverRomsCallbacks,
) {
    if (isSeerrActive) {
        if (!seerrState.isConnected) seerrCallbacks.onRefreshSession()
        seerrCallbacks.onRefreshRequests()
    }
    if (isRedumpActive) {
        if (!redumpState.isConnected) romsCallbacks.onRefreshSession()
        romsCallbacks.onRefreshLive()
        if (redumpState.browseItems.isEmpty()) romsCallbacks.onRefreshBrowse()
        while (true) {
            delay(DISCOVER_REQUESTS_POLL_MS)
            romsCallbacks.onPollLive()
        }
    }
}
