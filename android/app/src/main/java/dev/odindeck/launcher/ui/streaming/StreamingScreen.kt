package dev.odindeck.launcher.ui.streaming

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.StreamingActions
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberGridContentPaddingWithDock
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack
import kotlinx.coroutines.launch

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamingScreen(
    isPcConfigured: Boolean,
    streamingServices: List<ResolvedStreamingService>,
    tailscaleConnected: Boolean,
    actions: StreamingActions,
    modifier: Modifier = Modifier,
    gridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
    isRefreshing: Boolean = false,
) {
    val installedServices =
        remember(streamingServices) {
            dev.odindeck.launcher.data.pc.StreamingServicesRegistry
                .filterInstalledRemotePlayServices(streamingServices)
        }
    val routeBadge = if (tailscaleConnected) "Tailscale Active" else "LAN"
    val appCountLabel = if (installedServices.size == 1) "1 remote play app" else "${installedServices.size} remote play apps"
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

    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val initialFocusKey =
        remember(installedServices, isPcConfigured, stageRestoreEpoch) {
            resolveStreamingInitialFocusKey(
                savedId = focusMemory.lastFocusedId(STREAMING_SCREEN_KEY),
                streamingServices = installedServices,
                isPcConfigured = isPcConfigured,
            )
        }
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = STREAMING_SCREEN_KEY to installedServices.isNotEmpty(),
        enabled = installedServices.isNotEmpty() && initialFocusKey != null,
    )

    val headerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(top = ConsoleScreenChrome.ScreenTopPadding)) {
            ConsoleTabHeader(
                title = stringResource(R.string.settings_category_streaming_services),
                subtitle = subtitle,
            )
            Spacer(Modifier.height(10.dp))
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = actions.onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        if (installedServices.isEmpty()) {
            StreamingEmptyStateBody(
                isPcConfigured = isPcConfigured,
                actions = actions,
                headerContent = headerContent,
            )
        } else {
            StreamingHubGrid(
                gridState = gridState,
                gridColumns = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()),
                streamingServices = installedServices,
                isPcConfigured = isPcConfigured,
                initialFocusKey = initialFocusKey,
                initialFocusRequester = initialFocus,
                actions = actions,
                headerContent = headerContent,
                modifier = Modifier.fillMaxSize().padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
            )
        }
    }
}

@Composable
private fun StreamingEmptyStateBody(
    isPcConfigured: Boolean,
    actions: StreamingActions,
    headerContent: @Composable () -> Unit,
) {
    val dockClearanceDp = LocalBottomDockClearanceDp.current
    Column(
        modifier =
            Modifier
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
            icon = Icons.Rounded.Cloud,
            title = stringResource(R.string.ui_no_remote_play_apps_installed),
            message =
                stringResource(R.string.ui_install_artemis_pxplay_xbxplay_xbox_cloud_or_steam),
            primaryActionLabel = stringResource(R.string.ui_remote_play_settings),
            onPrimaryAction = actions.onOpenStreamingSettings,
            secondaryActionLabel =
                if (isPcConfigured) {
                    stringResource(
                        R.string.ui_wake_pc,
                    )
                } else {
                    stringResource(R.string.ui_pc_streaming_settings)
                },
            onSecondaryAction = if (isPcConfigured) actions.onWakePc else actions.onOpenPcSettings,
            autoFocusPrimary = true,
        )
    }
}

@Composable
private fun StreamingHubGrid(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    gridColumns: Int,
    streamingServices: List<ResolvedStreamingService>,
    isPcConfigured: Boolean,
    initialFocusKey: String?,
    initialFocusRequester: FocusRequester,
    actions: StreamingActions,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val coroutineScope = rememberCoroutineScope()
    val topRowScrollMod =
        Modifier.scrollToTopOnFocus(
            isScrolledPastTop = { shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) },
            onScrollToTop = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
        )
    val adaptiveMinCellDp = if (gridColumns >= 5) 148.dp else 172.dp
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = adaptiveMinCellDp),
        contentPadding = rememberGridContentPaddingWithDock(),
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = modifier,
    ) {
        item(key = "streaming_header", span = { GridItemSpan(maxLineSpan) }) {
            headerContent()
        }
        itemsIndexed(streamingServices, key = { _, svc -> svc.spec.id }) { index, service ->
            val focusKey = "$SERVICE_FOCUS_PREFIX${service.spec.id}"
            StreamingServiceTile(
                service = service,
                onClick = { actions.onLaunchStreamingService(service) },
                onFocused = { focusMemory.recordFocus(STREAMING_SCREEN_KEY, focusKey) },
                focusRequester = if (initialFocusKey == focusKey) initialFocusRequester else null,
                modifier = Modifier.animateItem().let { if (index < gridColumns) it.then(topRowScrollMod) else it },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamingHubActionsRow(
    isPcConfigured: Boolean,
    wakeFocusRequester: FocusRequester?,
    onWakePc: () -> Unit,
    onOpenStreamingSettings: () -> Unit,
    onOpenPcSettings: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isPcConfigured) {
            ConsoleTonalButton(
                onClick = onWakePc,
                focusRequester = wakeFocusRequester,
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.ui_wake_pc))
            }
        }
        ConsoleOutlinedButton(onClick = onOpenStreamingSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.ui_manage_remote_play_apps))
        }
        ConsoleOutlinedButton(onClick = onOpenPcSettings) {
            Icon(Icons.Rounded.Computer, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.ui_pc_streaming_settings))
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

    val cornerRadius = pack.cardCornerRadiusDp.dp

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
                StreamingServiceIconBadge(
                    serviceId = service.spec.id,
                    size = 64.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
                StreamingServiceStatusBadge(
                    service = service,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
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
