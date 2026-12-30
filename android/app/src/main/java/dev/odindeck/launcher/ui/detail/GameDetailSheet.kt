package dev.odindeck.launcher.ui.detail

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.ui.GameDetailActions
import dev.odindeck.launcher.ui.GameEmulatorUiState
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.formatLocalFileSize
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import kotlinx.coroutines.launch
import java.io.File

enum class GamePrimaryAction {
    LAUNCH,
    OPEN_DETAILS,
}

data class ManagedLocalRomInfo(
    val fileName: String,
    val sizeBytes: Long,
    val path: String,
)

fun resolveGamePrimaryAction(game: GameItem): GamePrimaryAction =
    if (game.isInstalled) GamePrimaryAction.LAUNCH else GamePrimaryAction.OPEN_DETAILS

fun resolveManagedLocalRomInfo(
    game: GameItem,
    contentResolver: ContentResolver? = null,
): ManagedLocalRomInfo? {
    if (!game.isInstalled || game.sourceType != SourceType.ROMM) return null
    val rawPath = game.localPath?.takeIf { it.isNotBlank() } ?: return null
    if (rawPath.startsWith("content://", ignoreCase = true)) {
        return resolveManagedSafRomInfo(game, rawPath, contentResolver)
    }
    val file = File(rawPath)
    if (!file.exists()) return null
    val sizeBytes =
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            file.length()
        }
    return ManagedLocalRomInfo(
        fileName = file.name,
        sizeBytes = sizeBytes,
        path = rawPath,
    )
}

private fun resolveManagedSafRomInfo(
    game: GameItem,
    rawPath: String,
    contentResolver: ContentResolver?,
): ManagedLocalRomInfo? {
    val afterSlash = rawPath.substringAfterLast('/', rawPath)
    val fallbackName =
        afterSlash
            .substringAfterLast("%2F", afterSlash)
            .ifBlank { "${game.title} ROM" }
    if (contentResolver == null) {
        return ManagedLocalRomInfo(fileName = fallbackName, sizeBytes = 0L, path = rawPath)
    }
    return querySafRomInfo(rawPath, fallbackName, contentResolver)
}

private fun querySafRomInfo(
    rawPath: String,
    fallbackName: String,
    contentResolver: ContentResolver,
): ManagedLocalRomInfo? {
    val uri = Uri.parse(rawPath)
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    val cursor =
        try {
            contentResolver.query(uri, projection, null, null, null)
        } catch (_: SecurityException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        } ?: return null
    return cursor.use { c ->
        if (!c.moveToFirst()) return@use null
        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
        val displayName =
            if (nameIdx >= 0 && !c.isNull(nameIdx)) {
                c.getString(nameIdx).orEmpty().ifBlank { fallbackName }
            } else {
                fallbackName
            }
        val sizeBytes =
            if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                c.getLong(sizeIdx).coerceAtLeast(0L)
            } else {
                0L
            }
        ManagedLocalRomInfo(fileName = displayName, sizeBytes = sizeBytes, path = rawPath)
    }
}

@Composable
fun GameDetailScreen(
    game: GameItem,
    achievements: List<RetroAchievementEntity>,
    artworkCandidates: List<ArtworkCandidate>,
    emulatorState: GameEmulatorUiState? = null,
    showRetroAchievements: Boolean = true,
    is3dSbsCapable: Boolean = false,
    isXrConnected: Boolean = false,
    actions: GameDetailActions,
    modifier: Modifier = Modifier,
) {
    var showEmulatorPicker by remember { mutableStateOf(false) }
    var showEditMetadata by remember(game.id) { mutableStateOf(false) }
    var raFilter by remember(game.id) { mutableStateOf(RaAchievementFilter.ALL) }
    val primaryFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = primaryFocus, key = "detail:${game.id}")

    LaunchedEffect(game.id, showRetroAchievements) {
        if (showRetroAchievements && game.raGameId != null) actions.onRefreshRa()
    }

    val filteredAchievements =
        remember(achievements, raFilter) {
            when (raFilter) {
                RaAchievementFilter.ALL -> achievements
                RaAchievementFilter.UNLOCKED -> achievements.filter { it.isEarned }
                RaAchievementFilter.LOCKED -> achievements.filter { !it.isEarned }
            }
        }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val topScrollMod =
        Modifier.scrollToTopOnFocus(
            isScrolledPastTop = {
                shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            },
            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
        )

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                    .padding(top = ConsoleScreenChrome.ScreenTopPadding),
            contentPadding = PaddingValues(top = 6.dp, bottom = ConsoleScreenChrome.ScreenBottomClearance, start = 4.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "detail_header", contentType = "detail_header") {
                ConsoleTabHeader(
                    title = game.title,
                    subtitle = "${game.platformSlug.uppercase()} • ${game.sourceType.name.replace('_', ' ')}",
                    onBack = actions.onBack,
                )
            }
            if (!game.clearLogoUrl.isNullOrBlank()) {
                item(key = "detail_clear_logo") { GameDetailClearLogoHeader(game.clearLogoUrl, game.title) }
            }
            item(key = "detail_hero", contentType = "detail_hero") {
                Box(modifier = topScrollMod) {
                    GameDetailHeroSection(game, is3dSbsCapable, isXrConnected, primaryFocus, { showEditMetadata = true }, actions)
                }
            }
            if (game.screenshotUrls.isNotEmpty() || !game.videoPreviewUrl.isNullOrBlank()) {
                item(key = "detail_gallery") { GameDetailScreenshotGallery(game.screenshotUrls, game.videoPreviewUrl) }
            }
            if (game.sourceType != SourceType.PLAYNITE_PC && emulatorState != null) {
                item(key = "emulator_selector") { EmulatorSelectorCard(emulatorState, onClick = { showEmulatorPicker = true }) }
            }
            if (artworkCandidates.isNotEmpty()) {
                item(key = "artwork_picker") { ArtworkPickerRow(artworkCandidates, actions.onSelectArtwork) }
            }
            if (showRetroAchievements && achievements.isNotEmpty()) {
                item(key = "ra_header", contentType = "section_header") {
                    RaAchievementsFilterHeader(
                        earnedCount = game.raEarnedCount,
                        totalCount = game.raTotalCount.coerceAtLeast(achievements.size),
                        selectedFilter = raFilter,
                        onSelectFilter = { raFilter = it },
                    )
                }
                items(filteredAchievements, key = { it.key }, contentType = { "achievement_row" }) { RaAchievementBadgeRow(it) }
            }
        }

        GameDetailModalDialogs(
            game = game,
            emulatorState = emulatorState,
            showEmulatorPicker = showEmulatorPicker,
            showEditMetadata = showEditMetadata,
            onDismissEmulator = { showEmulatorPicker = false },
            onDismissEditMetadata = { showEditMetadata = false },
            actions = actions,
        )
    }
}

@Composable
private fun GameDetailModalDialogs(
    game: GameItem,
    emulatorState: GameEmulatorUiState?,
    showEmulatorPicker: Boolean,
    showEditMetadata: Boolean,
    onDismissEmulator: () -> Unit,
    onDismissEditMetadata: () -> Unit,
    actions: GameDetailActions,
) {
    if (showEmulatorPicker && emulatorState != null) {
        EmulatorOverrideDialog(
            gameId = game.id,
            platformSlug = game.platformSlug,
            state = emulatorState,
            onUseSystemDefault = {
                actions.onResetEmulatorToDefault()
                onDismissEmulator()
            },
            onSelectEmulator = { emu ->
                actions.onSelectEmulator(emu)
                onDismissEmulator()
            },
            onSaveAdvancedOverride = { entity ->
                actions.onSaveEmulatorOverride(entity)
                onDismissEmulator()
            },
            onDismiss = onDismissEmulator,
        )
    }
    if (showEditMetadata) {
        EditGameMetadataDialog(
            game = game,
            onSave = { updated ->
                actions.onSaveMetadata(updated)
                onDismissEditMetadata()
            },
            onPickLocalCover = {
                onDismissEditMetadata()
                actions.onSearchArtwork(ArtworkKind.SQUARE_COVER)
            },
            onPickLocalHero = {
                onDismissEditMetadata()
                actions.onSearchArtwork(ArtworkKind.HERO_BANNER)
            },
            onDismiss = onDismissEditMetadata,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailHeroSection(
    game: GameItem,
    is3dSbsCapable: Boolean,
    isXrConnected: Boolean,
    primaryFocusRequester: FocusRequester,
    onOpenEditMetadata: () -> Unit,
    actions: GameDetailActions,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    if (isCompactPortrait) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GameDetailCoverArt(game)
            }
            GameDetailMetadataColumn(
                game = game,
                is3dSbsCapable = is3dSbsCapable,
                isXrConnected = isXrConnected,
                primaryFocusRequester = primaryFocusRequester,
                onOpenEditMetadata = onOpenEditMetadata,
                actions = actions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            GameDetailCoverArt(game)
            GameDetailMetadataColumn(
                game = game,
                is3dSbsCapable = is3dSbsCapable,
                isXrConnected = isXrConnected,
                primaryFocusRequester = primaryFocusRequester,
                onOpenEditMetadata = onOpenEditMetadata,
                actions = actions,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun GameDetailCoverArt(game: GameItem) {
    Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.size(180.dp).aspectRatio(1f)) {
        AsyncImage(
            model = game.effectiveCover,
            contentDescription = game.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailMetadataColumn(
    game: GameItem,
    is3dSbsCapable: Boolean,
    isXrConnected: Boolean,
    primaryFocusRequester: FocusRequester,
    onOpenEditMetadata: () -> Unit,
    actions: GameDetailActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DetailMetadataBadges(game)
        GameDetailRichMetadataRow(game)
        game.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
        }
        GameDetailActionRow(
            game = game,
            is3dSbsCapable = is3dSbsCapable,
            isXrConnected = isXrConnected,
            primaryFocusRequester = primaryFocusRequester,
            onOpenEditMetadata = onOpenEditMetadata,
            actions = actions,
        )
        Text(
            text = stringResource(R.string.ui_completion_status),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompletionStatus.entries.forEach { status ->
                CompletionStatusPill(
                    label = status.label,
                    selected = game.completionStatus == status,
                    onClick = { actions.onSetCompletionStatus(status) },
                )
            }
        }
    }
}

@Composable
private fun CompletionStatusPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pillShape = RoundedCornerShape(999.dp)
    Surface(
        shape = pillShape,
        color =
            if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
            },
        border =
            if (!focused) {
                BorderStroke(
                    width = if (selected) 1.25.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                )
            } else {
                null
            },
        modifier =
            Modifier
                .consoleClickable(cornerRadius = 999.dp, interactionSource = interactionSource, onClick = onClick)
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 999.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailActionRow(
    game: GameItem,
    is3dSbsCapable: Boolean,
    isXrConnected: Boolean,
    primaryFocusRequester: FocusRequester,
    onOpenEditMetadata: () -> Unit,
    actions: GameDetailActions,
) {
    var showArtworkMenu by remember(game.id) { mutableStateOf(false) }
    var showDeleteConfirm by remember(game.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val managedLocalRom by
        androidx.compose.runtime.produceState<ManagedLocalRomInfo?>(
            initialValue = null,
            key1 = game.id,
            key2 = game.isInstalled,
            key3 = game.localPath,
        ) {
            value =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    resolveManagedLocalRomInfo(game, context.contentResolver)
                }
        }
    FlowRow(
        modifier = Modifier.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GameDetailPrimaryButton(game, primaryFocusRequester, actions)
        GameDetailSecondaryButtons(
            game = game,
            is3dSbsCapable = is3dSbsCapable,
            isXrConnected = isXrConnected,
            hasManagedLocalRom = managedLocalRom != null,
            onOpenArtworkMenu = { showArtworkMenu = true },
            onOpenEditMetadata = onOpenEditMetadata,
            onRequestDeleteLocal = { showDeleteConfirm = true },
            actions = actions,
        )
    }
    if (showArtworkMenu) {
        GameDetailArtworkMenuDialog(
            game = game,
            is3dSbsCapable = is3dSbsCapable,
            managedLocalRom = managedLocalRom,
            onRequestDeleteLocal = { showDeleteConfirm = true },
            actions = actions,
            onDismiss = { showArtworkMenu = false },
        )
    }
    val localRom = managedLocalRom
    if (showDeleteConfirm && localRom != null) {
        LocalRomDeleteConfirmDialog(
            file = localRom,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                actions.onDeleteLocalRom()
            },
        )
    }
}

@Composable
private fun GameDetailSecondaryButtons(
    game: GameItem,
    is3dSbsCapable: Boolean,
    isXrConnected: Boolean,
    hasManagedLocalRom: Boolean,
    onOpenArtworkMenu: () -> Unit,
    onOpenEditMetadata: () -> Unit,
    onRequestDeleteLocal: () -> Unit,
    actions: GameDetailActions,
) {
    ConsoleTonalButton(onClick = actions.onToggleFavorite) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = null,
            tint = if (game.isFavorite) FavoriteHeartColor else LocalContentColor.current,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (game.isFavorite) stringResource(R.string.ui_favorited) else stringResource(R.string.ui_favorite),
            maxLines = 1,
            softWrap = false,
        )
    }
    ConsoleTonalButton(onClick = actions.onOpenCollections) {
        Icon(Icons.Rounded.Bookmarks, null)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.ui_collections_2))
    }
    if (game.isInstalled && game.sourceType == SourceType.ROMM) {
        ConsoleTonalButton(onClick = actions.onSyncSavesNow) {
            Icon(Icons.Rounded.Sync, null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.ui_sync_saves_now), maxLines = 1, softWrap = false)
        }
    }
    if (isXrConnected || is3dSbsCapable) {
        ConsoleTonalButton(onClick = actions.onLaunchIn3dSbs) { Text(stringResource(R.string.ui_launch_in_3d_sbs_2)) }
    }
    ConsoleTonalButton(onClick = onOpenArtworkMenu) {
        Icon(Icons.Rounded.Image, null)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.ui_artwork))
    }
    ConsoleTonalButton(onClick = onOpenEditMetadata) {
        Icon(Icons.Rounded.Edit, null)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.ui_edit_info))
    }
    ConsoleOutlinedButton(onClick = actions.onToggleHidden) {
        Icon(Icons.Rounded.VisibilityOff, null)
        Spacer(Modifier.width(6.dp))
        Text(if (game.isHidden) stringResource(R.string.ui_unhide) else stringResource(R.string.ui_hide), maxLines = 1, softWrap = false)
    }
    if (hasManagedLocalRom) {
        ConsoleOutlinedButton(onClick = onRequestDeleteLocal) {
            Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.ui_delete_local_file), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun GameDetailPrimaryButton(
    game: GameItem,
    primaryFocusRequester: FocusRequester,
    actions: GameDetailActions,
) {
    if (game.sourceType == SourceType.PLAYNITE_PC) {
        ConsoleButton(onClick = actions.onLaunchViaArtemis, focusRequester = primaryFocusRequester) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text(if (game.isInstalled) stringResource(R.string.ui_launch_via_artemis) else stringResource(R.string.ui_install_stream))
        }
    } else {
        ConsoleButton(onClick = actions.onPrimaryAction, focusRequester = primaryFocusRequester) {
            Icon(if (game.isInstalled) Icons.Rounded.PlayArrow else Icons.Rounded.CloudDownload, null)
            Spacer(Modifier.width(6.dp))
            Text(primaryButtonLabel(game))
        }
    }
}

@Composable
private fun GameDetailArtworkMenuDialog(
    game: GameItem,
    is3dSbsCapable: Boolean,
    managedLocalRom: ManagedLocalRomInfo?,
    onRequestDeleteLocal: () -> Unit,
    actions: GameDetailActions,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("artwork_menu:${game.id}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_artwork_options)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onAutoScrape()
                    },
                    focusRequester = initialFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.ui_auto_scrape)) }
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onSearchArtwork(ArtworkKind.SQUARE_COVER)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.ui_scrape_cover)) }
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onSearchArtwork(ArtworkKind.HERO_BANNER)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.ui_scrape_hero)) }
                if (game.platformSlug.isNotBlank()) {
                    val platformLabel =
                        dev.odindeck.launcher.core.model.PlatformCanonicalizer
                            .displayNameAndAbbreviation(game.platformSlug)
                            .second
                    ConsoleOutlinedButton(
                        onClick = {
                            onDismiss()
                            actions.onScrapeSystem()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.ui_scrape_system, platformLabel)) }
                }
                ConsoleOutlinedButton(
                    onClick = {
                        onDismiss()
                        actions.onToggle3dSbsCapable()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (is3dSbsCapable) {
                            stringResource(R.string.ui_3d_sbs_capable_on)
                        } else {
                            stringResource(R.string.ui_3d_sbs_capable_off)
                        },
                    )
                }
                ConsoleOutlinedButton(
                    onClick = {
                        onDismiss()
                        actions.onToggleHidden()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (game.isHidden) stringResource(R.string.ui_unhide_game) else stringResource(R.string.ui_hide_game)) }
                if (managedLocalRom != null) {
                    ConsoleOutlinedButton(
                        onClick = {
                            onDismiss()
                            onRequestDeleteLocal()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_delete_local_file), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}

@Composable
internal fun LocalRomDeleteConfirmDialog(
    file: ManagedLocalRomInfo,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val cancelFocus = rememberDialogInitialFocusRequester("delete_local_rom")
    val sizeText = remember(file.sizeBytes) { formatLocalFileSize(file.sizeBytes) }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_delete_local_file_2)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.ui_this_permanently_removes_the_local_rom_file),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.ui_file, file.fileName),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.ui_size, sizeText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, focusRequester = cancelFocus) { Text(stringResource(R.string.ui_cancel)) }
        },
        confirmButton = {
            ConsoleButton(onClick = onConfirm) { Text(stringResource(R.string.ui_delete)) }
        },
    )
}

@Composable
private fun ArtworkPickerRow(
    candidates: List<ArtworkCandidate>,
    onSelectArtwork: (ArtworkCandidate) -> Unit,
) {
    val isHero = candidates.firstOrNull()?.kind == ArtworkKind.HERO_BANNER
    val headerTitle = if (isHero) "Select Hero Banner" else "Select Square Cover Art"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(headerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        LazyRow(
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(candidates, key = { "${it.source}:${it.url}" }, contentType = { "artwork_candidate" }) { candidate ->
                val interactionSource = remember { MutableInteractionSource() }
                val focused by interactionSource.collectIsFocusedAsState()
                val tileWidth = if (candidate.kind == ArtworkKind.HERO_BANNER) 196.dp else 112.dp
                val tileHeight = if (candidate.kind == ArtworkKind.HERO_BANNER) 110.dp else 112.dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier
                            .width(tileWidth)
                            .consoleClickable(
                                cornerRadius = 12.dp,
                                interactionSource = interactionSource,
                                onClick = { onSelectArtwork(candidate) },
                            ),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        modifier =
                            Modifier
                                .width(tileWidth)
                                .height(tileHeight)
                                .consoleFocusRing(
                                    isFocused = focused,
                                    cornerRadius = 12.dp,
                                    primaryColor = MaterialTheme.colorScheme.primary,
                                    secondaryColor = MaterialTheme.colorScheme.secondary,
                                ),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = candidate.previewUrl,
                                contentDescription = candidate.source,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.76f),
                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                            ) {
                                Text(
                                    text = if (candidate.source == "SteamGridDB") stringResource(R.string.ui_sgdb) else candidate.source,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailMetadataBadges(game: GameItem) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                text = if (game.isInstalled) stringResource(R.string.ui_installed) else stringResource(R.string.ui_not_installed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.playtimeSeconds > 0L) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text =
                        stringResource(
                            R.string.ui_playtime,
                            dev.odindeck.launcher.core.model.ParsingUtils
                                .formatPlaytime(game.playtimeSeconds),
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        game.lastPlayedAt?.takeIf { it > 0L }?.let { ts ->
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text =
                        stringResource(
                            R.string.ui_last_played,
                            dev.odindeck.launcher.core.model.ParsingUtils
                                .formatRelativeTime(ts),
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (game.playCount > 0) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = stringResource(R.string.ui_sessions, game.playCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(
                text = stringResource(R.string.ui_controller, game.controllerSupport.name),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.fileSizeBytes > 0L) {
            val mb = game.fileSizeBytes / (1024L * 1024L)
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = stringResource(R.string.ui_mb, mb),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

private fun primaryButtonLabel(game: GameItem): String =
    when {
        game.sourceType == SourceType.PLAYNITE_PC && game.isInstalled -> "Launch via Artemis"
        game.sourceType == SourceType.PLAYNITE_PC && !game.isInstalled ->
            if (!game.steamAppId.isNullOrBlank()) "Install via Steam Big Picture" else "Install via Playnite"
        game.isInstalled -> "Play"
        else -> "Download ROM"
    }

@Composable
private fun EmulatorSelectorCard(
    state: GameEmulatorUiState,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val activeName = state.activeEmulator?.spec?.displayName ?: "None detected"
    val subtitle =
        if (state.isGameOverride) {
            "Override: $activeName"
        } else {
            "Default ($activeName)"
        }
    val isInstalled = state.activeEmulator?.isInstalled == true

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    cornerRadius = 16.dp,
                    interactionSource = interactionSource,
                    onClick = onClick,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = 16.dp,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column {
                        Text(
                            stringResource(R.string.ui_emulator),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isInstalled) stringResource(R.string.ui_installed) else stringResource(R.string.ui_not_installed),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isInstalled) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = onClick,
                        modifier = Modifier.focusProperties { canFocus = false },
                    ) { Text(stringResource(R.string.ui_change)) }
                }
            }
        }
    }
}

@Composable
internal fun EmulatorOptionRow(
    title: String,
    subtitle: String,
    isInstalled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleClickable(
                    cornerRadius = 12.dp,
                    interactionSource = interactionSource,
                    onClick = onClick,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = 12.dp,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isInstalled) stringResource(R.string.ui_installed) else stringResource(R.string.ui_not_installed),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isInstalled) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.ui_selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
