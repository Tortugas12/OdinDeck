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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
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
import kotlinx.coroutines.flow.StateFlow

val LocalShowRetroAchievements = compositionLocalOf { true }
val LocalCouchModeActive = compositionLocalOf { false }

internal fun resolvePlaceholderCoverBottomPaddingDp(hasBottomOverlay: Boolean): Int = if (hasBottomOverlay) 30 else 12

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

private const val HERO_BLUR_DECODE_WIDTH = 480
private const val HERO_BLUR_DECODE_HEIGHT = 270

@Composable
fun HeroBackdrop(
    heroUrlFlow: StateFlow<String?>,
    modifier: Modifier = Modifier,
) {
    val heroUrl by heroUrlFlow.collectAsStateWithLifecycle()
    HeroBackdrop(heroUrl = heroUrl, modifier = modifier)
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
                val context = LocalContext.current
                val request =
                    remember(url, context) {
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(HERO_BLUR_DECODE_WIDTH, HERO_BLUR_DECODE_HEIGHT)
                            .build()
                    }
                AsyncImage(
                    model = request,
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
    val onFocusTick = dev.odindeck.launcher.ui.input.LocalConsoleFocusTick.current
    val visual = remember(game.isInstalled) { resolveTileVisualState(game.isInstalled) }
    val interactionSource = remember { MutableInteractionSource() }
    var isFocused by remember { mutableStateOf(false) }
    val scaleState =
        animateFloatAsState(
            targetValue = if (isFocused) 1.055f else 1.0f,
            animationSpec = OdinDeckMotion.focusScaleSpring,
            label = "tile_scale",
        )
    val elevationState =
        animateDpAsState(
            targetValue = if (isFocused) 16.dp else 3.dp,
            animationSpec = OdinDeckMotion.focusElevationSpring,
            label = "tile_elev",
        )
    val cornerRadius = pack.cardCornerRadiusDp.dp
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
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
                    scaleX = scaleState.value
                    scaleY = scaleState.value
                }.onFocusChanged { focusState ->
                    val focused = focusState.isFocused
                    if (focused != isFocused) {
                        isFocused = focused
                        if (focused) {
                            onFocusTick()
                            onFocused()
                        }
                    }
                }.consoleClickable(
                    cornerRadius = cornerRadius,
                    interactionSource = interactionSource,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    focusRequester = focusRequester,
                ),
    ) {
        SquareTileArtwork(
            game = game,
            visual = visual,
            colorFilter = colorFilter,
            shape = shape,
            cornerRadius = cornerRadius,
            isFocused = isFocused,
            elevationState = elevationState,
        )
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
private fun SquareTileArtwork(
    game: GameItem,
    visual: TileVisualState,
    colorFilter: ColorFilter?,
    shape: RoundedCornerShape,
    cornerRadius: androidx.compose.ui.unit.Dp,
    isFocused: Boolean,
    elevationState: androidx.compose.runtime.State<androidx.compose.ui.unit.Dp>,
) {
    Surface(
        shape = shape,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    shadowElevation = elevationState.value.toPx()
                    this.shape = shape
                    clip = false
                }.consoleFocusRing(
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
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = visual.alpha },
                )
            } else {
                PlaceholderCoverArt(game = game, alpha = visual.alpha)
            }
            TileOverlayBadges(game = game, showCloudBadge = visual.showCloudBadge, isFocused = isFocused)
        }
    }
}

@Composable
private fun PlaceholderCoverArt(
    game: GameItem,
    alpha: Float,
) {
    val hasBottomOverlay = game.playtimeSeconds > 0L || (LocalShowRetroAchievements.current && game.raTotalCount > 0)
    val bottomPadding = resolvePlaceholderCoverBottomPaddingDp(hasBottomOverlay).dp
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
                ).graphicsLayer { this.alpha = alpha }
                .padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = bottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    if (game.sourceType == SourceType.PLAYNITE_PC) {
                        Icons.Rounded.Computer
                    } else {
                        Icons.Rounded.SportsEsports
                    },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@Composable
private fun TileOverlayBadges(
    game: GameItem,
    showCloudBadge: Boolean,
    isFocused: Boolean = false,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val compactBadges = maxWidth < 160.dp && !isFocused
        TileTopStartBadges(game = game, modifier = Modifier.align(Alignment.TopStart))
        TileTopEndBadges(
            game = game,
            showCloudBadge = showCloudBadge,
            modifier = Modifier.align(Alignment.TopEnd),
        )
        TileBottomOverlayRow(
            game = game,
            compactPlaytime = compactBadges,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        )
    }
}

@Composable
private fun TileTopEndBadges(
    game: GameItem,
    showCloudBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showCloudBadge) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = stringResource(R.string.ui_not_installed),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (LocalShowSystemBadgeOnTiles.current && game.platformSlug.isNotBlank()) {
            SystemMiniBadge(
                slug = game.platformSlug,
                isInstalled = game.isInstalled,
                iconPack = dev.odindeck.launcher.ui.input.LocalSystemIconPack.current,
            )
        }
    }
}

@Composable
private fun TileBottomOverlayRow(
    game: GameItem,
    compactPlaytime: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val hasPlaytime = game.playtimeSeconds > 0L
    val hasRa = LocalShowRetroAchievements.current && game.raTotalCount > 0
    if (!hasPlaytime && !hasRa) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasPlaytime) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.74f),
            ) {
                Text(
                    text = formatTilePlaytime(game.playtimeSeconds, compact = compactPlaytime),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        } else {
            Spacer(Modifier.width(0.dp))
        }
        if (hasPlaytime && hasRa) {
            Spacer(Modifier.width(4.dp))
        }
        if (hasRa) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = stringResource(R.string.ui_retroachievements),
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "${game.raEarnedCount}/${game.raTotalCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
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
            contentDescription = stringResource(R.string.ui_favorited),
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
    val cornerRadius = pack.cardCornerRadiusDp.dp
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
                    cornerRadius = cornerRadius,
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
                    val semantics = dev.odindeck.launcher.ui.theme.LocalOdinSemanticColors.current
                    val statusColor = if (platform.isPcHostOnline) semantics.statusOnline else semantics.statusBacklog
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

private const val HINT_BAR_WIDE_BREAKPOINT_DP = 900
private const val HINT_BAR_LARGE_FONT_SCALE = 1.15f
private const val HINT_BAR_MAX_LARGE_FONT = 3
private const val HINT_BAR_MAX_STANDARD = 4
private const val HINT_BAR_MAX_WIDE = 6

internal fun resolveContextualHintBudget(
    screenWidthDp: Int,
    fontScale: Float,
): Int =
    when {
        fontScale >= HINT_BAR_LARGE_FONT_SCALE -> HINT_BAR_MAX_LARGE_FONT
        screenWidthDp >= HINT_BAR_WIDE_BREAKPOINT_DP -> HINT_BAR_MAX_WIDE
        else -> HINT_BAR_MAX_STANDARD
    }

internal fun resolveVisibleContextualHints(
    contextual: List<GamepadHint>,
    maxContextualHints: Int,
): List<GamepadHint> = contextual.take(maxContextualHints.coerceAtLeast(0))

@Composable
fun GamepadHintBar(
    swapNintendoButtons: Boolean,
    layout: GamepadHintBarLayout,
    onHintAction: (GamepadAction) -> Unit = {},
    modifier: Modifier = Modifier,
    hasActiveMedia: Boolean = false,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val fontScale = LocalDensity.current.fontScale
    val visibleRightPinned =
        resolveRightPinnedHints(
            rightPinned = layout.rightPinned,
            screenWidthDp = screenWidthDp,
            fontScale = fontScale,
            hasActiveMedia = hasActiveMedia,
        )
    val maxContextualHints =
        resolveContextualHintBudgetForPinned(
            screenWidthDp = screenWidthDp,
            fontScale = fontScale,
            pinnedCount = layout.leftPinned.size + visibleRightPinned.size,
        )
    val visibleContextual = resolveVisibleContextualHints(layout.contextual, maxContextualHints)
    Surface(
        color = ConsoleGlassTokens.surfaceColor(),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (layout.leftPinned.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        .clipToBounds()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                visibleContextual.forEach { hint ->
                    GamepadHintItem(hint, swapNintendoButtons, onHintAction)
                }
            }
            if (visibleRightPinned.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    visibleRightPinned.forEach { hint ->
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
            modifier =
                Modifier
                    .heightIn(min = 30.dp)
                    .focusProperties { canFocus = false }
                    .padding(horizontal = 4.dp, vertical = 3.dp),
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
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .focusProperties { canFocus = false }
                        .pointerInput(secondaryAction) { detectTapGestures { onHintAction(secondaryAction) } }
                        .padding(horizontal = 3.dp, vertical = 2.dp),
            )
        }
    } else {
        val rowModifier =
            if (primaryAction != null) {
                Modifier
                    .heightIn(min = 30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .focusProperties { canFocus = false }
                    .pointerInput(primaryAction) { detectTapGestures { onHintAction(primaryAction) } }
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            } else {
                Modifier
                    .heightIn(min = 30.dp)
                    .focusProperties { canFocus = false }
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = rowModifier,
        ) {
            GamepadKeycapBadge(label = primaryLabel, onClick = null)
            Spacer(Modifier.width(5.dp))
            Text(
                text = hint.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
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
                .clip(RoundedCornerShape(6.dp))
                .focusProperties { canFocus = false }
                .pointerInput(onClick) { detectTapGestures { onClick() } }
        } else {
            Modifier.focusProperties { canFocus = false }
        }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = ConsoleGlassTokens.primaryAccent().copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.45f)),
        modifier = badgeModifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = ConsoleGlassTokens.primaryAccent(),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
