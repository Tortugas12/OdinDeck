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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.HomeActions
import dev.odindeck.launcher.ui.HomeLibraryStats
import dev.odindeck.launcher.ui.apps.AppIconBadge
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.LocalCouchModeActive
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.scrollToTopOnFocus
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.MediaPosterCard
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal const val COUCH_MODE_CAROUSEL_SCALE = 1.45f

internal fun resolveHomeCarouselTileWidthDp(
    baseWidthDp: Int,
    couchModeActive: Boolean,
): Int = if (couchModeActive) (baseWidthDp * COUCH_MODE_CAROUSEL_SCALE).roundToInt() else baseWidthDp

private val HomeCarouselRowPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)

private const val HOME_SCREEN_KEY = "tab:HOME"
private const val FOCUS_SPOTLIGHT_PRIMARY = "spotlight_primary"
private const val FOCUS_SPOTLIGHT_DETAILS = "spotlight_details"
internal const val FOCUS_SYNC_LIBRARIES = "sync_libraries"
internal const val FOCUS_OVERVIEW_STATS = "overview_stats"

@Composable
private fun rememberRestoredHomeListState(focusMemory: FocusMemoryStore): LazyListState {
    val saved = remember { focusMemory.get(HOME_SCREEN_KEY) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(
                HOME_SCREEN_KEY,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    return listState
}

@Composable
fun HomeScreen(
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
    installedApps: List<InstalledAppItem>,
    homeStats: HomeLibraryStats,
    isSyncing: Boolean,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    hasLoadedInitialLibrary: Boolean = true,
    collections: List<GameCollection> = emptyList(),
    favoritePlatforms: List<PlatformItem> = emptyList(),
    continueWatchingMedia: List<JellyfinMediaItem> = emptyList(),
    lastArtemisHostLabel: String? = null,
    streamingServices: List<dev.odindeck.launcher.data.pc.ResolvedStreamingService> = emptyList(),
    hasGamingSourcesEnabled: Boolean = true,
) {
    val hasAnyHomeContent = recentGames.isNotEmpty() || favoriteGames.isNotEmpty() || continueWatchingMedia.isNotEmpty()
    if (!hasLoadedInitialLibrary && !hasAnyHomeContent) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    val visibleApps = remember(installedApps) { InstalledAppsRepository.filterApps(installedApps, null) }
    val pinnedApps = remember(visibleApps) { visibleApps.filter { it.isPinned } }
    val combinedStats = remember(homeStats, pinnedApps.size) { homeStats.copy(pinnedAppsCount = pinnedApps.size) }

    val focusMemory = LocalFocusMemoryStore.current
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    var spotlightGameId by remember { mutableStateOf<String?>(null) }
    val activeSpotlight =
        remember(spotlightGameId, recentGames, favoriteGames) {
            resolveSpotlightGame(spotlightGameId, recentGames, favoriteGames)
        }
    LaunchedEffect(activeSpotlight?.id) {
        val spotlight = activeSpotlight ?: return@LaunchedEffect
        actions.onFocusGame(spotlight)
    }
    val savedFocusId = remember(stageRestoreEpoch) { focusMemory.lastFocusedId(HOME_SCREEN_KEY) }
    val hasSpotlight = activeSpotlight != null
    val restoredTargetId =
        remember(savedFocusId, hasSpotlight, hasGamingSourcesEnabled, favoriteGames, favoritePlatforms, pinnedApps, recentGames) {
            resolveHomeFocusTarget(
                savedFocusId,
                hasSpotlight,
                favoriteGames,
                favoritePlatforms,
                pinnedApps,
                recentGames,
                hasGamingSourcesEnabled,
            )
        }
    val installedRemotePlayServices =
        remember(streamingServices) {
            dev.odindeck.launcher.data.pc.StreamingServicesRegistry
                .filterInstalledRemotePlayServices(streamingServices)
        }
    val hasGames = recentGames.isNotEmpty() || favoriteGames.isNotEmpty()
    val useMediaStreamingHome =
        shouldUseMediaStreamingHome(hasGames, continueWatchingMedia.size, installedRemotePlayServices.size)
    val initialFocus = remember { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = Triple(HOME_SCREEN_KEY, hasSpotlight, hasLoadedInitialLibrary),
        enabled = useMediaStreamingHome || restoredTargetId != null,
    )

    if (useMediaStreamingHome) {
        val listState = rememberRestoredHomeListState(focusMemory)
        HomeMediaStreamingList(
            listState = listState,
            continueWatchingMedia = continueWatchingMedia,
            streamingServices = installedRemotePlayServices,
            pinnedApps = pinnedApps,
            lastArtemisHostLabel = lastArtemisHostLabel,
            initialFocus = initialFocus,
            actions = actions,
            modifier = modifier,
        )
        return
    }
    HomeScreenList(
        activeSpotlight = activeSpotlight,
        combinedStats = combinedStats,
        isSyncing = isSyncing,
        recentGames = recentGames,
        favoriteGames = favoriteGames,
        pinnedApps = pinnedApps,
        restoredTargetId = restoredTargetId,
        initialFocus = initialFocus,
        actions = actions,
        onFocusGame = { focusKey, game ->
            focusMemory.recordFocus(HOME_SCREEN_KEY, focusKey)
            spotlightGameId = game.id
            actions.onFocusGame(game)
        },
        modifier = modifier,
        collections = collections,
        favoritePlatforms = favoritePlatforms,
        continueWatchingMedia = continueWatchingMedia,
        lastArtemisHostLabel = lastArtemisHostLabel,
        hasGamingSourcesEnabled = hasGamingSourcesEnabled,
    )
}

@Composable
private fun HomeScreenList(
    activeSpotlight: GameItem?,
    combinedStats: HomeLibraryStats,
    isSyncing: Boolean,
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
    pinnedApps: List<InstalledAppItem>,
    restoredTargetId: String?,
    initialFocus: FocusRequester,
    actions: HomeActions,
    onFocusGame: (String, GameItem) -> Unit,
    modifier: Modifier = Modifier,
    collections: List<GameCollection> = emptyList(),
    favoritePlatforms: List<PlatformItem> = emptyList(),
    continueWatchingMedia: List<JellyfinMediaItem> = emptyList(),
    lastArtemisHostLabel: String? = null,
    hasGamingSourcesEnabled: Boolean = true,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val listState = rememberRestoredHomeListState(focusMemory)
    val coroutineScope = rememberCoroutineScope()
    val showFavorites = shouldShowHomeFavoritesSection(favoriteGames.size, favoritePlatforms.size, pinnedApps.size)
    val showCollections = shouldShowHomeCollectionsSection(hasGamingSourcesEnabled, combinedStats.totalGamesCount)
    val hasQuickResumeStrip = !lastArtemisHostLabel.isNullOrBlank() || continueWatchingMedia.isNotEmpty()
    val isCompletelyEmpty = !hasGamingSourcesEnabled && !showFavorites && !hasQuickResumeStrip

    val scrollTop: () -> Unit = { coroutineScope.launch { listState.animateScrollToItem(0, 0) } }
    val scrollBottom: () -> Unit = {
        coroutineScope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0), 200) }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = homeScreenContentPadding(dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp.current),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hasQuickResumeStrip) {
            item(key = "quick_resume_strip", contentType = "quick_resume_strip") {
                QuickResumeStrip(lastArtemisHostLabel, continueWatchingMedia.firstOrNull(), actions.onWakePc, actions.onOpenMediaItem)
            }
        }
        if (hasGamingSourcesEnabled) {
            item(key = "hero_overview_row", contentType = "hero_overview") {
                val isPastTop = { shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
                Box(modifier = Modifier.scrollToTopOnFocus(isScrolledPastTop = isPastTop, onScrollToTop = scrollTop)) {
                    HomeHeroOverviewRow(activeSpotlight, combinedStats, isSyncing, restoredTargetId, initialFocus, actions) { id ->
                        focusMemory.recordFocus(HOME_SCREEN_KEY, id)
                        scrollTop()
                    }
                }
            }
        } else if (isCompletelyEmpty) {
            item(key = "home_generic_empty", contentType = "home_generic_empty") {
                HomeGenericEmptyStateCard(onOpenSettings = actions.onOpenSettings)
            }
        }
        if (showFavorites) {
            item(key = "favorites_section", contentType = "favorites_section") {
                FavoritesHubSection(
                    favoriteGames,
                    favoritePlatforms,
                    pinnedApps,
                    restoredTargetId,
                    initialFocus,
                    actions,
                    onFocusGame = { g -> onFocusGame("fav:${g.id}", g) },
                    onFocusPlatform = { p -> focusMemory.recordFocus(HOME_SCREEN_KEY, "fav_sys:${p.id}") },
                    onFocusApp = { app -> focusMemory.recordFocus(HOME_SCREEN_KEY, "app:${app.packageName}") },
                )
            }
        }
        if (recentGames.size > 1) {
            item(key = "continue_playing", contentType = "continue_playing") {
                ContinuePlayingSection(recentGames, restoredTargetId, initialFocus, actions.onQuickResumeGame, actions.onOpenGame) { game ->
                    onFocusGame("recent:${game.id}", game)
                }
            }
        }
        if (continueWatchingMedia.isNotEmpty()) {
            item(key = "continue_watching_media", contentType = "continue_watching_media") {
                ContinueWatchingMediaSection(
                    continueWatchingMedia,
                    actions.onOpenMediaItem,
                    actions.onOpenMediaDetails,
                    actions.onFocusMediaItem,
                )
            }
        }
        if (showCollections) {
            item(key = "collections_shelf", contentType = "collections_shelf") {
                HomeCollectionsShelf(collections, actions.onSelectCollection, scrollBottom)
            }
        }
    }
}

private fun resolveSpotlightGame(
    spotlightGameId: String?,
    recentGames: List<GameItem>,
    favoriteGames: List<GameItem>,
): GameItem? =
    spotlightGameId?.let { id ->
        recentGames.firstOrNull { it.id == id } ?: favoriteGames.firstOrNull { it.id == id }
    } ?: recentGames.firstOrNull()

@Composable
private fun HomeHeroOverviewRow(
    activeSpotlight: GameItem?,
    combinedStats: HomeLibraryStats,
    isSyncing: Boolean,
    restoredTargetId: String?,
    initialFocus: FocusRequester,
    actions: HomeActions,
    onRecordFocus: (String) -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    if (activeSpotlight != null) {
        val spotlightBanner: @Composable (Modifier) -> Unit = { bannerModifier ->
            SpotlightQuickResumeBanner(
                game = activeSpotlight,
                primaryFocusRequester = if (restoredTargetId == FOCUS_SPOTLIGHT_PRIMARY) initialFocus else null,
                detailsFocusRequester = if (restoredTargetId == FOCUS_SPOTLIGHT_DETAILS) initialFocus else null,
                onQuickResume = { actions.onQuickResumeGame(activeSpotlight) },
                onOpenDetails = { actions.onOpenGame(activeSpotlight) },
                onPrimaryFocused = {
                    onRecordFocus(FOCUS_SPOTLIGHT_PRIMARY)
                    actions.onFocusGame(activeSpotlight)
                    actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                },
                onDetailsFocused = {
                    onRecordFocus(FOCUS_SPOTLIGHT_DETAILS)
                    actions.onFocusGame(activeSpotlight)
                    actions.onFocusHero(activeSpotlight.effectiveHero ?: activeSpotlight.effectiveCover)
                },
                modifier = bannerModifier,
            )
        }
        val overviewPanel: @Composable (Modifier) -> Unit = { panelModifier ->
            CompactLibraryOverviewPanel(
                stats = combinedStats,
                isSyncing = isSyncing,
                onSyncNow = actions.onSyncNow,
                onOpenStats = actions.onOpenStats,
                statsFocusRequester = if (restoredTargetId == FOCUS_OVERVIEW_STATS) initialFocus else null,
                onStatsFocused = { onRecordFocus(FOCUS_OVERVIEW_STATS) },
                syncFocusRequester = if (restoredTargetId == FOCUS_SYNC_LIBRARIES) initialFocus else null,
                onSyncFocused = { onRecordFocus(FOCUS_SYNC_LIBRARIES) },
                modifier = panelModifier,
            )
        }
        if (isCompactPortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                spotlightBanner(Modifier.fillMaxWidth().heightIn(min = 162.dp))
                overviewPanel(
                    // The tiles share the height that is left, so ask for enough to fit their text.
                    Modifier
                        .fillMaxWidth()
                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                        .heightIn(min = 156.dp),
                )
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                        .heightIn(min = 162.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                spotlightBanner(Modifier.weight(0.56f).fillMaxHeight())
                overviewPanel(Modifier.weight(0.44f).fillMaxHeight())
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.SportsEsports,
                title = stringResource(R.string.ui_connect_romm_local_roms_or_pc_streaming),
                message =
                    stringResource(R.string.ui_pick_your_base_rom_folder_via_android_saf),
                primaryActionLabel = stringResource(R.string.ui_setup_2),
                onPrimaryAction = actions.onOpenSettings,
                scrollable = false,
                fillViewport = false,
            )
            ConsoleStatsBar(
                stats = combinedStats,
                isSyncing = isSyncing,
                onSyncNow = actions.onSyncNow,
                onOpenStats = actions.onOpenStats,
                statsFocusRequester = if (restoredTargetId == FOCUS_OVERVIEW_STATS) initialFocus else null,
                onStatsFocused = { onRecordFocus(FOCUS_OVERVIEW_STATS) },
                syncFocusRequester = if (restoredTargetId == FOCUS_SYNC_LIBRARIES) initialFocus else null,
                onSyncFocused = { onRecordFocus(FOCUS_SYNC_LIBRARIES) },
            )
        }
    }
}

@Composable
private fun ContinuePlayingSection(
    recentGames: List<GameItem>,
    restoredFocusId: String?,
    initialFocus: FocusRequester,
    onOpenGame: (GameItem) -> Unit,
    onOpenQuickActions: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
) {
    val couchModeActive = LocalCouchModeActive.current
    Column {
        SectionTitle(stringResource(R.string.ui_continue_playing))
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = HomeCarouselRowPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(recentGames, key = { it.id }, contentType = { "game_tile" }) { game ->
                SquareGameTile(
                    game = game,
                    onClick = { onOpenGame(game) },
                    onLongClick = { onOpenQuickActions(game) },
                    onFocused = { onFocusGame(game) },
                    focusRequester = if (restoredFocusId == "recent:${game.id}") initialFocus else null,
                    modifier = Modifier.width(resolveHomeCarouselTileWidthDp(138, couchModeActive).dp),
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingMediaSection(
    items: List<JellyfinMediaItem>,
    onOpenMediaItem: (JellyfinMediaItem) -> Unit,
    onOpenMediaDetails: (JellyfinMediaItem) -> Unit,
    onFocusMediaItem: (JellyfinMediaItem?) -> Unit,
) {
    val couchModeActive = LocalCouchModeActive.current
    Column {
        SectionTitle(stringResource(R.string.ui_continue_watching_2))
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = HomeCarouselRowPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { "media:${it.id}" }, contentType = { "media_poster" }) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onOpenMediaItem(item) },
                    onLongClick = { onOpenMediaDetails(item) },
                    onFocused = { onFocusMediaItem(item) },
                    modifier = Modifier.width(resolveHomeCarouselTileWidthDp(132, couchModeActive).dp),
                )
            }
        }
    }
}

internal fun resolveHomeFocusTarget(
    savedId: String?,
    hasSpotlight: Boolean,
    favoriteGames: List<GameItem>,
    favoritePlatforms: List<PlatformItem>,
    pinnedApps: List<InstalledAppItem>,
    recentGames: List<GameItem>,
    hasGamingSourcesEnabled: Boolean = true,
): String? {
    val validIds =
        buildSet {
            if (hasSpotlight) {
                add(FOCUS_SPOTLIGHT_PRIMARY)
                add(FOCUS_SPOTLIGHT_DETAILS)
            }
            if (hasGamingSourcesEnabled) {
                add(FOCUS_SYNC_LIBRARIES)
                add(FOCUS_OVERVIEW_STATS)
            }
            favoriteGames.forEach { add("fav:${it.id}") }
            favoritePlatforms.forEach { add("fav_sys:${it.id}") }
            pinnedApps.forEach { add("app:${it.packageName}") }
            if (recentGames.size > 1) {
                recentGames.forEach { add("recent:${it.id}") }
            }
        }
    if (savedId != null && savedId in validIds) return savedId
    return when {
        hasSpotlight -> FOCUS_SPOTLIGHT_PRIMARY
        hasGamingSourcesEnabled -> FOCUS_SYNC_LIBRARIES
        else -> validIds.firstOrNull()
    }
}

@Composable
private fun CompactLibraryOverviewPanel(
    stats: HomeLibraryStats,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenStats: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playtimeText =
        if (stats.totalPlaytimeSeconds > 0L) {
            ParsingUtils.formatPlaytime(stats.totalPlaytimeSeconds)
        } else {
            "0m"
        }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionTitle(stringResource(R.string.ui_library_overview))
            OverviewHeaderActions(
                isSyncing = isSyncing,
                compactSyncLabel = true,
                onOpenStats = onOpenStats,
                onSyncNow = onSyncNow,
                statsFocusRequester = statsFocusRequester,
                onStatsFocused = onStatsFocused,
                syncFocusRequester = syncFocusRequester,
                onSyncFocused = onSyncFocused,
            )
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(
                label = stringResource(R.string.ui_total_playtime),
                value = playtimeText,
                icon = Icons.Rounded.Schedule,
                accent = MaterialTheme.colorScheme.primary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.ui_installed),
                value = stats.installedCount.toString(),
                icon = Icons.Rounded.DownloadDone,
                accent = MaterialTheme.colorScheme.secondary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(
                label = stringResource(R.string.ui_total_library),
                value = stats.totalGamesCount.toString(),
                icon = Icons.Rounded.SportsEsports,
                accent = MaterialTheme.colorScheme.tertiary,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.ui_favorites),
                value = stats.totalFavoritesCount.toString(),
                icon = Icons.Rounded.Favorite,
                accent = FavoriteHeartColor,
                compact = true,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ConsoleStatsBar(
    stats: HomeLibraryStats,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenStats: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    val playtimeText =
        if (stats.totalPlaytimeSeconds > 0L) {
            ParsingUtils.formatPlaytime(stats.totalPlaytimeSeconds)
        } else {
            "0m"
        }
    Column(verticalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 8.dp else 10.dp)) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionTitle(stringResource(R.string.ui_library_overview))
            OverviewHeaderActions(
                isSyncing = isSyncing,
                compactSyncLabel = isCompactPortrait,
                onOpenStats = onOpenStats,
                onSyncNow = onSyncNow,
                statsFocusRequester = statsFocusRequester,
                onStatsFocused = onStatsFocused,
                syncFocusRequester = syncFocusRequester,
                onSyncFocused = onSyncFocused,
            )
        }
        if (isCompactPortrait) {
            CompactStatsTwoByTwoGrid(stats = stats, playtimeText = playtimeText)
        } else {
            LandscapeStatsFourColumnRow(stats = stats, playtimeText = playtimeText)
        }
    }
}

@Composable
private fun CompactStatsTwoByTwoGrid(
    stats: HomeLibraryStats,
    playtimeText: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatTile(
            label = stringResource(R.string.ui_total_playtime),
            value = playtimeText,
            icon = Icons.Rounded.Schedule,
            accent = MaterialTheme.colorScheme.primary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = stringResource(R.string.ui_installed),
            value = stats.installedCount.toString(),
            icon = Icons.Rounded.DownloadDone,
            accent = MaterialTheme.colorScheme.secondary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatTile(
            label = stringResource(R.string.ui_total_library),
            value = stats.totalGamesCount.toString(),
            icon = Icons.Rounded.SportsEsports,
            accent = MaterialTheme.colorScheme.tertiary,
            compact = true,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = stringResource(R.string.ui_favorites),
            value = stats.totalFavoritesCount.toString(),
            icon = Icons.Rounded.Favorite,
            accent = FavoriteHeartColor,
            compact = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LandscapeStatsFourColumnRow(
    stats: HomeLibraryStats,
    playtimeText: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatTile(
            label = stringResource(R.string.ui_total_playtime),
            value = playtimeText,
            icon = Icons.Rounded.Schedule,
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = stringResource(R.string.ui_installed_games),
            value = stats.installedCount.toString(),
            icon = Icons.Rounded.DownloadDone,
            accent = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = stringResource(R.string.ui_total_library),
            value = stats.totalGamesCount.toString(),
            icon = Icons.Rounded.SportsEsports,
            accent = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = stringResource(R.string.ui_favorites),
            value = stats.totalFavoritesCount.toString(),
            icon = Icons.Rounded.Favorite,
            accent = FavoriteHeartColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(if (compact) 14.dp else 16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 6.dp else 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(if (compact) 18.dp else 22.dp),
            )
            Column {
                Text(
                    text = value,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FavoritesHubSection(
    favoriteGames: List<GameItem>,
    favoritePlatforms: List<PlatformItem>,
    pinnedApps: List<InstalledAppItem>,
    restoredFocusId: String?,
    initialFocusRequester: FocusRequester,
    actions: HomeActions,
    onFocusGame: (GameItem) -> Unit,
    onFocusPlatform: (PlatformItem) -> Unit,
    onFocusApp: (InstalledAppItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.ui_favorites))
        if (favoriteGames.isNotEmpty()) {
            val couchModeActive = LocalCouchModeActive.current
            LazyRow(
                contentPadding = HomeCarouselRowPadding,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(favoriteGames, key = { it.id }, contentType = { "game_tile" }) { game ->
                    SquareGameTile(
                        game = game,
                        onClick = { actions.onQuickResumeGame(game) },
                        onLongClick = { actions.onOpenGame(game) },
                        onFocused = { onFocusGame(game) },
                        focusRequester = if (restoredFocusId == "fav:${game.id}") initialFocusRequester else null,
                        modifier = Modifier.width(resolveHomeCarouselTileWidthDp(142, couchModeActive).dp),
                    )
                }
            }
        }
        if (favoritePlatforms.isNotEmpty()) {
            LazyRow(
                contentPadding = ConsoleScreenChrome.RowContentPadding,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(favoritePlatforms, key = { it.id }, contentType = { "system_chip" }) { platform ->
                    FavoriteSystemChip(
                        platform = platform,
                        onClick = { actions.onOpenPlatform(platform) },
                        onFocused = { onFocusPlatform(platform) },
                        focusRequester = if (restoredFocusId == "fav_sys:${platform.id}") initialFocusRequester else null,
                    )
                }
            }
        }
        if (pinnedApps.isNotEmpty()) {
            LazyRow(
                contentPadding = ConsoleScreenChrome.RowContentPadding,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pinnedApps, key = { it.packageName }, contentType = { "pinned_app_chip" }) { app ->
                    PinnedAppChip(
                        app = app,
                        onClick = { actions.onLaunchApp(app.packageName) },
                        onFocused = { onFocusApp(app) },
                        focusRequester = if (restoredFocusId == "app:${app.packageName}") initialFocusRequester else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteSystemChip(
    platform: PlatformItem,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    Box(
        modifier =
            Modifier.consoleClickable(
                cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                interactionSource = interactionSource,
                onClick = onClick,
                focusRequester = focusRequester,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SystemIconBadge(
                    slug = platform.fsSlug.ifBlank { platform.slug },
                    customIconPath = platform.customIconPath,
                    size = 26.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(platform.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = FavoriteHeartColor,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotlightQuickResumeBanner(
    game: GameItem,
    primaryFocusRequester: FocusRequester?,
    detailsFocusRequester: FocusRequester?,
    onQuickResume: () -> Unit,
    onOpenDetails: () -> Unit,
    onPrimaryFocused: () -> Unit,
    onDetailsFocused: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().height(178.dp),
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 10.dp,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val artUrl = game.effectiveHero ?: game.effectiveCover
            if (!artUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                ),
                            ),
                        ),
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SpotlightMetadataHeader(game = game)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ConsoleButton(
                        onClick = onQuickResume,
                        focusRequester = primaryFocusRequester,
                        onFocused = onPrimaryFocused,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(if (game.isInstalled) R.string.ui_quick_resume else R.string.ui_download),
                            maxLines = 1,
                        )
                    }
                    ConsoleTonalButton(
                        onClick = onOpenDetails,
                        focusRequester = detailsFocusRequester,
                        onFocused = onDetailsFocused,
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_details), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Has to agree with the button below it, which offers a download for games that are not on the device. */
internal fun spotlightLabel(
    isInstalled: Boolean,
    wasPlayed: Boolean,
): String =
    when {
        !isInstalled -> "NOT DOWNLOADED"
        wasPlayed -> "QUICK RESUME"
        else -> "READY TO PLAY"
    }

@Composable
private fun SpotlightMetadataHeader(game: GameItem) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val lastPlayed = game.lastPlayedAt ?: 0L
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SpotlightPill(
                text = spotlightLabel(isInstalled = game.isInstalled, wasPlayed = lastPlayed > 0L),
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (game.playtimeSeconds > 0L) {
                SpotlightPill(
                    text = ParsingUtils.formatPlaytime(game.playtimeSeconds),
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (lastPlayed > 0L) {
                Text(
                    text = stringResource(R.string.ui_played, ParsingUtils.formatRelativeTime(lastPlayed)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = game.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (game.raTotalCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinearProgressIndicator(
                    progress = { (game.raEarnedCount.toFloat() / game.raTotalCount).coerceIn(0f, 1f) },
                    modifier = Modifier.width(140.dp),
                )
                Text(
                    text = stringResource(R.string.ui_ra, game.raEarnedCount, game.raTotalCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SpotlightPill(
    text: String,
    container: Color,
    content: Color,
) {
    Surface(shape = RoundedCornerShape(8.dp), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun PinnedAppChip(
    app: InstalledAppItem,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused()
    }
    Box(
        modifier =
            Modifier.consoleClickable(
                cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                interactionSource = interactionSource,
                onClick = onClick,
                focusRequester = focusRequester,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier.consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = ConsoleScreenChrome.CardCornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(icon = app.icon, label = app.label, size = 24.dp)
                Spacer(Modifier.width(8.dp))
                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun OverviewHeaderActions(
    isSyncing: Boolean,
    compactSyncLabel: Boolean,
    onOpenStats: () -> Unit,
    onSyncNow: () -> Unit,
    statsFocusRequester: FocusRequester?,
    onStatsFocused: () -> Unit,
    syncFocusRequester: FocusRequester?,
    onSyncFocused: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ConsoleOutlinedButton(
            onClick = onOpenStats,
            focusRequester = statsFocusRequester,
            onFocused = onStatsFocused,
        ) {
            Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.ui_stats), maxLines = 1, softWrap = false)
        }
        ConsoleTonalButton(
            onClick = onSyncNow,
            focusRequester = syncFocusRequester,
            onFocused = onSyncFocused,
        ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text =
                    when {
                        isSyncing -> stringResource(R.string.ui_syncing)
                        compactSyncLabel -> stringResource(R.string.ui_sync)
                        else -> stringResource(R.string.ui_sync_libraries)
                    },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun HomeCollectionsShelf(
    collections: List<GameCollection>,
    onSelectCollection: (String?) -> Unit,
    onChipFocused: () -> Unit = {},
) {
    Column(
        modifier = Modifier.padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionTitle(stringResource(R.string.ui_collections_2))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SmartCollectionType.entries, key = { it.id }, contentType = { "smart_collection_chip" }) { smart ->
                ConsoleFilterChip(
                    selected = false,
                    onClick = { onSelectCollection(smart.id) },
                    onFocused = onChipFocused,
                    label = { Text(smart.label) },
                )
            }
            items(collections, key = { it.id }, contentType = { "collection_chip" }) { col ->
                ConsoleFilterChip(
                    selected = false,
                    onClick = { onSelectCollection(col.id) },
                    onFocused = onChipFocused,
                    label = { Text("${col.name} (${col.gameIds.size})") },
                )
            }
        }
    }
}
