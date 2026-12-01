package dev.odindeck.launcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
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

        private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
        val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

        private val _detectedEmulators = MutableStateFlow<List<ResolvedEmulator>>(emptyList())
        val detectedEmulators: StateFlow<List<ResolvedEmulator>> = _detectedEmulators.asStateFlow()

        private val _availableThemes = MutableStateFlow<List<ThemePack>>(emptyList())
        val availableThemes: StateFlow<List<ThemePack>> = _availableThemes.asStateFlow()

        private val _settingsMessage = MutableStateFlow<String?>(null)
        val settingsMessage: StateFlow<String?> = _settingsMessage.asStateFlow()

        init {
            refreshInstalledApps()
            refreshEmulators()
            refreshThemes()
        }

        fun clearMessage() {
            _settingsMessage.value = null
        }

        fun saveRommConfig(
            rawUrl: String,
            token: String,
            trustSelfSigned: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val resolvedUrl = rommAuthManager.probeReachableBaseUrl(rawUrl, trustSelfSigned) ?: rawUrl
                rommAuthManager.saveCredentials(resolvedUrl, token, trustSelfSigned)
                rommSyncRepository.schedulePeriodicSync()
                _settingsMessage.value = "Saved RomM server ($resolvedUrl)."
            }
        }

        fun pairRommWithCode(
            rawUrl: String,
            code: String,
            trustSelfSigned: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val resolvedUrl = rommAuthManager.probeReachableBaseUrl(rawUrl, trustSelfSigned) ?: rawUrl
                rommAuthManager
                    .exchangePairingCode(resolvedUrl, code, trustSelfSigned)
                    .onSuccess { _settingsMessage.value = "Paired with RomM successfully!" }
                    .onFailure { _settingsMessage.value = it.message ?: "Pairing failed." }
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
                _settingsMessage.value = "Saved Apollo & Playnite Bridge config."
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
                _settingsMessage.value = "Saved SteamGridDB & RetroAchievements keys."
            }
        }

        fun saveEmulatorOverride(override: EmulatorOverrideEntity) {
            viewModelScope.launch(Dispatchers.IO) {
                emulatorRegistry.saveOverride(override)
                refreshEmulators()
                _settingsMessage.value = "Saved emulator override for ${override.key}."
            }
        }

        fun selectTheme(pack: ThemePack) {
            viewModelScope.launch(Dispatchers.IO) { themeRepository.selectTheme(pack) }
        }

        fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
            viewModelScope.launch(Dispatchers.IO) { themeRepository.updatePreferences(transform) }
        }

        fun togglePinnedApp(packageName: String) {
            viewModelScope.launch(Dispatchers.IO) {
                appsRepository.togglePinned(packageName)
                refreshInstalledApps()
            }
        }

        fun buildAppLaunchIntent(packageName: String) = appsRepository.buildLaunchIntent(packageName)

        fun storageDiagnostics(): SaveStorageDiagnostics {
            val prefs = preferences.value
            return storageRouter.diagnostics(prefs.allowRootSaves, prefs.allowShizukuSaves)
        }

        private fun refreshInstalledApps() {
            viewModelScope.launch(Dispatchers.IO) {
                appsRepository.observePinnedPackages().collect { pinned ->
                    _installedApps.value = appsRepository.loadLaunchableApps(pinned)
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
