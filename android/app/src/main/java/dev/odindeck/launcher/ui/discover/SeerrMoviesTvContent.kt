package dev.odindeck.launcher.ui.discover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.ui.InlineFilterCallbacks
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FilterPopupOverlay
import dev.odindeck.launcher.ui.components.UserPullToRefreshBox
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.resolveMediaPosterCardWidth
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed

@Composable
internal fun SeerrMoviesTvContent(
    state: SeerrUiState,
    callbacks: SeerrHubCallbacks,
    gridColumns: Int,
    filterUi: DiscoverFilterUiState,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    subTabHeader: (@Composable () -> Unit)? = null,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
    modifier: Modifier = Modifier,
) {
    var queryDraft by remember(state.searchQuery) { mutableStateOf(state.searchQuery) }
    var localEditKey by remember { mutableStateOf<String?>(null) }
    val resolvedEditKey = if (filterUi.onEditingFieldChange != null) filterUi.activeEditingFieldKey else localEditKey
    val handleEdit: (String?) -> Unit = { key ->
        if (filterUi.onEditingFieldChange != null) filterUi.onEditingFieldChange.invoke(key) else localEditKey = key
    }
    val isSearchActive = state.searchQuery.isNotBlank()
    val filterCloseEpoch = rememberStageFocusRestoreEpoch(hasOverlayOpen = filterUi.showFilterBar)
    val hasContentFocus = if (isSearchActive) state.filteredSearchResults.isNotEmpty() else state.hasBrowseShelves
    RequestInitialFocus(
        focusRequester = contentFirstFocus,
        key = isSearchActive to hasContentFocus,
        enabled = hasContentFocus && !filterUi.showFilterBar,
        extraRestoreEpoch = filterCloseEpoch,
    )
    RequestInitialFocus(
        focusRequester = headerFirstFocus,
        key = isSearchActive to hasContentFocus,
        enabled = !hasContentFocus && !filterUi.showFilterBar,
        extraRestoreEpoch = filterCloseEpoch,
    )
    DisposableEffect(Unit) {
        onDispose {
            inlineFilter.onVisibleChanged(false)
            inlineFilter.onFocusedChanged(false)
        }
    }

    val combinedHeader: @Composable () -> Unit = {
        SeerrMoviesTvHeaderBlock(
            state = state,
            queryDraft = queryDraft,
            onQueryDraftChange = { queryDraft = it },
            filterUi = filterUi,
            editingKey = resolvedEditKey,
            onRequestEdit = handleEdit,
            subTabHeader = subTabHeader,
            inlineFilter = inlineFilter,
            headerFirstFocus = headerFirstFocus,
            callbacks = callbacks,
        )
    }

    val matchCount = resolveSeerrMatchCount(state, isSearchActive)

    Box(modifier = modifier.fillMaxSize()) {
        UserPullToRefreshBox(
            isLoading = if (isSearchActive) state.isSearchLoading else state.isBrowseLoading,
            onRefresh = { refreshMoviesTv(state, isSearchActive, callbacks) },
            modifier = Modifier.fillMaxSize().blockFocusEntry(filterUi.showFilterBar),
        ) {
            if (isSearchActive) {
                SeerrSearchGridContent(
                    state = state,
                    gridColumns = gridColumns,
                    callbacks = callbacks,
                    headerContent = combinedHeader,
                    headerFocusRequester = headerFirstFocus,
                    firstItemFocusRequester = contentFirstFocus,
                    onHeaderVisibleChanged = inlineFilter.onVisibleChanged,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SeerrBrowseShelvesContent(
                    state = state,
                    gridColumns = gridColumns,
                    callbacks = callbacks,
                    headerContent = combinedHeader,
                    headerFocusRequester = headerFirstFocus,
                    firstItemFocusRequester = contentFirstFocus,
                    onHeaderVisibleChanged = inlineFilter.onVisibleChanged,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        SeerrFilterPopupOverlay(
            visible = filterUi.showFilterBar,
            matchCount = matchCount,
            isSearchActive = isSearchActive,
            searchTypeFilter = state.searchTypeFilter,
            queryDraft = queryDraft,
            onQueryDraftChange = { queryDraft = it },
            resolvedEditKey = resolvedEditKey,
            handleEdit = handleEdit,
            isActiveLayer = filterUi.isActiveLayer,
            onDismiss = filterUi.onToggleFilterBar,
            callbacks = callbacks,
        )
    }
}

private fun refreshMoviesTv(
    state: SeerrUiState,
    isSearchActive: Boolean,
    callbacks: SeerrHubCallbacks,
) {
    if (isSearchActive) callbacks.onSetSearchPage(state.searchPage) else callbacks.onRefreshBrowse(true)
}

@Composable
@Suppress("LongParameterList")
private fun SeerrFilterPopupOverlay(
    visible: Boolean,
    matchCount: Int,
    isSearchActive: Boolean,
    searchTypeFilter: SeerrSearchTypeFilter,
    queryDraft: String,
    onQueryDraftChange: (String) -> Unit,
    resolvedEditKey: String?,
    handleEdit: (String?) -> Unit,
    isActiveLayer: Boolean,
    onDismiss: () -> Unit,
    callbacks: SeerrHubCallbacks,
) {
    FilterPopupOverlay(
        visible = visible,
        title = stringResource(R.string.ui_search_movies_tv),
        matchCountLabel = if (matchCount == 1) "1 title" else "$matchCount titles",
        hasActiveFilters = isSearchActive || searchTypeFilter != SeerrSearchTypeFilter.ALL,
        onResetFilters = {
            onQueryDraftChange("")
            callbacks.onClearSearch()
        },
        onDismiss = onDismiss,
    ) {
        SeerrSearchFilterBar(
            queryDraft = queryDraft,
            onQueryDraftChange = onQueryDraftChange,
            selectedType = searchTypeFilter,
            activeEditingFieldKey = resolvedEditKey,
            onRequestEdit = handleEdit,
            isActiveLayer = isActiveLayer && visible,
            isPopupMode = true,
            onSubmitSearch = {
                handleEdit(null)
                callbacks.onUpdateSearch(queryDraft, searchTypeFilter)
            },
            onSelectType = { type ->
                callbacks.onSetSearchTypeFilter(type)
                if (queryDraft.isNotBlank()) callbacks.onUpdateSearch(queryDraft, type)
            },
            onClearSearch = {
                onQueryDraftChange("")
                callbacks.onClearSearch()
            },
        )
    }
}

@Composable
private fun SeerrMoviesTvHeaderBlock(
    state: SeerrUiState,
    queryDraft: String,
    onQueryDraftChange: (String) -> Unit,
    filterUi: DiscoverFilterUiState,
    editingKey: String?,
    onRequestEdit: (String?) -> Unit,
    subTabHeader: (@Composable () -> Unit)?,
    inlineFilter: InlineFilterCallbacks,
    headerFirstFocus: FocusRequester,
    callbacks: SeerrHubCallbacks,
) {
    val isLoading = state.isBrowseLoading || state.isSearchLoading
    val isSearchActive = state.searchQuery.isNotBlank()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        subTabHeader?.invoke()
        SeerrSearchFilterBar(
            queryDraft = queryDraft,
            onQueryDraftChange = onQueryDraftChange,
            selectedType = state.searchTypeFilter,
            activeEditingFieldKey = editingKey,
            onRequestEdit = onRequestEdit,
            isActiveLayer = filterUi.isActiveLayer && !filterUi.showFilterBar,
            isPopupMode = false,
            expanded = inlineFilter.isExpanded,
            focusRequestEpoch = inlineFilter.focusRequestEpoch,
            onBarFocusChanged = inlineFilter.onFocusedChanged,
            externalSearchFocusRequester = headerFirstFocus,
            onSubmitSearch = {
                onRequestEdit(null)
                callbacks.onUpdateSearch(queryDraft, state.searchTypeFilter)
            },
            onSelectType = { type ->
                callbacks.onSetSearchTypeFilter(type)
                if (queryDraft.isNotBlank()) callbacks.onUpdateSearch(queryDraft, type)
            },
            onClearSearch = {
                onQueryDraftChange("")
                callbacks.onClearSearch()
            },
        )
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
        }
        val err = (if (isSearchActive) state.searchError else state.browseError)?.takeIf { it.isNotBlank() }
        if (err != null) {
            SeerrErrorBanner(
                message = err,
                onRetry = {
                    if (isSearchActive) {
                        callbacks.onUpdateSearch(state.searchQuery, state.searchTypeFilter)
                    } else {
                        callbacks.onRefreshBrowse(true)
                    }
                },
                onOpenSettings = callbacks.onOpenSettings,
            )
        }
    }
}

@Composable
internal fun SeerrSearchFilterBar(
    queryDraft: String,
    onQueryDraftChange: (String) -> Unit,
    selectedType: SeerrSearchTypeFilter,
    activeEditingFieldKey: String?,
    onRequestEdit: (String?) -> Unit,
    isActiveLayer: Boolean,
    onSubmitSearch: () -> Unit,
    onSelectType: (SeerrSearchTypeFilter) -> Unit,
    onClearSearch: () -> Unit,
    isPopupMode: Boolean = true,
    expanded: Boolean = true,
    focusRequestEpoch: Int = 0,
    onBarFocusChanged: ((Boolean) -> Unit)? = null,
    externalSearchFocusRequester: FocusRequester? = null,
) {
    var barHasFocus by remember { mutableStateOf(false) }
    val internalSearchFocus = remember { FocusRequester() }
    val searchFocusRequester = externalSearchFocusRequester ?: internalSearchFocus
    SeerrSearchBarFocusEffects(
        searchFocusRequester = searchFocusRequester,
        isPopupMode = isPopupMode,
        isActiveLayer = isActiveLayer,
        focusRequestEpoch = focusRequestEpoch,
        barHasFocus = barHasFocus,
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isPopupMode) ConsoleGlassTokens.popupSurfaceColor() else ConsoleGlassTokens.surfaceColor(),
        border = BorderStroke(1.dp, if (isPopupMode) ConsoleGlassTokens.elevatedBorderBrush() else ConsoleGlassTokens.borderBrush()),
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (isPopupMode) it.blockFocusEntry(!isActiveLayer) else it }
                .onFocusChanged {
                    barHasFocus = it.hasFocus
                    onBarFocusChanged?.invoke(it.hasFocus)
                },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ConsoleTextField(
                    fieldKey = "seerr_discover_search",
                    value = queryDraft,
                    onValueChange = onQueryDraftChange,
                    activeEditingFieldKey = activeEditingFieldKey,
                    onRequestEdit = onRequestEdit,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = stringResource(R.string.ui_search_movies_tv_shows),
                    imeAction = ImeAction.Search,
                    onImeAction = onSubmitSearch,
                    focusRequester = searchFocusRequester,
                    modifier = Modifier.weight(1f),
                )
                ConsoleTonalButton(onClick = onSubmitSearch) { Text(stringResource(R.string.ui_search)) }
                if (!isPopupMode && queryDraft.isNotBlank()) {
                    ConsoleOutlinedButton(onClick = onClearSearch) { Text(stringResource(R.string.ui_clear)) }
                }
            }
            AnimatedVisibility(visible = isPopupMode || expanded || selectedType != SeerrSearchTypeFilter.ALL) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeerrSearchTypeFilter.entries.forEach { option ->
                        ConsoleFilterChip(
                            selected = selectedType == option,
                            onClick = { onSelectType(option) },
                            label = { Text(option.label) },
                        )
                    }
                }
            }
        }
    }
}

private fun resolveSeerrMatchCount(
    state: SeerrUiState,
    isSearchActive: Boolean,
): Int =
    if (isSearchActive) {
        state.filteredSearchResults.size
    } else {
        (state.trending + state.popularMovies + state.popularTv + state.upcomingMovies + state.upcomingTv)
            .distinctBy { it.stableKey }
            .size
    }

@Composable
private fun SeerrSearchBarFocusEffects(
    searchFocusRequester: FocusRequester,
    isPopupMode: Boolean,
    isActiveLayer: Boolean,
    focusRequestEpoch: Int,
    barHasFocus: Boolean,
) {
    var wasActiveLayer by remember { mutableStateOf(isActiveLayer) }
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    RequestInitialFocus(
        focusRequester = searchFocusRequester,
        key = "seerr_search_filter_bar",
        enabled = isPopupMode && isActiveLayer,
        restoreWithStageEpoch = false,
    )
    LaunchedEffect(focusRequestEpoch) {
        if (!isPopupMode && focusRequestEpoch > 0) {
            acquireFocusWithRetry(searchFocusRequester, inputModeManager)
        }
    }
    LaunchedEffect(isActiveLayer, isPopupMode) {
        if (isPopupMode && isActiveLayer && !wasActiveLayer) {
            acquireFocusWithRetry(searchFocusRequester, inputModeManager)
        }
        wasActiveLayer = isActiveLayer
    }
    LaunchedEffect(overlayRecoveryEpoch, isActiveLayer, isPopupMode) {
        if (isPopupMode &&
            shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = isActiveLayer, overlayRecoveryEpoch, barHasFocus)
        ) {
            acquireFocusWithRetry(searchFocusRequester, inputModeManager)
        }
    }
}

@Composable
private fun SeerrBrowseShelvesContent(
    state: SeerrUiState,
    gridColumns: Int,
    callbacks: SeerrHubCallbacks,
    headerContent: @Composable () -> Unit,
    headerFocusRequester: FocusRequester,
    firstItemFocusRequester: FocusRequester,
    onHeaderVisibleChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shelves =
        remember(state.trending, state.popularMovies, state.popularTv, state.upcomingMovies, state.upcomingTv) {
            listOf(
                "Trending Now" to state.trending,
                "Popular Movies" to state.popularMovies,
                "Popular TV Shows" to state.popularTv,
                "Upcoming Movies" to state.upcomingMovies,
                "Upcoming TV Shows" to state.upcomingTv,
            ).filter { it.second.isNotEmpty() }
        }
    val listState = rememberLazyListState()
    LaunchedEffect(shelves.isNotEmpty()) {
        withFrameNanos { }
        withFrameNanos { }
        if (listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }
    val isHeaderVisible by
        remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 24 }
        }
    LaunchedEffect(isHeaderVisible) { onHeaderVisibleChanged(isHeaderVisible) }
    val scope = rememberCoroutineScope()
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = { shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) },
            onScrollToTop = { scope.launch { listState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = { scope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFocusRequester) },
        )
    val dockClearanceDp = LocalBottomDockClearanceDp.current
    LazyColumn(
        state = listState,
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = 8.dp,
                bottom = 8.dp + dockClearanceDp.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "seerr_browse_header") { headerContent() }
        if (shelves.isEmpty() && !state.isBrowseLoading) {
            item(key = "seerr_browse_empty") {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.Explore,
                    title = stringResource(R.string.ui_no_discovery_items_loaded),
                    message = stringResource(R.string.ui_tap_refresh_or_verify_your_seerr_connection_in),
                    primaryActionLabel = stringResource(R.string.ui_refresh),
                    onPrimaryAction = { callbacks.onRefreshBrowse(true) },
                )
            }
        } else {
            shelves.forEachIndexed { shelfIndex, (title, items) ->
                item(key = "shelf:$title") {
                    SeerrShelfRow(
                        title = title,
                        items = items,
                        gridColumns = gridColumns,
                        firstItemFocus = if (shelfIndex == 0) firstItemFocusRequester else null,
                        upModifier = if (shelfIndex == 0) scrollUpModifier else Modifier,
                        onSelectCard = { card -> callbacks.onOpenDetail(card.mediaType, card.tmdbId, card) },
                    )
                }
            }
            if (state.browseHasMore) {
                item(key = "seerr_browse_load_more") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        ConsoleTonalButton(
                            onClick = { callbacks.onLoadMoreBrowse(state.browsePage + 1) },
                            enabled = !state.isBrowseLoading,
                        ) {
                            Text(stringResource(R.string.ui_load_more_titles_page, state.browsePage + 1))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeerrShelfRow(
    title: String,
    items: List<SeerrMediaCardUi>,
    gridColumns: Int,
    firstItemFocus: FocusRequester?,
    upModifier: Modifier,
    onSelectCard: (SeerrMediaCardUi) -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cardWidth = resolveMediaPosterCardWidth(maxWidth, gridColumns, isCompactPortrait)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(items, key = { _, item -> item.stableKey }) { index, card ->
                    val mod =
                        Modifier
                            .width(cardWidth)
                            .let { if (index == 0 && firstItemFocus != null) it.focusRequester(firstItemFocus) else it }
                            .then(upModifier)
                    SeerrPosterCard(card = card, onClick = { onSelectCard(card) }, modifier = mod)
                }
            }
        }
    }
}

@Composable
private fun SeerrSearchGridContent(
    state: SeerrUiState,
    gridColumns: Int,
    callbacks: SeerrHubCallbacks,
    headerContent: @Composable () -> Unit,
    headerFocusRequester: FocusRequester,
    firstItemFocusRequester: FocusRequester,
    onHeaderVisibleChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = state.filteredSearchResults
    val clampedCols = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()).coerceIn(2, 7)
    val gridState = rememberLazyGridState()
    val isHeaderVisible by
        remember(gridState) {
            derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 24 }
        }
    LaunchedEffect(isHeaderVisible) { onHeaderVisibleChanged(isHeaderVisible) }
    val scope = rememberCoroutineScope()
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = { shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) },
            onScrollToTop = { scope.launch { gridState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = { scope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, headerFocusRequester) },
        )
    val dockClearanceDp = LocalBottomDockClearanceDp.current
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(clampedCols),
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = 10.dp,
                bottom = 10.dp + dockClearanceDp.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "seerr_search_header", span = { GridItemSpan(maxLineSpan) }) { headerContent() }
        if (items.isEmpty() && !state.isSearchLoading) {
            item(key = "seerr_search_empty", span = { GridItemSpan(maxLineSpan) }) {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = stringResource(R.string.ui_no_matching_movies_or_tv_shows),
                    message = stringResource(R.string.ui_try_a_different_search_query_or_switch_the),
                    primaryActionLabel = stringResource(R.string.ui_clear_search_2),
                    onPrimaryAction = callbacks.onClearSearch,
                )
            }
        } else {
            gridItemsIndexed(items, key = { _, card -> card.stableKey }) { index, card ->
                val mod =
                    Modifier
                        .let { if (index == 0) it.focusRequester(firstItemFocusRequester) else it }
                        .let { if (index < clampedCols) it.then(scrollUpModifier) else it }
                SeerrPosterCard(
                    card = card,
                    onClick = { callbacks.onOpenDetail(card.mediaType, card.tmdbId, card) },
                    modifier = mod,
                )
            }
            if (state.searchTotalPages > 1) {
                item(key = "seerr_search_pagination", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    ) {
                        Text(
                            text =
                                stringResource(
                                    R.string.ui_page_of_results,
                                    state.searchPage,
                                    state.searchTotalPages,
                                    state.searchTotalResults,
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleOutlinedButton(
                                onClick = { callbacks.onSetSearchPage(state.searchPage - 1) },
                                enabled = state.searchPage > 1 && !state.isSearchLoading,
                            ) { Text(stringResource(R.string.ui_prev)) }
                            ConsoleOutlinedButton(
                                onClick = { callbacks.onSetSearchPage(state.searchPage + 1) },
                                enabled = state.searchPage < state.searchTotalPages && !state.isSearchLoading,
                            ) { Text(stringResource(R.string.ui_next)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeerrPosterCard(
    card: SeerrMediaCardUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pack = LocalThemePack.current
    val cornerRadius = pack.cardCornerRadiusDp.dp
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val subtitle =
        remember(card.mediaType, card.year, card.voteAverage) {
            buildList {
                add(card.mediaType.label)
                card.year?.let { add(it.toString()) }
                card.voteAverage?.let { add(String.format(Locale.US, "★%.1f", it)) }
            }.joinToString("·")
        }
    Column(
        modifier = modifier.consoleClickable(cornerRadius = cornerRadius, interactionSource = interactionSource, onClick = onClick),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .consoleFocusRing(focused, cornerRadius, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (card.posterUrl != null) {
                    AsyncImage(
                        model = card.posterUrl,
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp).align(Alignment.Center),
                    )
                }
                if (card.mediaStatus != SeerrMediaStatus.UNKNOWN) {
                    SeerrStatusCornerPill(
                        status = card.mediaStatus,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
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
internal fun SeerrStatusCornerPill(
    status: SeerrMediaStatus,
    modifier: Modifier = Modifier,
) {
    val (bg, label) =
        when (status) {
            SeerrMediaStatus.AVAILABLE -> Color(0xFF10B981) to "Available"
            SeerrMediaStatus.PARTIALLY_AVAILABLE -> Color(0xFF0EA5E9) to "Partial"
            SeerrMediaStatus.PROCESSING -> Color(0xFF6366F1) to "Processing"
            SeerrMediaStatus.PENDING -> Color(0xFFF59E0B) to "Pending"
            SeerrMediaStatus.UNKNOWN -> Color.Transparent to ""
        }
    if (label.isBlank()) return
    Box(
        modifier =
            modifier
                .background(bg.copy(alpha = 0.92f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SeerrErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ConsoleTonalButton(onClick = onRetry) { Text(stringResource(R.string.ui_retry)) }
            ConsoleOutlinedButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_settings))
            }
        }
    }
}
