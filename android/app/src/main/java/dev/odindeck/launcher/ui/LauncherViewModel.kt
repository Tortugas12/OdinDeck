package dev.odindeck.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionRuntime
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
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
import dev.odindeck.launcher.data.download.RomDownloadEngine
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.LocalRomScanner
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.session.LaunchActionResult
import dev.odindeck.launcher.data.session.PlaySessionTracker
import dev.odindeck.launcher.data.theme.ThemePackRepository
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
import kotlinx.coroutines.withContext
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

internal fun LauncherViewModel.observeGamePlatformSlug(gameId: String): Flow<String?> =
    observeGame(gameId).map { it?.platformSlug }.distinctUntilChanged()

@HiltViewModel
class LauncherViewModel
    @Inject
    constructor(
        db: OdinDeckDatabase,
        private val rommSyncRepository: RommSyncRepository,
        private val localRomScanner: LocalRomScanner,
        private val launchCoordinator: GameLaunchCoordinator,
        private val playSessionTracker: PlaySessionTracker,
        downloadEngine: RomDownloadEngine,
        private val saveSyncEngine: SaveSyncEngine,
        private val diskSpaceGuard: DiskSpaceGuard,
        private val raRepository: RetroAchievementsRepository,
        private val scraperRepository: ArtworkScraperRepository,
        private val themeRepository: ThemePackRepository,
        internal val usbAnywhereClient: dev.odindeck.launcher.data.pc.UsbAnywhereClient,
        val companionRuntime: CompanionRuntime,
    ) : ViewModel() {
        private val platformDao = db.platformDao()
        private val gameDao = db.gameDao()
        private val downloadTaskDao = db.downloadTaskDao()
        private val collectionDao = db.collectionDao()

        private val _companionEffects = MutableSharedFlow<CompanionHostEffect>(extraBufferCapacity = 8)
        val companionEffects: SharedFlow<CompanionHostEffect> = _companionEffects.asSharedFlow()

        internal var commandHostId: String = CompanionSessionBus.COMMAND_HOST_MAIN

        init {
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
                            viewModelScope.launch(Dispatchers.IO) {
                                val port = companionRuntime.sessionBus.state.value.retroArchPort
                                val ok = companionRuntime.retroArchUdpClient.sendCommand(cmd.command, port)
                                if (!ok) postBanner("RetroArch UDP offline on port $port", isError = true)
                            }
                        is CompanionCommand.SendPcHotkey ->
                            viewModelScope.launch(Dispatchers.IO) {
                                companionRuntime.orchestrator.dispatchPcInputCommand("input keyevent ${cmd.hotkey.keyEventCode}")
                            }
                        is CompanionCommand.SendPcTrackpadDelta ->
                            if (kotlin.math.abs(cmd.dx) + kotlin.math.abs(cmd.dy) >= 6f) {
                                viewModelScope.launch(Dispatchers.IO) {
                                    val x2 = (960 + cmd.dx.toInt()).coerceIn(0, 1920)
                                    val y2 = (540 + cmd.dy.toInt()).coerceIn(0, 1080)
                                    companionRuntime.orchestrator.dispatchPcInputCommand("input swipe 960 540 $x2 $y2 30")
                                }
                            }
                        is CompanionCommand.SendPcClick ->
                            viewModelScope.launch(Dispatchers.IO) {
                                val shellCmd = if (cmd.rightClick) "input keyevent 111" else "input tap 960 540"
                                companionRuntime.orchestrator.dispatchPcInputCommand(shellCmd)
                            }
                        CompanionCommand.WakePc -> wakePcHost()
                        CompanionCommand.ReturnToLauncher -> {
                            companionRuntime.orchestrator.endExternalDisplaySession()
                            _companionEffects.tryEmit(CompanionHostEffect.ReturnToLauncher)
                        }
                        CompanionCommand.ToggleBlackout -> companionRuntime.orchestrator.toggleBlackout()
                        CompanionCommand.ToggleDim -> companionRuntime.orchestrator.toggleDim()
                        CompanionCommand.WakeFromYield -> companionRuntime.orchestrator.wakeFromYield()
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
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val allGames: StateFlow<List<GameItem>> =
            combine(
                gameDao.observeAllVisible(),
                enabledPluginIdsFlow,
            ) { rawGames, enabledPlugins ->
                rawGames
                    .map { it.toDomain() }
                    .filter { PluginRegistry.isGameVisible(it, enabledPlugins) }
            }.flowOn(Dispatchers.Default)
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
            }.flowOn(Dispatchers.Default)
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
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val statsSnapshot: StateFlow<StatsDashboardSnapshot> =
            combine(allGames, platforms) { games, plats ->
                SmartCollectionEvaluator.buildStatsSnapshot(games, plats)
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsDashboardSnapshot())

        val homeStats: StateFlow<HomeLibraryStats> =
            combine(allGames, favoritePlatforms) { games, favPlatforms ->
                HomeLibraryStats.aggregate(games = games, favoritePlatformsCount = favPlatforms.size)
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLibraryStats())

        val downloads: StateFlow<List<DownloadTaskEntity>> =
            downloadTaskDao
                .observeAll()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val liveDownloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadEngine.liveProgress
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
                allGames,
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
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val allFilteredGames: StateFlow<List<GameItem>> =
            combine(
                allGames,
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
            }.flowOn(Dispatchers.Default)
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
            _selectedPlatformId.value = platformId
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
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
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
            onLaunchIntent: (Intent) -> Unit,
            launchIn3dSbs: Boolean? = null,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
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
                when (val result = launchCoordinator.launchGame(game, ultraWideUuid)) {
                    is LaunchActionResult.LaunchIntent -> {
                        playSessionTracker.startSession(game)
                        val targetPackage = result.intent.component?.packageName ?: result.intent.`package`
                        result.bannerMessage?.let { postBanner(it) }
                        xr.prepareSbsBeforeLaunch(use3d)
                        companionRuntime.orchestrator.resolveGameLaunchDisplayId()?.let {
                            result.intent.putExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID, it)
                        }
                        withContext(Dispatchers.Main) {
                            companionRuntime.orchestrator.enterInGameMode(game, targetPackage, use3d)
                            onLaunchIntent(result.intent)
                        }
                    }
                    is LaunchActionResult.Info -> postBanner(result.message)
                    is LaunchActionResult.Error -> postBanner(result.message, isError = true)
                }
            }
        }

        fun offloadLocalRom(
            gameId: String? = null,
            canonicalSlug: String? = null,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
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
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (toggleFavorite) gameDao.setFavorite(game.id, !game.isFavorite)
                if (toggleHidden) gameDao.setHidden(game.id, !game.isHidden)
            }
        }

        fun togglePlatformFavorite(platform: PlatformItem) {
            val slug = PlatformCanonicalizer.canonicalSlug(platform.fsSlug.ifBlank { platform.slug })
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
                collectionDao.renameCollection(collectionId, trimmed, System.currentTimeMillis())
                postBanner("Renamed collection to \"$trimmed\".")
            }
        }

        fun deleteCollection(collectionId: String) {
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
                val exists = collectionDao.isGameInCollection(collectionId, gameId) > 0
                if (exists) {
                    collectionDao.removeGameFromCollection(collectionId, gameId)
                } else {
                    collectionDao.addGameToCollection(CollectionGameCrossRef(collectionId = collectionId, gameId = gameId))
                }
            }
        }

        fun manageDownload(
            taskId: String,
            action: String,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                when (action) {
                    "pause" -> launchCoordinator.pauseDownload(taskId)
                    "resume" -> launchCoordinator.resumeDownload(taskId)
                    "cancel" -> launchCoordinator.cancelDownload(taskId)
                }
            }
        }

        fun syncSaves(
            allowRoot: Boolean,
            allowShizuku: Boolean,
            conflict: SaveConflict? = null,
            resolution: ConflictResolution? = null,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (conflict != null && resolution != null) {
                    saveSyncEngine.resolveConflict(conflict, resolution, allowRoot, allowShizuku)
                    postBanner("Save conflict resolved ($resolution).")
                } else {
                    saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
                    postBanner("Synced pending cloud saves.")
                }
            }
        }

        fun wakePcHost() {
            viewModelScope.launch(Dispatchers.IO) {
                postBanner("Sending Wake-on-LAN magic packet...")
                when (val res = launchCoordinator.wakePcHost()) {
                    is LaunchActionResult.Info -> postBanner(res.message)
                    is LaunchActionResult.Error -> postBanner(res.message, isError = true)
                    is LaunchActionResult.LaunchIntent -> Unit
                }
            }
        }

        fun performArtwork(action: ArtworkCommand) {
            viewModelScope.launch(Dispatchers.IO) {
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
                viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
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
            }.flowOn(Dispatchers.IO)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

        fun postBanner(
            message: String? = null,
            isError: Boolean = false,
        ) {
            _statusBanner.value = message?.let { StatusBanner(id = System.nanoTime(), message = it, isError = isError) }
        }
    }

internal fun LauncherViewModel.bindCommandHost(hostId: String) {
    commandHostId = hostId
}
