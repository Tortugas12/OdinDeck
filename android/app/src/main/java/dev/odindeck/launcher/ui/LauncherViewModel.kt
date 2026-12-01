package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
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
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.session.LaunchActionResult
import dev.odindeck.launcher.data.session.PlaySessionTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeLibraryStats(
    val totalPlaytimeSeconds: Long = 0L,
    val installedCount: Int = 0,
    val totalGamesCount: Int = 0,
    val favoriteGamesCount: Int = 0,
    val pinnedAppsCount: Int = 0,
    val raEarnedCount: Int = 0,
) {
    val totalFavoritesCount: Int get() = favoriteGamesCount + pinnedAppsCount

    companion object {
        fun aggregate(
            games: List<GameItem>,
            pinnedAppsCount: Int = 0,
        ): HomeLibraryStats =
            HomeLibraryStats(
                totalPlaytimeSeconds = games.sumOf { it.playtimeSeconds.coerceAtLeast(0L) },
                installedCount = games.count { it.isInstalled },
                totalGamesCount = games.size,
                favoriteGamesCount = games.count { it.isFavorite },
                pinnedAppsCount = pinnedAppsCount.coerceAtLeast(0),
                raEarnedCount = games.sumOf { it.raEarnedCount.coerceAtLeast(0) },
            )
    }
}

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
    ) : ViewModel() {
        private val platformDao = db.platformDao()
        private val gameDao = db.gameDao()
        private val downloadTaskDao = db.downloadTaskDao()

        val platforms: StateFlow<List<PlatformItem>> =
            combine(
                platformDao.observeAll(),
                gameDao.observeAllVisible(),
            ) { rawPlatforms, rawGames ->
                PlatformCanonicalizer.mergePlatforms(
                    platforms = rawPlatforms.map { it.toDomain() },
                    games = rawGames.map { it.toDomain() },
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val recentGames: StateFlow<List<GameItem>> =
            gameDao
                .observeRecent(12)
                .map { list -> list.map { it.toDomain() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val allGames: StateFlow<List<GameItem>> =
            gameDao
                .observeAllVisible()
                .map { list -> list.map { it.toDomain() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val favoriteGames: StateFlow<List<GameItem>> =
            gameDao
                .observeFavorites()
                .map { list -> list.map { it.toDomain() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val homeStats: StateFlow<HomeLibraryStats> =
            allGames
                .map { games -> HomeLibraryStats.aggregate(games) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLibraryStats())

        val downloads: StateFlow<List<DownloadTaskEntity>> =
            downloadTaskDao
                .observeAll()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val liveDownloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadEngine.liveProgress
        val activeSaveConflict: StateFlow<SaveConflict?> = saveSyncEngine.activeConflict

        private val _selectedPlatformId = MutableStateFlow<String?>(null)
        val selectedPlatformId: StateFlow<String?> = _selectedPlatformId.asStateFlow()

        private val _filterState = MutableStateFlow(FilterState())
        val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

        val filteredPlatformGames: StateFlow<List<GameItem>> =
            combine(
                _selectedPlatformId,
                platformDao.observeAll(),
                gameDao.observeAllVisible(),
                _filterState,
            ) { selectedId, rawPlatforms, rawGames, filter ->
                val domainGames = rawGames.map { it.toDomain() }
                val scoped =
                    when {
                        selectedId.isNullOrBlank() -> domainGames
                        selectedId == PlayniteBridgeClient.PC_PLATFORM_ID ->
                            domainGames.filter { it.platformId == selectedId }
                        else -> {
                            val canonicalSlug =
                                PlatformCanonicalizer.resolveCanonicalSlugForPlatformId(
                                    platformId = selectedId,
                                    platforms = rawPlatforms.map { it.toDomain() },
                                )
                            PlatformCanonicalizer.mergeGamesForCanonicalPlatform(canonicalSlug, domainGames)
                        }
                    }
                ParsingUtils.applyFilterAndSort(scoped, filter)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val allFilteredGames: StateFlow<List<GameItem>> =
            combine(
                gameDao.observeAllVisible(),
                _filterState,
            ) { entities, filter ->
                ParsingUtils.applyFilterAndSort(entities.map { it.toDomain() }, filter)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val streamingGames: StateFlow<List<GameItem>> =
            combine(
                gameDao.observeByPlatform(PlayniteBridgeClient.PC_PLATFORM_ID),
                _filterState,
            ) { entities, filter ->
                ParsingUtils.applyFilterAndSort(entities.map { it.toDomain() }, filter)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

        fun observeGame(gameId: String): Flow<GameItem?> = gameDao.observeById(gameId).map { it?.toDomain() }

        fun observeAchievements(raGameId: Int?): Flow<List<RetroAchievementEntity>> =
            if (raGameId != null) raRepository.observeAchievements(raGameId) else flowOf(emptyList())

        fun selectPlatform(platformId: String?) {
            _selectedPlatformId.value = platformId
        }

        fun updateFilter(filter: FilterState) {
            _filterState.value = filter
        }

        fun updateFocusedHero(url: String?) {
            _heroUrl.value = url
        }

        fun updateFocusedGame(game: GameItem?) {
            _focusedGame.value = game
            if (game != null) {
                _heroUrl.value = game.effectiveHero ?: game.effectiveCover
            }
        }

        fun clearStatusMessage() {
            _statusBanner.value = null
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
                    emitBanner("Played ${completed.title} ($duration)$syncSuffix")
                }
            }
        }

        fun scanLocalRoms() {
            viewModelScope.launch(Dispatchers.IO) {
                _isSyncing.value = true
                localRomScanner
                    .scanBaseRomFolder()
                    .onSuccess { summary ->
                        emitBanner(
                            "Scanned ${summary.scannedFiles} local ROMs " +
                                "(${summary.standaloneLocalGames} standalone, ${summary.matchedRommGames} matched to RomM)",
                        )
                    }.onFailure { err ->
                        emitBanner(err.message ?: "Local ROM scan failed.", isError = true)
                    }
                _isSyncing.value = false
            }
        }

        fun syncAllLibraries(
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                _isSyncing.value = true
                val messages = mutableListOf<String>()
                var hadError = false
                rommSyncRepository
                    .syncFullCatalog()
                    .onSuccess { messages.add("RomM: ${it.romCount} ROMs") }
                    .onFailure {
                        hadError = true
                        messages.add("RomM: ${it.message}")
                    }
                localRomScanner
                    .scanBaseRomFolder()
                    .onSuccess { if (it.scannedFiles > 0) messages.add("Local: ${it.scannedFiles} ROMs") }
                launchCoordinator
                    .syncPcLibrary()
                    .onSuccess { messages.add("PC: $it games") }
                saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
                emitBanner(messages.joinToString(" • ").ifBlank { "Sync complete" }, isError = hadError && messages.size == 1)
                _isSyncing.value = false
            }
        }

        fun launchOrDownloadGame(
            game: GameItem,
            onLaunchIntent: (Intent) -> Unit,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                when (val result = launchCoordinator.launchOrDownload(game)) {
                    is LaunchActionResult.LaunchIntent -> {
                        playSessionTracker.startSession(game)
                        result.bannerMessage?.let { emitBanner(it) }
                        onLaunchIntent(result.intent)
                    }
                    is LaunchActionResult.Info -> emitBanner(result.message)
                    is LaunchActionResult.Error -> emitBanner(result.message, isError = true)
                }
            }
        }

        fun deleteLocalRom(gameId: String) {
            viewModelScope.launch(Dispatchers.IO) {
                val ok = rommSyncRepository.deleteLocalRom(gameId, preserveSaves = true)
                emitBanner(if (ok) "Local ROM removed (kept in RomM)." else "No local ROM found.", isError = !ok)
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
                emitBanner("Restored default icon for ${platform.name}.")
            }
        }

        fun toggleFavorite(game: GameItem) {
            viewModelScope.launch(Dispatchers.IO) { gameDao.setFavorite(game.id, !game.isFavorite) }
        }

        fun toggleHidden(game: GameItem) {
            viewModelScope.launch(Dispatchers.IO) { gameDao.setHidden(game.id, !game.isHidden) }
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

        fun resolveSaveConflict(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                saveSyncEngine.resolveConflict(conflict, resolution, allowRoot, allowShizuku)
                emitBanner("Save conflict resolved ($resolution).")
            }
        }

        fun flushSavesNow(
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
                emitBanner("Synced pending cloud saves.")
            }
        }

        fun wakePcHost() {
            viewModelScope.launch(Dispatchers.IO) {
                emitBanner("Sending Wake-on-LAN magic packet...")
                when (val res = launchCoordinator.wakePcHost()) {
                    is LaunchActionResult.Info -> emitBanner(res.message)
                    is LaunchActionResult.Error -> emitBanner(res.message, isError = true)
                    is LaunchActionResult.LaunchIntent -> Unit
                }
            }
        }

        fun searchArtwork(
            game: GameItem,
            kind: ArtworkKind,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                _artworkCandidates.value = scraperRepository.searchArtworkCandidates(game, kind)
            }
        }

        fun applyArtwork(
            gameId: String,
            candidate: ArtworkCandidate,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                scraperRepository
                    .applyArtworkSelection(gameId, candidate)
                    .onSuccess { emitBanner("Artwork updated.") }
                    .onFailure { emitBanner(it.message ?: "Artwork download failed.", isError = true) }
            }
        }

        fun refreshRaForGame(game: GameItem) {
            val raId = game.raGameId ?: return
            viewModelScope.launch(Dispatchers.IO) { raRepository.refreshGameProgress(raId, game.raHashMatched) }
        }

        fun freeStorageBytes(): Long = diskSpaceGuard.availableBytes(rommSyncRepository.romsRootDir())

        private fun emitBanner(
            message: String,
            isError: Boolean = false,
        ) {
            _statusBanner.value = StatusBanner(id = System.nanoTime(), message = message, isError = isError)
        }
    }
