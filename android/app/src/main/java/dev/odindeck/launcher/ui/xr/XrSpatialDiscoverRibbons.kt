package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.ui.HostDeps
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextField
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FilterPopupOverlay
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.consoleFocusGradientBrush
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.discover.DiscoverSubTab
import dev.odindeck.launcher.ui.discover.SeerrMediaCardUi
import dev.odindeck.launcher.ui.discover.SeerrRequestStatusPill
import dev.odindeck.launcher.ui.discover.SeerrSearchFilterBar
import dev.odindeck.launcher.ui.discover.SeerrStatusCornerPill
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.downloads.formatRedumpBytes
import dev.odindeck.launcher.ui.downloads.formatRedumpSpeed
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import java.util.Locale
import kotlin.math.roundToInt

private val DiscoverPosterWidthDp = 156.dp
private val DiscoverPosterHeightDp = 228.dp
private val DiscoverPosterRowPitchDp = 278.dp
private val DiscoverPosterTopRestDp = 28.dp
private val DiscoverListRowPitchDp = 116.dp
private val DiscoverListTopRestDp = 20.dp
private val DiscoverHeaderClearanceDp = 28.dp

@Composable
internal fun SpatialDiscoverBodyRibbon(
    selectedTab: DiscoverSubTab,
    moviesTvItems: List<SeerrMediaCardUi>,
    romItems: List<RedumpCatalogGameDto>,
    requestEntries: List<SpatialDiscoverRequestEntry>,
    posterCols: Int,
    safeItemIndex: Int,
    headerFocused: Boolean,
    isFilterActive: Boolean,
    onEmptyAction: () -> Unit,
    onClickItem: (Int) -> Unit,
) {
    when (selectedTab) {
        DiscoverSubTab.MOVIES_TV ->
            if (moviesTvItems.isEmpty()) {
                SpatialDiscoverEmpty(
                    title =
                        if (isFilterActive) {
                            stringResource(
                                R.string.ui_no_matching_movies_or_tv_shows_2,
                            )
                        } else {
                            stringResource(R.string.ui_no_seerr_discovery_items_loaded)
                        },
                    actionLabel =
                        if (isFilterActive) {
                            stringResource(
                                R.string.ui_clear_search_2,
                            )
                        } else {
                            stringResource(R.string.ui_refresh)
                        },
                    onAction = onEmptyAction,
                )
            } else {
                SpatialDiscoverPosterRibbon(moviesTvItems, posterCols, safeItemIndex, headerFocused, onClickItem)
            }
        DiscoverSubTab.ROMS ->
            if (romItems.isEmpty()) {
                SpatialDiscoverEmpty(
                    title =
                        if (isFilterActive) {
                            stringResource(
                                R.string.ui_no_matching_roms,
                            )
                        } else {
                            stringResource(R.string.ui_no_redump_roms_loaded)
                        },
                    actionLabel =
                        if (isFilterActive) {
                            stringResource(
                                R.string.ui_clear_filters,
                            )
                        } else {
                            stringResource(R.string.ui_refresh)
                        },
                    onAction = onEmptyAction,
                )
            } else {
                SpatialDiscoverRomsRibbon(romItems, safeItemIndex, headerFocused, onClickItem)
            }
        DiscoverSubTab.REQUESTS ->
            if (requestEntries.isEmpty()) {
                SpatialDiscoverEmpty(
                    title = stringResource(R.string.ui_no_active_requests_or_downloading_roms),
                    actionLabel = stringResource(R.string.ui_browse_discover),
                    onAction = onEmptyAction,
                )
            } else {
                SpatialDiscoverRequestsRibbon(requestEntries, safeItemIndex, headerFocused, onClickItem)
            }
    }
}

@Composable
private fun SpatialDiscoverEmpty(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        SpatialEmptyGlassCard(
            title = title,
            actionLabel = actionLabel,
            onAction = onAction,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun SpatialDiscoverPosterRibbon(
    items: List<SeerrMediaCardUi>,
    columns: Int,
    focusedIndex: Int,
    headerFocused: Boolean,
    onClickItem: (Int) -> Unit,
) {
    val rows = remember(items, columns) { items.chunked(columns) }
    val focusedRow = (focusedIndex / columns).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val density = LocalDensity.current
    val rowPitchPx = with(density) { DiscoverPosterRowPitchDp.toPx() }
    val topRestPx = with(density) { DiscoverPosterTopRestDp.toPx() }
    val scrollPx by animateFloatAsState(
        targetValue = computeXmbRibbonScrollOffsetPx(focusedRow, rowPitchPx, topRestPx),
        animationSpec = spring(0.85f, 340f),
        label = "xr_discover_poster_scroll",
    )
    val startRow = focusedRow
    val endRow = (focusedRow + 3).coerceAtMost(rows.lastIndex)

    Box(Modifier.fillMaxSize().padding(top = DiscoverHeaderClearanceDp, start = 48.dp, end = 48.dp)) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            for (rowIdx in startRow..endRow) {
                Row(
                    modifier = Modifier.fillMaxWidth().offset { IntOffset(0, (scrollPx + rowIdx * rowPitchPx).roundToInt()) },
                    horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                ) {
                    val effectiveFocusedRow = if (headerFocused) -1 else focusedRow
                    rows[rowIdx].forEachIndexed { colIdx, card ->
                        val globalIdx = rowIdx * columns + colIdx
                        val isFocused = !headerFocused && globalIdx == focusedIndex
                        SpatialDiscoverPosterTile(card, rowIdx, effectiveFocusedRow, isFocused) { onClickItem(globalIdx) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialDiscoverPosterTile(
    card: SeerrMediaCardUi,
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
    val scale by animateFloatAsState(targetScale, motion, label = "xr_discover_scale")
    val alpha by animateFloatAsState(if (rowIdx == focusedRow) 1f else 0.78f, motion, label = "xr_discover_alpha")
    val shape = RoundedCornerShape(16.dp)
    val subtitle =
        remember(card.mediaType, card.year, card.voteAverage) {
            buildList {
                add(card.mediaType.label)
                card.year?.let { add(it.toString()) }
                card.voteAverage?.let { add(String.format(Locale.US, "★ %.1f", it)) }
            }.joinToString(" • ")
        }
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
                .width(DiscoverPosterWidthDp)
                .then(planeMod)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(DiscoverPosterWidthDp, DiscoverPosterHeightDp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(borderMod),
        ) {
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
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(40.dp).align(Alignment.Center),
                )
            }
            if (card.mediaStatus != SeerrMediaStatus.UNKNOWN) {
                SeerrStatusCornerPill(
                    status = card.mediaStatus,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                )
            }
        }
        Text(
            text = card.title,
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
private fun SpatialDiscoverRomsRibbon(
    items: List<RedumpCatalogGameDto>,
    focusedIndex: Int,
    headerFocused: Boolean,
    onClickItem: (Int) -> Unit,
) {
    SpatialDiscoverListRibbon(
        itemCount = items.size,
        focusedIndex = focusedIndex,
        headerFocused = headerFocused,
    ) { idx, isFocused ->
        val game = items[idx]
        val isAvail = game.status.equals("available", ignoreCase = true)
        SpatialDiscoverFloatingRowCard(isFocused = isFocused, onClick = { onClickItem(idx) }) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = game.gameGroup,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta =
                        buildList {
                            if (game.systemSlug.isNotBlank()) add(game.systemSlug.uppercase(Locale.US))
                            if (game.region.isNotBlank()) add(game.region)
                            if (game.totalSize > 0L) add(formatRedumpBytes(game.totalSize))
                            if (game.status.isNotBlank()) add(game.status)
                        }.joinToString(" • ")
                    Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val actionText = if (isAvail) "A • Queue" else game.status.replaceFirstChar { it.titlecase(Locale.US) }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAvail) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                ) {
                    Text(
                        text = actionText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isAvail) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpatialDiscoverRequestsRibbon(
    entries: List<SpatialDiscoverRequestEntry>,
    focusedIndex: Int,
    headerFocused: Boolean,
    onClickItem: (Int) -> Unit,
) {
    SpatialDiscoverListRibbon(
        itemCount = entries.size,
        focusedIndex = focusedIndex,
        headerFocused = headerFocused,
    ) { idx, isFocused ->
        when (val entry = entries[idx]) {
            is SpatialDiscoverRequestEntry.Rom -> SpatialDiscoverRomRequestRow(entry.rom, isFocused) { onClickItem(idx) }
            is SpatialDiscoverRequestEntry.Media -> SpatialDiscoverSeerrRequestRow(entry.request, isFocused) { onClickItem(idx) }
        }
    }
}

@Composable
private fun SpatialDiscoverListRibbon(
    itemCount: Int,
    focusedIndex: Int,
    headerFocused: Boolean,
    itemContent: @Composable (idx: Int, isFocused: Boolean) -> Unit,
) {
    val safeFocus = focusedIndex.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    val density = LocalDensity.current
    val rowPitchPx = with(density) { DiscoverListRowPitchDp.toPx() }
    val topRestPx = with(density) { DiscoverListTopRestDp.toPx() }
    val scrollPx by animateFloatAsState(
        targetValue = computeXmbRibbonScrollOffsetPx(safeFocus, rowPitchPx, topRestPx),
        animationSpec = spring(0.85f, 340f),
        label = "xr_discover_list_scroll",
    )
    val startIdx = safeFocus
    val endIdx = (safeFocus + 5).coerceAtMost(itemCount - 1)

    Box(Modifier.fillMaxSize().padding(top = DiscoverHeaderClearanceDp, start = 48.dp, end = 48.dp)) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            for (idx in startIdx..endIdx) {
                val isFocused = !headerFocused && idx == safeFocus
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().offset { IntOffset(0, (scrollPx + idx * rowPitchPx).roundToInt()) },
                ) {
                    itemContent(idx, isFocused)
                }
            }
        }
    }
}

@Composable
private fun SpatialDiscoverFloatingRowCard(
    isFocused: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val motion = spring<Float>(0.82f, 360f)
    val scale by animateFloatAsState(if (isFocused) 1.04f else 0.96f, motion, label = "xr_row_scale")
    val alpha by animateFloatAsState(if (isFocused) 1f else 0.78f, motion, label = "xr_row_alpha")
    val shape = RoundedCornerShape(16.dp)
    val plane = if (isFocused) SbsDepthPlane.FOCUSED_GAME else SbsDepthPlane.BACKGROUND_ROWS
    val borderMod =
        if (isFocused) {
            Modifier.border(2.dp, consoleFocusGradientBrush(), shape)
        } else {
            Modifier.border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shape)
        }
    Box(
        modifier =
            Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .sbsDepthPlane(plane)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }.clip(shape)
                .background(ConsoleGlassTokens.surfaceColor())
                .then(borderMod)
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        content()
    }
}

@Composable
private fun SpatialDiscoverRomRequestRow(
    rom: dev.odindeck.launcher.ui.discover.RedumpRequestedRomUi,
    isFocused: Boolean,
    onClick: () -> Unit,
) {
    SpatialDiscoverFloatingRowCard(isFocused = isFocused, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = rom.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val badge =
                    if (rom.systemSlug.isNotBlank()) "REDUMP • ${rom.systemSlug.uppercase(Locale.US)}" else "REDUMP • ROM"
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (rom.progressPct != null) {
                LinearProgressIndicator(
                    progress = { (rom.progressPct / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                )
            }
            val meta =
                buildList {
                    add(rom.statusText)
                    if (rom.sizeText.isNotBlank()) add(rom.sizeText)
                    if (rom.downloadSpeed > 0L) add("↓ ${formatRedumpSpeed(rom.downloadSpeed)}")
                    if (rom.etaText != "--") add("ETA ${rom.etaText}")
                }.joinToString("  •  ")
            Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SpatialDiscoverSeerrRequestRow(
    req: dev.odindeck.launcher.ui.discover.SeerrRequestItemUi,
    isFocused: Boolean,
    onClick: () -> Unit,
) {
    SpatialDiscoverFloatingRowCard(isFocused = isFocused, onClick = onClick) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(46.dp).aspectRatio(0.68f).clip(RoundedCornerShape(8.dp)),
            ) {
                if (req.posterUrl != null) {
                    AsyncImage(
                        model = req.posterUrl,
                        contentDescription = req.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = req.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    buildList {
                        add(req.mediaType.label)
                        req.year?.let { add(it.toString()) }
                        if (req.seasons.isNotEmpty()) add("Seasons: ${req.seasons.joinToString(", ")}")
                        if (req.requestedBy.isNotBlank()) add("by ${req.requestedBy}")
                    }.joinToString(" • ")
                Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SeerrRequestStatusPill(req.requestStatus, req.mediaStatus)
        }
    }
}

@Composable
internal fun SpatialDiscoverFilterOverlay(
    selectedTab: DiscoverSubTab,
    seerrState: SeerrUiState,
    redumpState: RedumpImporterUiState,
    activeEditingFieldKey: String?,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onRequestEdit: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isSeerr = selectedTab == DiscoverSubTab.MOVIES_TV
    val hasActive =
        if (isSeerr) {
            seerrState.searchQuery.isNotBlank() ||
                seerrState.searchTypeFilter != dev.odindeck.launcher.ui.discover.SeerrSearchTypeFilter.ALL
        } else {
            redumpState.browseQuery.isNotBlank() || redumpState.browseStatus.isNotBlank()
        }
    val matchCount =
        if (isSeerr) {
            buildSpatialDiscoverMoviesTvItems(seerrState).size
        } else {
            redumpState.browseTotalItems
        }
    FilterPopupOverlay(
        visible = true,
        title = stringResource(if (isSeerr) R.string.ui_search_movies_tv else R.string.ui_filter_rom_catalog),
        matchCountLabel = if (matchCount == 1) "1 title" else "$matchCount titles",
        hasActiveFilters = hasActive,
        onResetFilters = {
            if (isSeerr) {
                deps.seerrViewModel?.clearSearch()
            } else {
                deps.redumpImporterViewModel?.updateBrowseFilters("", "", "", "")
            }
        },
        onDismiss = onDismiss,
    ) {
        if (isSeerr) {
            var draft by remember(seerrState.searchQuery) { mutableStateOf(seerrState.searchQuery) }
            SeerrSearchFilterBar(
                queryDraft = draft,
                onQueryDraftChange = { draft = it },
                selectedType = seerrState.searchTypeFilter,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestEdit,
                isActiveLayer = isActiveLayer,
                isPopupMode = true,
                onSubmitSearch = { deps.seerrViewModel?.updateSearch(draft, seerrState.searchTypeFilter) },
                onSelectType = { type ->
                    deps.seerrViewModel?.setSearchTypeFilter(type)
                    if (draft.isNotBlank()) deps.seerrViewModel?.updateSearch(draft, type)
                },
                onClearSearch = {
                    draft = ""
                    deps.seerrViewModel?.clearSearch()
                },
            )
        } else {
            SpatialRedumpFilterBar(
                redumpState = redumpState,
                activeEditingFieldKey = activeEditingFieldKey,
                onRequestEdit = onRequestEdit,
                isActiveLayer = isActiveLayer,
                onApply = { q, status ->
                    deps.redumpImporterViewModel?.updateBrowseFilters(
                        q,
                        redumpState.browseSystem,
                        status,
                        redumpState.browseLetter,
                    )
                },
            )
        }
    }
}

@Composable
private fun SpatialRedumpFilterBar(
    redumpState: RedumpImporterUiState,
    activeEditingFieldKey: String?,
    onRequestEdit: (String?) -> Unit,
    isActiveLayer: Boolean,
    onApply: (query: String, status: String) -> Unit,
) {
    var draft by remember(redumpState.browseQuery) { mutableStateOf(redumpState.browseQuery) }
    val searchFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = searchFocus,
        key = "xr_redump_filter",
        enabled = isActiveLayer,
        restoreWithStageEpoch = false,
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ConsoleGlassTokens.popupSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.elevatedBorderBrush()),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ConsoleTextField(
                    fieldKey = "xr_redump_search",
                    value = draft,
                    onValueChange = { draft = it },
                    activeEditingFieldKey = activeEditingFieldKey,
                    onRequestEdit = onRequestEdit,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = stringResource(R.string.ui_search_redump_catalog),
                    imeAction = ImeAction.Search,
                    onImeAction = { onApply(draft, redumpState.browseStatus) },
                    focusRequester = searchFocus,
                    modifier = Modifier.weight(1f),
                )
                ConsoleTonalButton(onClick = { onApply(draft, redumpState.browseStatus) }) { Text(stringResource(R.string.ui_search)) }
                if (draft.isNotBlank() || redumpState.browseStatus.isNotBlank()) {
                    ConsoleOutlinedButton(
                        onClick = {
                            draft = ""
                            onApply("", "")
                        },
                    ) { Text(stringResource(R.string.ui_clear)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to "All", "available" to "Available", "queued" to "Queued").forEach { (value, label) ->
                    ConsoleFilterChip(
                        selected = redumpState.browseStatus == value,
                        onClick = { onApply(draft, value) },
                        label = { Text(label) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SpatialDiscoverCancelRomDialog(
    item: RedumpLiveQueueItemUi,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("xr_discover_cancel_rom:${item.infoHash}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        stackButtons = true,
        title = { Text(stringResource(R.string.ui_cancel_rom_download)) },
        text = { Text(stringResource(R.string.ui_reset_file_priority_for_in_qbittorrent, item.title)) },
        confirmButton = {
            ConsoleButton(onClick = onConfirm, focusRequester = initialFocus, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_cancel_priority), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_keep_downloading), maxLines = 1, softWrap = false)
            }
        },
    )
}
