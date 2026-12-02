package dev.odindeck.launcher.ui.streaming

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.ui.StreamingActions
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack
import kotlinx.coroutines.launch

private const val STREAMING_SCREEN_KEY = "tab:STREAMING"
private const val SERVICE_FOCUS_PREFIX = "svc:"

private fun resolveStreamingInitialFocusKey(
    savedId: String?,
    streamingServices: List<ResolvedStreamingService>,
    games: List<GameItem>,
): String? {
    val serviceKeys = streamingServices.map { "$SERVICE_FOCUS_PREFIX${it.spec.id}" }
    val gameKeys = games.map { it.id }
    return when {
        savedId != null && savedId in serviceKeys -> savedId
        savedId != null && savedId in gameKeys -> savedId
        serviceKeys.isNotEmpty() -> serviceKeys.first()
        gameKeys.isNotEmpty() -> gameKeys.first()
        else -> null
    }
}

private data class PcConnectionBadge(
    val label: String,
    val isPositive: Boolean,
    val isWarning: Boolean = false,
)

private fun resolvePcConnectionBadge(
    isConnected: Boolean,
    pcPlatform: PlatformItem?,
    games: List<GameItem>,
): PcConnectionBadge {
    val isApolloOnly =
        games.isNotEmpty() &&
            games.all { it.pcSourceStore.equals(PlayniteBridgeClient.APOLLO_FALLBACK_STORE, ignoreCase = true) }
    return when {
        !isConnected -> PcConnectionBadge(label = "Not Configured", isPositive = false)
        isApolloOnly -> PcConnectionBadge(label = "Apollo Only", isPositive = false, isWarning = true)
        pcPlatform?.isPcHostOnline == true -> PcConnectionBadge(label = "Host Online", isPositive = true)
        else -> PcConnectionBadge(label = "Offline", isPositive = false)
    }
}

@Composable
fun StreamingScreen(
    isConfigured: Boolean,
    pcPlatform: PlatformItem?,
    games: List<GameItem>,
    filter: FilterState,
    showFilterBar: Boolean,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
    streamingServices: List<ResolvedStreamingService> = emptyList(),
    tailscaleConnected: Boolean = false,
    onOpenQuickActions: ((GameItem) -> Unit)? = null,
    activeFilterEditingFieldKey: String? = null,
    onFilterEditingFieldChange: ((String?) -> Unit)? = null,
) {
    val isConnected = isConfigured || pcPlatform != null || games.isNotEmpty()
    val badge = resolvePcConnectionBadge(isConnected, pcPlatform, games)
    val routeBadge = if (tailscaleConnected) "Tailscale Active" else "LAN"
    val subtitle =
        if (isConnected) {
            "${badge.label} • $routeBadge • ${games.count { it.isInstalled }} installed • ${games.size} shown"
        } else {
            "$routeBadge • Cloud & Remote Play Services • Configure PC Streaming in Settings"
        }

    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(STREAMING_SCREEN_KEY) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(gridState) {
        onDispose {
            focusMemory.recordScroll(
                STREAMING_SCREEN_KEY,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }

    val initialFocusKey =
        remember(streamingServices, games) {
            resolveStreamingInitialFocusKey(focusMemory.lastFocusedId(STREAMING_SCREEN_KEY), streamingServices, games)
        }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = "${initialFocusKey.orEmpty()}:${streamingServices.size}:${games.size}",
        enabled = initialFocusKey != null,
    )

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        StreamingTabHeader(
            isConnected = isConnected,
            subtitle = subtitle,
            showFilterBar = showFilterBar,
            filter = filter,
            actions = actions,
            activeFilterEditingFieldKey = activeFilterEditingFieldKey,
            onFilterEditingFieldChange = onFilterEditingFieldChange,
        )

        Spacer(Modifier.height(8.dp))
        UnifiedStreamingGrid(
            gridState = gridState,
            isConnected = isConnected,
            badge = badge,
            routeBadge = routeBadge,
            streamingServices = streamingServices,
            games = games,
            initialFocusKey = initialFocusKey,
            initialFocusRequester = initialFocus,
            actions = actions,
            onOpenQuickActions = onOpenQuickActions,
            modifier = Modifier.weight(1f).fillMaxSize(),
        )
    }
}

@Composable
private fun StreamingTabHeader(
    isConnected: Boolean,
    subtitle: String,
    showFilterBar: Boolean,
    filter: FilterState,
    actions: StreamingActions,
    activeFilterEditingFieldKey: String?,
    onFilterEditingFieldChange: ((String?) -> Unit)?,
) {
    ConsoleTabHeader(
        title = "Streaming",
        subtitle = subtitle,
        trailingContent = {
            if (isConnected) {
                FilledTonalButton(
                    onClick = actions.onWakePc,
                    modifier = Modifier.focusProperties { canFocus = false },
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Wake PC")
                }
                ConsoleHeaderIconButton(Icons.Rounded.FilterList, "Filter & Sort", actions.onToggleFilterBar)
                ConsoleHeaderIconButton(Icons.Rounded.Sync, "Sync PC Library", actions.onSyncNow)
            }
            ConsoleHeaderIconButton(Icons.Rounded.Settings, "Streaming Settings", actions.onOpenStreamingSettings)
        },
    )

    if (isConnected) {
        AnimatedVisibility(visible = showFilterBar) {
            Column {
                Spacer(Modifier.height(10.dp))
                UnifiedFilterBar(
                    filter = filter,
                    onFilterChange = actions.onFilterChange,
                    activeEditingFieldKey = activeFilterEditingFieldKey,
                    onRequestEditField = onFilterEditingFieldChange,
                )
            }
        }
    }
}

@Composable
private fun UnifiedStreamingGrid(
    gridState: LazyGridState,
    isConnected: Boolean,
    badge: PcConnectionBadge,
    routeBadge: String,
    streamingServices: List<ResolvedStreamingService>,
    games: List<GameItem>,
    initialFocusKey: String?,
    initialFocusRequester: FocusRequester,
    actions: StreamingActions,
    onOpenQuickActions: ((GameItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val pack = LocalThemePack.current
    val focusMemory = LocalFocusMemoryStore.current
    val scope = rememberCoroutineScope()

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(pack.gridColumns),
        contentPadding = ConsoleScreenChrome.GridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = modifier,
    ) {
        if (streamingServices.isNotEmpty()) {
            item(key = "streaming_services", span = { GridItemSpan(maxLineSpan) }) {
                StreamingServicesShelf(
                    services = streamingServices,
                    initialFocusKey = initialFocusKey,
                    initialFocusRequester = initialFocusRequester,
                    onFocused = { svc ->
                        focusMemory.recordFocus(STREAMING_SCREEN_KEY, "$SERVICE_FOCUS_PREFIX${svc.spec.id}")
                        scope.launch { gridState.animateScrollToItem(0, 0) }
                    },
                    onLaunchService = actions.onLaunchStreamingService,
                )
            }
        }

        item(key = "pc_streaming_header", span = { GridItemSpan(maxLineSpan) }) {
            PcStreamingSectionHeader(
                badge = badge,
                routeBadge = routeBadge,
                gameCount = games.size,
                installedCount = games.count { it.isInstalled },
            )
        }

        if (games.isNotEmpty()) {
            itemsIndexed(games, key = { _, g -> g.id }) { _, game ->
                SquareGameTile(
                    game = game,
                    onClick = { actions.onOpenGame(game) },
                    onFocused = {
                        focusMemory.recordFocus(STREAMING_SCREEN_KEY, game.id)
                        actions.onFocusGame(game)
                    },
                    onLongClick = onOpenQuickActions?.let { cb -> { cb(game) } },
                    focusRequester = if (initialFocusKey == game.id) initialFocusRequester else null,
                    modifier = Modifier.animateItem(),
                )
            }
        } else {
            item(key = "pc_empty_state", span = { GridItemSpan(maxLineSpan) }) {
                PcStreamingEmptyCard(
                    isConnected = isConnected,
                    streamingServicesEmpty = streamingServices.isEmpty(),
                    actions = actions,
                )
            }
        }
    }
}

@Composable
private fun PcStreamingSectionHeader(
    badge: PcConnectionBadge,
    routeBadge: String,
    gameCount: Int,
    installedCount: Int,
) {
    val badgeColor =
        when {
            badge.isPositive -> Color(0xFF34D399)
            badge.isWarning -> Color(0xFFFBBF24)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "PC Streaming (Apollo + Playnite)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeColor.copy(alpha = 0.18f),
            ) {
                Text(
                    text = badge.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Text(
            text = "$routeBadge • $installedCount installed • $gameCount total",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PcStreamingEmptyCard(
    isConnected: Boolean,
    streamingServicesEmpty: Boolean,
    actions: StreamingActions,
) {
    if (!isConnected) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Computer,
            title = "Connect PC Streaming",
            message =
                "Stream your PC library over LAN or Tailscale with Apollo, Artemis, and Playnite Bridge. " +
                    "Use Discover PC or 6-Digit Pairing in Settings to set up automatically.",
            primaryActionLabel = "Open Streaming Settings",
            onPrimaryAction = actions.onOpenStreamingSettings,
            autoFocusPrimary = streamingServicesEmpty,
            scrollable = false,
            fillViewport = false,
            modifier = Modifier.heightIn(min = 200.dp),
        )
    } else {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Computer,
            title = "No PC Streaming Games",
            message = "Your PC streaming host is configured, but no games have been synced yet.",
            primaryActionLabel = "Sync PC Library",
            onPrimaryAction = actions.onSyncNow,
            secondaryActionLabel = "Streaming Settings",
            onSecondaryAction = actions.onOpenStreamingSettings,
            autoFocusPrimary = streamingServicesEmpty,
            scrollable = false,
            fillViewport = false,
            modifier = Modifier.heightIn(min = 200.dp),
        )
    }
}

@Composable
private fun StreamingServicesShelf(
    services: List<ResolvedStreamingService>,
    initialFocusKey: String?,
    initialFocusRequester: FocusRequester,
    onFocused: (ResolvedStreamingService) -> Unit,
    onLaunchService: (ResolvedStreamingService) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Streaming Services",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(services, key = { it.spec.id }) { service ->
                val focusKey = "$SERVICE_FOCUS_PREFIX${service.spec.id}"
                StreamingServiceTile(
                    service = service,
                    onClick = { onLaunchService(service) },
                    onFocused = { onFocused(service) },
                    focusRequester = if (initialFocusKey == focusKey) initialFocusRequester else null,
                )
            }
        }
    }
}

@Composable
private fun StreamingServiceTile(
    service: ResolvedStreamingService,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val pack = LocalThemePack.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.055f else 1f,
        animationSpec = OdinDeckMotion.focusScaleSpring,
        label = "streaming_service_scale",
    )
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }

    val accent = Color(service.spec.accentColorArgb)
    val badgeColor =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> Color(0xFF34D399)
            StreamingLaunchMode.WEB_FALLBACK -> MaterialTheme.colorScheme.secondary
            StreamingLaunchMode.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val cornerRadius = ConsoleScreenChrome.TileCornerRadius

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .width(108.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onClick,
                    focusRequester = focusRequester,
                ),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            shadowElevation = if (focused) 16.dp else 4.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .consoleFocusRing(
                        isFocused = focused,
                        cornerRadius = cornerRadius,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = MaterialTheme.colorScheme.secondary,
                    ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                StreamingServiceTileIcon(
                    service = service,
                    accent = accent,
                    modifier = Modifier.align(Alignment.Center),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.22f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Text(
                        text = service.statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = service.spec.displayName,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun StreamingServiceTileIcon(
    service: ResolvedStreamingService,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val iconShape = RoundedCornerShape(14.dp)
    val bitmap =
        remember(service.installedPackage, service.icon) {
            service.icon?.let { runCatching { it.toBitmap(width = 144, height = 144).asImageBitmap() }.getOrNull() }
        }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = service.spec.displayName,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(56.dp).clip(iconShape),
        )
    } else {
        Box(
            modifier = modifier.size(56.dp).clip(iconShape).background(accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fallbackServiceVector(service.spec.id),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

private fun fallbackServiceVector(serviceId: String): ImageVector =
    when (serviceId) {
        StreamingServicesRegistry.SERVICE_PXPLAY -> Icons.Rounded.SportsEsports
        StreamingServicesRegistry.SERVICE_XBXPLAY -> Icons.Rounded.Gamepad
        StreamingServicesRegistry.SERVICE_XBOX_CLOUD -> Icons.Rounded.Cloud
        else -> Icons.Rounded.Computer
    }
