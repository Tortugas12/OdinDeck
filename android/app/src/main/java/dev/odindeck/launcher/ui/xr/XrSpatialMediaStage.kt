package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.HostDeps
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleGlassPill
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.consoleFocusGradientBrush
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.jellyfin.JellyfinConnectionUiState
import dev.odindeck.launcher.ui.jellyfin.JellyfinLibraryUiState
import dev.odindeck.launcher.ui.jellyfin.MediaFilterBar
import dev.odindeck.launcher.ui.jellyfin.MediaFilterState
import dev.odindeck.launcher.ui.jellyfin.MediaItemDetailSheet
import dev.odindeck.launcher.ui.jellyfin.MediaSubTab
import dev.odindeck.launcher.ui.jellyfin.MediaTypeFilter
import dev.odindeck.launcher.ui.jellyfin.applyMediaFilters
import dev.odindeck.launcher.ui.jellyfin.buildMediaCardSubtitle
import dev.odindeck.launcher.ui.jellyfin.extractMediaGenres
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt
import android.view.KeyEvent as AndroidKeyEvent

private val PosterWidthDp = 156.dp
private val PosterHeightDp = 228.dp
private val RibbonRowPitchDp = 278.dp
private val RibbonTopRestDp = 96.dp

internal data class SpatialMediaNavState(
    val headerFocused: Boolean = false,
    val headerIndex: Int = 0,
    val itemIndex: Int = 0,
)

internal const val SPATIAL_MEDIA_HEADER_COUNT = 6 // Discover, Movies, TV Shows, Local, Filter, Refresh

internal fun stepSpatialMediaNav(
    state: SpatialMediaNavState,
    direction: Int,
    itemCount: Int,
    columns: Int,
): SpatialMediaNavState {
    val safeCols = columns.coerceAtLeast(1)
    if (itemCount <= 0) {
        val nextHeader =
            when (direction) {
                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> (state.headerIndex - 1).coerceAtLeast(0)
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> (state.headerIndex + 1).coerceAtMost(SPATIAL_MEDIA_HEADER_COUNT - 1)
                else -> state.headerIndex.coerceIn(0, SPATIAL_MEDIA_HEADER_COUNT - 1)
            }
        return state.copy(headerFocused = true, headerIndex = nextHeader, itemIndex = 0)
    }
    val lastIdx = itemCount - 1
    val clampedItem = state.itemIndex.coerceIn(0, lastIdx)
    val clampedHeader = state.headerIndex.coerceIn(0, SPATIAL_MEDIA_HEADER_COUNT - 1)
    if (state.headerFocused) {
        return when (direction) {
            AndroidKeyEvent.KEYCODE_DPAD_LEFT ->
                state.copy(headerIndex = (clampedHeader - 1).coerceAtLeast(0), itemIndex = clampedItem)
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT ->
                state.copy(headerIndex = (clampedHeader + 1).coerceAtMost(SPATIAL_MEDIA_HEADER_COUNT - 1), itemIndex = clampedItem)
            AndroidKeyEvent.KEYCODE_DPAD_DOWN ->
                state.copy(headerFocused = false, headerIndex = clampedHeader, itemIndex = clampedItem)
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
internal fun SpatialMediaStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    hasModalOpen: Boolean = false,
    onMediaDetailOpenChanged: (Boolean) -> Unit = {},
) {
    val jellyfinVm = deps.jellyfinViewModel
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val connectionState by
        jellyfinVm?.connectionState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinConnectionUiState()) }
    val libraryState by
        jellyfinVm?.libraryState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinLibraryUiState()) }
    val selectedItem by
        jellyfinVm?.selectedMediaItem?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(null) }
    val filterState by
        jellyfinVm?.mediaFilterState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(MediaFilterState()) }

    LaunchedEffect(selectedItem != null) {
        onMediaDetailOpenChanged(selectedItem != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onMediaDetailOpenChanged(false) }
    }

    if (!connectionState.isConnected) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
            SpatialEmptyGlassCard(
                title = "Connect your Jellyfin server",
                actionLabel = "Configure Jellyfin",
                onAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_JELLYFIN)) },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        return
    }

    SpatialMediaConnectedContent(
        navState = navState,
        filterEditingFieldKey = filterEditingFieldKey,
        gridColumns = gridColumns,
        deps = deps,
        libraryState = libraryState,
        selectedItem = selectedItem,
        filterState = filterState,
        useExternalPlayer = prefs.jellyfinUseExternalPlayer,
        hasModalOpen = hasModalOpen,
        onUpdateNav = onUpdateNav,
        onUpdateFilterEditing = onUpdateFilterEditing,
    )
}

@Composable
private fun SpatialMediaConnectedContent(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    deps: HostDeps,
    libraryState: JellyfinLibraryUiState,
    selectedItem: JellyfinMediaItem?,
    filterState: MediaFilterState,
    useExternalPlayer: Boolean,
    hasModalOpen: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
) {
    val jellyfinVm = deps.jellyfinViewModel
    val localVideos = collectSpatialLocalVideos(deps)
    var selectedTab by rememberSaveable { mutableStateOf(MediaSubTab.DISCOVER) }
    val (activeItems, availableGenres) = rememberSpatialMediaCatalog(selectedTab, libraryState, filterState, localVideos)
    val columns = gridColumns.coerceIn(4, 6)
    var spatialNav by remember(selectedTab, filterState.isActive) {
        mutableStateOf(SpatialMediaNavState(headerFocused = activeItems.isEmpty()))
    }
    val safeItemIndex = spatialNav.itemIndex.coerceIn(0, (activeItems.size - 1).coerceAtLeast(0))
    val focusRequester = remember { FocusRequester() }
    SpatialMediaFocusEffect(focusRequester, navState.showFilterBar, selectedItem != null)

    val activateHeader: (Int) -> Unit = { idx ->
        activateSpatialMediaHeader(idx, selectedTab, navState, deps, { selectedTab = it }, onUpdateNav)
    }
    val hasOverlay = navState.showFilterBar || selectedItem != null
    val overlayModel =
        SpatialMediaOverlayModel(
            showFilterBar = navState.showFilterBar,
            selectedTab = selectedTab,
            filterState = filterState,
            availableGenres = availableGenres,
            filterEditingFieldKey = filterEditingFieldKey,
            selectedItem = selectedItem,
            libraryState = libraryState,
            useExternalPlayer = useExternalPlayer,
            isFilterBarActiveLayer = !hasModalOpen && selectedItem == null,
        )

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .blockFocusEntry(hasOverlay)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (hasOverlay) return@onPreviewKeyEvent false
                        handleSpatialMediaKey(
                            event,
                            spatialNav,
                            activeItems.size,
                            columns,
                            { spatialNav = it },
                            activateHeader,
                            {
                                activeItems.getOrNull(safeItemIndex)?.let { item ->
                                    openSpatialMediaItem(deps, selectedTab, localVideos, safeItemIndex, item)
                                }
                            },
                            { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
                        )
                    },
        ) {
            Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
            SpatialMediaCatalogLayer(
                activeItems = activeItems,
                columns = columns,
                safeItemIndex = safeItemIndex,
                spatialNav = spatialNav,
                isFilterActive = filterState.isActive,
                onEmptyAction = {
                    if (filterState.isActive) jellyfinVm?.mediaFilterState?.value = MediaFilterState() else jellyfinVm?.refreshLibrary()
                },
                onSelectItem = { idx, item ->
                    if (!spatialNav.headerFocused && idx == safeItemIndex) {
                        openSpatialMediaItem(deps, selectedTab, localVideos, idx, item)
                    } else {
                        spatialNav = spatialNav.copy(headerFocused = false, itemIndex = idx)
                    }
                },
            )
            SpatialMediaHeaderBar(
                selectedTab = selectedTab,
                showFilterBar = navState.showFilterBar,
                isFilterActive = filterState.isActive,
                isLoading = libraryState.isLoading,
                nav = spatialNav,
                onActivateHeader = { idx ->
                    spatialNav = spatialNav.copy(headerFocused = true, headerIndex = idx)
                    activateHeader(idx)
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        SpatialMediaOverlays(overlayModel, deps, onUpdateFilterEditing) { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) }
    }
}

@Composable
private fun collectSpatialLocalVideos(deps: HostDeps): List<LocalVideoFile> {
    val videos by
        remember(deps.jellyfinDownloadsViewModel) {
            deps.jellyfinDownloadsViewModel
                ?.uiState
                ?.map { it.localVideos }
        }?.collectAsStateWithLifecycle(initialValue = emptyList()) ?: remember { mutableStateOf(emptyList<LocalVideoFile>()) }
    return videos
}

private fun openSpatialMediaItem(
    deps: HostDeps,
    selectedTab: MediaSubTab,
    localVideos: List<LocalVideoFile>,
    index: Int,
    item: JellyfinMediaItem,
) {
    val localMatch = if (selectedTab == MediaSubTab.LOCAL) localVideos.getOrNull(index) else null
    if (localMatch != null) {
        deps.jellyfinDownloadsViewModel?.playLocalVideo(localMatch)
    } else {
        deps.jellyfinViewModel?.selectMediaItem(item)
    }
}

private fun activateSpatialMediaHeader(
    idx: Int,
    selectedTab: MediaSubTab,
    navState: ConsoleNavState,
    deps: HostDeps,
    onSelectTab: (MediaSubTab) -> Unit,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    when (idx) {
        0 -> onSelectTab(MediaSubTab.DISCOVER)
        1 -> onSelectTab(MediaSubTab.MOVIES)
        2 -> onSelectTab(MediaSubTab.TV_SHOWS)
        3 -> onSelectTab(MediaSubTab.LOCAL)
        4 -> onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState))
        5 ->
            if (selectedTab == MediaSubTab.LOCAL) {
                deps.jellyfinDownloadsViewModel?.refreshLocalVideos()
            } else {
                deps.jellyfinViewModel?.refreshLibrary()
            }
    }
}

@Composable
private fun SpatialMediaFocusEffect(
    focusRequester: FocusRequester,
    showFilterBar: Boolean,
    hasSelectedItem: Boolean,
) {
    val inputModeManager = LocalInputModeManager.current
    val focusRestoreEpoch = LocalStageFocusRestoreEpoch.current
    LaunchedEffect(Unit, focusRestoreEpoch, showFilterBar, hasSelectedItem) {
        if (!showFilterBar && !hasSelectedItem) acquireFocusWithRetry(focusRequester, inputModeManager)
    }
}

private data class SpatialMediaOverlayModel(
    val showFilterBar: Boolean,
    val selectedTab: MediaSubTab,
    val filterState: MediaFilterState,
    val availableGenres: List<String>,
    val filterEditingFieldKey: String?,
    val selectedItem: JellyfinMediaItem?,
    val libraryState: JellyfinLibraryUiState,
    val useExternalPlayer: Boolean,
    val isFilterBarActiveLayer: Boolean,
)

@Composable
private fun SpatialMediaCatalogLayer(
    activeItems: List<JellyfinMediaItem>,
    columns: Int,
    safeItemIndex: Int,
    spatialNav: SpatialMediaNavState,
    isFilterActive: Boolean,
    onEmptyAction: () -> Unit,
    onSelectItem: (Int, JellyfinMediaItem) -> Unit,
) {
    if (activeItems.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            SpatialEmptyGlassCard(
                title = if (isFilterActive) "No matching movies or shows" else "Your Jellyfin library is empty",
                actionLabel = if (isFilterActive) "Reset Filters" else "Refresh Library",
                onAction = onEmptyAction,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    } else {
        SpatialMediaPosterRibbon(
            items = activeItems,
            columns = columns,
            focusedIndex = safeItemIndex,
            headerFocused = spatialNav.headerFocused,
            onClickItem = onSelectItem,
        )
    }
}

@Composable
private fun SpatialMediaOverlays(
    model: SpatialMediaOverlayModel,
    deps: HostDeps,
    onUpdateFilterEditing: (String?) -> Unit,
    onDismissFilterBar: () -> Unit,
) {
    val jellyfinVm = deps.jellyfinViewModel
    if (model.showFilterBar) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                        .background(ConsoleGlassTokens.ScrimColor)
                        .pointerInput(Unit) { detectTapGestures { onDismissFilterBar() } }
                        .focusProperties { canFocus = false },
            )
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 48.dp, top = 64.dp, end = 48.dp)
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                        .pointerInput(Unit) { detectTapGestures { } },
            ) {
                MediaFilterBar(
                    filter = model.filterState,
                    availableGenres = model.availableGenres,
                    showTypeFilter = model.selectedTab == MediaSubTab.DISCOVER,
                    activeEditingFieldKey = model.filterEditingFieldKey,
                    onRequestEditField = onUpdateFilterEditing,
                    onFilterChange = { updated -> jellyfinVm?.mediaFilterState?.value = updated },
                    isActiveLayer = model.isFilterBarActiveLayer,
                )
            }
        }
    }
    model.selectedItem?.let { item ->
        Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.OVERLAY)) {
            MediaItemDetailSheet(
                item = item,
                seasons = model.libraryState.seasons,
                episodes = model.libraryState.episodes,
                isLoadingSeries = model.libraryState.isLoading,
                onPlay = { target, startOver ->
                    if (model.useExternalPlayer) {
                        jellyfinVm?.launchExternalPlayer(target, startOver, deps.onLaunchIntent)
                    } else {
                        jellyfinVm?.startPlayback(target, startOver)
                    }
                },
                onOpenExternalPlayer = { target, startOver ->
                    jellyfinVm?.launchExternalPlayer(target, startOver, deps.onLaunchIntent)
                },
                onTogglePlayed = { target -> jellyfinVm?.togglePlayed(target) },
                onDismiss = { jellyfinVm?.selectMediaItem(null) },
            )
        }
    }
}

@Composable
private fun rememberSpatialMediaCatalog(
    selectedTab: MediaSubTab,
    libraryState: JellyfinLibraryUiState,
    filterState: MediaFilterState,
    localVideos: List<LocalVideoFile>,
): Pair<List<JellyfinMediaItem>, List<String>> {
    val allMediaItems =
        remember(libraryState.movies, libraryState.tvShows) {
            (libraryState.movies + libraryState.tvShows).distinctBy { it.id }
        }
    val availableGenres = remember(allMediaItems) { extractMediaGenres(allMediaItems) }
    val activeItems = rememberSpatialMediaItems(selectedTab, libraryState, allMediaItems, filterState, localVideos)
    return activeItems to availableGenres
}

@Composable
private fun rememberSpatialMediaItems(
    selectedTab: MediaSubTab,
    libraryState: JellyfinLibraryUiState,
    allMediaItems: List<JellyfinMediaItem>,
    filterState: MediaFilterState,
    localVideos: List<LocalVideoFile>,
): List<JellyfinMediaItem> =
    remember(selectedTab, libraryState, allMediaItems, filterState, localVideos) {
        when (selectedTab) {
            MediaSubTab.DISCOVER ->
                if (filterState.isActive) {
                    applyMediaFilters(allMediaItems, filterState)
                } else {
                    (libraryState.continueWatching + libraryState.nextUp + libraryState.movies + libraryState.tvShows)
                        .distinctBy { it.id }
                }
            MediaSubTab.MOVIES -> applyMediaFilters(libraryState.movies, filterState.copy(typeFilter = MediaTypeFilter.ALL))
            MediaSubTab.TV_SHOWS -> applyMediaFilters(libraryState.tvShows, filterState.copy(typeFilter = MediaTypeFilter.ALL))
            MediaSubTab.LOCAL -> localVideos.map { it.toMediaItem() }
        }
    }

@Composable
private fun SpatialMediaHeaderBar(
    selectedTab: MediaSubTab,
    showFilterBar: Boolean,
    isFilterActive: Boolean,
    isLoading: Boolean,
    nav: SpatialMediaNavState,
    onActivateHeader: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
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
            MediaSubTab.entries.forEachIndexed { idx, tab ->
                val pillFocused = nav.headerFocused && nav.headerIndex == idx
                SpatialHeaderPill(
                    label = tab.label,
                    selected = tab == selectedTab,
                    focused = pillFocused,
                    onClick = { onActivateHeader(idx) },
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            SpatialHeaderPill(
                label = if (isFilterActive) "Filter •" else "Filter",
                selected = showFilterBar || isFilterActive,
                focused = nav.headerFocused && nav.headerIndex == 4,
                icon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { onActivateHeader(4) },
            )
            SpatialHeaderPill(
                label = "Refresh",
                selected = false,
                focused = nav.headerFocused && nav.headerIndex == 5,
                enabled = !isLoading,
                icon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { onActivateHeader(5) },
            )
        }
    }
}

@Composable
private fun SpatialHeaderPill(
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
private fun SpatialMediaPosterRibbon(
    items: List<JellyfinMediaItem>,
    columns: Int,
    focusedIndex: Int,
    headerFocused: Boolean,
    onClickItem: (Int, JellyfinMediaItem) -> Unit,
) {
    val rows = remember(items, columns) { items.chunked(columns) }
    val focusedRow = (focusedIndex / columns).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val density = LocalDensity.current
    val rowPitchPx = with(density) { RibbonRowPitchDp.toPx() }
    val topRestPx = with(density) { RibbonTopRestDp.toPx() }
    val scrollPx by animateFloatAsState(
        targetValue = computeXmbRibbonScrollOffsetPx(focusedRow, rowPitchPx, topRestPx),
        animationSpec = spring(0.85f, 340f),
        label = "xr_media_ribbon_scroll",
    )
    val startRow = (focusedRow - 2).coerceAtLeast(0)
    val endRow = (focusedRow + 3).coerceAtMost(rows.lastIndex)

    Box(Modifier.fillMaxSize().padding(horizontal = 48.dp)) {
        for (rowIdx in startRow..endRow) {
            Row(
                modifier = Modifier.fillMaxWidth().offset { IntOffset(0, (scrollPx + rowIdx * rowPitchPx).roundToInt()) },
                horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
            ) {
                val effectiveFocusedRow = if (headerFocused) -1 else focusedRow
                rows[rowIdx].forEachIndexed { colIdx, item ->
                    val globalIdx = rowIdx * columns + colIdx
                    val isFocused = !headerFocused && globalIdx == focusedIndex
                    SpatialMediaPosterTile(item, rowIdx, effectiveFocusedRow, isFocused) { onClickItem(globalIdx, item) }
                }
            }
        }
    }
}

@Composable
private fun SpatialMediaPosterTile(
    item: JellyfinMediaItem,
    rowIdx: Int,
    focusedRow: Int,
    isFocused: Boolean,
    onClick: () -> Unit,
) {
    val plane = resolveXmbItemPlane(rowIdx, focusedRow, isFocused)
    val motion = spring<Float>(0.82f, 360f)
    val targetScale =
        when {
            isFocused -> 1.13f
            rowIdx == focusedRow -> 1f
            else -> 0.92f
        }
    val scale by animateFloatAsState(targetScale, motion, label = "xr_media_scale")
    val alpha by animateFloatAsState(if (rowIdx == focusedRow) 1f else 0.78f, motion, label = "xr_media_alpha")
    val shape = RoundedCornerShape(16.dp)
    val subtitle = remember(item) { buildMediaCardSubtitle(item) }
    val planeMod = if (plane != SbsDepthPlane.BACKGROUND_ROWS) Modifier.sbsDepthPlane(plane) else Modifier
    val borderMod =
        if (isFocused) {
            Modifier.border(2.5.dp, consoleFocusGradientBrush(), shape)
        } else {
            Modifier.border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shape)
        }

    Column(
        modifier =
            Modifier
                .width(PosterWidthDp)
                .then(planeMod)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SpatialMediaPosterBox(item = item, shape = shape, borderMod = borderMod)
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpatialMediaPosterBox(
    item: JellyfinMediaItem,
    shape: RoundedCornerShape,
    borderMod: Modifier,
) {
    Box(
        modifier =
            Modifier
                .size(PosterWidthDp, PosterHeightDp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(borderMod),
    ) {
        if (item.primaryImageUrl != null) {
            AsyncImage(
                model = item.primaryImageUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(40.dp).align(Alignment.Center),
            )
        }
        if (item.isPlayed) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Watched",
                tint = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f)),
            )
        }
        if (item.playedPercentage > 0f && !item.isPlayed) {
            LinearProgressIndicator(
                progress = { (item.playedPercentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
            )
        }
    }
}

private fun handleSpatialMediaKey(
    event: KeyEvent,
    nav: SpatialMediaNavState,
    itemCount: Int,
    columns: Int,
    onUpdateSpatialNav: (SpatialMediaNavState) -> Unit,
    onActivateHeader: (Int) -> Unit,
    onOpenFocusedItem: () -> Unit,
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
        onUpdateSpatialNav(stepSpatialMediaNav(nav, direction, itemCount, columns))
        return true
    }
    return when (event.key) {
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> {
            if (nav.headerFocused) onActivateHeader(nav.headerIndex) else onOpenFocusedItem()
            true
        }
        Key.ButtonY -> {
            onToggleFilter()
            true
        }
        else -> false
    }
}
