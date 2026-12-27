package dev.odindeck.launcher.ui.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.downloads.RedumpBrowseTabContent
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import kotlinx.coroutines.delay

data class SeerrHubCallbacks(
    val onRefreshSession: () -> Unit = {},
    val onRefreshBrowse: (Boolean) -> Unit = {},
    val onSetViewMode: (SeerrMoviesTvViewMode) -> Unit = {},
    val onSetRequestFilter: (SeerrRequestFilter) -> Unit = {},
    val onRefreshRequests: () -> Unit = {},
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
 * Config-driven Discover Hub hosting a single-tier sub-tab bar:
 * Movies/TV (Seerr), ROMs (Redump Importer), and unified Requests (Seerr + downloading/queued ROMs).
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
) {
    val visibleTabs = remember(isSeerrActive, isRedumpActive) { resolveVisibleDiscoverSubTabs(isSeerrActive, isRedumpActive) }
    if (visibleTabs.isEmpty()) return

    var selectedSubTabName by rememberSaveable { mutableStateOf(visibleTabs.first().name) }
    val selectedSubTab =
        remember(selectedSubTabName, visibleTabs) {
            val parsed = DiscoverSubTab.entries.firstOrNull { it.name == selectedSubTabName } ?: visibleTabs.first()
            sanitizeSelectedDiscoverSubTab(parsed, visibleTabs)
        }
    LaunchedEffect(selectedSubTab) {
        if (selectedSubTabName != selectedSubTab.name) selectedSubTabName = selectedSubTab.name
    }

    val redumpRequestedRoms =
        remember(isRedumpActive, redumpState.liveItems, redumpState.browseItems) {
            if (isRedumpActive) buildRedumpRequestedRoms(redumpState.liveItems, redumpState.browseItems) else emptyList()
        }
    val activeRequestsCount = computeActiveRequestsCount(isSeerrActive, seerrState.requests, redumpRequestedRoms)

    DiscoverLifecycleEffects(selectedSubTab, isSeerrActive, seerrState, seerrCallbacks, isRedumpActive, redumpState, romsCallbacks)

    var focusHeaderOnSwitch by remember { mutableStateOf(false) }
    val headerFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val contentFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(selectedSubTab, focusHeaderOnSwitch, headerFirstFocus) {
        if (focusHeaderOnSwitch) {
            withFrameNanos { }
            acquireFocusWithRetry(headerFirstFocus, inputMode)
            focusHeaderOnSwitch = false
        }
    }

    val onSwitchSubTab: (DiscoverSubTab) -> Unit = { target ->
        if (target.name != selectedSubTabName) {
            focusHeaderOnSwitch = true
            selectedSubTabName = target.name
        }
    }
    val subTabHeader: @Composable () -> Unit = {
        DiscoverSubTabBar(
            state =
                DiscoverSubTabBarState(
                    visibleTabs = visibleTabs,
                    selectedSubTab = selectedSubTab,
                    isSeerrActive = isSeerrActive,
                    isRedumpActive = isRedumpActive,
                    activeRequestsCount = activeRequestsCount,
                    isSearchActive = seerrState.searchQuery.isNotBlank(),
                    showFilterBar = filterUi.showFilterBar,
                    isLoading = resolveDiscoverHeaderLoading(selectedSubTab, seerrState, redumpState),
                ),
            headerFirstFocus = headerFirstFocus,
            onSelectTab = onSwitchSubTab,
            onToggleSearch = filterUi.onToggleFilterBar,
            onRefresh = {
                triggerDiscoverHeaderRefresh(selectedSubTab, isSeerrActive, isRedumpActive, seerrState, seerrCallbacks, romsCallbacks)
            },
        )
    }

    DiscoverHubTabBody(
        selectedSubTab = selectedSubTab,
        isSeerrActive = isSeerrActive,
        isRedumpActive = isRedumpActive,
        seerrState = seerrState,
        seerrCallbacks = seerrCallbacks,
        redumpState = redumpState,
        redumpRequestedRoms = redumpRequestedRoms,
        romsCallbacks = romsCallbacks,
        gridColumns = gridColumns,
        filterUi = filterUi,
        focusRequesters = headerFirstFocus to contentFirstFocus,
        subTabHeader = subTabHeader,
        onSwitchSubTab = onSwitchSubTab,
        modifier = modifier,
    )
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
    focusRequesters: Pair<FocusRequester, FocusRequester>,
    subTabHeader: @Composable () -> Unit,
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

private fun computeActiveRequestsCount(
    isSeerrActive: Boolean,
    seerrRequests: List<SeerrRequestItemUi>,
    redumpRequestedRoms: List<RedumpRequestedRomUi>,
): Int {
    val seerrActive =
        if (isSeerrActive) {
            filterDisplayedSeerrRequests(seerrRequests, SeerrRequestFilter.ACTIVE).size
        } else {
            0
        }
    return seerrActive + redumpRequestedRoms.size
}

private data class DiscoverSubTabBarState(
    val visibleTabs: List<DiscoverSubTab>,
    val selectedSubTab: DiscoverSubTab,
    val isSeerrActive: Boolean,
    val isRedumpActive: Boolean,
    val activeRequestsCount: Int,
    val isSearchActive: Boolean,
    val showFilterBar: Boolean,
    val isLoading: Boolean,
)

private fun resolveDiscoverHeaderLoading(
    selectedSubTab: DiscoverSubTab,
    seerrState: SeerrUiState,
    redumpState: RedumpImporterUiState,
): Boolean =
    when (selectedSubTab) {
        DiscoverSubTab.MOVIES_TV -> seerrState.isBrowseLoading || seerrState.isSearchLoading
        DiscoverSubTab.ROMS -> redumpState.isBrowseLoading
        DiscoverSubTab.REQUESTS -> seerrState.isRequestsLoading || redumpState.isLiveLoading
    }

private fun triggerDiscoverHeaderRefresh(
    selectedSubTab: DiscoverSubTab,
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
    seerrState: SeerrUiState,
    seerrCallbacks: SeerrHubCallbacks,
    romsCallbacks: DiscoverRomsCallbacks,
) {
    when (selectedSubTab) {
        DiscoverSubTab.MOVIES_TV ->
            if (seerrState.searchQuery.isNotBlank()) {
                seerrCallbacks.onUpdateSearch(seerrState.searchQuery, seerrState.searchTypeFilter)
            } else {
                seerrCallbacks.onRefreshBrowse(true)
            }
        DiscoverSubTab.ROMS -> romsCallbacks.onRefreshBrowse()
        DiscoverSubTab.REQUESTS -> {
            if (isSeerrActive) seerrCallbacks.onRefreshRequests()
            if (isRedumpActive) {
                romsCallbacks.onRefreshLive()
                romsCallbacks.onRefreshBrowse()
            }
        }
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

@Composable
private fun DiscoverSubTabBar(
    state: DiscoverSubTabBarState,
    headerFirstFocus: FocusRequester,
    onSelectTab: (DiscoverSubTab) -> Unit,
    onToggleSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = ConsoleScreenChrome.ScreenTopPadding)
                .blockFocusEntry(state.showFilterBar),
    ) {
        state.visibleTabs.forEachIndexed { index, tab ->
            val isSelected = tab == state.selectedSubTab
            val isDefaultChip = isSelected || (index == 0 && state.selectedSubTab !in state.visibleTabs)
            val badge =
                if (tab == DiscoverSubTab.REQUESTS && state.activeRequestsCount > 0) " (${state.activeRequestsCount})" else ""
            ConsoleFilterChip(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                focusRequester = if (isDefaultChip) headerFirstFocus else null,
                label = { Text("${tab.label}$badge", maxLines = 1, softWrap = false) },
            )
        }
        Spacer(Modifier.weight(1f))
        DiscoverSubTabTrailingActions(
            state = state,
            onToggleSearch = onToggleSearch,
            onRefresh = onRefresh,
        )
    }
}

@Composable
private fun DiscoverSubTabTrailingActions(
    state: DiscoverSubTabBarState,
    onToggleSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    if (state.selectedSubTab == DiscoverSubTab.ROMS) {
        Text(
            text = state.selectedSubTab.subtitle,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (state.selectedSubTab == DiscoverSubTab.MOVIES_TV) {
        ConsoleFilterChip(
            selected = state.showFilterBar || state.isSearchActive,
            onClick = onToggleSearch,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(if (state.isSearchActive) "Search •" else "Search", maxLines = 1, softWrap = false) },
        )
    }
    ConsoleOutlinedButton(onClick = { if (!state.isLoading) onRefresh() }) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Refresh", maxLines = 1, softWrap = false)
    }
}
