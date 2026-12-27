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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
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
import dev.odindeck.launcher.ui.jellyfin.formatLocalFileSize
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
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
    val primaryFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = primaryFocus, key = "detail:${game.id}")

    LaunchedEffect(game.id, showRetroAchievements) {
        if (showRetroAchievements && game.raGameId != null) actions.onRefreshRa()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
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
            item(key = "detail_hero", contentType = "detail_hero") {
                GameDetailHeroSection(
                    game = game,
                    is3dSbsCapable = is3dSbsCapable,
                    isXrConnected = isXrConnected,
                    primaryFocusRequester = primaryFocus,
                    actions = actions,
                )
            }
            if (game.sourceType != SourceType.PLAYNITE_PC && emulatorState != null) {
                item(key = "emulator_selector", contentType = "emulator_selector") {
                    EmulatorSelectorCard(
                        state = emulatorState,
                        onClick = { showEmulatorPicker = true },
                    )
                }
            }
            if (artworkCandidates.isNotEmpty()) {
                item(key = "artwork_picker", contentType = "artwork_picker") {
                    ArtworkPickerRow(artworkCandidates, actions.onSelectArtwork)
                }
            }
            if (showRetroAchievements && achievements.isNotEmpty()) {
                item(key = "ra_header", contentType = "section_header") {
                    Text(
                        text = "RetroAchievements (${game.raEarnedCount}/${game.raTotalCount})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                items(achievements.take(20), key = { it.key }, contentType = { "achievement_row" }) { ach ->
                    AchievementRow(ach)
                }
            }
        }

        if (showEmulatorPicker && emulatorState != null) {
            SelectEmulatorDialog(
                state = emulatorState,
                onUseSystemDefault = {
                    actions.onResetEmulatorToDefault()
                    showEmulatorPicker = false
                },
                onSelectEmulator = { emu ->
                    actions.onSelectEmulator(emu)
                    showEmulatorPicker = false
                },
                onDismiss = { showEmulatorPicker = false },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailHeroSection(
    game: GameItem,
    is3dSbsCapable: Boolean,
    isXrConnected: Boolean,
    primaryFocusRequester: FocusRequester,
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
    actions: GameDetailActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DetailMetadataBadges(game)
        game.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
        }
        GameDetailActionRow(
            game = game,
            is3dSbsCapable = is3dSbsCapable,
            isXrConnected = isXrConnected,
            primaryFocusRequester = primaryFocusRequester,
            actions = actions,
        )
        Text(
            text = "Completion Status",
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
                .consoleClickable(interactionSource = interactionSource, onClick = onClick)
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
        ConsoleTonalButton(onClick = actions.onToggleFavorite) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = if (game.isFavorite) FavoriteHeartColor else LocalContentColor.current,
            )
            Spacer(Modifier.width(6.dp))
            Text(if (game.isFavorite) "Favorited" else "Favorite", maxLines = 1, softWrap = false)
        }
        ConsoleTonalButton(onClick = actions.onOpenCollections) {
            Icon(Icons.Rounded.Bookmarks, null)
            Spacer(Modifier.width(6.dp))
            Text("Collections")
        }
        if (game.isInstalled && game.sourceType == SourceType.ROMM) {
            ConsoleTonalButton(onClick = actions.onSyncSavesNow) {
                Icon(Icons.Rounded.Sync, null)
                Spacer(Modifier.width(6.dp))
                Text("Sync Saves Now", maxLines = 1, softWrap = false)
            }
        }
        if (isXrConnected || is3dSbsCapable) {
            ConsoleTonalButton(onClick = actions.onLaunchIn3dSbs) {
                Text("Launch in 3D SBS")
            }
        }
        ConsoleTonalButton(onClick = { showArtworkMenu = true }) {
            Icon(Icons.Rounded.Image, null)
            Spacer(Modifier.width(6.dp))
            Text("Artwork…")
        }
        ConsoleOutlinedButton(onClick = actions.onToggleHidden) {
            Icon(Icons.Rounded.VisibilityOff, null)
            Spacer(Modifier.width(6.dp))
            Text(if (game.isHidden) "Unhide" else "Hide", maxLines = 1, softWrap = false)
        }
        if (managedLocalRom != null) {
            ConsoleOutlinedButton(onClick = { showDeleteConfirm = true }) {
                Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(6.dp))
                Text("Delete Local File", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
            }
        }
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
private fun GameDetailPrimaryButton(
    game: GameItem,
    primaryFocusRequester: FocusRequester,
    actions: GameDetailActions,
) {
    if (game.sourceType == SourceType.PLAYNITE_PC) {
        ConsoleButton(onClick = actions.onLaunchViaArtemis, focusRequester = primaryFocusRequester) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text(if (game.isInstalled) "Launch via Artemis" else "Install & Stream")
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
        title = { Text("Artwork & Options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onAutoScrape()
                    },
                    focusRequester = initialFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Auto-Scrape") }
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onSearchArtwork(ArtworkKind.SQUARE_COVER)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Scrape Cover") }
                ConsoleTonalButton(
                    onClick = {
                        onDismiss()
                        actions.onSearchArtwork(ArtworkKind.HERO_BANNER)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Scrape Hero") }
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
                    ) { Text("Scrape $platformLabel System") }
                }
                ConsoleOutlinedButton(
                    onClick = {
                        onDismiss()
                        actions.onToggle3dSbsCapable()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (is3dSbsCapable) "3D SBS Capable: On" else "3D SBS Capable: Off") }
                ConsoleOutlinedButton(
                    onClick = {
                        onDismiss()
                        actions.onToggleHidden()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (game.isHidden) "Unhide Game" else "Hide Game") }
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
                        Text("Delete Local File", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text("Close") }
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
        title = { Text("Delete Local File?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "This permanently removes the local ROM file from your device storage. Saves, playtime, and metadata are kept.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "File: ${file.fileName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Size: $sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, focusRequester = cancelFocus) { Text("Cancel") }
        },
        confirmButton = {
            ConsoleButton(onClick = onConfirm) { Text("Delete") }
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
                                    text = if (candidate.source == "SteamGridDB") "SGDB" else candidate.source,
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

@Composable
private fun AchievementRow(ach: RetroAchievementEntity) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = if (ach.isEarned) Color(0xFFFFD54F) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(ach.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(ach.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${ach.points} pts", style = MaterialTheme.typography.labelMedium)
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
                text = if (game.isInstalled) "Installed" else "Not Installed",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.playtimeSeconds > 0L) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = "Playtime: ${dev.odindeck.launcher.core.model.ParsingUtils.formatPlaytime(game.playtimeSeconds)}",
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
                    text = "Last played ${dev.odindeck.launcher.core.model.ParsingUtils.formatRelativeTime(ts)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (game.playCount > 0) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = "${game.playCount} sessions",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(
                text = "Controller: ${game.controllerSupport.name}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (game.fileSizeBytes > 0L) {
            val mb = game.fileSizeBytes / (1024L * 1024L)
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = "$mb MB",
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
                        Text("Emulator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isInstalled) "Installed" else "Not Installed",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isInstalled) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = onClick,
                        modifier = Modifier.focusProperties { canFocus = false },
                    ) { Text("Change") }
                }
            }
        }
    }
}

@Composable
private fun SelectEmulatorDialog(
    state: GameEmulatorUiState,
    onUseSystemDefault: () -> Unit,
    onSelectEmulator: (ResolvedEmulator) -> Unit,
    onDismiss: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester("emulator_picker")
    val defaultName = state.defaultEmulator?.spec?.displayName ?: "Auto"
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text("Select Emulator", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "system_default", contentType = "emulator_option") {
                    EmulatorOptionRow(
                        title = "Use System Default",
                        subtitle = "Auto ($defaultName)",
                        isInstalled = state.defaultEmulator?.isInstalled == true,
                        isSelected = !state.isGameOverride,
                        onClick = onUseSystemDefault,
                        focusRequester = primaryFocus,
                    )
                }
                if (state.compatibleEmulators.isNotEmpty()) {
                    item(key = "hdr_compatible", contentType = "section_header") {
                        Text(
                            text = "Compatible Emulators",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(state.compatibleEmulators, key = { "compat_${it.spec.id}" }, contentType = { "emulator_option" }) { emu ->
                        EmulatorOptionRow(
                            title = emu.spec.displayName,
                            subtitle = emu.installedPackage ?: "Package not found",
                            isInstalled = emu.isInstalled,
                            isSelected = state.isGameOverride && state.activeEmulator?.spec?.id == emu.spec.id,
                            onClick = { onSelectEmulator(emu) },
                        )
                    }
                }
                if (state.otherInstalledEmulators.isNotEmpty()) {
                    item(key = "hdr_other", contentType = "section_header") {
                        Text(
                            text = "Other Installed Emulators",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(state.otherInstalledEmulators, key = { "other_${it.spec.id}" }, contentType = { "emulator_option" }) { emu ->
                        EmulatorOptionRow(
                            title = emu.spec.displayName,
                            subtitle = emu.installedPackage.orEmpty(),
                            isInstalled = true,
                            isSelected = state.isGameOverride && state.activeEmulator?.spec?.id == emu.spec.id,
                            onClick = { onSelectEmulator(emu) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            ConsoleTextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun EmulatorOptionRow(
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
                        text = if (isInstalled) "Installed" else "Not Installed",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isInstalled) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
