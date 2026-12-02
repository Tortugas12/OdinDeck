package dev.odindeck.launcher.ui.streaming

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.ui.StreamingActions
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack

private const val STREAMING_SCREEN_KEY = "tab:STREAMING"
private const val SERVICE_FOCUS_PREFIX = "svc:"
private const val WAKE_PC_FOCUS_KEY = "action:wake_pc"

private fun resolveStreamingInitialFocusKey(
    savedId: String?,
    streamingServices: List<ResolvedStreamingService>,
    isPcConfigured: Boolean,
): String? {
    val serviceKeys = streamingServices.map { "$SERVICE_FOCUS_PREFIX${it.spec.id}" }
    return when {
        savedId != null && savedId in serviceKeys -> savedId
        savedId == WAKE_PC_FOCUS_KEY && isPcConfigured -> WAKE_PC_FOCUS_KEY
        serviceKeys.isNotEmpty() -> serviceKeys.first()
        isPcConfigured -> WAKE_PC_FOCUS_KEY
        else -> null
    }
}

@Composable
fun StreamingScreen(
    isPcConfigured: Boolean,
    streamingServices: List<ResolvedStreamingService>,
    tailscaleConnected: Boolean,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
) {
    val routeBadge = if (tailscaleConnected) "Tailscale Active" else "LAN"
    val appCountLabel = if (streamingServices.size == 1) "1 streaming app" else "${streamingServices.size} streaming apps"
    val subtitle = "$routeBadge • $appCountLabel"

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
        remember(streamingServices, isPcConfigured) {
            resolveStreamingInitialFocusKey(
                savedId = focusMemory.lastFocusedId(STREAMING_SCREEN_KEY),
                streamingServices = streamingServices,
                isPcConfigured = isPcConfigured,
            )
        }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = "${initialFocusKey.orEmpty()}:${streamingServices.size}:$isPcConfigured",
        enabled = initialFocusKey != null,
    )

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = "Streaming",
            subtitle = subtitle,
            trailingContent = {
                ConsoleHeaderIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Streaming Services Settings",
                    onClick = actions.onOpenStreamingSettings,
                )
            },
        )
        Spacer(Modifier.height(12.dp))

        if (streamingServices.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Cloud,
                title = "No Streaming Apps Enabled",
                message =
                    "Install or enable Artemis, PXPlay, XBXPlay, Xbox Cloud, or Steam Link in Streaming Services Settings. " +
                        "Synced PC games live under Systems → Streaming.",
                primaryActionLabel = "Streaming Services Settings",
                onPrimaryAction = actions.onOpenStreamingSettings,
                secondaryActionLabel = if (isPcConfigured) "Wake PC" else "PC Streaming Settings",
                onSecondaryAction = if (isPcConfigured) actions.onWakePc else actions.onOpenPcSettings,
                autoFocusPrimary = true,
            )
        } else {
            StreamingHubGrid(
                gridState = gridState,
                streamingServices = streamingServices,
                isPcConfigured = isPcConfigured,
                initialFocusKey = initialFocusKey,
                initialFocusRequester = initialFocus,
                actions = actions,
                modifier = Modifier.weight(1f).fillMaxSize(),
            )
        }
    }
}

@Composable
private fun StreamingHubGrid(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    streamingServices: List<ResolvedStreamingService>,
    isPcConfigured: Boolean,
    initialFocusKey: String?,
    initialFocusRequester: FocusRequester,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
) {
    val focusMemory = LocalFocusMemoryStore.current
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = ConsoleScreenChrome.GridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier,
    ) {
        items(streamingServices, key = { it.spec.id }) { service ->
            val focusKey = "$SERVICE_FOCUS_PREFIX${service.spec.id}"
            StreamingServiceTile(
                service = service,
                onClick = { actions.onLaunchStreamingService(service) },
                onFocused = { focusMemory.recordFocus(STREAMING_SCREEN_KEY, focusKey) },
                focusRequester = if (initialFocusKey == focusKey) initialFocusRequester else null,
                modifier = Modifier.animateItem(),
            )
        }

        item(key = "streaming_hub_actions", span = { GridItemSpan(maxLineSpan) }) {
            StreamingHubActionsRow(
                isPcConfigured = isPcConfigured,
                wakeFocusRequester = if (initialFocusKey == WAKE_PC_FOCUS_KEY) initialFocusRequester else null,
                onWakePc = {
                    focusMemory.recordFocus(STREAMING_SCREEN_KEY, WAKE_PC_FOCUS_KEY)
                    actions.onWakePc()
                },
                onOpenStreamingSettings = actions.onOpenStreamingSettings,
                onOpenPcSettings = actions.onOpenPcSettings,
            )
        }
    }
}

@Composable
private fun StreamingHubActionsRow(
    isPcConfigured: Boolean,
    wakeFocusRequester: FocusRequester?,
    onWakePc: () -> Unit,
    onOpenStreamingSettings: () -> Unit,
    onOpenPcSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isPcConfigured) {
            ConsoleTonalButton(
                onClick = onWakePc,
                focusRequester = wakeFocusRequester,
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Wake PC")
            }
        }
        ConsoleOutlinedButton(onClick = onOpenStreamingSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Manage Streaming Apps")
        }
        ConsoleOutlinedButton(onClick = onOpenPcSettings) {
            Icon(Icons.Rounded.Computer, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("PC Streaming Settings")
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
    val cornerRadius = ConsoleScreenChrome.TileCornerRadius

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
                StreamingServiceStatusBadge(
                    service = service,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = service.spec.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = service.spec.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StreamingServiceStatusBadge(
    service: ResolvedStreamingService,
    modifier: Modifier = Modifier,
) {
    val badgeColor =
        when (service.launchMode) {
            StreamingLaunchMode.INSTALLED_APP -> Color(0xFF34D399)
            StreamingLaunchMode.WEB_FALLBACK -> MaterialTheme.colorScheme.secondary
            StreamingLaunchMode.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = badgeColor.copy(alpha = 0.22f),
        modifier = modifier,
    ) {
        Text(
            text = service.statusLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = badgeColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun StreamingServiceTileIcon(
    service: ResolvedStreamingService,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val iconShape = RoundedCornerShape(16.dp)
    val bitmap =
        remember(service.installedPackage, service.icon) {
            service.icon?.let { runCatching { it.toBitmap(width = 168, height = 168).asImageBitmap() }.getOrNull() }
        }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = service.spec.displayName,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(72.dp).clip(iconShape),
        )
    } else {
        Box(
            modifier = modifier.size(72.dp).clip(iconShape).background(accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fallbackServiceVector(service.spec.id),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

private fun fallbackServiceVector(serviceId: String): ImageVector =
    when (serviceId) {
        StreamingServicesRegistry.SERVICE_ARTEMIS -> Icons.Rounded.DesktopWindows
        StreamingServicesRegistry.SERVICE_PXPLAY -> Icons.Rounded.SportsEsports
        StreamingServicesRegistry.SERVICE_XBXPLAY -> Icons.Rounded.Gamepad
        StreamingServicesRegistry.SERVICE_XBOX_CLOUD -> Icons.Rounded.Cloud
        else -> Icons.Rounded.Computer
    }
