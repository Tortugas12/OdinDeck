package dev.odindeck.launcher.ui.systems

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.SystemIconTile
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.components.rememberGridContentPaddingWithDock
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.rememberIsCompactWidth
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.library.resolveLibraryLayoutScrollKey
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed

private const val SYSTEMS_SCREEN_KEY = "tab:SYSTEMS"

@Composable
fun SystemsScreen(
    platforms: List<PlatformItem>,
    onOpenPlatform: (PlatformItem) -> Unit,
    onPickSystemIcon: (PlatformItem) -> Unit,
    onResetSystemIcon: (PlatformItem) -> Unit,
    onSyncNow: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    gridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
    libraryLayoutMode: String = LauncherPreferences.LIBRARY_LAYOUT_GRID,
    onScrapeSystemArtwork: (PlatformItem) -> Unit = {},
    onToggleFavoritePlatform: (PlatformItem) -> Unit = {},
    onFocusPlatform: (PlatformItem?) -> Unit = {},
    externalEditingPlatform: PlatformItem? = null,
    onRequestEditPlatform: ((PlatformItem) -> Unit)? = null,
    onDismissExternalEdit: () -> Unit = {},
) {
    var localEditingPlatform by remember { mutableStateOf<PlatformItem?>(null) }
    val activeEditingPlatform = externalEditingPlatform ?: localEditingPlatform
    val openEdit: (PlatformItem) -> Unit = { p ->
        if (onRequestEditPlatform != null) onRequestEditPlatform(p) else localEditingPlatform = p
    }
    val closeEdit: () -> Unit = {
        localEditingPlatform = null
        onDismissExternalEdit()
    }

    val headerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(top = ConsoleScreenChrome.ScreenTopPadding)) {
            ConsoleTabHeader(
                title = stringResource(R.string.ui_systems),
                subtitle = "${platforms.size} platforms • Press X or long-press a system for favorite, icon & artwork options",
                trailingContent = {
                    ConsoleHeaderIconButton(
                        icon = Icons.Rounded.Sync,
                        contentDescription = stringResource(R.string.ui_sync_libraries),
                        onClick = onSyncNow,
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    SystemsBodyContent(
        platforms = platforms,
        gridColumns = gridColumns,
        libraryLayoutMode = libraryLayoutMode,
        onOpenPlatform = onOpenPlatform,
        onFocusPlatform = onFocusPlatform,
        onEditPlatform = openEdit,
        onSyncNow = onSyncNow,
        onOpenSettings = onOpenSettings,
        headerContent = headerContent,
        modifier = modifier,
    )

    if (onRequestEditPlatform == null) {
        activeEditingPlatform?.let { target ->
            SystemIconActionDialog(
                platform = target,
                onToggleFavorite = {
                    closeEdit()
                    onToggleFavoritePlatform(target)
                },
                onPickCustom = {
                    closeEdit()
                    onPickSystemIcon(target)
                },
                onScrapeArtwork = {
                    closeEdit()
                    onScrapeSystemArtwork(target)
                },
                onResetDefault = {
                    closeEdit()
                    onResetSystemIcon(target)
                },
                onDismiss = closeEdit,
            )
        }
    }
}

@Composable
private fun SystemsBodyContent(
    platforms: List<PlatformItem>,
    gridColumns: Int,
    libraryLayoutMode: String,
    onOpenPlatform: (PlatformItem) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onEditPlatform: (PlatformItem) -> Unit,
    onSyncNow: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (platforms.isEmpty()) {
        val dockClearanceDp = LocalBottomDockClearanceDp.current
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = ConsoleScreenChrome.ScreenHorizontalPadding,
                        end = ConsoleScreenChrome.ScreenHorizontalPadding,
                        bottom = dockClearanceDp.dp,
                    ),
        ) {
            headerContent()
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.SportsEsports,
                title = stringResource(R.string.ui_no_systems_detected),
                message = stringResource(R.string.ui_connect_romm_or_select_a_base_rom_folder),
                primaryActionLabel = stringResource(R.string.ui_sync_libraries),
                onPrimaryAction = onSyncNow,
                secondaryActionLabel = if (onOpenSettings != null) "Open Settings" else null,
                onSecondaryAction = onOpenSettings,
            )
        }
    } else if (libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW) {
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
        ) {
            headerContent()
            SystemsSingleRowCarousel(
                platforms = platforms,
                onOpenPlatform = onOpenPlatform,
                onFocusPlatform = onFocusPlatform,
                onEditPlatform = onEditPlatform,
            )
        }
    } else {
        SystemsGrid(
            platforms = platforms,
            gridColumns =
                resolveEffectiveGridColumns(
                    gridColumns,
                    isSystemsScreen = true,
                    isCompactPortrait = rememberIsCompactPortrait(),
                ),
            onOpenPlatform = onOpenPlatform,
            onFocusPlatform = onFocusPlatform,
            onEditPlatform = onEditPlatform,
            headerContent = headerContent,
            modifier = modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
        )
    }
}

@Composable
private fun SystemsGrid(
    platforms: List<PlatformItem>,
    gridColumns: Int,
    onOpenPlatform: (PlatformItem) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onEditPlatform: (PlatformItem) -> Unit,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val scrollKey = resolveLibraryLayoutScrollKey(SYSTEMS_SCREEN_KEY, isSingleRow = false)
    val saved = remember(scrollKey) { focusMemory.get(scrollKey) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(scrollKey, gridState) {
        onDispose {
            focusMemory.recordScroll(
                scrollKey,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }
    val platformIds = remember(platforms) { platforms.map { it.id } }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex = remember(platformIds, stageRestoreEpoch) { focusMemory.resolveTargetIndex(SYSTEMS_SCREEN_KEY, platformIds) }
    val initialItemFocus = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
    }
    val scrollToTop: () -> Unit = {
        coroutineScope.launch { gridState.animateScrollToItem(0) }
    }
    val topRowScrollMod =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = scrollToTop,
            onScrollToHeaderOnUp = scrollToTop,
        )
    RequestInitialFocus(focusRequester = initialItemFocus, key = SYSTEMS_SCREEN_KEY, enabled = platforms.isNotEmpty())

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns),
        contentPadding = rememberGridContentPaddingWithDock(),
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "systems_header", span = { GridItemSpan(maxLineSpan) }) {
            headerContent()
        }
        itemsIndexed(platforms, key = { _, p -> p.id }) { index, platform ->
            SystemIconTile(
                platform = platform,
                onClick = { onOpenPlatform(platform) },
                onFocused = {
                    focusMemory.recordFocus(SYSTEMS_SCREEN_KEY, platform.id)
                    onFocusPlatform(platform)
                },
                onEditIcon = { onEditPlatform(platform) },
                focusRequester = if (index == targetIndex) initialItemFocus else null,
                modifier = Modifier.animateItem().let { if (index < gridColumns) it.then(topRowScrollMod) else it },
            )
        }
    }
}

@Composable
private fun SystemsSingleRowCarousel(
    platforms: List<PlatformItem>,
    onOpenPlatform: (PlatformItem) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onEditPlatform: (PlatformItem) -> Unit,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val scrollKey = resolveLibraryLayoutScrollKey(SYSTEMS_SCREEN_KEY, isSingleRow = true)
    val saved = remember(scrollKey) { focusMemory.get(scrollKey) }
    val rowState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(scrollKey, rowState) {
        onDispose {
            focusMemory.recordScroll(
                scrollKey,
                rowState.firstVisibleItemIndex,
                rowState.firstVisibleItemScrollOffset,
            )
        }
    }
    val platformIds = remember(platforms) { platforms.map { it.id } }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex = remember(platformIds, stageRestoreEpoch) { focusMemory.resolveTargetIndex(SYSTEMS_SCREEN_KEY, platformIds) }
    val initialItemFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialItemFocus, key = SYSTEMS_SCREEN_KEY, enabled = platforms.isNotEmpty())

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        LazyRow(
            state = rowState,
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            rowItemsIndexed(platforms, key = { _, p -> p.id }) { index, platform ->
                SystemIconTile(
                    platform = platform,
                    onClick = { onOpenPlatform(platform) },
                    onFocused = {
                        focusMemory.recordFocus(SYSTEMS_SCREEN_KEY, platform.id)
                        onFocusPlatform(platform)
                    },
                    onEditIcon = { onEditPlatform(platform) },
                    focusRequester = if (index == targetIndex) initialItemFocus else null,
                    modifier = Modifier.width(172.dp).animateItem(),
                )
            }
        }
    }
}

@Composable
private fun OneLineText(text: String) {
    Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun SystemIconActionDialog(
    platform: PlatformItem,
    onToggleFavorite: () -> Unit,
    onPickCustom: () -> Unit,
    onScrapeArtwork: () -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit,
    defaultEmulatorLabel: String? = null,
    onPickDefaultEmulator: (() -> Unit)? = null,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val isCompactWidth = rememberIsCompactWidth()
    val primaryFocus = rememberDialogInitialFocusRequester(platform.id)
    val dialogSizeModifier =
        if (isCompactWidth) {
            Modifier.fillMaxWidth(0.92f).widthIn(max = 500.dp)
        } else {
            Modifier.fillMaxWidth(0.60f).widthIn(min = 420.dp, max = 500.dp)
        }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = dialogSizeModifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = {
            Text(
                stringResource(R.string.ui_options, platform.name),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.ui_favorite_scrape_missing_artwork_or, platform.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ConsoleButton(
                    onClick = onScrapeArtwork,
                    focusRequester = primaryFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.ImageSearch, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    OneLineText(stringResource(R.string.ui_scrape_system_artwork))
                }
                if (onPickDefaultEmulator != null) {
                    val emuText =
                        if (!defaultEmulatorLabel.isNullOrBlank()) {
                            "Default Emulator: $defaultEmulatorLabel"
                        } else {
                            "Default Emulator"
                        }
                    ConsoleTonalButton(
                        onClick = onPickDefaultEmulator,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OneLineText(emuText)
                    }
                }
                ConsoleTonalButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = if (platform.isFavorite) FavoriteHeartColor else LocalContentColor.current,
                    )
                    Spacer(Modifier.width(8.dp))
                    OneLineText(stringResource(if (platform.isFavorite) R.string.ui_favorited else R.string.ui_favorite))
                }
                ConsoleTonalButton(
                    onClick = onPickCustom,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    OneLineText(stringResource(R.string.ui_pick_custom_icon_image))
                }
                if (!platform.customIconPath.isNullOrBlank()) {
                    ConsoleOutlinedButton(onClick = onResetDefault, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        OneLineText(stringResource(R.string.ui_reset_to_default_icon))
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}
