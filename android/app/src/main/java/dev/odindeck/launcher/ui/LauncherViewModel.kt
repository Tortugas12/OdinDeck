package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadQueueManager
import dev.odindeck.launcher.data.download.RomDownloadEngine
import dev.odindeck.launcher.data.emulator.EmulatorIntentBuilder
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.ArtemisLauncher
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.pc.WakeOnLanSender
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LauncherViewModel
    @Inject
    constructor(
        db: OdinDeckDatabase,
        private val rommSyncRepository: RommSyncRepository,
        private val downloadQueueManager: DownloadQueueManager,
        downloadEngine: RomDownloadEngine,
        private val saveSyncEngine: SaveSyncEngine,
        private val diskSpaceGuard: DiskSpaceGuard,
        private val raRepository: RetroAchievementsRepository,
        private val playniteClient: PlayniteBridgeClient,
        private val artemisLauncher: ArtemisLauncher,
        private val wolSender: WakeOnLanSender,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val emulatorIntentBuilder: EmulatorIntentBuilder,
        private val scraperRepository: ArtworkScraperRepository,
    ) : ViewModel() {
        private val platformDao = db.platformDao()
        private val gameDao = db.gameDao()
        private val downloadTaskDao = db.downloadTaskDao()
        private val serverConfigDao = db.serverConfigDao()

        val platforms: StateFlow<List<PlatformItem>> =
            platformDao
                .observeAll()
                .map { list -> list.map { it.toDomain() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val recentGames: StateFlow<List<GameItem>> =
            gameDao
                .observeRecent(12)
                .map { list -> list.map { it.toDomain() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
                _selectedPlatformId.flatMapLatest { id ->
                    if (id.isNullOrBlank()) gameDao.observeAllVisible() else gameDao.observeByPlatform(id)
                },
                _filterState,
            ) { entities, filter ->
                ParsingUtils.applyFilterAndSort(entities.map { it.toDomain() }, filter)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        private val _heroUrl = MutableStateFlow<String?>(null)
        val heroUrl: StateFlow<String?> = _heroUrl.asStateFlow()

        private val _statusMessage = MutableStateFlow<String?>(null)
        val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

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

        fun clearStatusMessage() {
            _statusMessage.value = null
        }

        fun syncAllLibraries(
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                _isSyncing.value = true
                val messages = mutableListOf<String>()
                rommSyncRepository
                    .syncFullCatalog()
                    .onSuccess { messages.add("RomM: ${it.romCount} ROMs across ${it.platformCount} systems") }
                    .onFailure { messages.add("RomM: ${it.message}") }
                playniteClient
                    .syncPcLibrary()
                    .onSuccess { messages.add("PC/Playnite: $it games") }
                saveSyncEngine.flushPendingUploads(allowRoot, allowShizuku)
                _statusMessage.value = messages.joinToString(" • ").ifBlank { "Sync complete" }
                _isSyncing.value = false
            }
        }

        fun launchOrDownloadGame(
            game: GameItem,
            onLaunchIntent: (Intent) -> Unit,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (game.sourceType == SourceType.PLAYNITE_PC) {
                    handlePcGameAction(game, onLaunchIntent)
                } else {
                    handleRomGameAction(game, onLaunchIntent)
                }
            }
        }

        fun deleteLocalRom(gameId: String) {
            viewModelScope.launch(Dispatchers.IO) {
                val ok = rommSyncRepository.deleteLocalRom(gameId, preserveSaves = true)
                _statusMessage.value = if (ok) "Local ROM removed (kept in RomM)." else "No local ROM found."
            }
        }

        fun toggleFavorite(game: GameItem) {
            viewModelScope.launch(Dispatchers.IO) { gameDao.setFavorite(game.id, !game.isFavorite) }
        }

        fun toggleHidden(game: GameItem) {
            viewModelScope.launch(Dispatchers.IO) { gameDao.setHidden(game.id, !game.isHidden) }
        }

        fun pauseDownload(taskId: String) {
            viewModelScope.launch(Dispatchers.IO) { downloadQueueManager.pauseTask(taskId) }
        }

        fun resumeDownload(taskId: String) {
            viewModelScope.launch(Dispatchers.IO) { downloadQueueManager.resumeTask(taskId) }
        }

        fun cancelDownload(taskId: String) {
            viewModelScope.launch(Dispatchers.IO) { downloadQueueManager.cancelTask(taskId) }
        }

        fun resolveSaveConflict(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            allowRoot: Boolean,
            allowShizuku: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                saveSyncEngine.resolveConflict(conflict, resolution, allowRoot, allowShizuku)
                _statusMessage.value = "Save conflict resolved ($resolution)."
            }
        }

        fun wakePcHost() {
            viewModelScope.launch(Dispatchers.IO) {
                val mac = serverConfigDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO)?.macAddress.orEmpty()
                if (mac.isBlank()) {
                    _statusMessage.value = "Configure your PC MAC address in Settings to use Wake-on-LAN."
                    return@launch
                }
                _statusMessage.value = "Sending Wake-on-LAN magic packet..."
                val online = wolSender.wakeAndPollUntilOnline(mac) { playniteClient.checkHealth().isSuccess }
                _statusMessage.value = if (online) "PC is awake and online!" else "WoL sent; waiting for PC..."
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
                    .onSuccess { _statusMessage.value = "Artwork updated." }
                    .onFailure { _statusMessage.value = it.message ?: "Artwork download failed." }
            }
        }

        fun refreshRaForGame(game: GameItem) {
            val raId = game.raGameId ?: return
            viewModelScope.launch(Dispatchers.IO) { raRepository.refreshGameProgress(raId, game.raHashMatched) }
        }

        fun freeStorageBytes(): Long = diskSpaceGuard.availableBytes(rommSyncRepository.romsRootDir())

        private suspend fun handlePcGameAction(
            game: GameItem,
            onLaunchIntent: (Intent) -> Unit,
        ) {
            when (val result = artemisLauncher.preparePcGameLaunch(game)) {
                is ArtemisLauncher.PcLaunchResult.LaunchedIntent -> {
                    gameDao.recordPlaySession(game.id, System.currentTimeMillis(), 0L)
                    _statusMessage.value =
                        if (result.triggeredInstall) {
                            "Triggered install on PC & opening Artemis..."
                        } else {
                            "Launching ${game.title} via Artemis..."
                        }
                    onLaunchIntent(result.intent)
                }
                is ArtemisLauncher.PcLaunchResult.Error -> _statusMessage.value = result.message
            }
        }

        private suspend fun handleRomGameAction(
            game: GameItem,
            onLaunchIntent: (Intent) -> Unit,
        ) {
            if (!game.isInstalled || game.localPath.isNullOrBlank()) {
                val entity = gameDao.getById(game.id) ?: return
                downloadQueueManager
                    .enqueueRomDownload(entity)
                    .onSuccess { _statusMessage.value = "Queued download: ${game.title}" }
                    .onFailure { _statusMessage.value = it.message ?: "Download failed to queue." }
                return
            }
            val resolved = emulatorRegistry.resolveForGame(game.platformSlug, game.id)
            if (resolved == null || !resolved.isInstalled) {
                _statusMessage.value = "No installed emulator found for ${game.platformSlug}. Configure in Settings."
                return
            }
            val intent = emulatorIntentBuilder.buildLaunchIntent(resolved, File(game.localPath), game.platformSlug)
            if (intent != null) {
                gameDao.recordPlaySession(game.id, System.currentTimeMillis(), 0L)
                onLaunchIntent(intent)
            } else {
                _statusMessage.value = "Could not build launch intent for ${resolved.spec.displayName}."
            }
        }
    }
