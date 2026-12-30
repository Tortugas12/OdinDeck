package dev.odindeck.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionRuntime
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.Launch3dResolution
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionEvaluator
import dev.odindeck.launcher.core.model.StatsDashboardSnapshot
import dev.odindeck.launcher.core.model.StorageSystemBreakdown
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.data.db.CollectionEntity
import dev.odindeck.launcher.data.db.CollectionGameCrossRef
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.download.RomDownloadEngine
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.saves.SaveSyncOutcome
import dev.odindeck.launcher.data.saves.SyncDirection
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.session.LaunchActionResult
import dev.odindeck.launcher.data.session.PlaySessionTracker
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface CompanionHostEffect {
    data class LaunchIntent(
        val intent: Intent,
    ) : CompanionHostEffect

    data object ReturnToLauncher : CompanionHostEffect
}

internal fun countActiveDownloads(progressMap: Map<String, DownloadProgress>): Int =
    progressMap.values.count { progress ->
        progress.status == DownloadStatus.QUEUED ||
            progress.status == DownloadStatus.DOWNLOADING ||
            progress.status == DownloadStatus.EXTRACTING
    }

internal fun resolveHasRomSources(
    platforms: List<PlatformItem>,
    enabledPluginIds: Set<String>,
    rommBaseUrl: String?,
): Boolean =
    !rommBaseUrl.isNullOrBlank() ||
        platforms.any { !it.slug.equals("pc_streaming", ignoreCase = true) && PluginRegistry.isPlatformVisible(it, enabledPluginIds) }

internal fun LauncherViewModel.observeGamePlatformSlug(gameId: String): Flow<String?> =
    observeGame(gameId).map { it?.platformSlug }.distinctUntilChanged()

@HiltViewModel
@Suppress("LargeClass")
class LauncherViewModel(
    db: OdinDeckDatabase,
    private val rommSyncRepository: RommSyncRepository,
    private val localRomScanner: LocalRomScanner,
    internal val launchCoordinator: GameLaunchCoordinator,
    private val playSessionTracker: PlaySessionTracker,
    private val downloadEngine: RomDownloadEngine,
    private val saveSyncEngine: SaveSyncEngine,
    private val diskSpaceGuard: DiskSpaceGuard,
    private val raRepository: RetroAchievementsRepository,
    private val scraperRepository: ArtworkScraperRepository,
    private val themeRepository: ThemePackRepository,
    internal val usbAnywhereClient: dev.odindeck.launcher.data.pc.UsbAnywhereClient,
    val companionRuntime: CompanionRuntime,
    internal val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    internal val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    @Inject
    constructor(
        db: OdinDeckDatabase,
        rommSyncRepository: RommSyncRepository,
        localRomScanner: LocalRomScanner,
        launchCoordinator: GameLaunchCoordinator,
        playSessionTracker: PlaySessionTracker,
        downloadEngine: RomDownloadEngine,
        saveSyncEngine: SaveSyncEngine,
        diskSpaceGuard: DiskSpaceGuard,
        raRepository: RetroAchievementsRepository,
        scraperRepository: ArtworkScraperRepository,
        themeRepository: ThemePackRepository,
        usbAnywhereClient: dev.odindeck.launcher.data.pc.UsbAnywhereClient,
        companionRuntime: CompanionRuntime,
    ) : this(
        db,
        rommSyncRepository,
        localRomScanner,
        launchCoordinator,
        playSessionTracker,
        downloadEngine,
        saveSyncEngine,
        diskSpaceGuard,
        raRepository,
        scraperRepository,
        themeRepository,
        usbAnywhereClient,
        companionRuntime,
        Dispatchers.IO,
        Dispatchers.Default,
    )

    internal val romFolderPrompt = RomFolderPrompt()

    private val platformDao = db.platformDao()
    private val gameDao = db.gameDao()
    private val downloadTaskDao = db.downloadTaskDao()
    private val collectionDao = db.collectionDao()

    private val _companionEffects = MutableSharedFlow<CompanionHostEffect>(extraBufferCapacity = 8)
    val companionEffects: SharedFlow<CompanionHostEffect> = _companionEffects.asSharedFlow()

    internal var commandHostId: String = CompanionSessionBus.COMMAND_HOST_MAIN

    init {
        viewModelScope.launch(ioDispatcher) {
            companionRuntime.pcInputDispatcher.syncConfiguredState(companionRuntime.sessionBus)
        }
        viewModelScope.launch {
            companionRuntime.sessionBus.commands.collect { cmd ->
                if (!companionRuntime.sessionBus.isCommandHost(commandHostId)) return@collect
                when (cmd) {
                    is CompanionCommand.LaunchOrDownload ->
                        allGames.value.firstOrNull { it.id == cmd.gameId }?.let { game ->
                            launchGame(game, onLaunchIntent = { _companionEffects.tryEmit(CompanionHostEffect.LaunchIntent(it)) })
                        }
                    is CompanionCommand.ToggleFavorite ->
                        allGames.value.firstOrNull { it.id == cmd.gameId }?.let { game ->
                            updateGameFlag(game, toggleFavorite = true)
                        }
                    is CompanionCommand.CycleBacklogStatus ->
                        allGames.value.firstOrNull { it.id == cmd.gameId }?.let { game ->
                            setCompletionStatus(game.id, game.completionStatus.next())
                        }
                    is CompanionCommand.RefreshRetroAchievements ->
                        allGames.value.firstOrNull { it.id == cmd.gameId }?.let { game ->
                            refreshRaForGame(game)
                        }
                    is CompanionCommand.SendRetroArchCommand ->
                        viewModelScope.launch(ioDispatcher) {
                            val port = companionRuntime.sessionBus.state.value.retroArchPort
                            val ok = companionRuntime.retroArchUdpClient.sendCommand(cmd.command, port)
                            if (!ok) postBanner("RetroArch UDP offline on port $port", isError = true)
                        }
                    is CompanionCommand.SendPcHotkey,
                    is CompanionCommand.SendPcTrackpadDelta,
                    is CompanionCommand.SendPcClick,
                    -> companionRuntime.pcInputDispatcher.dispatchCommand(viewModelScope, cmd) { postBanner(it, true) }
                    CompanionCommand.WakePc -> wakePcHost()
                    CompanionCommand.ReturnToLauncher -> {
                        companionRuntime.orchestrator.endExternalDisplaySession(closeExternalApp = true)
                        _companionEffects.tryEmit(CompanionHostEffect.ReturnToLauncher)
                    }
                    CompanionCommand.ToggleBlackout -> companionRuntime.orchestrator.toggleBlackout()
                    CompanionCommand.ToggleDim -> companionRuntime.orchestrator.toggleDim()
                    is CompanionCommand.SendXrCommand -> companionRuntime.xrSession.sendCommand(cmd.command)
                    is CompanionCommand.SetXrUltraWide -> companionRuntime.xrSession.setUltraWide(cmd.enabled)
                    is CompanionCommand.SetXrGlanceDown -> companionRuntime.xrSession.setGlanceDownEnabled(cmd.enabled)
                    is CompanionCommand.SetXrSbsDepthStep -> companionRuntime.xrSession.setSbsDepthStep(cmd.step)
                    is CompanionCommand.LaunchCompanionApp -> {
                        val launched = companionRuntime.companionAppLauncher.launchOnCompanionDisplay(cmd.packageName)
                        if (!launched) {
                            postBanner("Could not launch app on companion display.", isError = true)
                        }
                    }
                    CompanionCommand.DismissCompanionApp -> companionRuntime.companionAppLauncher.returnToCompanionDeck()
                    is CompanionCommand.OpenDockDrawer -> Unit
                }
            }
        }
    }

    val usbAnywhereInstalled: Boolean get() = usbAnywhereClient.findInstalledPackage() != null

    private val enabledPluginIdsFlow: Flow<Set<String>> =
        themeRepository.observePreferences().map { it.enabledPluginIds }.distinctUntilChanged()

    private val visibleRawPlatformsFlow: StateFlow<List<PlatformItem>> =
        combine(
            platformDao.observeAll(),
            enabledPluginIdsFlow,
        ) { rawPlatforms, enabledPlugins ->
            rawPlatforms
                .map { it.toDomain() }
                .filter { PluginRegistry.isPlatformVisible(it, enabledPlugins) }
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** `null` until the platform and RomM server rows have been read, so callers can tell "none" from "not loaded yet". */
    val hasRomSources: StateFlow<Boolean?> =
        combine(
            platformDao.observeAll(),
            enabledPluginIdsFlow,
            db.serverConfigDao().observeByKey(RommAuthManager.CONFIG_KEY_ROMM),
        ) { rawPlatforms, enabledPlugins, rommConfig ->
            resolveHasRomSources(rawPlatforms.map { it.toDomain() }, enabledPlugins, rommConfig?.baseUrl)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val hasLoadedInitialLibrary: StateFlow<Boolean> =
        gameDao
            .observeAllVisible()
            .map { true }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val allGamesIncludingHidden: StateFlow<List<GameItem>> =
        combine(
            gameDao.observeAllIncludingHidden(),
            enabledPluginIdsFlow,
        ) { rawGames, enabledPlugins ->
            rawGames
                .map { it.toDomain() }
                .filter { PluginRegistry.isGameVisible(it, enabledPlugins) }
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hiddenGamesCount: StateFlow<Int> =
        allGamesIncludingHidden
            .map { games -> games.count { it.isHidden } }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val allGames: StateFlow<List<GameItem>> =
        combine(
            gameDao.observeAllVisible(),
            enabledPluginIdsFlow,
        ) { rawGames, enabledPlugins ->
            rawGames
                .map { it.toDomain() }
                .filter { PluginRegistry.isGameVisible(it, enabledPlugins) }
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val platforms: StateFlow<List<PlatformItem>> =
        combine(
            visibleRawPlatformsFlow,
            allGames,
            themeRepository.observePreferences().map { it.favoritePlatformSlugs }.distinctUntilChanged(),
        ) { rawPlatforms, visibleGames, favoriteSlugs ->
            PlatformCanonicalizer.mergePlatforms(
                platforms = rawPlatforms,
                games = visibleGames,
                favoriteSlugs = favoriteSlugs,
            )
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoritePlatforms: StateFlow<List<PlatformItem>> =
        platforms
            .map { list -> list.filter { it.isFavorite } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentGames: StateFlow<List<GameItem>> =
        combine(
            gameDao.observeRecent(12),
            enabledPluginIdsFlow,
        ) { list, enabledPlugins ->
            list
                .map { it.toDomain() }
                .filter { PluginRegistry.isGameVisible(it, enabledPlugins) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteGames: StateFlow<List<GameItem>> =
        combine(
            gameDao.observeFavorites(),
            enabledPluginIdsFlow,
        ) { list, enabledPlugins ->
            list
                .map { it.toDomain() }
                .filter { PluginRegistry.isGameVisible(it, enabledPlugins) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val collections: StateFlow<List<GameCollection>> =
        combine(
            collectionDao.observeCollections(),
            collectionDao.observeAllMemberships(),
        ) { entities, memberships ->
            val byCollection = memberships.groupBy({ it.collectionId }, { it.gameId })
            entities.map { entity ->
                GameCollection(
                    id = entity.id,
                    name = entity.name,
                    gameIds = byCollection[entity.id].orEmpty().toSet(),
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val storageBreakdown: StateFlow<List<StorageSystemBreakdown>> =
        combine(allGames, platforms) { games, plats ->
            SmartCollectionEvaluator.buildStorageBreakdown(games, plats)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val statsSnapshot: StateFlow<StatsDashboardSnapshot> =
        combine(allGames, platforms) { games, plats ->
            SmartCollectionEvaluator.buildStatsSnapshot(games, plats)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsDashboardSnapshot())

    val homeStats: StateFlow<HomeLibraryStats> =
        combine(allGames, favoritePlatforms) { games, favPlatforms ->
            HomeLibraryStats.aggregate(games = games, favoritePlatformsCount = favPlatforms.size)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLibraryStats())

    val downloads: StateFlow<List<DownloadTaskEntity>> =
        downloadTaskDao
            .observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val liveDownloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadEngine.liveProgress
    val downloadTelemetry: StateFlow<DownloadTelemetrySnapshot> = downloadEngine.telemetry
    val activeDownloadCount: StateFlow<Int> =
        liveDownloadProgress
            .map(::countActiveDownloads)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val activeSaveConflict: StateFlow<SaveConflict?> = saveSyncEngine.activeConflict

    private val _selectedPlatformId = MutableStateFlow<String?>(null)
    val selectedPlatformId: StateFlow<String?> = _selectedPlatformId.asStateFlow()

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    val filteredPlatformGames: StateFlow<List<GameItem>> =
        combine(
            _selectedPlatformId,
            visibleRawPlatformsFlow,
            allGamesIncludingHidden,
            _filterState,
            collections,
        ) { selectedId, domainPlatforms, domainGames, filter, cols ->
            val scoped =
                when {
                    selectedId.isNullOrBlank() -> domainGames
                    selectedId == PlayniteBridgeClient.PC_PLATFORM_ID ->
                        domainGames.filter { it.platformId == selectedId }
                    else -> {
                        val canonicalSlug =
                            PlatformCanonicalizer.resolveCanonicalSlugForPlatformId(
                                platformId = selectedId,
                                platforms = domainPlatforms,
                            )
                        PlatformCanonicalizer.mergeGamesForCanonicalPlatform(canonicalSlug, domainGames)
                    }
                }
            val collected = SmartCollectionEvaluator.resolveCollectionGames(filter.collectionId, scoped, cols)
            ParsingUtils.applyFilterAndSort(collected, filter)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allFilteredGames: StateFlow<List<GameItem>> =
        combine(
            allGamesIncludingHidden,
            _filterState,
            collections,
        ) { domainGames, filter, cols ->
            val resolved =
                SmartCollectionEvaluator.resolveCollectionGames(
                    collectionId = filter.collectionId,
                    games = domainGames,
                    customCollections = cols,
                )
            ParsingUtils.applyFilterAndSort(resolved, filter)
        }.flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _heroUrl = MutableStateFlow<String?>(null)
    val heroUrl: StateFlow<String?> = _heroUrl.asStateFlow()

    private val _focusedGame = MutableStateFlow<GameItem?>(null)
    val focusedGame: StateFlow<GameItem?> = _focusedGame.asStateFlow()

    private val _statusBanner = MutableStateFlow<StatusBanner?>(null)
    val statusBanner: StateFlow<StatusBanner?> = _statusBanner.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _artworkCandidates = MutableStateFlow<List<ArtworkCandidate>>(emptyList())
    val artworkCandidates: StateFlow<List<ArtworkCandidate>> = _artworkCandidates.asStateFlow()

    private val _libraryScrapeProgress = MutableStateFlow(LibraryScrapeProgress())
    val libraryScrapeProgress: StateFlow<LibraryScrapeProgress> = _libraryScrapeProgress.asStateFlow()

    private var libraryScrapeJob: Job? = null

    fun observeGame(gameId: String): Flow<GameItem?> = gameDao.observeById(gameId).map { it?.toDomain() }

    fun observeAchievements(raGameId: Int?): Flow<List<RetroAchievementEntity>> =
        if (raGameId != null) raRepository.observeAchievements(raGameId) else flowOf(emptyList())

    fun selectPlatform(platformId: String?) {
        if (_selectedPlatformId.value != platformId) {
            _selectedPlatformId.value = platformId
            val cleared = clearLibrarySearchQuery(_filterState.value)
            if (cleared != _filterState.value) _filterState.value = cleared
        }
    }

    fun updateFilter(filter: FilterState) {
        _filterState.value = filter
    }

    fun updateFocusedGame(
        game: GameItem?,
        heroUrlOverride: String? = null,
    ) {
        _focusedGame.value = game
        companionRuntime.sessionBus.updateFocusedGame(game)
        if (heroUrlOverride != null || game != null) {
            _heroUrl.value = heroUrlOverride ?: game?.effectiveHero ?: game?.effectiveCover
        }
    }

    fun onAppResumedFromGame(
        nowMs: Long,
        allowRoot: Boolean,
        allowShizuku: Boolean,
        isRaHardcoreActive: Boolean,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val completed =
                playSessionTracker.finishSessionOnResume(
                    nowMs = nowMs,
                    allowRoot = allowRoot,
                    allowShizuku = allowShizuku,
                    isRaHardcoreActive = isRaHardcoreActive,
                )
            if (completed != null) {
                val duration = ParsingUtils.formatPlaytime(completed.elapsedSeconds)
                val syncSuffix = if (completed.triggeredSaveSync) " • Saves synced" else ""
                postBanner("Played ${completed.title} ($duration)$syncSuffix")
            }
        }
    }

    fun syncAllLibraries(
        allowRoot: Boolean = false,
        allowShizuku: Boolean = false,
        pcOnly: Boolean = false,
        localOnly: Boolean = false,
    ) {
        if (!_isSyncing.compareAndSet(false, true)) return
        viewModelScope.launch(ioDispatcher) {
            try {
                val enabledPlugins = themeRepository.observePreferences().first().enabledPluginIds
                val (msg, isError) =
                    runSyncWork(
                        allowRoot = allowRoot,
                        allowShizuku = allowShizuku,
                        pcOnly = pcOnly,
                        localOnly = localOnly,
                        enabledPluginIds = enabledPlugins,
                        rommSyncRepository = rommSyncRepository,
                        localRomScanner = localRomScanner,
                        launchCoordinator = launchCoordinator,
                        saveSyncEngine = saveSyncEngine,
                    )
                companionRuntime.pcInputDispatcher.syncConfiguredState(companionRuntime.sessionBus)
                postBanner(msg, isError = isError)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    /**
     * [launchIn3dSbs] = null lets the 2D-default/3D SBS policy decide (and prompt when needed);
     * an explicit value is the user's answer from the pre-launch dialog.
     */
    fun launchGame(
        game: GameItem,
        @Suppress("UNUSED_PARAMETER") onLaunchIntent: (Intent) -> Unit,
        launchIn3dSbs: Boolean? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val xr = companionRuntime.xrSession
            val use3d =
                when (if (launchIn3dSbs != null || !game.isInstalled) null else xr.resolveLaunch(game)) {
                    Launch3dResolution.PROMPT_USER -> {
                        xr.requestPrompt(game)
                        return@launch
                    }
                    Launch3dResolution.LAUNCH_3D_SBS -> true
                    else -> launchIn3dSbs == true
                }
            val ultraWideUuid = if (use3d) null else xr.ultraWideAppUuidOrNull()
            val prefs = themeRepository.observePreferences().first()
            if (prefs.baseRomTreeUri != null && launchCoordinator.privateRomMover.isPrivate(game.localPath)) {
                postBanner("Moving ${game.title} to your ROM folder...")
            }
            when (
                val result =
                    launchCoordinator.launchGame(
                        game = game,
                        ultraWideConfiguredUuid = ultraWideUuid,
                        allowRootSaves = prefs.allowRootSaves,
                        allowShizukuSaves = prefs.allowShizukuSaves,
                        isRaHardcoreActive = prefs.raHardcoreGuard,
                    )
            ) {
                is LaunchActionResult.LaunchIntent -> {
                    playSessionTracker.startSession(game)
                    val targetPackage = result.intent.component?.packageName ?: result.intent.`package`
                    result.bannerMessage?.let { postBanner(it) }
                    companionRuntime.externalLaunchCoordinator.launchGame(
                        game = game,
                        intent = result.intent,
                        targetPackage = targetPackage,
                        use3dSbs = use3d,
                    )
                }
                is LaunchActionResult.Info -> postBanner(result.message)
                is LaunchActionResult.Error -> postBanner(result.message, isError = true)
                LaunchActionResult.NeedsRomFolder -> romFolderPrompt.request(game, launchIn3dSbs)
            }
        }
    }

    fun offloadLocalRom(
        gameId: String? = null,
        canonicalSlug: String? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            when {
                gameId != null -> {
                    val ok = rommSyncRepository.deleteLocalRom(gameId, preserveSaves = true)
                    postBanner(
                        if (ok) "Offloaded ROM (saves, playtime & metadata kept)." else "No local ROM found to offload.",
                        isError = !ok,
                    )
                }
                canonicalSlug != null -> {
                    val targets =
                        allGames.value.filter {
                            it.isInstalled &&
                                PlatformCanonicalizer.canonicalSlug(it.platformSlug) == canonicalSlug &&
                                it.sourceType != dev.odindeck.launcher.core.model.SourceType.ANDROID_APP
                        }
                    val count = targets.count { rommSyncRepository.deleteLocalRom(it.id, preserveSaves = true) }
                    val (displayName, _) = PlatformCanonicalizer.displayNameAndAbbreviation(canonicalSlug)
                    postBanner(
                        if (count > 0) {
                            "Offloaded $count $displayName ROM${if (count == 1) "" else "s"} (saves kept)."
                        } else {
                            "No local $displayName ROMs found."
                        },
                        isError = count == 0,
                    )
                }
            }
        }
    }

    fun resetCustomSystemIcon(platform: PlatformItem) {
        viewModelScope.launch(ioDispatcher) {
            dev.odindeck.launcher.ui.systems.SystemIconCatalog
                .deleteCustomIconFile(platform.customIconPath)
            val targetSlug = PlatformCanonicalizer.canonicalSlug(platform.fsSlug.ifBlank { platform.slug })
            val matchingIds =
                platformDao
                    .getAll()
                    .filter { PlatformCanonicalizer.canonicalSlug(it.fsSlug.ifBlank { it.slug }) == targetSlug }
                    .map { it.id }
            if (matchingIds.isNotEmpty()) {
                platformDao.updateCustomIconForIds(matchingIds, null)
            } else {
                platformDao.updateCustomIcon(platform.id, null)
            }
            postBanner("Restored default icon for ${platform.name}.")
        }
    }

    fun updateGameFlag(
        game: GameItem,
        toggleFavorite: Boolean = false,
        toggleHidden: Boolean = false,
        metadata: dev.odindeck.launcher.ui.detail.EditableGameMetadata? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            if (toggleFavorite) gameDao.setFavorite(game.id, !game.isFavorite)
            if (toggleHidden) gameDao.setHidden(game.id, !game.isHidden)
            if (metadata != null) {
                val existing = gameDao.getById(game.id) ?: return@launch
                gameDao.upsert(
                    existing.copy(
                        title = metadata.title,
                        sortTitle = metadata.sortTitle,
                        titleEdited =
                            existing.titleEdited ||
                                metadata.title != existing.title ||
                                metadata.sortTitle != existing.sortTitle,
                        summary = metadata.summary,
                        summaryEdited = existing.summaryEdited || metadata.summary != existing.summary,
                        completionStatus = metadata.completionStatus.name,
                        developer = metadata.developer,
                        publisher = metadata.publisher,
                        releaseYear = metadata.releaseYear,
                        genres = metadata.genres,
                        rating = metadata.rating,
                        clearLogoUrl = metadata.clearLogoUrl,
                        customCoverPath = metadata.customCoverPath,
                        customHeroPath = metadata.customHeroPath,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                postBanner("Saved metadata for ${metadata.title}")
            }
        }
    }

    fun togglePlatformFavorite(platform: PlatformItem) {
        val slug = PlatformCanonicalizer.canonicalSlug(platform.fsSlug.ifBlank { platform.slug })
        viewModelScope.launch(ioDispatcher) {
            themeRepository.updatePreferences { prefs ->
                val next =
                    if (slug in prefs.favoritePlatformSlugs) {
                        prefs.favoritePlatformSlugs - slug
                    } else {
                        prefs.favoritePlatformSlugs + slug
                    }
                prefs.copy(favoritePlatformSlugs = next)
            }
        }
    }

    fun setCompletionStatus(
        gameId: String,
        status: CompletionStatus,
    ) {
        viewModelScope.launch(ioDispatcher) {
            gameDao.setCompletionStatus(gameId, status.name)
            postBanner("Status updated: ${status.label}")
        }
    }

    fun createCollection(
        name: String,
        initialGameId: String? = null,
    ) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch(ioDispatcher) {
            val now = System.currentTimeMillis()
            val id = "col_${UUID.randomUUID()}"
            collectionDao.upsertCollection(
                CollectionEntity(
                    id = id,
                    name = trimmed,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            if (!initialGameId.isNullOrBlank()) {
                collectionDao.addGameToCollection(CollectionGameCrossRef(collectionId = id, gameId = initialGameId))
            }
            postBanner("Created collection \"$trimmed\".")
        }
    }

    fun renameCollection(
        collectionId: String,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch(ioDispatcher) {
            collectionDao.renameCollection(collectionId, trimmed, System.currentTimeMillis())
            postBanner("Renamed collection to \"$trimmed\".")
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch(ioDispatcher) {
            collectionDao.deleteCollectionGames(collectionId)
            collectionDao.deleteCollection(collectionId)
            if (_filterState.value.collectionId == collectionId) {
                _filterState.value = _filterState.value.copy(collectionId = null)
            }
            postBanner("Collection deleted.")
        }
    }

    fun toggleGameInCollection(
        collectionId: String,
        gameId: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val exists = collectionDao.isGameInCollection(collectionId, gameId) > 0
            if (exists) {
                collectionDao.removeGameFromCollection(collectionId, gameId)
            } else {
                collectionDao.addGameToCollection(CollectionGameCrossRef(collectionId = collectionId, gameId = gameId))
            }
        }
    }

    val emulatorRepository: dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
        get() = launchCoordinator.emulatorRepository

    val maxConcurrentRommDownloads: StateFlow<Int>
        get() = launchCoordinator.maxConcurrentRommDownloads

    fun manageDownload(
        taskId: String,
        action: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            when (action) {
                "pause" -> launchCoordinator.pauseDownload(taskId)
                "resume" -> launchCoordinator.resumeDownload(taskId)
                "prioritize" -> launchCoordinator.prioritizeDownload(taskId)
                "cancel" -> launchCoordinator.cancelDownload(taskId)
                "clear_finished" -> downloadEngine.clearFinishedTasks()
                "remove" -> downloadEngine.removeFinishedTask(taskId)
                "set_max_concurrent" -> taskId.toIntOrNull()?.let { launchCoordinator.setMaxConcurrentRommDownloads(it) }
            }
        }
    }

    /** With a [conflict], applies [resolution], or leaves both saves alone for now if that is null. */
    fun syncSaves(
        allowRoot: Boolean,
        allowShizuku: Boolean,
        conflict: SaveConflict? = null,
        resolution: ConflictResolution? = null,
        game: GameItem? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            if (conflict != null && resolution == null) {
                saveSyncEngine.postponeConflict()
                postBanner("Both saves were kept as they are. You'll be asked again at the next sync.")
                return@launch
            }
            if (conflict != null && resolution != null) {
                val outcome = saveSyncEngine.resolveConflict(conflict, resolution, allowRoot, allowShizuku)
                val (msg, isError) = formatConflictResolutionBanner(outcome)
                postBanner(msg, isError = isError)
                return@launch
            }
            if (game != null) {
                val outcome =
                    saveSyncEngine.bootstrapAndSyncGame(
                        game = game,
                        direction = SyncDirection.BIDIRECTIONAL,
                        allowRoot = allowRoot,
                        allowShizuku = allowShizuku,
                    )
                val (msg, isError) = formatSaveSyncBanner(game.title, outcome)
                postBanner(msg, isError = isError)
                saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
            } else {
                val count = saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
                postBanner(if (count > 0) "Synced $count pending cloud save(s)." else "Cloud saves are up to date.")
            }
        }
    }

    fun wakePcHost() {
        viewModelScope.launch(ioDispatcher) {
            postBanner("Sending Wake-on-LAN magic packet...")
            when (val res = launchCoordinator.wakePcHost()) {
                is LaunchActionResult.Info -> postBanner(res.message)
                is LaunchActionResult.Error -> postBanner(res.message, isError = true)
                is LaunchActionResult.LaunchIntent, LaunchActionResult.NeedsRomFolder -> Unit
            }
        }
    }

    fun performArtwork(action: ArtworkCommand) {
        viewModelScope.launch(ioDispatcher) {
            runArtworkCommand(
                action = action,
                scraperRepository = scraperRepository,
                onCandidates = { _artworkCandidates.value = it },
                onSyncing = { _isSyncing.value = it },
                onBanner = ::postBanner,
            )
        }
    }

    fun dispatchScrape(command: ScrapeCommand) {
        libraryScrapeJob?.cancel()
        if (command == ScrapeCommand.Cancel) {
            libraryScrapeJob = null
            _libraryScrapeProgress.value = LibraryScrapeProgress(isRunning = false)
            return
        }
        libraryScrapeJob =
            viewModelScope.launch(ioDispatcher) {
                runScrapeCommand(
                    command = command,
                    gamesSnapshot = allGames.value,
                    scraperRepository = scraperRepository,
                    onProgress = { _libraryScrapeProgress.value = it },
                    onBanner = ::postBanner,
                )
            }
    }

    fun refreshRaForGame(game: GameItem) {
        viewModelScope.launch(ioDispatcher) {
            val enabledPlugins = themeRepository.observePreferences().first().enabledPluginIds
            if (PluginId.RETROACHIEVEMENTS !in enabledPlugins) {
                postBanner("RetroAchievements is disabled in Plugins.")
                return@launch
            }
            val raId = game.raGameId ?: return@launch
            raRepository.refreshGameProgress(raId, game.raHashMatched)
        }
    }

    val freeStorageBytes: StateFlow<Long> =
        combine(
            themeRepository.observePreferences().map { it.baseRomTreeUri }.distinctUntilChanged(),
            downloads,
        ) { treeUriStr, _ ->
            val fallbackDir = rommSyncRepository.romsRootDir()
            if (!treeUriStr.isNullOrBlank()) {
                diskSpaceGuard.availableBytesForSafTree(Uri.parse(treeUriStr), fallbackDir)
            } else {
                diskSpaceGuard.availableBytes(fallbackDir)
            }
        }.flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun postBanner(
        message: String? = null,
        isError: Boolean = false,
    ) {
        _statusBanner.value = message?.let { StatusBanner(id = System.nanoTime(), message = it, isError = isError) }
    }
}

internal fun formatSaveSyncBanner(
    gameTitle: String,
    outcome: SaveSyncOutcome,
): Pair<String, Boolean> =
    when (outcome) {
        SaveSyncOutcome.UpToDate -> "$gameTitle saves are up to date." to false
        is SaveSyncOutcome.Uploaded -> "Uploaded cloud save for $gameTitle." to false
        is SaveSyncOutcome.Downloaded -> "Downloaded latest cloud save for $gameTitle." to false
        is SaveSyncOutcome.ConflictDetected -> "Save conflict detected for $gameTitle." to false
        is SaveSyncOutcome.QueuedOffline -> "$gameTitle save will upload at the next sync. ${outcome.reason}" to false
        is SaveSyncOutcome.BlockedByHardcore -> outcome.reason to true
        is SaveSyncOutcome.Failed -> outcome.message to true
    }

internal fun formatConflictResolutionBanner(outcome: SaveSyncOutcome): Pair<String, Boolean> =
    when (outcome) {
        is SaveSyncOutcome.Uploaded -> "Kept this device's save and uploaded it." to false
        is SaveSyncOutcome.Downloaded -> "Now using the server's save." to false
        is SaveSyncOutcome.ConflictDetected -> "The server's save changed again. Choose once more." to true
        is SaveSyncOutcome.QueuedOffline -> "Not resolved yet: ${outcome.reason}" to true
        is SaveSyncOutcome.BlockedByHardcore -> outcome.reason to true
        is SaveSyncOutcome.Failed -> outcome.message to true
        SaveSyncOutcome.UpToDate -> "Saves are up to date." to false
    }

internal fun clearLibrarySearchQuery(filter: FilterState): FilterState = if (filter.query.isBlank()) filter else filter.copy(query = "")

internal fun shouldClearLibrarySearchOnNav(
    previous: ConsoleNavState,
    updated: ConsoleNavState,
): Boolean {
    val prevDest = previous.currentDestination
    val nextDest = updated.currentDestination
    if (prevDest == nextDest || nextDest is TabDestination.GameDetail) return false
    val prevIsLibrary =
        prevDest is TabDestination.SystemCatalog ||
            (prevDest is TabDestination.Root && prevDest.tab == ConsoleTab.ALL_GAMES)
    return prevIsLibrary
}

internal fun clearMediaSearchQuery(
    filter: dev.odindeck.launcher.ui.jellyfin.MediaFilterState,
): dev.odindeck.launcher.ui.jellyfin.MediaFilterState = if (filter.query.isBlank()) filter else filter.copy(query = "")

internal fun shouldResetMediaFilterOnNav(
    previous: ConsoleNavState,
    updated: ConsoleNavState,
): Boolean =
    (previous.activeTab == ConsoleTab.MEDIA && updated.activeTab != ConsoleTab.MEDIA) ||
        (previous.activeTab == ConsoleTab.MEDIA && updated.activeTab == ConsoleTab.MEDIA && previous.mediaSubTab != updated.mediaSubTab)

internal fun shouldClearSeerrSearchOnNav(
    previous: ConsoleNavState,
    updated: ConsoleNavState,
): Boolean =
    (previous.activeTab == ConsoleTab.DISCOVER && updated.activeTab != ConsoleTab.DISCOVER) ||
        (
            previous.activeTab == ConsoleTab.DISCOVER &&
                updated.activeTab == ConsoleTab.DISCOVER &&
                previous.discoverSubTab != updated.discoverSubTab &&
                updated.discoverSubTab != dev.odindeck.launcher.ui.discover.DiscoverSubTab.MOVIES_TV
        )

internal fun shouldClearRedumpSearchOnNav(
    previous: ConsoleNavState,
    updated: ConsoleNavState,
): Boolean =
    (previous.activeTab == ConsoleTab.DISCOVER && updated.activeTab != ConsoleTab.DISCOVER) ||
        (
            previous.activeTab == ConsoleTab.DISCOVER &&
                updated.activeTab == ConsoleTab.DISCOVER &&
                previous.discoverSubTab != updated.discoverSubTab &&
                updated.discoverSubTab != dev.odindeck.launcher.ui.discover.DiscoverSubTab.ROMS
        )

internal fun LauncherViewModel.bindCommandHost(hostId: String) {
    commandHostId = hostId
}
