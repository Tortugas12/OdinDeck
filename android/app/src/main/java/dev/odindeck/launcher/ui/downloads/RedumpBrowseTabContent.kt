package dev.odindeck.launcher.ui.downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.redump.RedumpCatalogDto
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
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
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import java.util.Locale

private val BROWSE_LETTERS = listOf("", "#") + ('A'..'Z').map { it.toString() }
internal val BROWSE_STATUS_OPTIONS =
    listOf(
        "" to "All",
        "available" to "Available",
        "queued" to "Queued",
    )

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

private fun buildBrowseFilterSummary(
    state: RedumpImporterUiState,
    selectedSystemLabel: String,
): List<String> =
    buildList {
        if (state.browseQuery.isNotBlank()) add("\"${state.browseQuery.trim()}\"")
        if (state.browseSystem.isNotBlank()) add(selectedSystemLabel)
        if (state.browseStatus.isNotBlank()) {
            val label = BROWSE_STATUS_OPTIONS.firstOrNull { it.first == state.browseStatus }?.second ?: state.browseStatus
            add(label)
        }
        if (state.browseLetter.isNotBlank()) add("Letter: ${state.browseLetter}")
    }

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

    LazyColumn(
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
    ) {
        if (headerContent != null) {
            item(key = "browse_sub_tab_header") { headerContent() }
        }
        item(key = "browse_filter_bar") {
            AnimatedVisibility(visible = showFilterBar) {
                RedumpBrowseFilterBar(
                    queryDraft = queryDraft,
                    selectedSystemLabel = selectedSystemLabel,
                    selectedStatus = state.browseStatus,
                    selectedLetter = state.browseLetter,
                    activeEditingFieldKey = resolvedEditingKey,
                    isActiveLayer = isActiveLayer,
                    callbacks =
                        RedumpBrowseFilterCallbacks(
                            onQueryDraftChange = { queryDraft = it },
                            onRequestEdit = handleEdit,
                            onSubmitSearch = { onUpdateFilters(queryDraft, state.browseSystem, state.browseStatus, state.browseLetter) },
                            onOpenSystemPicker = { showSystemPicker = true },
                            onSelectStatus = { onUpdateFilters(queryDraft, state.browseSystem, it, state.browseLetter) },
                            onSelectLetter = { onUpdateFilters(queryDraft, state.browseSystem, state.browseStatus, it) },
                        ),
                )
            }
            AnimatedVisibility(visible = !showFilterBar && hasActiveFilters) {
                BrowseFilterSummaryStrip(
                    summary = buildBrowseFilterSummary(state, selectedSystemLabel),
                    onEditFilters = onToggleFilterBar,
                    onResetFilters = {
                        queryDraft = ""
                        onUpdateFilters("", "", "", "")
                    },
                )
            }
        }
        state.browseError?.takeIf { it.isNotBlank() }?.let { err ->
            item(key = "browse_error") {
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item(key = "browse_top_pagination") {
            BrowsePaginationRow(
                page = state.browsePage,
                totalPages = state.browseTotalPages,
                totalItems = state.browseTotalItems,
                onPrev = { onSetPage(state.browsePage - 1) },
                onNext = { onSetPage(state.browsePage + 1) },
                onOpenFilters = onToggleFilterBar,
                hasActiveFilters = hasActiveFilters,
                filterFocusRequester = contentFirstFocus,
                upFocusRequester = headerFirstFocus,
            )
        }
        browseResultsItems(state = state, onSetPage = onSetPage, onQueueGame = onQueueGame)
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

private data class RedumpBrowseFilterCallbacks(
    val onQueryDraftChange: (String) -> Unit,
    val onRequestEdit: (String?) -> Unit,
    val onSubmitSearch: () -> Unit,
    val onOpenSystemPicker: () -> Unit,
    val onSelectStatus: (String) -> Unit,
    val onSelectLetter: (String) -> Unit,
)

@Composable
private fun RedumpBrowseFilterBar(
    queryDraft: String,
    selectedSystemLabel: String,
    selectedStatus: String,
    selectedLetter: String,
    activeEditingFieldKey: String?,
    isActiveLayer: Boolean,
    callbacks: RedumpBrowseFilterCallbacks,
) {
    val onQueryDraftChange = callbacks.onQueryDraftChange
    val onRequestEdit = callbacks.onRequestEdit
    val onSubmitSearch = callbacks.onSubmitSearch
    val onOpenSystemPicker = callbacks.onOpenSystemPicker
    val onSelectStatus = callbacks.onSelectStatus
    val onSelectLetter = callbacks.onSelectLetter
    var barHasFocus by remember { mutableStateOf(false) }
    var wasActiveLayer by remember { mutableStateOf(isActiveLayer) }
    val searchFocusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current

    RequestInitialFocus(
        focusRequester = searchFocusRequester,
        key = "redump_browse_filter_bar",
        enabled = isActiveLayer,
        restoreWithStageEpoch = false,
    )
    LaunchedEffect(isActiveLayer) {
        if (isActiveLayer && !wasActiveLayer) {
            acquireFocusWithRetry(searchFocusRequester, inputModeManager)
        }
        wasActiveLayer = isActiveLayer
    }
    LaunchedEffect(overlayRecoveryEpoch, isActiveLayer) {
        if (shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = isActiveLayer, overlayRecoveryEpoch, barHasFocus)) {
            acquireFocusWithRetry(searchFocusRequester, inputModeManager)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ConsoleGlassTokens.surfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { barHasFocus = it.hasFocus }
                .topmostFocusClamp(isActiveLayer),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrowseSearchRow(
                queryDraft = queryDraft,
                onQueryDraftChange = onQueryDraftChange,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestTextEdit = onRequestEdit,
                selectedSystemLabel = selectedSystemLabel,
                searchFocusRequester = searchFocusRequester,
                onSubmitSearch = onSubmitSearch,
                onOpenSystemPicker = onOpenSystemPicker,
            )
            BrowseStatusFilterRow(selectedStatus = selectedStatus, onSelectStatus = onSelectStatus)
            BrowseLetterJumpRow(selectedLetter = selectedLetter, onSelectLetter = onSelectLetter)
        }
    }
}

@Composable
private fun BrowseFilterSummaryStrip(
    summary: List<String>,
    onEditFilters: () -> Unit,
    onResetFilters: () -> Unit,
) {
    if (summary.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            Text(
                text = summary.joinToString(" • "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ConsoleFilterChip(selected = false, onClick = onEditFilters, label = { Text("Edit") })
            ConsoleFilterChip(
                selected = false,
                onClick = onResetFilters,
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("Reset") },
            )
        }
    }
}

private fun LazyListScope.browseResultsItems(
    state: RedumpImporterUiState,
    onSetPage: (Int) -> Unit,
    onQueueGame: (RedumpCatalogGameDto) -> Unit,
) {
    if (state.browseItems.isEmpty()) {
        item(key = "browse_empty") {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Search,
                title = if (state.isBrowseLoading) "Searching Catalog..." else "No Matching Catalog Games",
                message = "Adjust your search, system, status, or letter filter to browse available Redump titles.",
            )
        }
        return
    }
    itemsIndexed(
        items = state.browseItems,
        key = { index, game -> "${game.catalogId}:${game.gameGroup}:$index" },
    ) { _, game ->
        BrowseGameCard(
            game = game,
            canDownload = state.permissions.canDownload,
            isBusy = state.busyActionKey != null,
            onQueueGame = { onQueueGame(game) },
        )
    }
    item(key = "browse_bottom_pagination") {
        BrowsePaginationRow(
            page = state.browsePage,
            totalPages = state.browseTotalPages,
            totalItems = state.browseTotalItems,
            onPrev = { onSetPage(state.browsePage - 1) },
            onNext = { onSetPage(state.browsePage + 1) },
        )
    }
}

@Composable
private fun BrowseSearchRow(
    queryDraft: String,
    onQueryDraftChange: (String) -> Unit,
    activeEditingFieldKey: String?,
    onRequestTextEdit: (String?) -> Unit,
    selectedSystemLabel: String,
    searchFocusRequester: FocusRequester,
    onSubmitSearch: () -> Unit,
    onOpenSystemPicker: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ConsoleTextField(
            fieldKey = "redump_browse_search",
            value = queryDraft,
            onValueChange = onQueryDraftChange,
            activeEditingFieldKey = activeEditingFieldKey,
            onRequestEdit = onRequestTextEdit,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = "Search Redump catalog...",
            imeAction = ImeAction.Search,
            onImeAction = onSubmitSearch,
            focusRequester = searchFocusRequester,
            modifier = Modifier.weight(1f),
        )
        ConsoleTonalButton(onClick = onSubmitSearch) { Text("Search") }
        ConsoleOutlinedButton(onClick = onOpenSystemPicker) { Text("System: $selectedSystemLabel ▾") }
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
                label = { Text(if (letter.isBlank()) "All" else letter) },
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
    onOpenFilters: (() -> Unit)? = null,
    hasActiveFilters: Boolean = false,
    filterFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
) {
    val upMod = if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester } else Modifier
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "Page $page of ${totalPages.coerceAtLeast(1)}  •  $totalItems titles",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onOpenFilters != null) {
                ConsoleFilterChip(
                    selected = hasActiveFilters,
                    onClick = onOpenFilters,
                    focusRequester = filterFocusRequester,
                    modifier = upMod,
                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text(if (hasActiveFilters) "Filter •" else "Filter") },
                )
            }
            ConsoleOutlinedButton(onClick = onPrev, enabled = page > 1, modifier = upMod) { Text("Prev") }
            ConsoleOutlinedButton(onClick = onNext, enabled = page < totalPages, modifier = upMod) { Text("Next") }
        }
    }
}

@Composable
private fun BrowseGameCard(
    game: RedumpCatalogGameDto,
    canDownload: Boolean,
    isBusy: Boolean,
    onQueueGame: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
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
                ConsoleButton(onClick = onQueueGame, enabled = !isBusy) { Text("Queue Download") }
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
        title = { Text("Select System") },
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
            ConsoleOutlinedButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
