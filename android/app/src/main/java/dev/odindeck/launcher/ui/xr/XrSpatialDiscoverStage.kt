package dev.odindeck.launcher.ui.xr

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.DiscoverSeerrDetailOverlay
import dev.odindeck.launcher.ui.HostDeps
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleGlassPill
import dev.odindeck.launcher.ui.discover.DiscoverSubTab
import dev.odindeck.launcher.ui.discover.RedumpRequestedRomUi
import dev.odindeck.launcher.ui.discover.SeerrMediaCardUi
import dev.odindeck.launcher.ui.discover.SeerrRequestFilter
import dev.odindeck.launcher.ui.discover.SeerrRequestItemUi
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.discover.buildRedumpRequestedRoms
import dev.odindeck.launcher.ui.discover.filterDisplayedSeerrRequests
import dev.odindeck.launcher.ui.discover.resolveVisibleDiscoverSubTabs
import dev.odindeck.launcher.ui.discover.sanitizeSelectedDiscoverSubTab
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import kotlinx.coroutines.delay
import android.view.KeyEvent as AndroidKeyEvent

private const val SPATIAL_DISCOVER_POLL_MS = 3_000L

internal data class SpatialDiscoverNavState(
    val headerFocused: Boolean = false,
    val headerIndex: Int = 0,
    val itemIndex: Int = 0,
)

internal sealed interface SpatialDiscoverRequestEntry {
    val stableKey: String

    data class Rom(
        val rom: RedumpRequestedRomUi,
    ) : SpatialDiscoverRequestEntry {
        override val stableKey: String get() = "xr_rom:${rom.key}"
    }

    data class Media(
        val request: SeerrRequestItemUi,
    ) : SpatialDiscoverRequestEntry {
        override val stableKey: String get() = "xr_seerr:${request.requestId}"
    }
}

internal fun buildSpatialDiscoverMoviesTvItems(state: SeerrUiState): List<SeerrMediaCardUi> =
    if (state.searchQuery.isNotBlank()) {
        state.filteredSearchResults
    } else {
        (state.trending + state.popularMovies + state.popularTv + state.upcomingMovies + state.upcomingTv)
            .distinctBy { it.stableKey }
    }

internal fun stepSpatialDiscoverNav(
    state: SpatialDiscoverNavState,
    direction: Int,
    itemCount: Int,
    columns: Int,
    headerCount: Int,
): SpatialDiscoverNavState {
    val safeHeaderMax = (headerCount - 1).coerceAtLeast(0)
    val safeCols = columns.coerceAtLeast(1)
    if (itemCount <= 0) {
        val nextHeader =
            when (direction) {
                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> (state.headerIndex - 1).coerceAtLeast(0)
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> (state.headerIndex + 1).coerceAtMost(safeHeaderMax)
                else -> state.headerIndex.coerceIn(0, safeHeaderMax)
            }
        return state.copy(headerFocused = true, headerIndex = nextHeader, itemIndex = 0)
    }
    val lastIdx = itemCount - 1
    val clampedItem = state.itemIndex.coerceIn(0, lastIdx)
    val clampedHeader = state.headerIndex.coerceIn(0, safeHeaderMax)
    if (state.headerFocused) {
        return when (direction) {
            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> state.copy(headerIndex = (clampedHeader - 1).coerceAtLeast(0), itemIndex = clampedItem)
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT ->
                state.copy(headerIndex = (clampedHeader + 1).coerceAtMost(safeHeaderMax), itemIndex = clampedItem)
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> state.copy(headerFocused = false, headerIndex = clampedHeader, itemIndex = clampedItem)
            else -> state.copy(headerIndex = clampedHeader, itemIndex = clampedItem)
        }
    }
    return when (direction) {
        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> state.copy(itemIndex = (clampedItem - 1).coerceAtLeast(0))
        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> state.copy(itemIndex = (clampedItem + 1).coerceAtMost(lastIdx))
        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> state.copy(itemIndex = (clampedItem + safeCols).coerceAtMost(lastIdx))
        AndroidKeyEvent.KEYCODE_DPAD_UP ->
            if (clampedItem < safeCols) {
                state.copy(headerFocused = true, headerIndex = clampedHeader, itemIndex = clampedItem)
            } else {
                state.copy(itemIndex = (clampedItem - safeCols).coerceAtLeast(0))
            }
        else -> state.copy(itemIndex = clampedItem)
    }
}

@Composable
internal fun SpatialDiscoverStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    hasModalOpen: Boolean,
    hasDetailDialogOpen: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onDetailOpenChanged: (Boolean) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val seerrState by
        deps.seerrViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(SeerrUiState()) }
    val redumpState by
        deps.redumpImporterViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(RedumpImporterUiState()) }
    val isSeerrActive = PluginRegistry.isSeerrActive(prefs.enabledPluginIds, seerrState.isConfigured)
    val isRedumpActive = PluginRegistry.isRedumpActive(prefs.enabledPluginIds, redumpState.isConfigured)
    val visibleTabs = remember(isSeerrActive, isRedumpActive) { resolveVisibleDiscoverSubTabs(isSeerrActive, isRedumpActive) }

    val activeDetail = seerrState.selectedDetail
    var dismissDialogEpoch by remember { mutableIntStateOf(0) }
    var wasDialogModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(activeDetail != null) { onDetailOpenChanged(activeDetail != null) }
    LaunchedEffect(hasDetailDialogOpen) {
        if (wasDialogModalOpen && !hasDetailDialogOpen) dismissDialogEpoch += 1
        wasDialogModalOpen = hasDetailDialogOpen
    }
    DisposableEffect(Unit) {
        onDispose {
            onDetailOpenChanged(false)
            onDetailDialogOpenChanged(false)
        }
    }

    if (visibleTabs.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
            SpatialEmptyGlassCard(
                title = "Connect Seerr or Redump Importer",
                actionLabel = "Media Discovery Settings",
                onAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_MEDIA_DISCOVERY)) },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        return
    }

    SpatialDiscoverConnectedContent(
        inputs =
            SpatialDiscoverInputs(
                navState = navState,
                visibleTabs = visibleTabs,
                isSeerrActive = isSeerrActive,
                isRedumpActive = isRedumpActive,
                seerrState = seerrState,
                redumpState = redumpState,
                filterEditingFieldKey = filterEditingFieldKey,
                gridColumns = gridColumns,
                hasModalOpen = hasModalOpen,
                dismissDialogEpoch = dismissDialogEpoch,
            ),
        deps = deps,
        onUpdateNav = onUpdateNav,
        onUpdateFilterEditing = onUpdateFilterEditing,
        onDetailDialogOpenChanged = onDetailDialogOpenChanged,
    )
}

internal data class SpatialDiscoverInputs(
    val navState: ConsoleNavState,
    val visibleTabs: List<DiscoverSubTab>,
    val isSeerrActive: Boolean,
    val isRedumpActive: Boolean,
    val seerrState: SeerrUiState,
    val redumpState: RedumpImporterUiState,
    val filterEditingFieldKey: String?,
    val gridColumns: Int,
    val hasModalOpen: Boolean,
    val dismissDialogEpoch: Int,
)

private data class SpatialDiscoverCatalogData(
    val moviesTvItems: List<SeerrMediaCardUi>,
    val requestEntries: List<SpatialDiscoverRequestEntry>,
    val posterCols: Int,
    val itemCount: Int,
    val navColumns: Int,
    val isFilterActive: Boolean,
)

@Composable
private fun rememberSpatialDiscoverCatalogData(
    selectedTab: DiscoverSubTab,
    inputs: SpatialDiscoverInputs,
): SpatialDiscoverCatalogData {
    val moviesTvItems = remember(inputs.seerrState) { buildSpatialDiscoverMoviesTvItems(inputs.seerrState) }
    val redumpRequestedRoms =
        remember(inputs.isRedumpActive, inputs.redumpState.liveItems, inputs.redumpState.browseItems) {
            if (inputs.isRedumpActive) {
                buildRedumpRequestedRoms(inputs.redumpState.liveItems, inputs.redumpState.browseItems)
            } else {
                emptyList()
            }
        }
    val activeSeerrRequests =
        remember(inputs.isSeerrActive, inputs.seerrState.requests) {
            if (inputs.isSeerrActive) {
                filterDisplayedSeerrRequests(inputs.seerrState.requests, SeerrRequestFilter.ACTIVE)
            } else {
                emptyList()
            }
        }
    val requestEntries =
        remember(redumpRequestedRoms, activeSeerrRequests) {
            redumpRequestedRoms.map { SpatialDiscoverRequestEntry.Rom(it) } +
                activeSeerrRequests.map { SpatialDiscoverRequestEntry.Media(it) }
        }
    val posterCols = inputs.gridColumns.coerceIn(4, 6)
    val (itemCount, navColumns) =
        when (selectedTab) {
            DiscoverSubTab.MOVIES_TV -> moviesTvItems.size to posterCols
            DiscoverSubTab.ROMS -> inputs.redumpState.browseItems.size to 1
            DiscoverSubTab.REQUESTS -> requestEntries.size to 1
        }
    val isFilterActive =
        (selectedTab == DiscoverSubTab.MOVIES_TV && inputs.seerrState.searchQuery.isNotBlank()) ||
            (selectedTab == DiscoverSubTab.ROMS && inputs.redumpState.browseQuery.isNotBlank())
    return SpatialDiscoverCatalogData(moviesTvItems, requestEntries, posterCols, itemCount, navColumns, isFilterActive)
}

@Composable
private fun SpatialDiscoverConnectedContent(
    inputs: SpatialDiscoverInputs,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
) {
    var selectedTabName by rememberSaveable { mutableStateOf(inputs.visibleTabs.first().name) }
    val selectedTab =
        remember(selectedTabName, inputs.visibleTabs) {
            val parsed = DiscoverSubTab.entries.firstOrNull { it.name == selectedTabName } ?: inputs.visibleTabs.first()
            sanitizeSelectedDiscoverSubTab(parsed, inputs.visibleTabs)
        }
    LaunchedEffect(selectedTab) { if (selectedTabName != selectedTab.name) selectedTabName = selectedTab.name }

    SpatialDiscoverLifecycleEffects(selectedTab, inputs.isSeerrActive, inputs.isRedumpActive, inputs.seerrState, inputs.redumpState, deps)

    val catalog = rememberSpatialDiscoverCatalogData(selectedTab, inputs)
    val showFilterPill = selectedTab != DiscoverSubTab.REQUESTS
    val headerCount = inputs.visibleTabs.size + (if (showFilterPill) 2 else 1)
    var spatialNav by remember(selectedTab, inputs.seerrState.searchQuery.isNotBlank()) {
        mutableStateOf(SpatialDiscoverNavState(headerFocused = catalog.itemCount == 0))
    }
    var pendingCancelRom by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    val safeItemIndex = spatialNav.itemIndex.coerceIn(0, (catalog.itemCount - 1).coerceAtLeast(0))
    val hasOverlay = inputs.navState.showFilterBar || inputs.seerrState.selectedDetail != null || pendingCancelRom != null
    val focusRequester = remember { FocusRequester() }
    SpatialDiscoverFocusEffect(focusRequester, hasOverlay)

    val activateHeader: (Int) -> Unit = { idx ->
        activateSpatialDiscoverHeader(
            idx,
            inputs.visibleTabs,
            selectedTab,
            showFilterPill,
            inputs,
            deps,
            { selectedTabName = it.name },
            onUpdateNav,
        )
    }
    val openFocusedItem: () -> Unit = {
        activateSpatialDiscoverItem(
            selectedTab,
            safeItemIndex,
            catalog.moviesTvItems,
            inputs.redumpState.browseItems,
            catalog.requestEntries,
            deps,
        ) { pendingCancelRom = it }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpatialDiscoverMainCanvas(
            selectedTab = selectedTab,
            inputs = inputs,
            catalog = catalog,
            spatialNav = spatialNav,
            safeItemIndex = safeItemIndex,
            headerCount = headerCount,
            showFilterPill = showFilterPill,
            hasOverlay = hasOverlay,
            focusRequester = focusRequester,
            deps = deps,
            onUpdateSpatialNav = { spatialNav = it },
            onActivateHeader = activateHeader,
            onOpenFocusedItem = openFocusedItem,
            onSelectTab = { selectedTabName = it.name },
            onToggleFilter = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(inputs.navState)) },
        )
        SpatialDiscoverOverlays(
            selectedTab = selectedTab,
            inputs = inputs,
            pendingCancelRom = pendingCancelRom,
            deps = deps,
            onUpdateNav = onUpdateNav,
            onUpdateFilterEditing = onUpdateFilterEditing,
            onDetailDialogOpenChanged = onDetailDialogOpenChanged,
            onDismissCancelRom = { pendingCancelRom = null },
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun SpatialDiscoverMainCanvas(
    selectedTab: DiscoverSubTab,
    inputs: SpatialDiscoverInputs,
    catalog: SpatialDiscoverCatalogData,
    spatialNav: SpatialDiscoverNavState,
    safeItemIndex: Int,
    headerCount: Int,
    showFilterPill: Boolean,
    hasOverlay: Boolean,
    focusRequester: FocusRequester,
    deps: HostDeps,
    onUpdateSpatialNav: (SpatialDiscoverNavState) -> Unit,
    onActivateHeader: (Int) -> Unit,
    onOpenFocusedItem: () -> Unit,
    onSelectTab: (DiscoverSubTab) -> Unit,
    onToggleFilter: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .blockFocusEntry(hasOverlay)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (hasOverlay) return@onPreviewKeyEvent false
                    handleSpatialDiscoverKey(
                        event = event,
                        nav = spatialNav,
                        itemCount = catalog.itemCount,
                        columns = catalog.navColumns,
                        headerCount = headerCount,
                        canToggleFilter = showFilterPill,
                        onUpdateNav = onUpdateSpatialNav,
                        onActivateHeader = onActivateHeader,
                        onOpenItem = onOpenFocusedItem,
                        onToggleFilter = onToggleFilter,
                    )
                },
    ) {
        Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
        SpatialDiscoverBodyRibbon(
            selectedTab = selectedTab,
            moviesTvItems = catalog.moviesTvItems,
            romItems = inputs.redumpState.browseItems,
            requestEntries = catalog.requestEntries,
            posterCols = catalog.posterCols,
            safeItemIndex = safeItemIndex,
            headerFocused = spatialNav.headerFocused,
            isFilterActive = catalog.isFilterActive,
            onEmptyAction = { triggerSpatialDiscoverEmptyAction(selectedTab, inputs, deps, onSelectTab) },
            onClickItem = { idx ->
                if (!spatialNav.headerFocused && idx == safeItemIndex) {
                    onOpenFocusedItem()
                } else {
                    onUpdateSpatialNav(spatialNav.copy(headerFocused = false, itemIndex = idx))
                }
            },
        )
        SpatialDiscoverHeaderBar(
            visibleTabs = inputs.visibleTabs,
            selectedTab = selectedTab,
            activeRequestsCount = catalog.requestEntries.size,
            showFilterBar = inputs.navState.showFilterBar,
            isFilterActive = catalog.isFilterActive,
            isLoading = inputs.seerrState.isBrowseLoading || inputs.seerrState.isSearchLoading || inputs.redumpState.isBrowseLoading,
            nav = spatialNav,
            onActivateHeader = { idx ->
                onUpdateSpatialNav(spatialNav.copy(headerFocused = true, headerIndex = idx))
                onActivateHeader(idx)
            },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun SpatialDiscoverFocusEffect(
    focusRequester: FocusRequester,
    hasOverlay: Boolean,
) {
    val inputModeManager = LocalInputModeManager.current
    val restoreEpoch = LocalStageFocusRestoreEpoch.current
    LaunchedEffect(Unit, restoreEpoch, hasOverlay) {
        if (!hasOverlay) acquireFocusWithRetry(focusRequester, inputModeManager)
    }
}

@Composable
private fun SpatialDiscoverLifecycleEffects(
    selectedTab: DiscoverSubTab,
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
    seerrState: SeerrUiState,
    redumpState: RedumpImporterUiState,
    deps: HostDeps,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, selectedTab, isSeerrActive, isRedumpActive) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (isSeerrActive) {
                if (!seerrState.isConnected) deps.seerrViewModel?.refreshSession()
                if (!seerrState.hasBrowseShelves) deps.seerrViewModel?.refreshBrowseShelves(false)
                if (selectedTab == DiscoverSubTab.REQUESTS || seerrState.requests.isEmpty()) {
                    deps.seerrViewModel?.refreshRequests()
                }
            }
            if (isRedumpActive) {
                if (!redumpState.isConnected) deps.redumpImporterViewModel?.refreshSession()
                if (selectedTab == DiscoverSubTab.ROMS || redumpState.browseItems.isEmpty()) {
                    deps.redumpImporterViewModel?.refreshBrowse()
                }
                deps.redumpImporterViewModel?.refreshLiveStatus(isBackgroundPoll = selectedTab != DiscoverSubTab.REQUESTS)
                if (selectedTab == DiscoverSubTab.REQUESTS) {
                    while (true) {
                        delay(SPATIAL_DISCOVER_POLL_MS)
                        deps.redumpImporterViewModel?.refreshLiveStatus(isBackgroundPoll = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialDiscoverHeaderBar(
    visibleTabs: List<DiscoverSubTab>,
    selectedTab: DiscoverSubTab,
    activeRequestsCount: Int,
    showFilterBar: Boolean,
    isFilterActive: Boolean,
    isLoading: Boolean,
    nav: SpatialDiscoverNavState,
    onActivateHeader: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showFilterPill = selectedTab != DiscoverSubTab.REQUESTS
    val filterIdx = visibleTabs.size
    val refreshIdx = if (showFilterPill) visibleTabs.size + 1 else visibleTabs.size
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 14.dp)
                .sbsDepthPlane(SbsDepthPlane.HUD_ANCHOR),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.align(Alignment.Center),
        ) {
            visibleTabs.forEachIndexed { idx, tab ->
                val badge = if (tab == DiscoverSubTab.REQUESTS && activeRequestsCount > 0) " ($activeRequestsCount)" else ""
                SpatialDiscoverGlassPill(
                    label = "${tab.label}$badge",
                    selected = tab == selectedTab,
                    focused = nav.headerFocused && nav.headerIndex == idx,
                    onClick = { onActivateHeader(idx) },
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            if (showFilterPill) {
                val filterLabel =
                    when {
                        selectedTab == DiscoverSubTab.MOVIES_TV && isFilterActive -> "Search •"
                        selectedTab == DiscoverSubTab.MOVIES_TV -> "Search"
                        isFilterActive -> "Filter •"
                        else -> "Filter"
                    }
                val icon = if (selectedTab == DiscoverSubTab.MOVIES_TV) Icons.Rounded.Search else Icons.Rounded.Tune
                SpatialDiscoverGlassPill(
                    label = filterLabel,
                    selected = showFilterBar || isFilterActive,
                    focused = nav.headerFocused && nav.headerIndex == filterIdx,
                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    onClick = { onActivateHeader(filterIdx) },
                )
            }
            SpatialDiscoverGlassPill(
                label = "Refresh",
                selected = false,
                focused = nav.headerFocused && nav.headerIndex == refreshIdx,
                enabled = !isLoading,
                icon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { onActivateHeader(refreshIdx) },
            )
        }
    }
}

@Composable
private fun SpatialDiscoverGlassPill(
    label: String,
    selected: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    ConsoleGlassPill(
        selected = selected,
        focusedOverride = focused,
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
    ) {
        icon?.invoke()
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SpatialDiscoverOverlays(
    selectedTab: DiscoverSubTab,
    inputs: SpatialDiscoverInputs,
    pendingCancelRom: RedumpLiveQueueItemUi?,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
    onDismissCancelRom: () -> Unit,
) {
    if (inputs.navState.showFilterBar && selectedTab != DiscoverSubTab.REQUESTS) {
        SpatialDiscoverFilterOverlay(
            selectedTab = selectedTab,
            seerrState = inputs.seerrState,
            redumpState = inputs.redumpState,
            activeEditingFieldKey = inputs.filterEditingFieldKey,
            isActiveLayer = !inputs.hasModalOpen && inputs.seerrState.selectedDetail == null,
            deps = deps,
            onRequestEdit = onUpdateFilterEditing,
            onDismiss = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(inputs.navState)) },
        )
    }
    inputs.seerrState.selectedDetail?.let { detail ->
        Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.OVERLAY)) {
            DiscoverSeerrDetailOverlay(
                detail = detail,
                seerrState = inputs.seerrState,
                navState = inputs.navState,
                deps = deps,
                dismissDialogEpoch = inputs.dismissDialogEpoch,
                onUpdateNav = onUpdateNav,
                onDetailDialogOpenChanged = onDetailDialogOpenChanged,
            )
        }
    }
    pendingCancelRom?.let { target ->
        SpatialDiscoverCancelRomDialog(
            item = target,
            onDismiss = onDismissCancelRom,
            onConfirm = {
                onDismissCancelRom()
                deps.redumpImporterViewModel?.cancelPriority(target)
            },
        )
    }
}

private fun activateSpatialDiscoverHeader(
    idx: Int,
    visibleTabs: List<DiscoverSubTab>,
    selectedTab: DiscoverSubTab,
    showFilterPill: Boolean,
    inputs: SpatialDiscoverInputs,
    deps: HostDeps,
    onSelectTab: (DiscoverSubTab) -> Unit,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    if (idx in visibleTabs.indices) {
        onSelectTab(visibleTabs[idx])
        return
    }
    val filterIdx = visibleTabs.size
    if (showFilterPill && idx == filterIdx) {
        onUpdateNav(ConsoleNavReducer.toggleFilterBar(inputs.navState))
        return
    }
    when (selectedTab) {
        DiscoverSubTab.MOVIES_TV ->
            if (inputs.seerrState.searchQuery.isNotBlank()) {
                deps.seerrViewModel?.updateSearch(inputs.seerrState.searchQuery, inputs.seerrState.searchTypeFilter)
            } else {
                deps.seerrViewModel?.refreshBrowseShelves(force = true)
            }
        DiscoverSubTab.ROMS -> deps.redumpImporterViewModel?.refreshBrowse()
        DiscoverSubTab.REQUESTS -> {
            if (inputs.isSeerrActive) deps.seerrViewModel?.refreshRequests()
            if (inputs.isRedumpActive) {
                deps.redumpImporterViewModel?.refreshLiveStatus(isBackgroundPoll = false)
                deps.redumpImporterViewModel?.refreshBrowse()
            }
        }
    }
}

private fun activateSpatialDiscoverItem(
    selectedTab: DiscoverSubTab,
    index: Int,
    moviesTvItems: List<SeerrMediaCardUi>,
    romItems: List<dev.odindeck.launcher.data.redump.RedumpCatalogGameDto>,
    requestEntries: List<SpatialDiscoverRequestEntry>,
    deps: HostDeps,
    onRequestCancelRom: (RedumpLiveQueueItemUi) -> Unit,
) {
    when (selectedTab) {
        DiscoverSubTab.MOVIES_TV ->
            moviesTvItems.getOrNull(index)?.let { card ->
                deps.seerrViewModel?.openDetail(card.mediaType, card.tmdbId, card)
            }
        DiscoverSubTab.ROMS ->
            romItems.getOrNull(index)?.let { game ->
                if (game.status.equals("available", ignoreCase = true)) {
                    deps.redumpImporterViewModel?.queueGameDownload(game)
                }
            }
        DiscoverSubTab.REQUESTS ->
            when (val entry = requestEntries.getOrNull(index)) {
                is SpatialDiscoverRequestEntry.Rom ->
                    entry.rom.liveItem
                        ?.takeIf { it.canCancelPriority }
                        ?.let(onRequestCancelRom)
                is SpatialDiscoverRequestEntry.Media -> {
                    val req = entry.request
                    deps.seerrViewModel?.openDetail(
                        req.mediaType,
                        req.tmdbId,
                        SeerrMediaCardUi(
                            tmdbId = req.tmdbId,
                            mediaType = req.mediaType,
                            title = req.title,
                            year = req.year,
                            posterUrl = req.posterUrl,
                            mediaStatus = req.mediaStatus,
                        ),
                    )
                }
                null -> Unit
            }
    }
}

private fun triggerSpatialDiscoverEmptyAction(
    selectedTab: DiscoverSubTab,
    inputs: SpatialDiscoverInputs,
    deps: HostDeps,
    onSelectTab: (DiscoverSubTab) -> Unit,
) {
    when (selectedTab) {
        DiscoverSubTab.MOVIES_TV ->
            if (inputs.seerrState.searchQuery.isNotBlank()) {
                deps.seerrViewModel?.clearSearch()
            } else {
                deps.seerrViewModel?.refreshBrowseShelves(force = true)
            }
        DiscoverSubTab.ROMS ->
            if (inputs.redumpState.browseQuery.isNotBlank()) {
                deps.redumpImporterViewModel?.updateBrowseFilters("", "", "", "")
            } else {
                deps.redumpImporterViewModel?.refreshBrowse()
            }
        DiscoverSubTab.REQUESTS -> onSelectTab(inputs.visibleTabs.first())
    }
}

@Suppress("LongParameterList")
private fun handleSpatialDiscoverKey(
    event: KeyEvent,
    nav: SpatialDiscoverNavState,
    itemCount: Int,
    columns: Int,
    headerCount: Int,
    canToggleFilter: Boolean,
    onUpdateNav: (SpatialDiscoverNavState) -> Unit,
    onActivateHeader: (Int) -> Unit,
    onOpenItem: () -> Unit,
    onToggleFilter: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val direction =
        when (event.key) {
            Key.DirectionLeft -> AndroidKeyEvent.KEYCODE_DPAD_LEFT
            Key.DirectionRight -> AndroidKeyEvent.KEYCODE_DPAD_RIGHT
            Key.DirectionUp -> AndroidKeyEvent.KEYCODE_DPAD_UP
            Key.DirectionDown -> AndroidKeyEvent.KEYCODE_DPAD_DOWN
            else -> null
        }
    if (direction != null) {
        onUpdateNav(stepSpatialDiscoverNav(nav, direction, itemCount, columns, headerCount))
        return true
    }
    return when (event.key) {
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> {
            if (nav.headerFocused) onActivateHeader(nav.headerIndex) else onOpenItem()
            true
        }
        Key.ButtonY -> {
            if (canToggleFilter) {
                onToggleFilter()
                true
            } else {
                false
            }
        }
        else -> false
    }
}
