package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.SaveStorageDiagnostics
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.pc.ApolloAdminClient
import dev.odindeck.launcher.data.pc.DiscoveredPcHost
import dev.odindeck.launcher.data.pc.PcStreamingFacade
import dev.odindeck.launcher.data.pc.PlayniteBridgeClient
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.scraper.ArtworkScraperRepository
import dev.odindeck.launcher.data.scraper.ScraperConnectionStatus
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RommConnectionUiState(
    val isConnected: Boolean = false,
    val baseUrl: String = "",
    val tailscaleUrl: String = "",
    val username: String = "",
    val trustSelfSigned: Boolean = false,
    val lastSyncAt: Long = 0L,
    val isChecking: Boolean = false,
    val isSyncing: Boolean = false,
    val statusError: String? = null,
)

data class PcStreamingDiagnostics(
    val isBusy: Boolean = false,
    val discoveredHosts: List<DiscoveredPcHost> = emptyList(),
    val playniteConnected: Boolean = false,
    val playniteStatus: String? = null,
    val apolloConnected: Boolean = false,
    val apolloStatus: String? = null,
)

data class PcStreamingUiState(
    val hostIp: String = "",
    val tailscaleHost: String = "",
    val apolloUser: String = "",
    val macAddress: String = "",
    val steamBigPictureUuid: String = "",
    val playniteFullscreenUuid: String = "",
    val hasApolloPassword: Boolean = false,
    val hasPlayniteToken: Boolean = false,
    val isBusy: Boolean = false,
    val discoveredHosts: List<DiscoveredPcHost> = emptyList(),
    val playniteConnected: Boolean = false,
    val playniteStatus: String? = null,
    val apolloConnected: Boolean = false,
    val apolloStatus: String? = null,
    val usbAnywhereInstalled: Boolean = false,
    val usbAnywhereLanIp: String? = null,
    val usbAnywhereTailscaleIp: String? = null,
)

data class ScraperUiState(
    val hasSgdbKey: Boolean = false,
    val ssUsername: String = "",
    val hasSsPassword: Boolean = false,
    val hasSsDevId: Boolean = false,
    val hasSsDevPassword: Boolean = false,
    val igdbClientId: String = "",
    val hasIgdbClientSecret: Boolean = false,
) {
    val hasScreenScraperCredentials: Boolean
        get() = ssUsername.isNotBlank() && hasSsPassword && hasSsDevId && hasSsDevPassword

    val hasIgdbCredentials: Boolean
        get() = igdbClientId.isNotBlank() && hasIgdbClientSecret
}

data class RaUiState(
    val raUsername: String = "",
    val hasRaKey: Boolean = false,
) {
    val isConfigured: Boolean get() = raUsername.isNotBlank() && hasRaKey
}

data class StatusBanner(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
)

@HiltViewModel
@Suppress("LargeClass")
class SettingsViewModel(
    private val serverConfigDao: ServerConfigDao,
    private val secretStore: SecretStore,
    private val rommAuthManager: RommAuthManager,
    private val rommSyncRepository: RommSyncRepository,
    private val storageRouter: SaveStorageRouter,
    private val raRepository: RetroAchievementsRepository,
    private val pcStreaming: PcStreamingFacade,
    private val emulatorRegistry: EmulatorRegistryRepository,
    private val scraperRepository: ArtworkScraperRepository,
    private val appsRepository: InstalledAppsRepository,
    private val themeRepository: ThemePackRepository,
    private val tailscaleManager: TailscaleManager,
    private val usbAnywhereClient: dev.odindeck.launcher.data.pc.UsbAnywhereClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    @Inject
    constructor(
        serverConfigDao: ServerConfigDao,
        secretStore: SecretStore,
        rommAuthManager: RommAuthManager,
        rommSyncRepository: RommSyncRepository,
        storageRouter: SaveStorageRouter,
        raRepository: RetroAchievementsRepository,
        pcStreaming: PcStreamingFacade,
        emulatorRegistry: EmulatorRegistryRepository,
        scraperRepository: ArtworkScraperRepository,
        appsRepository: InstalledAppsRepository,
        themeRepository: ThemePackRepository,
        tailscaleManager: TailscaleManager,
        usbAnywhereClient: dev.odindeck.launcher.data.pc.UsbAnywhereClient,
    ) : this(
        serverConfigDao,
        secretStore,
        rommAuthManager,
        rommSyncRepository,
        storageRouter,
        raRepository,
        pcStreaming,
        emulatorRegistry,
        scraperRepository,
        appsRepository,
        themeRepository,
        tailscaleManager,
        usbAnywhereClient,
        Dispatchers.IO,
    )

    private val loadedPreferences: StateFlow<LauncherPreferences?> =
        themeRepository
            .observePreferences()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val preferencesLoaded: StateFlow<Boolean> =
        loadedPreferences
            .map { it != null }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val preferences: StateFlow<LauncherPreferences> =
        loadedPreferences
            .map { it ?: LauncherPreferences() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LauncherPreferences())

    val activeThemePack: StateFlow<ThemePack> =
        preferences
            .map { themeRepository.resolveThemePack(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), themeRepository.builtinDark)

    val tailscaleStatus: StateFlow<TailscaleStatus> =
        tailscaleManager
            .observeStatus()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), tailscaleManager.currentStatus())

    private val rommCheckingFlow = MutableStateFlow(false)
    private val rommErrorFlow = MutableStateFlow<String?>(null)
    private val pcDiagnosticsFlow = MutableStateFlow(PcStreamingDiagnostics())

    val rommConnectionState: StateFlow<RommConnectionUiState> =
        combine(
            serverConfigDao.observeByKey(RommAuthManager.CONFIG_KEY_ROMM),
            rommCheckingFlow,
            rommErrorFlow,
            rommSyncRepository.syncStatus,
        ) { config, isChecking, error, sync ->
            val hasToken = !rommAuthManager.getStoredToken().isNullOrBlank()
            val tailscaleUrl = rommAuthManager.getTailscaleUrl(config)
            val hasEndpoint = config != null && (config.baseUrl.isNotBlank() || tailscaleUrl.isNotBlank())
            val connected = config != null && config.isEnabled && hasEndpoint && hasToken
            RommConnectionUiState(
                isConnected = connected,
                baseUrl = config?.baseUrl.orEmpty(),
                tailscaleUrl = tailscaleUrl,
                username = config?.username.orEmpty(),
                trustSelfSigned = config?.trustSelfSignedCerts ?: false,
                lastSyncAt = config?.lastSyncAt ?: 0L,
                isChecking = isChecking,
                isSyncing = sync.isRunning,
                statusError = error ?: sync.lastError?.takeIf { connected }?.let { "Last sync failed: $it" },
            )
        }.flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RommConnectionUiState())

    val pcStreamingState: StateFlow<PcStreamingUiState> =
        combine(
            serverConfigDao.observeByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE),
            serverConfigDao.observeByKey(ApolloAdminClient.CONFIG_KEY_APOLLO),
            pcDiagnosticsFlow,
            tailscaleStatus,
        ) { playnite, apollo, diag, tsStatus ->
            val apolloExtra = pcStreaming.apollo.decodeExtra(apollo?.extraJson)
            val tsHost = apolloExtra.tailscaleHost.ifBlank { pcStreaming.playnite.getTailscaleHost(playnite) }
            val usbEndpoints = usbAnywhereClient.resolveDeviceEndpoints()
            PcStreamingUiState(
                hostIp = apollo?.hostIp.orEmpty().ifBlank { playnite?.hostIp.orEmpty() },
                tailscaleHost = tsHost,
                apolloUser = apollo?.username.orEmpty(),
                macAddress = apollo?.macAddress.orEmpty(),
                steamBigPictureUuid = apolloExtra.steamBigPictureAppUuid,
                playniteFullscreenUuid = apolloExtra.playniteFullscreenAppUuid,
                hasApolloPassword = !secretStore.get(SecretStore.KEY_APOLLO_PASSWORD).isNullOrBlank(),
                hasPlayniteToken = !secretStore.get(SecretStore.KEY_PLAYNITE_TOKEN).isNullOrBlank(),
                isBusy = diag.isBusy,
                discoveredHosts = diag.discoveredHosts,
                playniteConnected = diag.playniteConnected,
                playniteStatus = diag.playniteStatus,
                apolloConnected = diag.apolloConnected,
                apolloStatus = diag.apolloStatus,
                usbAnywhereInstalled = usbAnywhereClient.findInstalledPackage() != null,
                usbAnywhereLanIp = usbEndpoints.lanIp,
                usbAnywhereTailscaleIp = tsStatus.tailscaleIp ?: usbEndpoints.tailscaleIp,
            )
        }.flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PcStreamingUiState())

    val pcStreamingConfigured: StateFlow<Boolean> =
        pcStreamingState
            .map { it.hostIp.isNotBlank() || it.tailscaleHost.isNotBlank() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val secretRevisionFlow = MutableStateFlow(0)

    val scraperState: StateFlow<ScraperUiState> =
        secretRevisionFlow
            .map {
                ScraperUiState(
                    hasSgdbKey = !secretStore.get(SecretStore.KEY_SGDB_API_KEY).isNullOrBlank(),
                    ssUsername = secretStore.get(SecretStore.KEY_SS_USER).orEmpty(),
                    hasSsPassword = !secretStore.get(SecretStore.KEY_SS_PASSWORD).isNullOrBlank(),
                    hasSsDevId = !secretStore.get(SecretStore.KEY_SS_DEV_ID).isNullOrBlank(),
                    hasSsDevPassword = !secretStore.get(SecretStore.KEY_SS_DEV_PASSWORD).isNullOrBlank(),
                    igdbClientId = secretStore.get(SecretStore.KEY_IGDB_CLIENT_ID).orEmpty(),
                    hasIgdbClientSecret = !secretStore.get(SecretStore.KEY_IGDB_CLIENT_SECRET).isNullOrBlank(),
                )
            }.flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScraperUiState())

    val raState: StateFlow<RaUiState> =
        combine(
            serverConfigDao.observeByKey(RetroAchievementsRepository.CONFIG_KEY_RA),
            secretRevisionFlow,
        ) { raConfig, _ ->
            RaUiState(
                raUsername = raConfig?.username.orEmpty(),
                hasRaKey = !secretStore.get(SecretStore.KEY_RA_API_KEY).isNullOrBlank(),
            )
        }.flowOn(ioDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RaUiState())

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _detectedEmulators = MutableStateFlow<List<ResolvedEmulator>>(emptyList())
    val detectedEmulators: StateFlow<List<ResolvedEmulator>> = _detectedEmulators.asStateFlow()

    private val _availableThemes = MutableStateFlow<List<ThemePack>>(emptyList())
    val availableThemes: StateFlow<List<ThemePack>> = _availableThemes.asStateFlow()

    private val _statusBanner = MutableStateFlow<StatusBanner?>(null)
    val statusBanner: StateFlow<StatusBanner?> = _statusBanner.asStateFlow()

    private val _scraperConnectionStates = MutableStateFlow<Map<String, ScraperConnectionStatus>>(emptyMap())
    val scraperConnectionStates: StateFlow<Map<String, ScraperConnectionStatus>> = _scraperConnectionStates.asStateFlow()

    private val _storageDiagnostics =
        MutableStateFlow(
            SaveStorageDiagnostics(
                directStorageAvailable = false,
                rootGranted = false,
                shizukuAvailable = false,
                activeLockedTier = dev.odindeck.launcher.core.storage.SaveAccessTier.LOCKED_UNAVAILABLE,
            ),
        )
    val storageDiagnostics: StateFlow<SaveStorageDiagnostics> = _storageDiagnostics.asStateFlow()

    init {
        // Android can hold on to a closed external screen. Do not let it keep a picture of every installed app too.
        addCloseable { _installedApps.value = emptyList() }
        launchSettingsCollectors(
            scope = viewModelScope,
            emulatorRegistry = emulatorRegistry,
            themeRepository = themeRepository,
            appsRepository = appsRepository,
            storageRouter = storageRouter,
            onEmulators = { _detectedEmulators.value = it },
            onThemes = { _availableThemes.value = it },
            onApps = { _installedApps.value = it },
            onDiagnostics = { _storageDiagnostics.value = it },
            ioDispatcher = ioDispatcher,
        )
    }

    fun verifyElevatedSaveAccess(probeRoot: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            val (diagnostics, bannerMsg, granted) =
                runElevatedBridgeProbe(probeRoot, preferences.value, themeRepository, storageRouter)
            _storageDiagnostics.value = diagnostics
            emitBanner(bannerMsg, isError = !granted)
        }
    }

    fun saveRommConfig(
        rawUrl: String,
        token: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
    ) {
        viewModelScope.launch(ioDispatcher) {
            val effectiveToken = token.trim().ifBlank { rommAuthManager.getStoredToken().orEmpty() }
            val hasEndpoint = rawUrl.isNotBlank() || tailscaleUrl.isNotBlank()
            if (!hasEndpoint || effectiveToken.isBlank()) {
                emitBanner("Enter a RomM URL (or Tailscale URL) and Client API Token.", isError = true)
                return@launch
            }
            rommCheckingFlow.value = true
            rommErrorFlow.value = null
            val resolvedUrl =
                if (rawUrl.isNotBlank()) {
                    rommAuthManager.probeReachableBaseUrl(rawUrl, trustSelfSigned) ?: rawUrl.trim()
                } else {
                    ""
                }
            val resolvedTs =
                if (tailscaleUrl.isNotBlank()) {
                    rommAuthManager.probeReachableBaseUrl(tailscaleUrl, trustSelfSigned) ?: tailscaleUrl.trim()
                } else {
                    ""
                }
            rommAuthManager.saveCredentials(
                baseUrl = resolvedUrl,
                rawToken = effectiveToken,
                trustSelfSigned = trustSelfSigned,
                tailscaleUrl = resolvedTs,
            )
            completeRommConnectionFlow(resolvedUrl.ifBlank { resolvedTs })
            rommCheckingFlow.value = false
        }
    }

    fun pairRommWithCode(
        rawUrl: String,
        code: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
    ) {
        viewModelScope.launch(ioDispatcher) {
            val targetRaw = rawUrl.ifBlank { tailscaleUrl }
            if (targetRaw.isBlank() || code.isBlank()) {
                emitBanner("Enter your RomM server URL and 8-digit pairing code.", isError = true)
                return@launch
            }
            rommCheckingFlow.value = true
            rommErrorFlow.value = null
            val resolvedUrl = rommAuthManager.probeReachableBaseUrl(targetRaw, trustSelfSigned) ?: targetRaw.trim()
            val resolvedTs =
                if (tailscaleUrl.isNotBlank()) {
                    rommAuthManager.probeReachableBaseUrl(tailscaleUrl, trustSelfSigned) ?: tailscaleUrl.trim()
                } else {
                    ""
                }
            rommAuthManager
                .exchangePairingCode(resolvedUrl, code, trustSelfSigned, tailscaleUrl = resolvedTs)
                .onSuccess { completeRommConnectionFlow(resolvedUrl) }
                .onFailure { err ->
                    val msg = ErrorUnwrapper.unwrap(err).message
                    rommErrorFlow.value = msg
                    emitBanner(msg, isError = true)
                }
            rommCheckingFlow.value = false
        }
    }

    fun testRommConnection() {
        viewModelScope.launch(ioDispatcher) {
            rommCheckingFlow.value = true
            rommErrorFlow.value = null
            when (val result = rommAuthManager.verifyCurrentConnection()) {
                is RommAuthManager.AuthCheckResult.Authenticated ->
                    emitBanner("Connected to RomM as ${result.user.username} (${result.baseUrl})")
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

    /** Applies at once to a server that is already set up. For a new one, Save & Connect stores it with the rest. */
    fun setServerTrust(
        configKey: String,
        trustSelfSigned: Boolean,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val config = serverConfigDao.getByKey(configKey) ?: return@launch
            serverConfigDao.upsert(config.copy(trustSelfSignedCerts = trustSelfSigned, updatedAt = System.currentTimeMillis()))
        }
    }

    fun disconnectRomm() {
        viewModelScope.launch(ioDispatcher) {
            rommAuthManager.disconnect()
            rommErrorFlow.value = null
            emitBanner("Disconnected from RomM server.")
        }
    }

    fun savePcStreamingConfig(
        hostIp: String,
        tailscaleHost: String,
        apolloUser: String,
        apolloPass: String,
        macAddress: String,
        playniteToken: String,
        steamBigPictureUuid: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            pcStreaming.apollo.saveConfig(
                hostIp = hostIp,
                username = apolloUser,
                password = apolloPass,
                macAddress = macAddress,
                steamBigPictureUuid = steamBigPictureUuid,
                tailscaleHost = tailscaleHost,
            )
            pcStreaming.playnite.saveConfig(
                hostIp = hostIp,
                lanToken = playniteToken,
                tailscaleHost = tailscaleHost,
            )
            emitBanner("Saved Apollo & Playnite Bridge config.")
        }
    }

    fun discoverPcOnLan() {
        viewModelScope.launch(ioDispatcher) {
            pcDiagnosticsFlow.value = pcDiagnosticsFlow.value.copy(isBusy = true)
            val hosts = pcStreaming.discovery.discoverHostsOnLan()
            pcDiagnosticsFlow.value =
                pcDiagnosticsFlow.value.copy(
                    isBusy = false,
                    discoveredHosts = hosts,
                )
            if (hosts.isEmpty()) {
                emitBanner(
                    "No Playnite Bridge found on LAN. Open Playnite and click 'Add Windows Firewall Rule' in Bridge settings.",
                    isError = true,
                )
            } else {
                val primary = hosts.first()
                val tsSuffix = if (primary.tailscaleIp.isNotBlank()) " • TS ${primary.tailscaleIp}" else ""
                emitBanner("Found ${primary.hostName} (${primary.lanIp}$tsSuffix). Enter the 6-digit code to pair.")
            }
        }
    }

    fun pairPcWithCode(
        hostIpOrTailscale: String,
        sixDigitCode: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val discovered = pcDiagnosticsFlow.value.discoveredHosts.firstOrNull()
            val targetHost =
                hostIpOrTailscale
                    .trim()
                    .ifBlank { discovered?.lanIp?.ifBlank { discovered.tailscaleIp }.orEmpty() }
            val targetPort = discovered?.port ?: PlayniteBridgeClient.DEFAULT_BRIDGE_PORT
            val existing = pcStreamingState.value
            pcDiagnosticsFlow.value = pcDiagnosticsFlow.value.copy(isBusy = true)
            pcStreaming
                .pairAndSync(
                    targetHost = targetHost,
                    targetPort = targetPort,
                    sixDigitCode = sixDigitCode,
                    existingApolloUser = existing.apolloUser,
                    existingTailscaleHost = existing.tailscaleHost,
                    existingMac = existing.macAddress,
                    existingSteamBpUuid = existing.steamBigPictureUuid,
                    existingPlayniteFsUuid = existing.playniteFullscreenUuid,
                ).onSuccess { outcome ->
                    pcDiagnosticsFlow.value =
                        pcDiagnosticsFlow.value.copy(
                            isBusy = false,
                            playniteConnected = true,
                            playniteStatus = "Playnite: Paired (${outcome.hostLabel})",
                        )
                    emitBanner("Paired with ${outcome.hostLabel} • ${outcome.syncMessage}")
                }.onFailure { err ->
                    val reason = ErrorUnwrapper.unwrap(err).message
                    pcDiagnosticsFlow.value =
                        pcDiagnosticsFlow.value.copy(
                            isBusy = false,
                            playniteConnected = false,
                            playniteStatus = "Playnite: $reason",
                        )
                    emitBanner("Pairing failed: $reason", isError = true)
                }
        }
    }

    fun testPcStreamingConnection() {
        viewModelScope.launch(ioDispatcher) {
            pcDiagnosticsFlow.value = pcDiagnosticsFlow.value.copy(isBusy = true)
            val report = pcStreaming.testConnections()
            pcDiagnosticsFlow.value =
                pcDiagnosticsFlow.value.copy(
                    isBusy = false,
                    playniteConnected = report.playniteConnected,
                    playniteStatus = report.playniteStatus,
                    apolloConnected = report.apolloConnected,
                    apolloStatus = report.apolloStatus,
                )
            emitBanner(report.bannerMessage, isError = report.isError)
        }
    }

    fun manageTailscale(
        action: String,
        onLaunchIntent: ((Intent) -> Unit)? = null,
    ) {
        if (!preferences.value.isPluginEnabled(PluginId.TAILSCALE)) {
            emitBanner("Tailscale VPN is disabled in Plugins.")
            return
        }
        if (!tailscaleManager.isInstalled()) {
            emitBanner("Tailscale app (com.tailscale.ipn) is not installed.", isError = true)
            return
        }
        when (action) {
            "connect" -> {
                if (tailscaleManager.connect()) {
                    emitBanner("Sent connect request to Tailscale VPN.")
                } else {
                    tailscaleManager.buildOpenAppIntent()?.let { onLaunchIntent?.invoke(it) }
                        ?: emitBanner("Could not launch Tailscale.", isError = true)
                }
            }
            "disconnect" -> {
                val ok = tailscaleManager.disconnect()
                emitBanner(
                    if (ok) "Sent disconnect request to Tailscale VPN." else "Could not disconnect Tailscale VPN.",
                    isError = !ok,
                )
            }
            "open" -> {
                val intent = tailscaleManager.buildOpenAppIntent()
                if (intent != null && onLaunchIntent != null) {
                    onLaunchIntent(intent)
                } else {
                    emitBanner("Tailscale app is not installed.", isError = true)
                }
            }
        }
    }

    fun saveScraperConfig(
        sgdbKey: String,
        ssUser: String,
        ssPass: String,
        ssDevId: String,
        ssDevPass: String,
        igdbClientId: String,
        igdbClientSecret: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            if (sgdbKey.isNotBlank()) scraperRepository.saveSteamGridDbKey(sgdbKey)
            scraperRepository.saveScreenScraperCredentials(ssUser, ssPass, ssDevId, ssDevPass)
            scraperRepository.saveIgdbCredentials(igdbClientId, igdbClientSecret)
            secretRevisionFlow.value += 1
            testScraperAndRaConnections(includeRa = false)
        }
    }

    fun saveRaConfig(
        raUser: String,
        raKey: String,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val effectiveKey = raKey.trim().ifBlank { secretStore.get(SecretStore.KEY_RA_API_KEY).orEmpty() }
            if (raUser.isNotBlank() || effectiveKey.isNotBlank()) {
                raRepository.saveCredentials(raUser, effectiveKey)
                secretRevisionFlow.value += 1
                testScraperAndRaConnections(includeScrapers = false)
            } else {
                emitBanner("Enter a RetroAchievements username or API key.", isError = true)
            }
        }
    }

    fun testScraperAndRaConnections(
        includeScrapers: Boolean = true,
        includeRa: Boolean = true,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val (updated, tested) =
                verifyConfiguredScraperAndRaProviders(
                    current = _scraperConnectionStates.value,
                    includeScrapers = includeScrapers,
                    includeRa = includeRa,
                    scraperRepository = scraperRepository,
                    raRepository = raRepository,
                    secretStore = secretStore,
                    serverConfigDao = serverConfigDao,
                    fallbackRaUser = raState.value.raUsername,
                )
            _scraperConnectionStates.value = updated
            val (msg, isError) = formatProviderVerificationBanner(tested)
            emitBanner(msg, isError = isError)
        }
    }

    fun observeGameEmulatorState(
        platformSlug: String,
        gameId: String,
    ): kotlinx.coroutines.flow.Flow<GameEmulatorUiState> =
        emulatorRegistry
            .observeOverrides()
            .map {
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
            }.flowOn(ioDispatcher)

    fun updateGameEmulatorOverride(
        game: dev.odindeck.launcher.core.model.GameItem,
        emulator: ResolvedEmulator?,
        customOverride: EmulatorOverrideEntity? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            when {
                customOverride != null -> {
                    emulatorRegistry.saveOverride(customOverride)
                    val detail = customOverride.retroArchCore ?: customOverride.customPackageName ?: customOverride.emulatorId
                    emitBanner("Saved emulator profile for ${game.title} ($detail)")
                }
                emulator == null -> {
                    emulatorRegistry.clearOverride("game:${game.id}")
                    emitBanner("Reset ${game.title} to system default emulator.")
                }
                else -> {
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
    }

    fun selectTheme(pack: ThemePack) {
        viewModelScope.launch(ioDispatcher) { themeRepository.selectTheme(pack) }
    }

    fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
        viewModelScope.launch(ioDispatcher) { themeRepository.updatePreferences(transform) }
    }

    fun togglePlugin(
        pluginId: String,
        enabled: Boolean,
    ) {
        if (pluginId !in PluginId.ALL_BUILTIN) return
        val pluginName = PluginRegistry.builtinPlugins.firstOrNull { it.id == pluginId }?.name ?: pluginId
        viewModelScope.launch(ioDispatcher) {
            themeRepository.updatePreferences { prefs ->
                val nextPlugins =
                    if (enabled) {
                        prefs.enabledPluginIds + pluginId
                    } else {
                        prefs.enabledPluginIds - pluginId
                    }
                prefs.copy(
                    enabledPluginIds = nextPlugins,
                    usbAnywhereEnabled = PluginId.USB_ANYWHERE in nextPlugins,
                )
            }
            emitBanner("$pluginName ${if (enabled) "enabled" else "disabled"}.")
        }
    }

    fun resetPluginsToDefault() {
        viewModelScope.launch(ioDispatcher) {
            themeRepository.updatePreferences { prefs ->
                prefs.copy(
                    enabledPluginIds = PluginId.DEFAULT_UPGRADE_ENABLED,
                    usbAnywhereEnabled = false,
                )
            }
            emitBanner("Restored default plugins.")
        }
    }

    fun updateAppMetadata(
        packageName: String,
        togglePin: Boolean = false,
        toggleHidden: Boolean = false,
        category: AppCategory? = null,
    ) {
        viewModelScope.launch(ioDispatcher) {
            if (togglePin) appsRepository.togglePinned(packageName)
            if (toggleHidden) appsRepository.toggleHidden(packageName)
            if (category != null) {
                appsRepository.setCategoryOverride(packageName, category)
                emitBanner("Moved app to ${category.displayName}.")
            }
        }
    }

    fun buildAppLaunchIntent(packageName: String) = appsRepository.buildLaunchIntent(packageName)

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
                val reason = ErrorUnwrapper.unwrap(err).message
                emitBanner("Connected to $resolvedUrl$userSuffix, but the first sync failed: $reason", isError = true)
            }
    }

    fun emitBanner(
        message: String? = null,
        isError: Boolean = false,
    ) {
        _statusBanner.value = message?.let { StatusBanner(id = System.nanoTime(), message = it, isError = isError) }
    }
}

private fun launchSettingsCollectors(
    scope: kotlinx.coroutines.CoroutineScope,
    emulatorRegistry: EmulatorRegistryRepository,
    themeRepository: ThemePackRepository,
    appsRepository: InstalledAppsRepository,
    storageRouter: SaveStorageRouter,
    onEmulators: (List<ResolvedEmulator>) -> Unit,
    onThemes: (List<ThemePack>) -> Unit,
    onApps: (List<InstalledAppItem>) -> Unit,
    onDiagnostics: (SaveStorageDiagnostics) -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    scope.launch(ioDispatcher) {
        onEmulators(emulatorRegistry.detectInstalledEmulators())
    }
    scope.launch(ioDispatcher) {
        themeRepository
            .observePreferences()
            .map { it.themesTreeUri }
            .distinctUntilChanged()
            .collect { themesTreeUri ->
                onThemes(themeRepository.scanExternalThemePacks(themesTreeUri))
            }
    }
    scope.launch(ioDispatcher) {
        combine(
            appsRepository.observePinnedPackages(),
            appsRepository.observeHiddenPackages(),
            appsRepository.observeCategoryOverrides(),
        ) { pinned, hidden, overrides ->
            Triple(pinned, hidden, overrides)
        }.collect { (pinned, hidden, overrides) ->
            onApps(appsRepository.loadLaunchableApps(pinned, hidden, overrides))
        }
    }
    scope.launch(ioDispatcher) {
        themeRepository
            .observePreferences()
            .map { it.allowRootSaves to it.allowShizukuSaves }
            .distinctUntilChanged()
            .collect { (allowRoot, allowShizuku) ->
                if (allowRoot) {
                    storageRouter.probeRootBlocking()
                }
                onDiagnostics(storageRouter.diagnostics(allowRoot, allowShizuku))
            }
    }
}

private suspend fun runElevatedBridgeProbe(
    probeRoot: Boolean,
    prefs: LauncherPreferences,
    themeRepository: ThemePackRepository,
    storageRouter: SaveStorageRouter,
): Triple<SaveStorageDiagnostics, String, Boolean> =
    if (probeRoot) {
        val granted = storageRouter.probeRootBlocking()
        if (granted && !prefs.allowRootSaves) {
            themeRepository.updatePreferences { it.copy(allowRootSaves = true) }
        }
        val diag = storageRouter.diagnostics(granted || prefs.allowRootSaves, prefs.allowShizukuSaves)
        val msg =
            if (granted) {
                "Root access granted (Magisk/KernelSU/APatch)."
            } else {
                "Root access not granted. Authorize OdinDeck in Magisk/KernelSU and retry."
            }
        Triple(diag, msg, granted)
    } else {
        val granted = storageRouter.requestShizukuPermission()
        if (granted && !prefs.allowShizukuSaves) {
            themeRepository.updatePreferences { it.copy(allowShizukuSaves = true) }
        }
        val diag = storageRouter.diagnostics(prefs.allowRootSaves, granted || prefs.allowShizukuSaves)
        val msg =
            if (granted) {
                "Shizuku permission granted."
            } else {
                "Shizuku binder unavailable or permission pending."
            }
        Triple(diag, msg, granted)
    }

private fun formatProviderVerificationBanner(tested: List<ScraperConnectionStatus>): Pair<String, Boolean> =
    if (tested.isEmpty()) {
        "No API keys configured yet. Libretro Thumbnails works without a key." to false
    } else {
        val summary = tested.joinToString(" • ") { "${it.provider}: ${it.detail}" }
        summary to tested.any { !it.isConnected }
    }

private suspend fun verifyConfiguredScraperAndRaProviders(
    current: Map<String, ScraperConnectionStatus>,
    includeScrapers: Boolean,
    includeRa: Boolean,
    scraperRepository: ArtworkScraperRepository,
    raRepository: RetroAchievementsRepository,
    secretStore: SecretStore,
    serverConfigDao: ServerConfigDao,
    fallbackRaUser: String,
): Pair<Map<String, ScraperConnectionStatus>, List<ScraperConnectionStatus>> {
    val updated = current.toMutableMap()
    val tested = mutableListOf<ScraperConnectionStatus>()
    if (includeScrapers) {
        val sgdb = scraperRepository.verifySteamGridDb()
        updated[ArtworkScraperRepository.SCRAPER_STEAMGRIDDB] = sgdb
        if (sgdb.isConfigured) tested.add(sgdb)

        val ss = scraperRepository.verifyScreenScraper()
        updated[ArtworkScraperRepository.SCRAPER_SCREENSCRAPER] = ss
        if (ss.isConfigured) tested.add(ss)

        val igdb = scraperRepository.verifyIgdb()
        updated[ArtworkScraperRepository.SCRAPER_IGDB] = igdb
        if (igdb.isConfigured) tested.add(igdb)
    }
    if (includeRa) {
        val raConfigured =
            !secretStore.get(SecretStore.KEY_RA_API_KEY).isNullOrBlank() &&
                !serverConfigDao.getByKey(RetroAchievementsRepository.CONFIG_KEY_RA)?.username.isNullOrBlank()
        val raStatus =
            if (!raConfigured) {
                ScraperConnectionStatus("RetroAchievements", isConfigured = false, isConnected = false, detail = "Not configured")
            } else {
                raRepository.fetchUserProfile().fold(
                    onSuccess = { profile ->
                        val name = profile.user.ifBlank { fallbackRaUser }
                        ScraperConnectionStatus("RetroAchievements", true, true, "Connected as $name (${profile.totalPoints} pts)")
                    },
                    onFailure = { err ->
                        val rawMsg = err.message.orEmpty()
                        val detail =
                            if (rawMsg.contains("401") || rawMsg.contains("403")) {
                                "Invalid RA username or API key"
                            } else {
                                ErrorUnwrapper.unwrap(err).message
                            }
                        ScraperConnectionStatus("RetroAchievements", true, false, detail)
                    },
                )
            }
        updated["retroachievements"] = raStatus
        if (raStatus.isConfigured) tested.add(raStatus)
    }
    return updated to tested
}
