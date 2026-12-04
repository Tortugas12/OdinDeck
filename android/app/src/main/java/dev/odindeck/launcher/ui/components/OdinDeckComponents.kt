package dev.odindeck.launcher.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.ControllerFilter
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.InstallFilter
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.core.model.SortMode
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.GamepadHintBarLayout
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.LocalShowSystemBadgeOnTiles
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import dev.odindeck.launcher.ui.systems.SystemMiniBadge
import dev.odindeck.launcher.ui.theme.LocalThemePack

val LocalShowRetroAchievements = compositionLocalOf { true }

data class TileVisualState(
    val saturation: Float,
    val alpha: Float,
    val showCloudBadge: Boolean,
)

data class GamepadHint(
    val button: String,
    val label: String,
    val action: GamepadAction? = null,
    val secondaryButton: String? = null,
    val secondaryAction: GamepadAction? = null,
)

internal fun resolveHintButtonLabel(
    rawButton: String,
    swapNintendoButtons: Boolean,
): String =
    when (rawButton) {
        "CONFIRM" -> if (swapNintendoButtons) "B" else "A"
        "BACK" -> if (swapNintendoButtons) "A" else "B"
        else -> rawButton
    }

/**
 * Pure visual-state mapper for installed vs. not-installed tiles:
 * Installed -> full vibrant color (saturation = 1f, alpha = 1f)
 * Not installed -> desaturated & semi-transparent (saturation = 0f, alpha = 0.48f) + cloud badge.
 */
fun resolveTileVisualState(isInstalled: Boolean): TileVisualState =
    if (isInstalled) {
        TileVisualState(saturation = 1f, alpha = 1f, showCloudBadge = false)
    } else {
        TileVisualState(saturation = 0f, alpha = 0.48f, showCloudBadge = true)
    }

@Composable
fun HeroBackdrop(
    heroUrl: String?,
    modifier: Modifier = Modifier,
) {
    val pack = LocalThemePack.current
    val bg = MaterialTheme.colorScheme.background
    Box(modifier = modifier.fillMaxSize().background(bg)) {
        Crossfade(
            targetState = heroUrl,
            animationSpec = tween(durationMillis = 250),
            label = "hero_crossfade",
        ) { url ->
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .blur(pack.heroBlurRadiusDp.dp),
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    bg.copy(alpha = pack.heroScrimAlpha * 0.72f),
                                    bg.copy(alpha = pack.heroScrimAlpha),
                                    bg.copy(alpha = 0.96f),
                                ),
                        ),
                    ),
        )
    }
}

@Composable
fun SquareGameTile(
    game: GameItem,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    titleMaxLines: Int = 1,
) {
    val pack = LocalThemePack.current
    val visual = remember(game.isInstalled) { resolveTileVisualState(game.isInstalled) }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(isFocused) {
        if (isFocused) onFocused()
    }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1.0f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "tile_scale",
    )
    val elevation by animateDpAsState(
        targetValue = if (isFocused) 16.dp else 3.dp,
        animationSpec = OdinDeckMotion.focusElevationSpring,
        label = "tile_elev",
    )
    val cornerRadius = pack.cardCornerRadiusDp.dp
    val shape = RoundedCornerShape(cornerRadius)
    val colorFilter =
        remember(visual.saturation) {
            if (visual.saturation < 1f) {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(visual.saturation) })
            } else {
                null
            }
        }

    Column(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = shape,
            tonalElevation = elevation,
            shadowElevation = elevation,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .consoleFocusRing(
                        isFocused = isFocused,
                        cornerRadius = cornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val cover = game.effectiveCover
                if (!cover.isNullOrBlank()) {
                    AsyncImage(
                        model = cover,
                        contentDescription = game.title,
                        contentScale = ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize().alpha(visual.alpha),
                    )
                } else {
                    PlaceholderCoverArt(game = game, alpha = visual.alpha)
                }

                TileOverlayBadges(game = game, showCloudBadge = visual.showCloudBadge)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = game.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (game.isInstalled) 1f else 0.72f),
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaceholderCoverArt(
    game: GameItem,
    alpha: Float,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surface,
                        ),
                    ),
                ).alpha(alpha)
                .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector =
                    if (game.sourceType == SourceType.PLAYNITE_PC) {
                        Icons.Rounded.Computer
                    } else {
                        Icons.Rounded.SportsEsports
                    },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = game.title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TileOverlayBadges(
    game: GameItem,
    showCloudBadge: Boolean,
) {
    Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        if (showCloudBadge) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = "Not Installed",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        TileTopStartBadges(game = game, modifier = Modifier.align(Alignment.TopStart))
        if (game.playtimeSeconds > 0L) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.74f),
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                Text(
                    text = ParsingUtils.formatPlaytime(game.playtimeSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Row(
            modifier = Modifier.align(Alignment.BottomEnd),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (LocalShowSystemBadgeOnTiles.current && game.platformSlug.isNotBlank()) {
                SystemMiniBadge(
                    slug = game.platformSlug,
                    isInstalled = game.isInstalled,
                    iconPack = dev.odindeck.launcher.ui.input.LocalSystemIconPack.current,
                )
            }
            if (LocalShowRetroAchievements.current && game.raTotalCount > 0) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color.Black.copy(alpha = 0.7f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "RetroAchievements",
                            tint = Color(0xFFFFD54F),
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "${game.raEarnedCount}/${game.raTotalCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

val FavoriteHeartColor = Color(0xFFEF4444)

@Composable
fun FavoriteMiniBadge(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black.copy(alpha = 0.74f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = "Favorited",
            tint = FavoriteHeartColor,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun TileTopStartBadges(
    game: GameItem,
    modifier: Modifier = Modifier,
) {
    if (!game.isFavorite && game.completionStatus == CompletionStatus.NONE) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (game.isFavorite) {
            FavoriteMiniBadge()
        }
        if (game.completionStatus != CompletionStatus.NONE) {
            val statusTint =
                when (game.completionStatus) {
                    CompletionStatus.PLAYING -> Color(0xFF38BDF8)
                    CompletionStatus.BACKLOG -> Color(0xFFF59E0B)
                    CompletionStatus.BEATEN -> Color(0xFF34D399)
                    CompletionStatus.COMPLETED_100 -> Color(0xFFA78BFA)
                    CompletionStatus.DROPPED -> Color(0xFF94A3B8)
                    CompletionStatus.NONE -> Color.Transparent
                }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.76f),
                border = BorderStroke(1.dp, statusTint.copy(alpha = 0.85f)),
            ) {
                Text(
                    text = game.completionStatus.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = statusTint,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
fun SystemIconTile(
    platform: PlatformItem,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onEditIcon: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    val pack = LocalThemePack.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(isFocused) {
        if (isFocused) onFocused()
    }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "sys_tile_scale",
    )
    val cornerRadius = ConsoleScreenChrome.TileCornerRadius
    val iconSlug = platform.fsSlug.ifBlank { platform.slug }
    val countText =
        if (platform.installedCount == platform.romCount) {
            "${platform.romCount}"
        } else {
            "${platform.installedCount}/${platform.romCount}"
        }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onClick,
                    onLongClick = onEditIcon,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
            border = if (!isFocused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            shadowElevation = if (isFocused) 16.dp else 4.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .consoleFocusRing(
                        isFocused = isFocused,
                        cornerRadius = cornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            SystemIconTileArt(
                platform = platform,
                iconSlug = iconSlug,
                countText = countText,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = platform.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SystemIconTileArt(
    platform: PlatformItem,
    iconSlug: String,
    countText: String,
) {
    val customFile =
        remember(platform.customIconPath) {
            platform.customIconPath
                ?.takeIf { it.isNotBlank() }
                ?.let { java.io.File(it) }
                ?.takeIf { it.exists() }
        }
    Box(modifier = Modifier.fillMaxSize()) {
        if (customFile != null) {
            AsyncImage(
                model = customFile,
                contentDescription = platform.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            SystemIconBadge(
                slug = iconSlug,
                customIconPath = null,
                size = 88.dp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (platform.isFavorite) {
            FavoriteMiniBadge(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                if (platform.sourceType == SourceType.PLAYNITE_PC) {
                    val statusColor = if (platform.isPcHostOnline) Color(0xFF34D399) else Color(0xFFF59E0B)
                    Box(
                        modifier =
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                    )
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedFilterBar(
    filter: FilterState,
    onFilterChange: (FilterState) -> Unit,
    modifier: Modifier = Modifier,
    collections: List<GameCollection> = emptyList(),
    onManageCollections: (() -> Unit)? = null,
    activeEditingFieldKey: String? = null,
    onRequestEditField: ((String?) -> Unit)? = null,
) {
    var localEditingKey by remember { mutableStateOf<String?>(null) }
    val resolvedEditingKey = if (onRequestEditField != null) activeEditingFieldKey else localEditingKey
    val handleEdit: (String?) -> Unit = { key ->
        if (onRequestEditField != null) onRequestEditField(key) else localEditingKey = key
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleTextField(
                fieldKey = "filter_search",
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                activeEditingFieldKey = resolvedEditingKey,
                onRequestEdit = handleEdit,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = "Search games by name...",
                modifier = Modifier.fillMaxWidth(),
            )
            FilterPrimaryChipRow(filter = filter, onFilterChange = onFilterChange)
            FilterBacklogAndCollectionRow(
                filter = filter,
                collections = collections,
                onManageCollections = onManageCollections,
                onFilterChange = onFilterChange,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPrimaryChipRow(
    filter: FilterState,
    onFilterChange: (FilterState) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        InstallFilter.entries.forEach { mode ->
            ConsoleFilterChip(
                selected = filter.installFilter == mode,
                onClick = { onFilterChange(filter.copy(installFilter = mode)) },
                label = {
                    Text(
                        when (mode) {
                            InstallFilter.ALL -> "All"
                            InstallFilter.INSTALLED -> "Installed"
                            InstallFilter.NOT_INSTALLED -> "Not Installed"
                        },
                    )
                },
            )
        }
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
            label = { Text("Favorites", maxLines = 1, softWrap = false) },
        )
        SortMode.entries.forEach { sort ->
            ConsoleFilterChip(
                selected = filter.sortMode == sort,
                onClick = { onFilterChange(filter.copy(sortMode = sort)) },
                label = {
                    Text(
                        when (sort) {
                            SortMode.RECENT -> "Recent"
                            SortMode.NAME_ASC -> "A–Z"
                            SortMode.NAME_DESC -> "Z–A"
                            SortMode.RECENTLY_ADDED -> "Added"
                            SortMode.MOST_PLAYED -> "Most Played"
                        },
                    )
                },
            )
        }
        ControllerFilter.entries.forEach { ctrl ->
            ConsoleFilterChip(
                selected = filter.controllerFilter == ctrl,
                onClick = { onFilterChange(filter.copy(controllerFilter = ctrl)) },
                label = {
                    Text(
                        when (ctrl) {
                            ControllerFilter.ANY -> "Any Controller"
                            ControllerFilter.FULL_ONLY -> "Full Controller"
                            ControllerFilter.PARTIAL_OR_FULL -> "Partial+"
                        },
                    )
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBacklogAndCollectionRow(
    filter: FilterState,
    collections: List<GameCollection>,
    onManageCollections: (() -> Unit)?,
    onFilterChange: (FilterState) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CompletionStatus.entries.filter { it != CompletionStatus.NONE }.forEach { status ->
            ConsoleFilterChip(
                selected = filter.completionFilter == status,
                onClick = {
                    val next = if (filter.completionFilter == status) null else status
                    onFilterChange(filter.copy(completionFilter = next))
                },
                label = { Text(status.label) },
            )
        }
        SmartCollectionType.entries.forEach { smart ->
            ConsoleFilterChip(
                selected = filter.collectionId == smart.id,
                onClick = {
                    val next = if (filter.collectionId == smart.id) null else smart.id
                    onFilterChange(filter.copy(collectionId = next))
                },
                label = { Text(smart.label) },
            )
        }
        collections.forEach { col ->
            ConsoleFilterChip(
                selected = filter.collectionId == col.id,
                onClick = {
                    val next = if (filter.collectionId == col.id) null else col.id
                    onFilterChange(filter.copy(collectionId = next))
                },
                label = { Text("${col.name} (${col.gameIds.size})") },
            )
        }
        if (onManageCollections != null) {
            ConsoleFilterChip(
                selected = false,
                onClick = onManageCollections,
                label = { Text("Manage Collections") },
            )
        }
    }
}

@Composable
fun GamepadHintBar(
    swapNintendoButtons: Boolean,
    hints: List<GamepadHint>,
    onHintAction: (GamepadAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    GamepadHintBar(
        swapNintendoButtons = swapNintendoButtons,
        layout = GamepadHintBarLayout(contextual = hints),
        onHintAction = onHintAction,
        modifier = modifier,
    )
}

@Composable
fun GamepadHintBar(
    swapNintendoButtons: Boolean,
    layout: GamepadHintBarLayout,
    onHintAction: (GamepadAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier =
            modifier
                .fillMaxWidth()
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (layout.leftPinned.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    layout.leftPinned.forEach { hint ->
                        GamepadHintItem(hint, swapNintendoButtons, onHintAction)
                    }
                }
            }
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                layout.contextual.forEach { hint ->
                    GamepadHintItem(hint, swapNintendoButtons, onHintAction)
                }
            }
            if (layout.rightPinned.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    layout.rightPinned.forEach { hint ->
                        GamepadHintItem(hint, swapNintendoButtons, onHintAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun GamepadHintItem(
    hint: GamepadHint,
    swapNintendoButtons: Boolean,
    onHintAction: (GamepadAction) -> Unit,
) {
    val primaryLabel = resolveHintButtonLabel(hint.button, swapNintendoButtons)
    val secondaryLabel = hint.secondaryButton?.let { resolveHintButtonLabel(it, swapNintendoButtons) }
    val primaryAction = hint.action
    val secondaryAction = hint.secondaryAction

    if (secondaryLabel != null && primaryAction != null && secondaryAction != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.heightIn(min = 32.dp).focusProperties { canFocus = false },
        ) {
            GamepadKeycapBadge(
                label = primaryLabel,
                onClick = { onHintAction(primaryAction) },
            )
            Text(
                text = "/",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GamepadKeycapBadge(
                label = secondaryLabel,
                onClick = { onHintAction(secondaryAction) },
            )
            Text(
                text = hint.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .focusProperties { canFocus = false }
                        .pointerInput(secondaryAction) { detectTapGestures { onHintAction(secondaryAction) } }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    } else {
        val itemModifier =
            if (primaryAction != null) {
                Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .focusProperties { canFocus = false }
                    .pointerInput(primaryAction) { detectTapGestures { onHintAction(primaryAction) } }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            } else {
                Modifier
                    .heightIn(min = 32.dp)
                    .focusProperties { canFocus = false }
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = itemModifier,
        ) {
            GamepadKeycapBadge(label = primaryLabel, onClick = null)
            Spacer(Modifier.width(6.dp))
            Text(
                text = hint.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GamepadKeycapBadge(
    label: String,
    onClick: (() -> Unit)?,
) {
    val badgeModifier =
        if (onClick != null) {
            Modifier
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(6.dp))
                .focusProperties { canFocus = false }
                .pointerInput(onClick) { detectTapGestures { onClick() } }
        } else {
            Modifier.focusProperties { canFocus = false }
        }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        modifier = badgeModifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
        )
    }
}
