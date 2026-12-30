package dev.odindeck.launcher.ui.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.redump.RedumpCatalogDto
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.ui.InlineFilterCallbacks
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FilterPopupOverlay
import dev.odindeck.launcher.ui.components.UserPullToRefreshBox
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.rememberListScrollToTopModifier
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import java.util.Locale

private val BROWSE_LETTERS = listOf("", "#") + ('A'..'Z').map { it.toString() }
internal val BROWSE_STATUS_OPTIONS =
    listOf(
        "" to "All",
        "available" to "Available",
        "queued" to "Queued",
    )

internal enum class PaginationButton {
    PREV,
    NEXT,
}

internal enum class PaginationFocusTarget {
    PREV,
    NEXT,
    FILTER,
}

internal enum class PaginationRowSlot {
    TOP,
    BOTTOM,
}

internal fun resolvePaginationFocusTarget(
    clicked: PaginationButton,
    page: Int,
    totalPages: Int,
): PaginationFocusTarget {
    val safeTotal = totalPages.coerceAtLeast(1)
    val prevEnabled = page > 1
    val nextEnabled = page < safeTotal
    return when {
        clicked == PaginationButton.PREV && prevEnabled -> PaginationFocusTarget.PREV
        clicked == PaginationButton.NEXT && nextEnabled -> PaginationFocusTarget.NEXT
        prevEnabled -> PaginationFocusTarget.PREV
        nextEnabled -> PaginationFocusTarget.NEXT
        else -> PaginationFocusTarget.FILTER
    }
}

private class BrowsePaginationFocusState(
    val topPrev: FocusRequester,
    val topNext: FocusRequester,
    val bottomPrev: FocusRequester,
    val bottomNext: FocusRequester,
    val filter: FocusRequester,
    val firstResult: FocusRequester,
) {
    var pending: Pair<PaginationRowSlot, PaginationButton>? by mutableStateOf(null)
    var resultsHaveFocus: Boolean by mutableStateOf(false)
    var wasLoading: Boolean by mutableStateOf(false)

    fun requesterFor(
        row: PaginationRowSlot,
        target: PaginationFocusTarget,
        bottomMounted: Boolean,
    ): FocusRequester {
        val effectiveRow = if (row == PaginationRowSlot.BOTTOM && !bottomMounted) PaginationRowSlot.TOP else row
        return when (target) {
            PaginationFocusTarget.FILTER -> filter
            PaginationFocusTarget.PREV -> if (effectiveRow == PaginationRowSlot.TOP) topPrev else bottomPrev
            PaginationFocusTarget.NEXT -> if (effectiveRow == PaginationRowSlot.TOP) topNext else bottomNext
        }
    }

    fun requestOnClick(
        row: PaginationRowSlot,
        clicked: PaginationButton,
        targetPage: Int,
        totalPages: Int,
        bottomMounted: Boolean,
    ) {
        pending = row to clicked
        val target = resolvePaginationFocusTarget(clicked, targetPage, totalPages)
        val clickedStaysFocused =
            (clicked == PaginationButton.PREV && target == PaginationFocusTarget.PREV) ||
                (clicked == PaginationButton.NEXT && target == PaginationFocusTarget.NEXT)
        if (!clickedStaysFocused) {
            runCatching { requesterFor(row, target, bottomMounted).requestFocus() }
        }
    }
}

internal data class RedumpSystemOption(
    val slug: String,
    val displayName: String,
    val fileCount: Int,
)

internal fun buildRedumpSystemOptions(catalogs: List<RedumpCatalogDto>): List<RedumpSystemOption> =
    catalogs
        .filter { it.systemSlug.isNotBlank() }
        .groupBy { it.systemSlug.trim().lowercase(Locale.US) }
        .map { (slug, items) ->
            RedumpSystemOption(
                slug = slug,
                displayName = slug.replace('-', ' ').uppercase(Locale.US),
                fileCount = items.sumOf { it.totalFiles },
            )
        }.sortedBy { it.displayName }

private fun hasActiveBrowseFilters(state: RedumpImporterUiState): Boolean =
    state.browseQuery.isNotBlank() ||
        state.browseSystem.isNotBlank() ||
        state.browseStatus.isNotBlank() ||
        state.browseLetter.isNotBlank()

@Composable
internal fun RedumpBrowseTabContent(
    state: RedumpImporterUiState,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    onUpdateFilters: (query: String, system: String, status: String, letter: String) -> Unit,
    onSetPage: (Int) -> Unit,
    onQueueGame: (RedumpCatalogGameDto) -> Unit,
    modifier: Modifier = Modifier,
    showFilterBar: Boolean = false,
    onToggleFilterBar: () -> Unit = {},
    activeEditingFieldKey: String? = null,
    onEditingFieldChange: ((String?) -> Unit)? = null,
    isActiveLayer: Boolean = true,
    headerContent: (@Composable () -> Unit)? = null,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
    onRefresh: () -> Unit = {},
) {
    var queryDraft by remember(state.browseQuery) { mutableStateOf(state.browseQuery) }
    var localEditingKey by remember { mutableStateOf<String?>(null) }
    var showSystemPicker by remember { mutableStateOf(false) }
    val resolvedEditingKey = if (onEditingFieldChange != null) activeEditingFieldKey else localEditingKey
    val handleEdit: (String?) -> Unit = { key ->
        if (onEditingFieldChange != null) onEditingFieldChange(key) else localEditingKey = key
    }
    val systemOptions = remember(state.catalogs) { buildRedumpSystemOptions(state.catalogs) }
    val selectedSystemLabel =
        remember(state.browseSystem, systemOptions) {
            systemOptions.firstOrNull { it.slug == state.browseSystem }?.displayName ?: "All Systems"
        }
    val hasActiveFilters = remember(state) { hasActiveBrowseFilters(state) }
    val listState = rememberLazyListState()
    BrowseInlineVisibilityEffect(listState, inlineFilter)
    val scrollUpModifier = rememberListScrollToTopModifier(listState, headerFirstFocus)
    val pageFocus = rememberBrowsePaginationFocusState(headerFirstFocus)
    BrowsePaginationFocusEffect(state = state, pageFocus = pageFocus)
    val onPageClick: (PaginationRowSlot, PaginationButton) -> Unit = { row, button ->
        val targetPage = (state.browsePage + if (button == PaginationButton.PREV) -1 else 1).coerceAtLeast(1)
        pageFocus.requestOnClick(row, button, targetPage, state.browseTotalPages, state.browseItems.isNotEmpty())
        onSetPage(targetPage)
    }
    val filterCallbacks =
        RedumpBrowseFilterCallbacks(
            onQueryDraftChange = { queryDraft = it },
            onRequestEdit = handleEdit,
            onSubmitSearch = {
                handleEdit(null)
                onUpdateFilters(queryDraft, state.browseSystem, state.browseStatus, state.browseLetter)
            },
            onOpenSystemPicker = { showSystemPicker = true },
            onSelectStatus = { onUpdateFilters(queryDraft, state.browseSystem, it, state.browseLetter) },
            onSelectLetter = { onUpdateFilters(queryDraft, state.browseSystem, state.browseStatus, it) },
            onResetFilters = {
                queryDraft = ""
                onUpdateFilters("", "", "", "")
            },
        )

    Box(modifier = modifier.fillMaxSize()) {
        RedumpBrowseMainList(
            state = state,
            listState = listState,
            showFilterBar = showFilterBar,
            showSystemPicker = showSystemPicker,
            headerContent = headerContent,
            queryDraft = queryDraft,
            selectedSystemLabel = selectedSystemLabel,
            hasActiveFilters = hasActiveFilters,
            resolvedEditingKey = resolvedEditingKey,
            isActiveLayer = isActiveLayer,
            inlineFilter = inlineFilter,
            headerFirstFocus = headerFirstFocus,
            contentFirstFocus = contentFirstFocus,
            pageFocus = pageFocus,
            scrollUpModifier = scrollUpModifier,
            onPageClick = onPageClick,
            onQueueGame = onQueueGame,
            onRefresh = onRefresh,
            callbacks = filterCallbacks,
        )
        RedumpBrowsePopupHost(
            visible = showFilterBar && !showSystemPicker,
            totalItems = state.browseTotalItems,
            queryDraft = queryDraft,
            selectedSystemLabel = selectedSystemLabel,
            selectedStatus = state.browseStatus,
            selectedLetter = state.browseLetter,
            hasActiveFilters = hasActiveFilters,
            activeEditingFieldKey = resolvedEditingKey,
            isActiveLayer = isActiveLayer && showFilterBar && !showSystemPicker,
            onDismiss = onToggleFilterBar,
            callbacks = filterCallbacks,
        )
    }

    if (showSystemPicker) {
        RedumpSystemPickerDialog(
            options = systemOptions,
            selectedSlug = state.browseSystem,
            onDismiss = { showSystemPicker = false },
            onSelectSystem = { slug ->
                showSystemPicker = false
                onUpdateFilters(queryDraft, slug, state.browseStatus, state.browseLetter)
            },
        )
    }
}

@Composable
private fun BrowseInlineVisibilityEffect(
    listState: androidx.compose.foundation.lazy.LazyListState,
    inlineFilter: InlineFilterCallbacks,
) {
    val isHeaderVisible by
        remember(listState) {
            derivedStateOf {
                listState.layoutInfo.visibleItemsInfo.any { it.key == "browse_filter_bar" && it.offset >= -24 }
            }
        }
    LaunchedEffect(isHeaderVisible) { inlineFilter.onVisibleChanged(isHeaderVisible) }
    DisposableEffect(Unit) {
        onDispose {
            inlineFilter.onVisibleChanged(false)
            inlineFilter.onFocusedChanged(false)
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun RedumpBrowseMainList(
    state: RedumpImporterUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    showFilterBar: Boolean,
    showSystemPicker: Boolean,
    headerContent: (@Composable () -> Unit)?,
    queryDraft: String,
    selectedSystemLabel: String,
    hasActiveFilters: Boolean,
    resolvedEditingKey: String?,
    isActiveLayer: Boolean,
    inlineFilter: InlineFilterCallbacks,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    pageFocus: BrowsePaginationFocusState,
    scrollUpModifier: Modifier,
    onPageClick: (PaginationRowSlot, PaginationButton) -> Unit,
    onQueueGame: (RedumpCatalogGameDto) -> Unit,
    onRefresh: () -> Unit,
    callbacks: RedumpBrowseFilterCallbacks,
) {
    UserPullToRefreshBox(
        isLoading = state.isBrowseLoading,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = ConsoleScreenChrome.ListContentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .blockFocusEntry(showFilterBar || showSystemPicker)
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
        ) {
            if (headerContent != null) {
                item(key = "browse_sub_tab_header") { headerContent() }
            }
            item(key = "browse_filter_bar") {
                RedumpBrowseFilterBar(
                    queryDraft = queryDraft,
                    selectedSystemLabel = selectedSystemLabel,
                    selectedStatus = state.browseStatus,
                    selectedLetter = state.browseLetter,
                    hasActiveFilters = hasActiveFilters,
                    activeEditingFieldKey = resolvedEditingKey,
                    isActiveLayer = isActiveLayer && !showFilterBar && !showSystemPicker,
                    isPopupMode = false,
                    expanded = inlineFilter.isExpanded,
                    onExpandedChange = inlineFilter.onExpandedChange,
                    focusRequestEpoch = inlineFilter.focusRequestEpoch,
                    onBarFocusChanged = inlineFilter.onFocusedChanged,
                    externalSearchFocusRequester = if (state.browseItems.isEmpty()) contentFirstFocus else headerFirstFocus,
                    callbacks = callbacks,
                )
            }
            state.browseError?.takeIf { it.isNotBlank() }?.let { err ->
                item(key = "browse_error") {
                    Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            item(key = "browse_top_pagination") {
                TopBrowsePaginationRow(
                    state,
                    pageFocus,
                    scrollUpModifier,
                    onPageClick,
                )
            }
            browseResultsItems(
                state = state,
                firstResultFocus = contentFirstFocus,
                pageFocus = pageFocus,
                onPageClick = onPageClick,
                onQueueGame = onQueueGame,
            )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun RedumpBrowsePopupHost(
    visible: Boolean,
    totalItems: Int,
    queryDraft: String,
    selectedSystemLabel: String,
    selectedStatus: String,
    selectedLetter: String,
    hasActiveFilters: Boolean,
    activeEditingFieldKey: String?,
    isActiveLayer: Boolean,
    onDismiss: () -> Unit,
    callbacks: RedumpBrowseFilterCallbacks,
) {
    FilterPopupOverlay(
        visible = visible,
        title = stringResource(R.string.ui_filter_rom_catalog),
        matchCountLabel = if (totalItems == 1) "1 title" else "$totalItems titles",
        hasActiveFilters = hasActiveFilters,
        onResetFilters = callbacks.onResetFilters,
        onDismiss = onDismiss,
    ) {
        RedumpBrowseFilterBar(
            queryDraft = queryDraft,
            selectedSystemLabel = selectedSystemLabel,
            selectedStatus = selectedStatus,
            selectedLetter = selectedLetter,
            hasActiveFilters = hasActiveFilters,
            activeEditingFieldKey = activeEditingFieldKey,
            isActiveLayer = isActiveLayer,
            isPopupMode = true,
            callbacks = callbacks,
        )
    }
}

private data class RedumpBrowseFilterCallbacks(
    val onQueryDraftChange: (String) -> Unit,
    val onRequestEdit: (String?) -> Unit,
    val onSubmitSearch: () -> Unit,
    val onOpenSystemPicker: () -> Unit,
    val onSelectStatus: (String) -> Unit,
    val onSelectLetter: (String) -> Unit,
    val onResetFilters: () -> Unit = {},
)

@Composable
private fun RedumpBrowseFilterBar(
    queryDraft: String,
    selectedSystemLabel: String,
    selectedStatus: String,
    selectedLetter: String,
    hasActiveFilters: Boolean,
    activeEditingFieldKey: String?,
    isActiveLayer: Boolean,
    callbacks: RedumpBrowseFilterCallbacks,
    isPopupMode: Boolean = true,
    expanded: Boolean = isPopupMode,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    focusRequestEpoch: Int = 0,
    onBarFocusChanged: ((Boolean) -> Unit)? = null,
    externalSearchFocusRequester: FocusRequester? = null,
) {
    var localExpanded by remember(isPopupMode) { mutableStateOf(isPopupMode) }
    var barHasFocus by remember { mutableStateOf(false) }
    var wasActiveLayer by remember { mutableStateOf(isActiveLayer) }
    val internalSearchFocus = remember { FocusRequester() }
    val searchFocusRequester = externalSearchFocusRequester ?: internalSearchFocus
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val showAdvanced = if (onExpandedChange != null) expanded else localExpanded
    val toggleAdvanced = {
        val next = !showAdvanced
        if (onExpandedChange != null) onExpandedChange(next) else localExpanded = next
    }

    RequestInitialFocus(
        focusRequester = searchFocusRequester,
        key = "redump_browse_filter_bar",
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

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isPopupMode) ConsoleGlassTokens.popupSurfaceColor() else ConsoleGlassTokens.surfaceColor(),
        border = BorderStroke(1.dp, if (isPopupMode) ConsoleGlassTokens.elevatedBorderBrush() else ConsoleGlassTokens.borderBrush()),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    barHasFocus = it.hasFocus
                    onBarFocusChanged?.invoke(it.hasFocus)
                },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrowseSearchRow(
                queryDraft = queryDraft,
                activeEditingFieldKey = activeEditingFieldKey,
                selectedSystemLabel = selectedSystemLabel,
                searchFocusRequester = searchFocusRequester,
                showMore = showAdvanced,
                showInlineReset = hasActiveFilters && !isPopupMode,
                onToggleMore = toggleAdvanced,
                callbacks = callbacks,
            )
            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowseStatusFilterRow(selectedStatus = selectedStatus, onSelectStatus = callbacks.onSelectStatus)
                    BrowseLetterJumpRow(selectedLetter = selectedLetter, onSelectLetter = callbacks.onSelectLetter)
                }
            }
        }
    }
}

private fun LazyListScope.browseResultsItems(
    state: RedumpImporterUiState,
    firstResultFocus: FocusRequester,
    pageFocus: BrowsePaginationFocusState,
    onPageClick: (PaginationRowSlot, PaginationButton) -> Unit,
    onQueueGame: (RedumpCatalogGameDto) -> Unit,
) {
    if (state.browseItems.isEmpty()) {
        item(key = "browse_empty") {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Search,
                title =
                    if (state.isBrowseLoading) {
                        stringResource(
                            R.string.ui_searching_catalog,
                        )
                    } else {
                        stringResource(R.string.ui_no_matching_catalog_games)
                    },
                message = stringResource(R.string.ui_adjust_your_search_system_status_or_letter_filter),
            )
        }
        return
    }
    itemsIndexed(
        items = state.browseItems,
        key = { index, game -> "${game.catalogId}:${game.gameGroup}:$index" },
    ) { index, game ->
        BrowseGameCard(
            game = game,
            canDownload = state.permissions.canDownload,
            isBusy = state.busyActionKey != null,
            onQueueGame = { onQueueGame(game) },
            focusRequester = if (index == 0) firstResultFocus else null,
            onFocusChanged = { hasFocus ->
                if (hasFocus) {
                    pageFocus.pending = null
                    pageFocus.resultsHaveFocus = true
                }
            },
        )
    }
    item(key = "browse_bottom_pagination") {
        BrowsePaginationRow(
            page = state.browsePage,
            totalPages = state.browseTotalPages,
            totalItems = state.browseTotalItems,
            isLoading = state.isBrowseLoading,
            onPrev = { onPageClick(PaginationRowSlot.BOTTOM, PaginationButton.PREV) },
            onNext = { onPageClick(PaginationRowSlot.BOTTOM, PaginationButton.NEXT) },
            prevFocusRequester = pageFocus.bottomPrev,
            nextFocusRequester = pageFocus.bottomNext,
            onClearPendingFocus = {
                pageFocus.pending = null
                pageFocus.resultsHaveFocus = false
            },
        )
    }
}

@Composable
private fun BrowseSearchRow(
    queryDraft: String,
    activeEditingFieldKey: String?,
    selectedSystemLabel: String,
    searchFocusRequester: FocusRequester,
    showMore: Boolean,
    showInlineReset: Boolean,
    onToggleMore: () -> Unit,
    callbacks: RedumpBrowseFilterCallbacks,
) {
    val searchField: @Composable (Modifier) -> Unit = { fieldMod ->
        ConsoleTextField(
            fieldKey = "redump_browse_search",
            value = queryDraft,
            onValueChange = callbacks.onQueryDraftChange,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = callbacks.onRequestEdit,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = stringResource(R.string.ui_search_redump_catalog),
            imeAction = ImeAction.Search,
            onImeAction = callbacks.onSubmitSearch,
            focusRequester = searchFocusRequester,
            modifier = fieldMod,
        )
    }
    val actionControls: @Composable () -> Unit = {
        ConsoleTonalButton(onClick = callbacks.onSubmitSearch) { Text(stringResource(R.string.ui_search), maxLines = 1, softWrap = false) }
        ConsoleOutlinedButton(onClick = callbacks.onOpenSystemPicker) {
            Text(stringResource(R.string.ui_system, selectedSystemLabel), maxLines = 1, softWrap = false)
        }
        ConsoleFilterChip(
            selected = showMore,
            onClick = onToggleMore,
            leadingIcon = {
                Icon(
                    imageVector = if (showMore) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text(stringResource(R.string.ui_more_2), maxLines = 1, softWrap = false) },
        )
        if (showInlineReset) {
            ConsoleFilterChip(
                selected = false,
                onClick = callbacks.onResetFilters,
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text(stringResource(R.string.ui_reset), maxLines = 1, softWrap = false) },
            )
        }
    }
    if (rememberIsCompactPortrait()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            searchField(Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                actionControls()
            }
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            searchField(Modifier.weight(1f))
            actionControls()
        }
    }
}

@Composable
private fun BrowseStatusFilterRow(
    selectedStatus: String,
    onSelectStatus: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        BROWSE_STATUS_OPTIONS.forEach { (value, label) ->
            ConsoleFilterChip(
                selected = selectedStatus == value,
                onClick = { onSelectStatus(value) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun BrowseLetterJumpRow(
    selectedLetter: String,
    onSelectLetter: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        items(BROWSE_LETTERS, key = { it.ifBlank { "ALL" } }) { letter ->
            ConsoleFilterChip(
                selected = selectedLetter == letter,
                onClick = { onSelectLetter(letter) },
                label = { Text(if (letter.isBlank()) stringResource(R.string.ui_all_2) else letter) },
            )
        }
    }
}

@Composable
private fun BrowsePaginationRow(
    page: Int,
    totalPages: Int,
    totalItems: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    isLoading: Boolean = false,
    onOpenFilters: (() -> Unit)? = null,
    hasActiveFilters: Boolean = false,
    filterFocusRequester: FocusRequester? = null,
    prevFocusRequester: FocusRequester? = null,
    nextFocusRequester: FocusRequester? = null,
    onClearPendingFocus: () -> Unit = {},
    upModifier: Modifier = Modifier,
) {
    val clearOnDpad =
        Modifier.onPreviewKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (native.action == android.view.KeyEvent.ACTION_DOWN && isDpadNavigationKey(native.keyCode)) {
                onClearPendingFocus()
            }
            false
        }
    val buttonMod = upModifier.then(clearOnDpad)
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.ui_page_of_titles, page, totalPages.coerceAtLeast(1), totalItems),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isLoading) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.ui_fetching),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (onOpenFilters != null) {
                ConsoleFilterChip(
                    selected = hasActiveFilters,
                    onClick = onOpenFilters,
                    focusRequester = filterFocusRequester,
                    modifier = buttonMod,
                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(stringResource(if (hasActiveFilters) R.string.ui_filter else R.string.ui_filter_2)) },
                )
            }
            ConsoleOutlinedButton(
                onClick = onPrev,
                enabled = page > 1,
                focusRequester = prevFocusRequester,
                modifier = buttonMod,
            ) { Text(stringResource(R.string.ui_prev)) }
            ConsoleOutlinedButton(
                onClick = onNext,
                enabled = page < totalPages,
                focusRequester = nextFocusRequester,
                modifier = buttonMod,
            ) { Text(stringResource(R.string.ui_next)) }
        }
    }
}

private fun isDpadNavigationKey(keyCode: Int): Boolean =
    keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP ||
        keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
        keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
        keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT

@Composable
private fun rememberBrowsePaginationFocusState(filterFocus: FocusRequester): BrowsePaginationFocusState =
    remember(filterFocus) {
        BrowsePaginationFocusState(
            topPrev = FocusRequester(),
            topNext = FocusRequester(),
            bottomPrev = FocusRequester(),
            bottomNext = FocusRequester(),
            filter = filterFocus,
            firstResult = FocusRequester(),
        )
    }

@Composable
private fun BrowsePaginationFocusEffect(
    state: RedumpImporterUiState,
    pageFocus: BrowsePaginationFocusState,
) {
    LaunchedEffect(state.browsePage, state.browseTotalPages, state.isBrowseLoading, state.browseItems.isEmpty()) {
        val finishedLoading = pageFocus.wasLoading && !state.isBrowseLoading
        pageFocus.wasLoading = state.isBrowseLoading
        if (state.isBrowseLoading) return@LaunchedEffect
        val pending = pageFocus.pending
        if (pending != null) {
            val (row, clicked) = pending
            withFrameNanos { }
            val target = resolvePaginationFocusTarget(clicked, state.browsePage, state.browseTotalPages)
            val requester = pageFocus.requesterFor(row, target, bottomMounted = state.browseItems.isNotEmpty())
            runCatching { requester.requestFocus() }
            pageFocus.pending = null
        } else if (finishedLoading && pageFocus.resultsHaveFocus) {
            withFrameNanos { }
            val fallback =
                if (state.browseItems.isNotEmpty()) {
                    pageFocus.firstResult
                } else {
                    val target = resolvePaginationFocusTarget(PaginationButton.PREV, state.browsePage, state.browseTotalPages)
                    pageFocus.requesterFor(PaginationRowSlot.TOP, target, bottomMounted = false)
                }
            runCatching { fallback.requestFocus() }
        }
    }
}

@Composable
private fun BrowseGameCard(
    game: RedumpCatalogGameDto,
    canDownload: Boolean,
    isBusy: Boolean,
    onQueueGame: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .let { if (onFocusChanged != null) it.onFocusChanged { s -> onFocusChanged(s.hasFocus) } else it },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = game.gameGroup,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    buildList {
                        if (game.systemSlug.isNotBlank()) add(game.systemSlug.uppercase(Locale.US))
                        if (game.region.isNotBlank()) add(game.region)
                        if (game.discCount > 1) add("${game.discCount} discs")
                        add(formatRedumpBytes(game.totalSize))
                        add(if (game.inLibrary) "In Library" else game.status)
                    }.joinToString("  •  ")
                Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canDownload && !game.inLibrary && !game.status.equals("queued", ignoreCase = true)) {
                ConsoleButton(onClick = onQueueGame, enabled = !isBusy) { Text(stringResource(R.string.ui_queue_download)) }
            }
        }
    }
}

@Composable
private fun RedumpSystemPickerDialog(
    options: List<RedumpSystemOption>,
    selectedSlug: String,
    onDismiss: () -> Unit,
    onSelectSystem: (String) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("system_picker")
    val totalCount = remember(options) { options.sumOf { it.fileCount } }
    val allTiles =
        remember(options, totalCount) {
            listOf(RedumpSystemOption(slug = "", displayName = "All Systems", fileCount = totalCount)) + options
        }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_select_system)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            ) {
                allTiles.chunked(2).forEachIndexed { rowIndex, rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEachIndexed { colIndex, tile ->
                            val isSelected = tile.slug == selectedSlug
                            val requester = if (rowIndex == 0 && colIndex == 0) initialFocus else null
                            ConsoleSelectableButton(
                                selected = isSelected,
                                onClick = { onSelectSystem(tile.slug) },
                                focusRequester = requester,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "${tile.displayName} (${tile.fileCount})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(2 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = {
            ConsoleOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}

@Composable
private fun TopBrowsePaginationRow(
    state: RedumpImporterUiState,
    pageFocus: BrowsePaginationFocusState,
    scrollUpModifier: Modifier,
    onPageClick: (PaginationRowSlot, PaginationButton) -> Unit,
) {
    BrowsePaginationRow(
        page = state.browsePage,
        totalPages = state.browseTotalPages,
        totalItems = state.browseTotalItems,
        isLoading = state.isBrowseLoading,
        onPrev = { onPageClick(PaginationRowSlot.TOP, PaginationButton.PREV) },
        onNext = { onPageClick(PaginationRowSlot.TOP, PaginationButton.NEXT) },
        prevFocusRequester = pageFocus.topPrev,
        nextFocusRequester = pageFocus.topNext,
        onClearPendingFocus = {
            pageFocus.pending = null
            pageFocus.resultsHaveFocus = false
        },
        upModifier = scrollUpModifier,
    )
}
