package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.ControllerFilter
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.InstallFilter
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.core.model.SortMode
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus

@Composable
fun UnifiedFilterBar(
    filter: FilterState,
    onFilterChange: (FilterState) -> Unit,
    modifier: Modifier = Modifier,
    collections: List<GameCollection> = emptyList(),
    onManageCollections: (() -> Unit)? = null,
    activeEditingFieldKey: String? = null,
    onRequestEditField: ((String?) -> Unit)? = null,
    isActiveLayer: Boolean = true,
    isPopupMode: Boolean = true,
    expanded: Boolean = isPopupMode || filter.advancedFilterCount > 0,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    focusRequestEpoch: Int = 0,
    onBarFocusChanged: ((Boolean) -> Unit)? = null,
    hiddenGamesCount: Int = 0,
) {
    var localEditingKey by remember { mutableStateOf<String?>(null) }
    var localExpanded by remember(isPopupMode) { mutableStateOf(isPopupMode || filter.advancedFilterCount > 0) }
    var barHasFocus by remember { mutableStateOf(false) }
    var wasActiveLayer by remember { mutableStateOf(isActiveLayer) }
    val searchFocusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val resolvedEditingKey = if (onRequestEditField != null) activeEditingFieldKey else localEditingKey
    val showAdvanced = if (onExpandedChange != null) expanded else localExpanded
    val handleToggleAdvanced: () -> Unit = {
        val next = !showAdvanced
        if (onExpandedChange != null) onExpandedChange(next) else localExpanded = next
    }
    val handleEdit: (String?) -> Unit = { key ->
        if (onRequestEditField != null) onRequestEditField(key) else localEditingKey = key
    }

    RequestInitialFocus(
        focusRequester = searchFocusRequester,
        key = "unified_filter_bar",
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
            modifier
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
            FilterQuickRow(
                filter = filter,
                showAdvanced = showAdvanced,
                showInlineReset = !isPopupMode,
                hiddenGamesCount = hiddenGamesCount,
                searchFocusRequester = searchFocusRequester,
                resolvedEditingKey = resolvedEditingKey,
                onRequestEdit = handleEdit,
                onToggleAdvanced = handleToggleAdvanced,
                onFilterChange = onFilterChange,
            )
            AnimatedVisibility(visible = showAdvanced) {
                FilterAdvancedSections(
                    filter = filter,
                    collections = collections,
                    onManageCollections = onManageCollections,
                    onFilterChange = onFilterChange,
                )
            }
        }
    }
}

@Composable
fun ActiveFilterSummaryStrip(
    filter: FilterState,
    collections: List<GameCollection>,
    onEditFilters: () -> Unit,
    onResetFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = remember(filter, collections) { buildActiveFilterSummary(filter, collections) }
    if (summary.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = summary.joinToString(" • "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ConsoleFilterChip(
                selected = false,
                onClick = onEditFilters,
                label = { Text(stringResource(R.string.ui_edit)) },
            )
            ConsoleFilterChip(
                selected = false,
                onClick = onResetFilters,
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text(stringResource(R.string.ui_reset)) },
            )
        }
    }
}

@Composable
private fun FilterQuickRow(
    filter: FilterState,
    showAdvanced: Boolean,
    showInlineReset: Boolean,
    hiddenGamesCount: Int,
    searchFocusRequester: FocusRequester,
    resolvedEditingKey: String?,
    onRequestEdit: (String?) -> Unit,
    onToggleAdvanced: () -> Unit,
    onFilterChange: (FilterState) -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    if (isCompactPortrait) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConsoleTextField(
                fieldKey = "filter_search",
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                activeEditingFieldKey = resolvedEditingKey,
                onRequestEdit = onRequestEdit,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = stringResource(R.string.ui_search_games),
                focusRequester = searchFocusRequester,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterQuickChips(
                    filter = filter,
                    showAdvanced = showAdvanced,
                    showInlineReset = showInlineReset,
                    hiddenGamesCount = hiddenGamesCount,
                    onToggleAdvanced = onToggleAdvanced,
                    onFilterChange = onFilterChange,
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleTextField(
                fieldKey = "filter_search",
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                activeEditingFieldKey = resolvedEditingKey,
                onRequestEdit = onRequestEdit,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = stringResource(R.string.ui_search_games),
                focusRequester = searchFocusRequester,
                modifier = Modifier.weight(1f),
            )
            FilterQuickChips(
                filter = filter,
                showAdvanced = showAdvanced,
                showInlineReset = showInlineReset,
                hiddenGamesCount = hiddenGamesCount,
                onToggleAdvanced = onToggleAdvanced,
                onFilterChange = onFilterChange,
            )
        }
    }
}

@Composable
private fun FilterQuickChips(
    filter: FilterState,
    showAdvanced: Boolean,
    showInlineReset: Boolean,
    hiddenGamesCount: Int,
    onToggleAdvanced: () -> Unit,
    onFilterChange: (FilterState) -> Unit,
) {
    ConsoleFilterChip(
        selected = filter.sortMode != SortMode.RECENT,
        onClick = { onFilterChange(filter.copy(sortMode = filter.nextSortMode())) },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(15.dp)) },
        label = { Text(sortLabel(filter.sortMode), maxLines = 1, softWrap = false) },
    )
    ConsoleFilterChip(
        selected = filter.installFilter != InstallFilter.ALL,
        onClick = { onFilterChange(filter.copy(installFilter = filter.nextInstallFilter())) },
        label = { Text(installLabel(filter.installFilter), maxLines = 1, softWrap = false) },
    )
    ConsoleFilterChip(
        selected = filter.favoritesOnly,
        onClick = { onFilterChange(filter.copy(favoritesOnly = !filter.favoritesOnly)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = if (filter.favoritesOnly) FavoriteHeartColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
        },
        label = { Text(stringResource(R.string.ui_favs), maxLines = 1, softWrap = false) },
    )
    if (hiddenGamesCount > 0 || filter.showHidden) {
        ConsoleFilterChip(
            selected = filter.showHidden,
            onClick = { onFilterChange(filter.copy(showHidden = !filter.showHidden)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            },
            label = {
                Text(
                    text =
                        if (hiddenGamesCount >
                            0
                        ) {
                            stringResource(R.string.ui_hidden, hiddenGamesCount)
                        } else {
                            stringResource(R.string.ui_hidden_2)
                        },
                    maxLines = 1,
                    softWrap = false,
                )
            },
        )
    }
    val advancedCount = filter.advancedFilterCount
    ConsoleFilterChip(
        selected = showAdvanced || advancedCount > 0,
        onClick = onToggleAdvanced,
        leadingIcon = {
            Icon(
                imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
        label = {
            Text(
                text = if (advancedCount > 0) stringResource(R.string.ui_more, advancedCount) else stringResource(R.string.ui_more_2),
                maxLines = 1,
                softWrap = false,
            )
        },
    )
    if (showInlineReset && filter.hasActiveFilters) {
        ConsoleFilterChip(
            selected = false,
            onClick = { onFilterChange(FilterState()) },
            leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
            label = { Text(stringResource(R.string.ui_reset), maxLines = 1, softWrap = false) },
        )
    }
}

@Composable
private fun FilterAdvancedSections(
    filter: FilterState,
    collections: List<GameCollection>,
    onManageCollections: (() -> Unit)?,
    onFilterChange: (FilterState) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LabeledFilterRow(label = stringResource(R.string.ui_collections_2)) {
            items(SmartCollectionType.entries, key = { "smart:${it.id}" }) { smart ->
                ConsoleFilterChip(
                    selected = filter.collectionId == smart.id,
                    onClick = {
                        val next = if (filter.collectionId == smart.id) null else smart.id
                        onFilterChange(filter.copy(collectionId = next))
                    },
                    label = { Text(smart.label, maxLines = 1, softWrap = false) },
                )
            }
            items(collections, key = { "col:${it.id}" }) { col ->
                ConsoleFilterChip(
                    selected = filter.collectionId == col.id,
                    onClick = {
                        val next = if (filter.collectionId == col.id) null else col.id
                        onFilterChange(filter.copy(collectionId = next))
                    },
                    label = { Text("${col.name} (${col.gameIds.size})", maxLines = 1, softWrap = false) },
                )
            }
            if (onManageCollections != null) {
                item(key = "manage_collections") {
                    ConsoleFilterChip(
                        selected = false,
                        onClick = onManageCollections,
                        label = { Text(stringResource(R.string.ui_manage), maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
        LabeledFilterRow(label = stringResource(R.string.ui_status)) {
            items(CompletionStatus.entries.filter { it != CompletionStatus.NONE }, key = { it.name }) { status ->
                ConsoleFilterChip(
                    selected = filter.completionFilter == status,
                    onClick = {
                        val next = if (filter.completionFilter == status) null else status
                        onFilterChange(filter.copy(completionFilter = next))
                    },
                    label = { Text(status.label, maxLines = 1, softWrap = false) },
                )
            }
        }
        LabeledFilterRow(label = stringResource(R.string.ui_controller_2)) {
            items(ControllerFilter.entries, key = { it.name }) { ctrl ->
                ConsoleFilterChip(
                    selected = filter.controllerFilter == ctrl,
                    onClick = { onFilterChange(filter.copy(controllerFilter = ctrl)) },
                    label = { Text(controllerLabel(ctrl), maxLines = 1, softWrap = false) },
                )
            }
        }
    }
}

@Composable
private fun LabeledFilterRow(
    label: String,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 76.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
            content = content,
        )
    }
}

private fun sortLabel(sort: SortMode): String =
    when (sort) {
        SortMode.RECENT -> "Recent"
        SortMode.NAME_ASC -> "A–Z"
        SortMode.NAME_DESC -> "Z–A"
        SortMode.RECENTLY_ADDED -> "Added"
        SortMode.MOST_PLAYED -> "Most Played"
    }

private fun installLabel(mode: InstallFilter): String =
    when (mode) {
        InstallFilter.ALL -> "All"
        InstallFilter.INSTALLED -> "Installed"
        InstallFilter.NOT_INSTALLED -> "Not Installed"
    }

private fun controllerLabel(ctrl: ControllerFilter): String =
    when (ctrl) {
        ControllerFilter.ANY -> "Any"
        ControllerFilter.FULL_ONLY -> "Full"
        ControllerFilter.PARTIAL_OR_FULL -> "Partial+"
    }

private fun buildActiveFilterSummary(
    filter: FilterState,
    collections: List<GameCollection>,
): List<String> =
    buildList {
        if (filter.query.isNotBlank()) add("\"${filter.query.trim()}\"")
        if (filter.installFilter != InstallFilter.ALL) add(installLabel(filter.installFilter))
        if (filter.favoritesOnly) add("Favorites")
        if (filter.showHidden) add("Hidden")
        if (filter.sortMode != SortMode.RECENT) add("Sort: ${sortLabel(filter.sortMode)}")
        if (filter.controllerFilter != ControllerFilter.ANY) add("Controller: ${controllerLabel(filter.controllerFilter)}")
        filter.completionFilter?.let { add(it.label) }
        filter.collectionId?.let { id ->
            val name =
                SmartCollectionType.entries.firstOrNull { it.id == id }?.label
                    ?: collections.firstOrNull { it.id == id }?.name
            if (name != null) add(name)
        }
    }
