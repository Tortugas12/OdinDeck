package dev.odindeck.launcher.ui.jellyfin

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinExtraConfig
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.jellyfin.JellyfinSession
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Immutable
data class JellyfinConnectionUiState(
    val isConnected: Boolean = false,
    val baseUrl: String = "",
    val tailscaleUrl: String = "",
    val connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    val username: String = "",
    val serverName: String = "",
    val trustSelfSigned: Boolean = false,
    val isBusy: Boolean = false,
    val quickConnectCode: String? = null,
    val quickConnectSecret: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Immutable
data class JellyfinLibraryUiState(
    val continueWatching: List<JellyfinMediaItem> = emptyList(),
    val nextUp: List<JellyfinMediaItem> = emptyList(),
    val movies: List<JellyfinMediaItem> = emptyList(),
    val tvShows: List<JellyfinMediaItem> = emptyList(),
    val selectedSeries: JellyfinMediaItem? = null,
    val seasons: List<JellyfinMediaItem> = emptyList(),
    val episodes: List<JellyfinMediaItem> = emptyList(),
    val searchResults: List<JellyfinMediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isUnauthorized: Boolean = false,
)

internal const val WRONG_PASSWORD_MESSAGE = "The username or password is wrong."

@HiltViewModel
class JellyfinViewModel(
    private val authManager: JellyfinAuthManager,
    private val repository: JellyfinRepository,
    private val themeRepository: ThemePackRepository,
    private val ioDispatcher: CoroutineDispatcher,
    private val playbackStore: JellyfinPlaybackSessionStore = JellyfinPlaybackSessionStore(),
) : ViewModel() {
    @Inject
    constructor(
        authManager: JellyfinAuthManager,
        repository: JellyfinRepository,
        themeRepository: ThemePackRepository,
        playbackStore: JellyfinPlaybackSessionStore,
    ) : this(authManager, repository, themeRepository, Dispatchers.IO, playbackStore)

    private val _connectionState = MutableStateFlow(JellyfinConnectionUiState())
    val connectionState: StateFlow<JellyfinConnectionUiState> = _connectionState.asStateFlow()

    private val _libraryState = MutableStateFlow(JellyfinLibraryUiState())
    val libraryState: StateFlow<JellyfinLibraryUiState> = _libraryState.asStateFlow()

    val activePlaybackPlan: StateFlow<JellyfinPlaybackPlan?> = playbackStore.activePlaybackPlan

    val activePlaybackItem: StateFlow<JellyfinMediaItem?> = playbackStore.activePlaybackItem

    internal val mediaRepository: JellyfinRepository get() = repository

    private val _selectedMediaItem = MutableStateFlow<JellyfinMediaItem?>(null)
    val selectedMediaItem: StateFlow<JellyfinMediaItem?> = _selectedMediaItem.asStateFlow()
    val focusedMediaItem = MutableStateFlow<UnifiedMediaItem?>(null)
    val pendingDetailUnifiedItem = MutableStateFlow<UnifiedMediaItem?>(null)

    val mediaFilterState: MutableStateFlow<MediaFilterState> = MutableStateFlow(MediaFilterState())

    private var quickConnectJob: Job? = null
    private val inFlightSeriesPlayIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    init {
        viewModelScope.launch(ioDispatcher) {
            authManager.observeConfig().collect { config ->
                syncConnectionFromConfig(config)
            }
        }
    }

    private fun syncConnectionFromConfig(config: ServerConfigEntity?) {
        val extra = authManager.parseExtraConfig(config)
        val hasToken = !authManager.getStoredToken().isNullOrBlank()
        val hasUser = !authManager.getStoredUserId().isNullOrBlank() || extra.userId.isNotBlank()
        val hasEndpoint = config != null && (config.baseUrl.isNotBlank() || extra.tailscaleUrl.isNotBlank())
        val connected = config != null && config.isEnabled && hasEndpoint && hasToken && hasUser
        _connectionState.update { current ->
            current.copy(
                isConnected = connected,
                baseUrl = config?.baseUrl.orEmpty(),
                tailscaleUrl = extra.tailscaleUrl,
                connectionMode = JellyfinExtraConfig.normalizeConnectionMode(extra.connectionMode),
                username = config?.username.orEmpty(),
                serverName = extra.serverName,
                trustSelfSigned = config?.trustSelfSignedCerts ?: false,
            )
        }
        if (connected && _libraryState.value.continueWatching.isEmpty() && _libraryState.value.movies.isEmpty()) {
            refreshLibrary()
        }
    }

    fun connectWithPassword(
        rawUrl: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean = false,
        tailscaleUrl: String = "",
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    ) {
        if ((rawUrl.isBlank() && tailscaleUrl.isBlank()) || username.isBlank()) {
            _connectionState.update { it.copy(errorMessage = "Enter a LAN or Tailscale URL and username.") }
            return
        }
        val mode = JellyfinExtraConfig.normalizeConnectionMode(connectionMode)
        val cleanLan = rawUrl.trim().trimEnd('/')
        val cleanTs = tailscaleUrl.trim().trimEnd('/')
        cancelQuickConnect()
        viewModelScope.launch(ioDispatcher) {
            _connectionState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Probing server...") }
            val probeInfo = authManager.probeServer(cleanLan, trustSelfSigned, cleanTs, mode).getOrNull()
            val fallback = authManager.resolveCandidateBaseUrls(cleanLan, cleanTs, mode).firstOrNull().orEmpty()
            val resolvedUrl = probeInfo?.baseUrl ?: fallback
            val serverName = probeInfo?.info?.serverName.orEmpty()
            val authResult =
                authManager.authenticateByName(
                    baseUrl = resolvedUrl,
                    username = username,
                    password = password,
                    trustSelfSigned = trustSelfSigned,
                    serverName = serverName,
                    lanUrl = cleanLan,
                    tailscaleUrl = cleanTs,
                    connectionMode = mode,
                )
            handleAuthResult(authResult, unauthorizedMessage = WRONG_PASSWORD_MESSAGE)
        }
    }

    fun startQuickConnect(
        rawUrl: String,
        trustSelfSigned: Boolean = false,
        tailscaleUrl: String = "",
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    ) {
        if (rawUrl.isBlank() && tailscaleUrl.isBlank()) {
            _connectionState.update { it.copy(errorMessage = "Enter your Jellyfin LAN or Tailscale URL first.") }
            return
        }
        val mode = JellyfinExtraConfig.normalizeConnectionMode(connectionMode)
        val cleanLan = rawUrl.trim().trimEnd('/')
        val cleanTs = tailscaleUrl.trim().trimEnd('/')
        cancelQuickConnect()
        quickConnectJob =
            viewModelScope.launch(ioDispatcher) {
                _connectionState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Starting Quick Connect...") }
                val probeInfo = authManager.probeServer(cleanLan, trustSelfSigned, cleanTs, mode).getOrNull()
                val fallback = authManager.resolveCandidateBaseUrls(cleanLan, cleanTs, mode).firstOrNull().orEmpty()
                val resolvedUrl = probeInfo?.baseUrl ?: fallback
                val serverName = probeInfo?.info?.serverName.orEmpty()
                val init = authManager.initiateQuickConnect(resolvedUrl, trustSelfSigned)
                init.onFailure { err ->
                    _connectionState.update { it.copy(isBusy = false, errorMessage = ErrorUnwrapper.unwrap(err).message) }
                    return@launch
                }
                val state = init.getOrThrow()
                _connectionState.update {
                    it.copy(
                        isBusy = false,
                        quickConnectCode = state.code,
                        quickConnectSecret = state.secret,
                        statusMessage = "Enter code ${state.code} in Jellyfin -> Quick Connect.",
                    )
                }
                pollQuickConnectLoop(resolvedUrl, state.secret, trustSelfSigned, serverName, cleanLan, cleanTs, mode)
            }
    }

    private suspend fun pollQuickConnectLoop(
        baseUrl: String,
        secret: String,
        trustSelfSigned: Boolean,
        serverName: String,
        lanUrl: String,
        tailscaleUrl: String,
        connectionMode: String,
    ) {
        repeat(QUICK_CONNECT_MAX_POLLS) {
            delay(QUICK_CONNECT_POLL_MS)
            val poll = authManager.pollQuickConnect(baseUrl, secret, trustSelfSigned).getOrNull()
            if (poll?.authenticated == true) {
                _connectionState.update { it.copy(isBusy = true, statusMessage = "Completing Quick Connect...") }
                val auth =
                    authManager.authenticateWithQuickConnect(
                        baseUrl = baseUrl,
                        secret = secret,
                        trustSelfSigned = trustSelfSigned,
                        serverName = serverName,
                        lanUrl = lanUrl,
                        tailscaleUrl = tailscaleUrl,
                        connectionMode = connectionMode,
                    )
                handleAuthResult(auth)
                return
            }
        }
        _connectionState.update {
            it.copy(quickConnectCode = null, quickConnectSecret = null, statusMessage = "Quick Connect timed out. Try again.")
        }
    }

    fun cancelQuickConnect() {
        quickConnectJob?.cancel()
        quickConnectJob = null
        _connectionState.update { it.copy(quickConnectCode = null, quickConnectSecret = null) }
    }

    private suspend fun handleAuthResult(
        result: Result<JellyfinSession>,
        unauthorizedMessage: String? = null,
    ) {
        result
            .onSuccess { session ->
                themeRepository.updatePreferences { prefs ->
                    prefs.copy(enabledPluginIds = prefs.enabledPluginIds + PluginId.JELLYFIN)
                }
                _connectionState.update {
                    it.copy(
                        isConnected = true,
                        baseUrl = session.baseUrl,
                        tailscaleUrl = session.tailscaleUrl,
                        connectionMode = session.connectionMode,
                        username = session.username,
                        serverName = session.serverName,
                        trustSelfSigned = session.trustSelfSignedCerts,
                        isBusy = false,
                        quickConnectCode = null,
                        quickConnectSecret = null,
                        errorMessage = null,
                        statusMessage = "Connected to ${session.serverName.ifBlank { session.baseUrl }} as ${session.username}.",
                    )
                }
                refreshLibraryInternal()
            }.onFailure { err ->
                // Set together with isBusy: the banner shows whatever message is there when the work ends.
                val friendly = ErrorUnwrapper.unwrap(err)
                _connectionState.update {
                    it.copy(
                        isBusy = false,
                        quickConnectCode = null,
                        quickConnectSecret = null,
                        errorMessage = unauthorizedMessage?.takeIf { friendly.httpCode == 401 } ?: friendly.message,
                    )
                }
            }
    }

    fun testConnection() {
        viewModelScope.launch(ioDispatcher) {
            _connectionState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = "Testing connection...") }
            when (val res = repository.getContinueWatching(limit = 1)) {
                is JellyfinResult.Success ->
                    _connectionState.update { it.copy(isBusy = false, statusMessage = "Connection OK — Jellyfin is reachable.") }
                is JellyfinResult.Unauthorized ->
                    _connectionState.update { it.copy(isBusy = false, errorMessage = res.message) }
                is JellyfinResult.Error ->
                    _connectionState.update { it.copy(isBusy = false, errorMessage = res.error.message) }
                JellyfinResult.Unconfigured ->
                    _connectionState.update { it.copy(isBusy = false, errorMessage = "Jellyfin server is not configured.") }
            }
        }
    }

    fun disconnect() {
        cancelQuickConnect()
        viewModelScope.launch(ioDispatcher) {
            authManager.disconnect()
            _libraryState.value = JellyfinLibraryUiState()
            playbackStore.clearSession()
            _selectedMediaItem.value = null
            _connectionState.value = JellyfinConnectionUiState(statusMessage = "Disconnected from Jellyfin.")
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch(ioDispatcher) { refreshLibraryInternal() }
    }

    private suspend fun refreshLibraryInternal() {
        _libraryState.update { it.copy(isLoading = true, errorMessage = null, isUnauthorized = false) }
        val resumeRes = repository.getContinueWatching()
        val nextUpRes = repository.getNextUp()
        val moviesRes = repository.getMovies()
        val showsRes = repository.getTvShows()
        val firstFailure = listOf(resumeRes, nextUpRes, moviesRes, showsRes).firstOrNull { it !is JellyfinResult.Success }
        _libraryState.update { state ->
            state.copy(
                continueWatching = (resumeRes as? JellyfinResult.Success)?.data ?: state.continueWatching,
                nextUp = (nextUpRes as? JellyfinResult.Success)?.data ?: state.nextUp,
                movies = (moviesRes as? JellyfinResult.Success)?.data ?: state.movies,
                tvShows = (showsRes as? JellyfinResult.Success)?.data ?: state.tvShows,
                isLoading = false,
                isUnauthorized = firstFailure is JellyfinResult.Unauthorized,
                errorMessage =
                    when (firstFailure) {
                        is JellyfinResult.Unauthorized -> firstFailure.message
                        is JellyfinResult.Error -> firstFailure.error.message
                        else -> null
                    },
            )
        }
    }

    fun loadSeriesDetail(series: JellyfinMediaItem) {
        viewModelScope.launch(ioDispatcher) {
            _libraryState.update { it.copy(selectedSeries = series, isLoading = true, errorMessage = null) }
            val seasonsRes = repository.getSeasons(series.id)
            val episodesRes = repository.getEpisodes(series.id)
            _libraryState.update { state ->
                state.copy(
                    seasons = (seasonsRes as? JellyfinResult.Success)?.data ?: emptyList(),
                    episodes = (episodesRes as? JellyfinResult.Success)?.data ?: emptyList(),
                    isLoading = false,
                    errorMessage = (episodesRes as? JellyfinResult.Error)?.error?.message,
                )
            }
        }
    }

    fun clearSeriesDetail() {
        _libraryState.update { it.copy(selectedSeries = null, seasons = emptyList(), episodes = emptyList()) }
    }

    fun search(query: String) {
        viewModelScope.launch(ioDispatcher) {
            when (val res = repository.search(query)) {
                is JellyfinResult.Success -> _libraryState.update { it.copy(searchResults = res.data) }
                else -> Unit
            }
        }
    }

    fun startPlayback(
        item: JellyfinMediaItem,
        startOver: Boolean = false,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val resumeMs = if (startOver) 0L else item.resumePositionMs
            when (val res = repository.resolvePlaybackPlan(item.id, resumeMs)) {
                is JellyfinResult.Success -> {
                    playbackStore.startSession(res.data, item)
                    val seriesId = item.seriesId
                    if (item.type == JellyfinMediaType.EPISODE &&
                        !seriesId.isNullOrBlank() &&
                        _libraryState.value.episodes.none { it.id == item.id }
                    ) {
                        val eps = (repository.getEpisodes(seriesId) as? JellyfinResult.Success)?.data
                        if (eps != null) _libraryState.update { it.copy(episodes = eps) }
                    }
                }
                is JellyfinResult.Error -> _libraryState.update { it.copy(errorMessage = res.error.message) }
                is JellyfinResult.Unauthorized -> _libraryState.update { it.copy(isUnauthorized = true, errorMessage = res.message) }
                JellyfinResult.Unconfigured -> Unit
            }
        }
    }

    fun clearPlayback() {
        playbackStore.clearSession()
    }

    suspend fun buildPlayerOkHttpClient(): okhttp3.OkHttpClient? = repository.buildPlayerOkHttpClient()

    fun reportPlaybackStart(
        plan: JellyfinPlaybackPlan,
        positionMs: Long,
    ) {
        viewModelScope.launch(ioDispatcher) { repository.reportPlaybackStart(plan, positionMs) }
    }

    fun reportPlaybackProgress(
        plan: JellyfinPlaybackPlan,
        positionMs: Long,
        isPaused: Boolean,
    ) {
        viewModelScope.launch(ioDispatcher) { repository.reportPlaybackProgress(plan, positionMs, isPaused) }
    }

    fun reportPlaybackStopped(
        plan: JellyfinPlaybackPlan,
        positionMs: Long,
    ) {
        viewModelScope.launch(ioDispatcher) {
            repository.reportPlaybackStopped(plan, positionMs)
            refreshLibraryInternal()
        }
    }

    fun togglePlayed(item: JellyfinMediaItem) {
        viewModelScope.launch(ioDispatcher) {
            if (repository.setPlayed(item.id, !item.isPlayed) is JellyfinResult.Success) {
                refreshLibraryInternal()
            }
        }
    }

    fun playMediaImmediately(
        unified: UnifiedMediaItem,
        useExternalPlayer: Boolean,
        onLaunchIntent: (Intent) -> Unit,
        onPlayLocal: ((dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile) -> Unit)?,
        onFallbackOpenDetails: (UnifiedMediaItem) -> Unit,
    ) {
        if (unified.item.type == JellyfinMediaType.SERIES && unified.isStreaming) {
            val seriesId = unified.item.id
            if (!inFlightSeriesPlayIds.add(seriesId)) return
            viewModelScope.launch(ioDispatcher) {
                try {
                    val episodes =
                        (repository.getEpisodes(seriesId) as? JellyfinResult.Success)?.data
                            ?: emptyList()
                    val target = resolveMediaPrimaryPlayTarget(unified, episodes)
                    if (target is MediaPrimaryPlayTarget.OpenDetails ||
                        (target is MediaPrimaryPlayTarget.PlayLocal && onPlayLocal == null)
                    ) {
                        withContext(Dispatchers.Main) { onFallbackOpenDetails(unified) }
                    } else {
                        dispatchResolvedPlayTarget(
                            target = target,
                            unified = unified,
                            onPlayLocal = onPlayLocal,
                            onPlayStream = { item, startOver ->
                                if (useExternalPlayer) {
                                    launchExternalPlayer(item, startOver, onLaunchIntent)
                                } else {
                                    startPlayback(item, startOver)
                                }
                            },
                            onFallbackOpenDetails = onFallbackOpenDetails,
                        )
                    }
                } finally {
                    inFlightSeriesPlayIds.remove(seriesId)
                }
            }
            return
        }
        dispatchResolvedPlayTarget(
            target = resolveMediaPrimaryPlayTarget(unified),
            unified = unified,
            onPlayLocal = onPlayLocal,
            onPlayStream = { item, startOver ->
                if (useExternalPlayer) {
                    launchExternalPlayer(item, startOver, onLaunchIntent)
                } else {
                    startPlayback(item, startOver)
                }
            },
            onFallbackOpenDetails = onFallbackOpenDetails,
        )
    }

    fun selectMediaItem(item: JellyfinMediaItem?) {
        _selectedMediaItem.value = item
        if (item == null) {
            clearSeriesDetail()
        } else if (item.type == JellyfinMediaType.SERIES) {
            loadSeriesDetail(item)
        }
    }

    fun launchExternalPlayer(
        item: JellyfinMediaItem,
        startOver: Boolean = false,
        onLaunchIntent: (Intent) -> Unit,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val resumeMs = if (startOver) 0L else item.resumePositionMs
            when (val res = repository.resolvePlaybackPlan(item.id, resumeMs)) {
                is JellyfinResult.Success -> onLaunchIntent(buildExternalPlayerIntent(res.data, item.title))
                is JellyfinResult.Error -> _libraryState.update { it.copy(errorMessage = res.error.message) }
                is JellyfinResult.Unauthorized -> _libraryState.update { it.copy(isUnauthorized = true, errorMessage = res.message) }
                JellyfinResult.Unconfigured -> Unit
            }
        }
    }

    fun buildExternalPlayerIntent(
        plan: JellyfinPlaybackPlan,
        title: String,
    ): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(plan.streamUrl), "video/*")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    companion object {
        private const val QUICK_CONNECT_POLL_MS = 2_000L
        private const val QUICK_CONNECT_MAX_POLLS = 60
    }
}

private fun dispatchResolvedPlayTarget(
    target: MediaPrimaryPlayTarget,
    unified: UnifiedMediaItem,
    onPlayLocal: ((dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile) -> Unit)?,
    onPlayStream: (JellyfinMediaItem, Boolean) -> Unit,
    onFallbackOpenDetails: (UnifiedMediaItem) -> Unit,
) {
    when (target) {
        is MediaPrimaryPlayTarget.PlayLocal -> {
            if (onPlayLocal != null) onPlayLocal(target.file) else onFallbackOpenDetails(unified)
        }
        is MediaPrimaryPlayTarget.PlayStream -> onPlayStream(target.item, target.startOver)
        is MediaPrimaryPlayTarget.OpenDetails -> onFallbackOpenDetails(unified)
    }
}
