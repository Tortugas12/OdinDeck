package dev.odindeck.launcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RommConnectionUiState(
    val isConnected: Boolean = false,
    val baseUrl: String = "",
    val username: String = "",
    val trustSelfSigned: Boolean = true,
    val lastSyncAt: Long = 0L,
    val isChecking: Boolean = false,
    val statusError: String? = null,
)

data class StatusBanner(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val serverConfigDao: ServerConfigDao,
        private val rommAuthManager: RommAuthManager,
        private val rommSyncRepository: RommSyncRepository,
        private val storageRouter: SaveStorageRouter,
        private val raRepository: RetroAchievementsRepository,
        private val apolloClient: ApolloAdminClient,
        private val playniteClient: PlayniteBridgeClient,
        private val emulatorRegistry: EmulatorRegistryRepository,
        private val scraperRepository: ArtworkScraperRepository,
        private val appsRepository: InstalledAppsRepository,
        private val themeRepository: ThemePackRepository,
    ) : ViewModel() {
        val preferences: StateFlow<LauncherPreferences> =
            themeRepository
                .observePreferences()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LauncherPreferences())

        val activeThemePack: StateFlow<ThemePack> =
            preferences
                .map { themeRepository.resolveThemePack(it) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), themeRepository.builtinDark)

        private val rommCheckingFlow = MutableStateFlow(false)
        private val rommErrorFlow = MutableStateFlow<String?>(null)

        val rommConnectionState: StateFlow<RommConnectionUiState> =
            combine(
                serverConfigDao.observeByKey(RommAuthManager.CONFIG_KEY_ROMM),
                rommCheckingFlow,
                rommErrorFlow,
            ) { config, isChecking, error ->
                val hasToken = !rommAuthManager.getStoredToken().isNullOrBlank()
                val connected = config != null && config.isEnabled && config.baseUrl.isNotBlank() && hasToken
                RommConnectionUiState(
                    isConnected = connected,
                    baseUrl = config?.baseUrl.orEmpty(),
                    username = config?.username.orEmpty(),
                    trustSelfSigned = config?.trustSelfSignedCerts ?: true,
                    lastSyncAt = config?.lastSyncAt ?: 0L,
                    isChecking = isChecking,
                    statusError = error,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RommConnectionUiState())

        val pcStreamingConfigured: StateFlow<Boolean> =
            combine(
                serverConfigDao.observeByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE),
                serverConfigDao.observeByKey(ApolloAdminClient.CONFIG_KEY_APOLLO),
            ) { playnite, apollo ->
                (playnite?.isEnabled == true && playnite.hostIp.isNotBlank()) ||
                    (apollo?.isEnabled == true && apollo.hostIp.isNotBlank())
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

        private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
        val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

        private val _detectedEmulators = MutableStateFlow<List<ResolvedEmulator>>(emptyList())
        val detectedEmulators: StateFlow<List<ResolvedEmulator>> = _detectedEmulators.asStateFlow()

        private val _availableThemes = MutableStateFlow<List<ThemePack>>(emptyList())
        val availableThemes: StateFlow<List<ThemePack>> = _availableThemes.asStateFlow()

        private val _statusBanner = MutableStateFlow<StatusBanner?>(null)
        val statusBanner: StateFlow<StatusBanner?> = _statusBanner.asStateFlow()

        init {
            refreshInstalledApps()
            refreshEmulators()
            refreshThemes()
        }

        fun clearMessage() {
            _statusBanner.value = null
        }

        fun saveRommConfig(
            rawUrl: String,
            token: String,
            trustSelfSigned: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (rawUrl.isBlank() || token.isBlank()) {
                    emitBanner("Enter both a RomM URL and Client API Token.", isError = true)
                    return@launch
                }
                rommCheckingFlow.value = true
                rommErrorFlow.value = null
                val resolvedUrl = rommAuthManager.probeReachableBaseUrl(rawUrl, trustSelfSigned) ?: rawUrl.trim()
                rommAuthManager.saveCredentials(resolvedUrl, token, trustSelfSigned)
                completeRommConnectionFlow(resolvedUrl)
                rommCheckingFlow.value = false
            }
        }

        fun pairRommWithCode(
            rawUrl: String,
            code: String,
            trustSelfSigned: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (rawUrl.isBlank() || code.isBlank()) {
                    emitBanner("Enter your RomM server URL and 8-digit pairing code.", isError = true)
                    return@launch
                }
                rommCheckingFlow.value = true
                rommErrorFlow.value = null
                val resolvedUrl = rommAuthManager.probeReachableBaseUrl(rawUrl, trustSelfSigned) ?: rawUrl.trim()
                rommAuthManager
                    .exchangePairingCode(resolvedUrl, code, trustSelfSigned)
                    .onSuccess { completeRommConnectionFlow(resolvedUrl) }
                    .onFailure { err ->
                        val msg = err.message ?: "RomM pairing failed."
                        rommErrorFlow.value = msg
                        emitBanner(msg, isError = true)
                    }
                rommCheckingFlow.value = false
            }
        }

        fun testRommConnection() {
            viewModelScope.launch(Dispatchers.IO) {
                rommCheckingFlow.value = true
                rommErrorFlow.value = null
                when (val result = rommAuthManager.verifyCurrentConnection()) {
                    is RommAuthManager.AuthCheckResult.Authenticated ->
                        emitBanner("Connected to RomM as ${result.user.username}")
                    is RommAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept ->
                        emitBanner(result.message)
                    is RommAuthManager.AuthCheckResult.RequiresReAuth -> {
                        rommErrorFlow.value = "Token expired or revoked. Please re-pair."
                        emitBanner("RomM token invalid (401). Please re-pair.", isError = true)
                    }
                    is RommAuthManager.AuthCheckResult.NetworkError -> {
                        rommErrorFlow.value = result.error.message
                        emitBanner(result.error.message, isError = true)
                    }
                }
                rommCheckingFlow.value = false
            }
        }

        fun disconnectRomm() {
            viewModelScope.launch(Dispatchers.IO) {
                rommAuthManager.disconnect()
                rommErrorFlow.value = null
                emitBanner("Disconnected from RomM server.")
            }
        }

        fun savePcStreamingConfig(
            hostIp: String,
            apolloUser: String,
            apolloPass: String,
            macAddress: String,
            playniteToken: String,
            steamBigPictureUuid: String,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                apolloClient.saveConfig(
                    hostIp = hostIp,
                    username = apolloUser,
                    password = apolloPass,
                    macAddress = macAddress,
                    steamBigPictureUuid = steamBigPictureUuid,
                )
                playniteClient.saveConfig(hostIp = hostIp, lanToken = playniteToken)
                emitBanner("Saved Apollo & Playnite Bridge config.")
            }
        }

        fun saveScraperAndRaKeys(
            sgdbKey: String,
            raUser: String,
            raKey: String,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (sgdbKey.isNotBlank()) scraperRepository.saveSteamGridDbKey(sgdbKey)
                if (raUser.isNotBlank() || raKey.isNotBlank()) raRepository.saveCredentials(raUser, raKey)
                emitBanner("Saved SteamGridDB & RetroAchievements keys.")
            }
        }

        fun observeGameEmulatorState(
            platformSlug: String,
            gameId: String,
        ): kotlinx.coroutines.flow.Flow<GameEmulatorUiState> =
            emulatorRegistry.observeOverrides().map {
                val active = emulatorRegistry.resolveForGame(platformSlug, gameId)
                val gameOverride = emulatorRegistry.getGameOverride(gameId)
                val compatible = emulatorRegistry.getCandidateEmulatorsForPlatform(platformSlug)
                val defaultEmu = compatible.firstOrNull { it.isInstalled } ?: compatible.firstOrNull()
                GameEmulatorUiState(
                    activeEmulator = active,
                    defaultEmulator = defaultEmu,
                    isGameOverride = gameOverride != null,
                    compatibleEmulators = compatible,
                    otherInstalledEmulators = emulatorRegistry.getOtherInstalledEmulators(platformSlug),
                )
            }

        fun updateGameEmulatorOverride(
            game: dev.odindeck.launcher.core.model.GameItem,
            emulator: ResolvedEmulator?,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (emulator == null) {
                    emulatorRegistry.clearOverride("game:${game.id}")
                    emitBanner("Reset ${game.title} to system default emulator.")
                } else {
                    emulatorRegistry.saveOverride(
                        EmulatorOverrideEntity(
                            key = "game:${game.id}",
                            emulatorId = emulator.spec.id,
                            customPackageName = emulator.installedPackage,
                        ),
                    )
                    emitBanner("Emulator for ${game.title}: ${emulator.spec.displayName}")
                }
            }
        }

        fun saveEmulatorOverride(override: EmulatorOverrideEntity) {
            viewModelScope.launch(Dispatchers.IO) {
                emulatorRegistry.saveOverride(override)
                refreshEmulators()
                emitBanner("Saved emulator override for ${override.key}.")
            }
        }

        fun selectTheme(pack: ThemePack) {
            viewModelScope.launch(Dispatchers.IO) { themeRepository.selectTheme(pack) }
        }

        fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
            viewModelScope.launch(Dispatchers.IO) { themeRepository.updatePreferences(transform) }
        }

        fun togglePinnedApp(packageName: String) {
            viewModelScope.launch(Dispatchers.IO) { appsRepository.togglePinned(packageName) }
        }

        fun toggleHiddenApp(packageName: String) {
            viewModelScope.launch(Dispatchers.IO) { appsRepository.toggleHidden(packageName) }
        }

        fun setAppCategory(
            packageName: String,
            category: AppCategory,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                appsRepository.setCategoryOverride(packageName, category)
                emitBanner("Moved app to ${category.displayName}.")
            }
        }

        fun buildAppLaunchIntent(packageName: String) = appsRepository.buildLaunchIntent(packageName)

        fun storageDiagnostics(): SaveStorageDiagnostics {
            val prefs = preferences.value
            return storageRouter.diagnostics(prefs.allowRootSaves, prefs.allowShizukuSaves)
        }

        private suspend fun completeRommConnectionFlow(resolvedUrl: String) {
            val check = rommAuthManager.verifyCurrentConnection()
            rommSyncRepository.schedulePeriodicSync()
            val syncResult = rommSyncRepository.syncFullCatalog()
            val userSuffix =
                if (check is RommAuthManager.AuthCheckResult.Authenticated) {
                    " as ${check.user.username}"
                } else {
                    ""
                }
            syncResult
                .onSuccess { summary ->
                    rommErrorFlow.value = null
                    emitBanner("Connected to RomM$userSuffix • Synced ${summary.romCount} ROMs")
                }.onFailure { err ->
                    val msg = "Connected to $resolvedUrl$userSuffix (sync pending: ${err.message})"
                    rommErrorFlow.value = err.message
                    emitBanner(msg)
                }
        }

        private fun emitBanner(
            message: String,
            isError: Boolean = false,
        ) {
            _statusBanner.value = StatusBanner(id = System.nanoTime(), message = message, isError = isError)
        }

        private fun refreshInstalledApps() {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    appsRepository.observePinnedPackages(),
                    appsRepository.observeHiddenPackages(),
                    appsRepository.observeCategoryOverrides(),
                ) { pinned, hidden, overrides ->
                    Triple(pinned, hidden, overrides)
                }.collect { (pinned, hidden, overrides) ->
                    _installedApps.value = appsRepository.loadLaunchableApps(pinned, hidden, overrides)
                }
            }
        }

        private fun refreshEmulators() {
            viewModelScope.launch(Dispatchers.IO) {
                _detectedEmulators.value = emulatorRegistry.detectInstalledEmulators()
            }
        }

        private fun refreshThemes() {
            viewModelScope.launch(Dispatchers.IO) {
                _availableThemes.value = themeRepository.scanExternalThemePacks()
            }
        }
    }
