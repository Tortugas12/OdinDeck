package dev.odindeck.launcher.ui.jellyfin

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus

@Composable
fun MediaFilterBar(
    filter: MediaFilterState,
    availableGenres: List<String>,
    showTypeFilter: Boolean,
    activeEditingFieldKey: String?,
    onRequestEditField: ((String?) -> Unit)?,
    onFilterChange: (MediaFilterState) -> Unit,
    modifier: Modifier = Modifier,
    isActiveLayer: Boolean = true,
    isPopupMode: Boolean = true,
    expanded: Boolean = isPopupMode || filter.advancedFilterCount > 0,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    focusRequestEpoch: Int = 0,
    onBarFocusChanged: ((Boolean) -> Unit)? = null,
    externalSearchFocusRequester: FocusRequester? = null,
) {
    var localEditingKey by remember { mutableStateOf<String?>(null) }
    var localExpanded by remember(isPopupMode) { mutableStateOf(isPopupMode || filter.advancedFilterCount > 0) }
    var barHasFocus by remember { mutableStateOf(false) }
    val internalSearchFocus = remember { FocusRequester() }
    val searchFocusRequester = externalSearchFocusRequester ?: internalSearchFocus
    val resolvedEditingKey = if (onRequestEditField != null) activeEditingFieldKey else localEditingKey
    val showAdvanced = if (onExpandedChange != null) expanded else localExpanded
    val handleToggleAdvanced: () -> Unit = {
        val next = !showAdvanced
        if (onExpandedChange != null) onExpandedChange(next) else localExpanded = next
    }
    val handleEdit: (String?) -> Unit = { key ->
        if (onRequestEditField != null) onRequestEditField(key) else localEditingKey = key
    }

    MediaFilterBarFocusEffects(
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
            MediaFilterQuickRow(
                filter = filter,
                showAdvanced = showAdvanced,
                showInlineReset = !isPopupMode,
                searchFocusRequester = searchFocusRequester,
                resolvedEditingKey = resolvedEditingKey,
                onRequestEdit = handleEdit,
                onToggleAdvanced = handleToggleAdvanced,
                onFilterChange = onFilterChange,
            )
            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaLabeledFilterRow(label = stringResource(R.string.ui_source)) {
                        items(MediaSourceFilter.entries, key = { it.name }) { source ->
                            ConsoleFilterChip(
                                selected = filter.sourceFilter == source,
                                onClick = { onFilterChange(filter.copy(sourceFilter = source)) },
                                label = { Text(source.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    MediaFilterAdvancedSections(
                        filter = filter,
                        availableGenres = availableGenres,
                        showTypeFilter = showTypeFilter,
                        onFilterChange = onFilterChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaFilterBarFocusEffects(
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
        key = "media_filter_bar",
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
fun ActiveMediaFilterSummaryStrip(
    filter: MediaFilterState,
    onEditFilters: () -> Unit,
    onResetFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = remember(filter) { buildActiveMediaFilterSummary(filter) }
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
            ConsoleFilterChip(selected = false, onClick = onEditFilters, label = { Text(stringResource(R.string.ui_edit)) })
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
private fun MediaFilterQuickRow(
    filter: MediaFilterState,
    showAdvanced: Boolean,
    showInlineReset: Boolean,
    searchFocusRequester: FocusRequester,
    resolvedEditingKey: String?,
    onRequestEdit: (String?) -> Unit,
    onToggleAdvanced: () -> Unit,
    onFilterChange: (MediaFilterState) -> Unit,
) {
    val searchField: @Composable (Modifier) -> Unit = { fieldModifier ->
        ConsoleTextField(
            fieldKey = "media_filter_search",
            value = filter.query,
            onValueChange = { onFilterChange(filter.copy(query = it)) },
            activeEditingFieldKey = resolvedEditingKey,
            onRequestEdit = onRequestEdit,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon =
                if (filter.query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onFilterChange(filter.copy(query = "")) }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ui_clear_search))
                        }
                    }
                } else {
                    null
                },
            placeholder = stringResource(R.string.ui_search_movies_shows),
            focusRequester = searchFocusRequester,
            modifier = fieldModifier,
        )
    }
    if (rememberIsCompactPortrait()) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            searchField(Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MediaFilterQuickChips(filter, showAdvanced, showInlineReset, onToggleAdvanced, onFilterChange)
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            searchField(Modifier.weight(1f))
            MediaFilterQuickChips(filter, showAdvanced, showInlineReset, onToggleAdvanced, onFilterChange)
        }
    }
}

@Composable
private fun MediaFilterQuickChips(
    filter: MediaFilterState,
    showAdvanced: Boolean,
    showInlineReset: Boolean,
    onToggleAdvanced: () -> Unit,
    onFilterChange: (MediaFilterState) -> Unit,
) {
    ConsoleFilterChip(
        selected = filter.sortMode != MediaSortMode.TITLE_ASC,
        onClick = { onFilterChange(filter.copy(sortMode = filter.nextSortMode())) },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(15.dp)) },
        label = { Text(filter.sortMode.label, maxLines = 1, softWrap = false) },
    )
    ConsoleFilterChip(
        selected = filter.watchFilter != MediaWatchFilter.ALL,
        onClick = { onFilterChange(filter.copy(watchFilter = filter.nextWatchFilter())) },
        label = { Text(filter.watchFilter.label, maxLines = 1, softWrap = false) },
    )
    val advCount = filter.advancedFilterCount
    ConsoleFilterChip(
        selected = showAdvanced || advCount > 0,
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
                if (advCount >
                    0
                ) {
                    stringResource(R.string.ui_more, advCount)
                } else {
                    stringResource(R.string.ui_more_2)
                },
                maxLines = 1,
                softWrap = false,
            )
        },
    )
    if (showInlineReset && filter.isActive) {
        ConsoleFilterChip(
            selected = false,
            onClick = { onFilterChange(MediaFilterState()) },
            leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
            label = { Text(stringResource(R.string.ui_reset), maxLines = 1, softWrap = false) },
        )
    }
}

@Composable
private fun MediaFilterAdvancedSections(
    filter: MediaFilterState,
    availableGenres: List<String>,
    showTypeFilter: Boolean,
    onFilterChange: (MediaFilterState) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTypeFilter) {
            MediaLabeledFilterRow(label = stringResource(R.string.ui_type)) {
                items(MediaTypeFilter.entries, key = { it.name }) { type ->
                    ConsoleFilterChip(
                        selected = filter.typeFilter == type,
                        onClick = { onFilterChange(filter.copy(typeFilter = type)) },
                        label = { Text(type.label, maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
        if (availableGenres.isNotEmpty()) {
            MediaLabeledFilterRow(label = stringResource(R.string.ui_genre)) {
                item(key = "genre_all") {
                    ConsoleFilterChip(
                        selected = filter.selectedGenre == null,
                        onClick = { onFilterChange(filter.copy(selectedGenre = null)) },
                        label = { Text(stringResource(R.string.ui_all_2), maxLines = 1, softWrap = false) },
                    )
                }
                items(availableGenres, key = { "genre:$it" }) { genre ->
                    ConsoleFilterChip(
                        selected = filter.selectedGenre?.equals(genre, ignoreCase = true) == true,
                        onClick = {
                            val next = if (filter.selectedGenre?.equals(genre, ignoreCase = true) == true) null else genre
                            onFilterChange(filter.copy(selectedGenre = next))
                        },
                        label = { Text(genre, maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaLabeledFilterRow(
    label: String,
    content: LazyListScope.() -> Unit,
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
            modifier = Modifier.widthIn(min = 64.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
            content = content,
        )
    }
}
