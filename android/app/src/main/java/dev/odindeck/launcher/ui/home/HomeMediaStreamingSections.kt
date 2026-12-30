package dev.odindeck.launcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.pc.ResolvedStreamingService
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.apps.AppIconBadge
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.OdinWindowWidthClass
import dev.odindeck.launcher.ui.components.rememberOdinWindowWidthClass
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.MediaPosterCard
import dev.odindeck.launcher.ui.jellyfin.buildMediaCardSubtitle
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.streaming.StreamingServiceIconBadge
import kotlinx.coroutines.launch

internal fun hasEnabledGamingSources(
    enabledPluginIds: Set<String>,
    baseRomTreeUri: String?,
    totalGamesCount: Int,
): Boolean {
    val rommEnabled = dev.odindeck.launcher.core.plugin.PluginId.ROMM in enabledPluginIds
    val pcStreamingEnabled =
        dev.odindeck.launcher.core.plugin.PluginRegistry
            .isPcStreamingActive(enabledPluginIds)
    val hasRomFolder = !baseRomTreeUri.isNullOrBlank()
    return rommEnabled || pcStreamingEnabled || hasRomFolder || totalGamesCount > 0
}

internal fun shouldShowHomeFavoritesSection(
    favoriteGamesCount: Int,
    favoritePlatformsCount: Int,
    pinnedAppsCount: Int,
): Boolean = favoriteGamesCount > 0 || favoritePlatformsCount > 0 || pinnedAppsCount > 0

internal fun shouldShowHomeCollectionsSection(
    hasGamingSourcesEnabled: Boolean,
    totalGamesCount: Int,
): Boolean = hasGamingSourcesEnabled && totalGamesCount > 0

@Composable
internal fun HomeGenericEmptyStateCard(onOpenSettings: () -> Unit) {
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.Home,
        title = stringResource(R.string.ui_your_home_is_empty),
        message = stringResource(R.string.ui_connect_a_service_or_pin_your_favorite_apps),
        primaryActionLabel = stringResource(R.string.ui_open_settings),
        onPrimaryAction = onOpenSettings,
        scrollable = false,
        fillViewport = false,
    )
}

internal fun shouldUseMediaStreamingHome(
    hasGames: Boolean,
    continueWatchingCount: Int,
    streamingServiceCount: Int,
): Boolean = !hasGames && (continueWatchingCount > 0 || streamingServiceCount > 0)

internal fun shouldShowHomeStreamingSection(installedStreamingServiceCount: Int): Boolean = installedStreamingServiceCount > 0

internal fun resolveHomeStreamingColumns(
    serviceCount: Int,
    isWideTablet: Boolean,
): Int {
    if (serviceCount <= 0) return 1
    return if (isWideTablet) serviceCount.coerceAtMost(5) else serviceCount.coerceAtMost(3)
}

@Composable
internal fun HomeMediaStreamingList(
    listState: LazyListState,
    continueWatchingMedia: List<JellyfinMediaItem>,
    streamingServices: List<ResolvedStreamingService>,
    pinnedApps: List<InstalledAppItem>,
    lastArtemisHostLabel: String?,
    initialFocus: FocusRequester,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val widthClass = rememberOdinWindowWidthClass()
    val isWideTablet = widthClass == OdinWindowWidthClass.EXPANDED || widthClass == OdinWindowWidthClass.LARGE
    val coroutineScope = rememberCoroutineScope()
    val featuredMedia = continueWatchingMedia.firstOrNull()
    val remainingMedia = if (continueWatchingMedia.size > 1) continueWatchingMedia.drop(1) else emptyList()
    val installedServices =
        remember(streamingServices) {
            StreamingServicesRegistry.filterInstalledRemotePlayServices(streamingServices)
        }
    val dockClearanceDp = LocalBottomDockClearanceDp.current

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = ConsoleScreenChrome.ScreenTopPadding,
                bottom = ConsoleScreenChrome.ScreenBottomClearance + dockClearanceDp.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!lastArtemisHostLabel.isNullOrBlank() || featuredMedia != null) {
            item(key = "quick_resume_strip", contentType = "quick_resume_strip") {
                QuickResumeStrip(lastArtemisHostLabel, featuredMedia, actions.onWakePc, actions.onOpenMediaItem)
            }
        }
        if (featuredMedia != null) {
            item(key = "featured_media_hero", contentType = "featured_media_hero") {
                Box(
                    modifier =
                        Modifier.scrollToTopOnFocus(
                            isScrolledPastTop = {
                                shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                            },
                            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0, 0) } },
                        ),
                ) {
                    MediaSpotlightHeroBanner(
                        item = featuredMedia,
                        isWideTablet = isWideTablet,
                        primaryFocusRequester = initialFocus,
                        onResume = { actions.onOpenMediaItem(featuredMedia) },
                        onDetails = { actions.onOpenMediaDetails(featuredMedia) },
                        onFocused = { actions.onFocusMediaItem(featuredMedia) },
                    )
                }
            }
        }
        if (shouldShowHomeStreamingSection(installedServices.size)) {
            item(key = "home_streaming_quick_launch", contentType = "home_streaming_quick_launch") {
                HomeStreamingQuickLaunchSection(
                    streamingServices = installedServices,
                    isWideTablet = isWideTablet,
                    firstItemFocusRequester = if (featuredMedia == null) initialFocus else null,
                    onLaunchService = actions.onLaunchStreamingService,
                )
            }
        }
        if (remainingMedia.isNotEmpty()) {
            item(key = "home_more_continue_watching", contentType = "home_more_continue_watching") {
                HomeMoreContinueWatchingRow(
                    items = remainingMedia,
                    isWideTablet = isWideTablet,
                    onOpenMediaItem = actions.onOpenMediaItem,
                    onOpenMediaDetails = actions.onOpenMediaDetails,
                    onFocusMediaItem = actions.onFocusMediaItem,
                )
            }
        }
        if (pinnedApps.isNotEmpty()) {
            item(key = "home_pinned_apps_media", contentType = "home_pinned_apps_media") {
                HomeMediaPinnedAppsRow(pinnedApps = pinnedApps, onLaunchApp = actions.onLaunchApp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaSpotlightHeroBanner(
    item: JellyfinMediaItem,
    isWideTablet: Boolean,
    primaryFocusRequester: FocusRequester?,
    onResume: () -> Unit,
    onDetails: () -> Unit,
    onFocused: () -> Unit,
) {
    val minHeight = if (isWideTablet) 220.dp else 178.dp
    val subtitle = remember(item) { buildMediaCardSubtitle(item) }
    val progress = (item.playedPercentage / 100f).coerceIn(0f, 1f)
    val artUrl = item.backdropImageUrl ?: item.primaryImageUrl

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = minHeight)) {
            if (!artUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.28f),
                                ),
                            ),
                        ),
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                MediaSpotlightHeroMetadata(item = item, subtitle = subtitle, progress = progress)
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ConsoleButton(onClick = onResume, focusRequester = primaryFocusRequester, onFocused = onFocused) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (progress > 0f) R.string.ui_resume else R.string.ui_play), maxLines = 1)
                    }
                    ConsoleTonalButton(onClick = onDetails, onFocused = onFocused) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_details), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaSpotlightHeroMetadata(
    item: JellyfinMediaItem,
    subtitle: String,
    progress: Float,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    text = stringResource(R.string.ui_continue_watching),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(0.72f),
            )
        }
        if (progress > 0f && !item.isPlayed) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.width(180.dp).height(5.dp))
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HomeStreamingQuickLaunchSection(
    streamingServices: List<ResolvedStreamingService>,
    isWideTablet: Boolean,
    firstItemFocusRequester: FocusRequester?,
    onLaunchService: (ResolvedStreamingService) -> Unit,
) {
    if (streamingServices.isEmpty()) return
    val columns = resolveHomeStreamingColumns(streamingServices.size, isWideTablet)
    val rows = remember(streamingServices, columns) { streamingServices.chunked(columns) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ui_remote_play),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEachIndexed { rowIndex, rowServices ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowServices.forEachIndexed { colIndex, service ->
                        val isFirst = rowIndex == 0 && colIndex == 0
                        HomeStreamingServiceCard(
                            service = service,
                            onClick = { onLaunchService(service) },
                            focusRequester = if (isFirst) firstItemFocusRequester else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowServices.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeStreamingServiceCard(
    service: ResolvedStreamingService,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier =
            modifier
                .consoleClickable(
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    interactionSource = interactionSource,
                    onClick = onClick,
                    focusRequester = focusRequester,
                ).consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StreamingServiceIconBadge(serviceId = service.spec.id, size = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service.spec.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = service.statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeMoreContinueWatchingRow(
    items: List<JellyfinMediaItem>,
    isWideTablet: Boolean,
    onOpenMediaItem: (JellyfinMediaItem) -> Unit,
    onOpenMediaDetails: (JellyfinMediaItem) -> Unit,
    onFocusMediaItem: (JellyfinMediaItem?) -> Unit,
) {
    val tileWidthDp = if (isWideTablet) 156 else 132
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ui_more_continue_watching),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isWideTablet) 14.dp else 12.dp),
        ) {
            items(items, key = { "media_more:${it.id}" }, contentType = { "media_poster" }) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onOpenMediaItem(item) },
                    onLongClick = { onOpenMediaDetails(item) },
                    onFocused = { onFocusMediaItem(item) },
                    modifier = Modifier.width(tileWidthDp.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeMediaPinnedAppsRow(
    pinnedApps: List<InstalledAppItem>,
    onLaunchApp: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.ui_pinned_apps),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(pinnedApps, key = { "media_app:${it.packageName}" }) { app ->
                val interactionSource = remember { MutableInteractionSource() }
                val focused by interactionSource.collectIsFocusedAsState()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier =
                        Modifier
                            .width(84.dp)
                            .consoleClickable(
                                cornerRadius = 14.dp,
                                interactionSource = interactionSource,
                                onClick = { onLaunchApp(app.packageName) },
                            ).consoleFocusRing(
                                isFocused = focused,
                                cornerRadius = 14.dp,
                                primaryColor = MaterialTheme.colorScheme.primary,
                                secondaryColor = MaterialTheme.colorScheme.secondary,
                            ).padding(6.dp),
                ) {
                    AppIconBadge(icon = app.icon, label = app.label, size = 48.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
