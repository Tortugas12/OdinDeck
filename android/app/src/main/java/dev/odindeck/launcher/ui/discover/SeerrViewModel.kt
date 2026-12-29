package dev.odindeck.launcher.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.seerr.SeerrAuthManager
import dev.odindeck.launcher.data.seerr.SeerrExtraConfig
import dev.odindeck.launcher.data.seerr.SeerrMediaResultDto
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.data.seerr.SeerrPagedResponseDto
import dev.odindeck.launcher.data.seerr.SeerrRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for Seerr (Movies/TV discovery, search, requests, and active Radarr/Sonarr downloads).
 * Isolated from SettingsViewModel to respect Detekt ceilings and lifecycle-driven refresh.
 */
@HiltViewModel
class SeerrViewModel(
    private val authManager: SeerrAuthManager,
    private val repository: SeerrRepository,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    @Inject
    constructor(
        authManager: SeerrAuthManager,
        repository: SeerrRepository,
    ) : this(authManager, repository, Dispatchers.IO)

    private val _uiState = MutableStateFlow(SeerrUiState())
    val uiState: StateFlow<SeerrUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(ioDispatcher) {
            authManager.observeConfig().collect { config ->
                _uiState.update { current ->
                    reduceSeerrConfigSnapshot(
                        current = current,
                        config = config,
                        extra = authManager.parseExtraConfig(config),
                        hasApiKey = !authManager.getStoredApiKey().isNullOrBlank(),
                    )
                }
            }
        }
    }

    fun saveAndTestConnection(
        rawBaseUrl: String,
        rawApiKey: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
        connectionMode: String = SeerrExtraConfig.CONNECTION_MODE_AUTO,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val trimmedUrl = rawBaseUrl.trim()
            val trimmedTs = tailscaleUrl.trim()
            if (trimmedUrl.isBlank() && trimmedTs.isBlank()) {
                _uiState.update { it.copy(connectionStatusMessage = "Enter a Seerr LAN URL or Tailscale URL.") }
                return@launch
            }
            _uiState.update { it.copy(isTestingConnection = true, connectionStatusMessage = null, actionError = null) }
            val resolvedUrl =
                if (trimmedUrl.isNotBlank()) {
                    authManager.probeReachableBaseUrl(trimmedUrl, trustSelfSigned) ?: trimmedUrl
                } else {
                    ""
                }
            val resolvedTs =
                if (trimmedTs.isNotBlank() && trimmedUrl.isBlank()) {
                    authManager.probeReachableBaseUrl(trimmedTs, trustSelfSigned) ?: trimmedTs
                } else {
                    trimmedTs
                }
            val mode = SeerrExtraConfig.normalizeConnectionMode(connectionMode)
            authManager.saveCredentials(resolvedUrl, rawApiKey, trustSelfSigned, resolvedTs, mode)
            val result = authManager.verifyCurrentConnection()
            _uiState.update { current ->
                reduceSeerrAuthCheckResult(
                    current = current,
                    result = result,
                    resolvedUrl = resolvedUrl,
                    tailscaleUrl = resolvedTs,
                    connectionMode = mode,
                    trustSelfSigned = trustSelfSigned,
                    hasKey = !authManager.getStoredApiKey().isNullOrBlank(),
                )
            }
        }
    }

    fun testConnection() {
        viewModelScope.launch(ioDispatcher) {
            val cur = _uiState.value
            if (!cur.isConfigured) return@launch
            _uiState.update { it.copy(isTestingConnection = true, connectionStatusMessage = null) }
            val result = authManager.verifyCurrentConnection()
            _uiState.update { current ->
                reduceSeerrAuthCheckResult(
                    current = current,
                    result = result,
                    resolvedUrl = cur.baseUrl,
                    tailscaleUrl = cur.tailscaleUrl,
                    connectionMode = cur.connectionMode,
                    trustSelfSigned = cur.trustSelfSigned,
                    hasKey = !authManager.getStoredApiKey().isNullOrBlank(),
                )
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { authManager.disconnect() }
            _uiState.value = SeerrUiState(connectionStatusMessage = "Disconnected from Seerr.")
        }
    }

    fun refreshSession() {
        viewModelScope.launch(ioDispatcher) {
            if (!_uiState.value.isConfigured) return@launch
            when (val me = repository.getMe()) {
                is SeerrRepository.SeerrResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isConnected = true,
                            isUnauthorized = false,
                            username = me.data.resolvedName.ifBlank { it.username },
                            permissions = resolveSeerrPermissions(me.data.permissions),
                        )
                    }
                }
                SeerrRepository.SeerrResult.Unauthorized ->
                    _uiState.update { it.copy(isConnected = false, isUnauthorized = true) }
                is SeerrRepository.SeerrResult.Forbidden ->
                    _uiState.update { it.copy(actionError = me.message) }
                is SeerrRepository.SeerrResult.Error ->
                    _uiState.update { it.copy(isConnected = false, browseError = me.error.message) }
            }
        }
    }

    fun setViewMode(mode: SeerrMoviesTvViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        if (mode == SeerrMoviesTvViewMode.REQUESTS) {
            refreshRequests()
        } else if (!_uiState.value.hasBrowseShelves) {
            refreshBrowseShelves()
        }
    }

    fun setRequestFilter(filter: SeerrRequestFilter) {
        _uiState.update { it.copy(requestFilter = filter) }
        refreshRequests(filter = filter)
    }

    fun refreshBrowseShelves(
        force: Boolean = false,
        page: Int = 1,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val cur = _uiState.value
            val targetPage = page.coerceAtLeast(1)
            val isAppend = targetPage > 1
            if (!cur.isConfigured) return@launch
            val skipInitial = !force && !isAppend && (cur.hasBrowseShelves || cur.isBrowseLoading)
            val skipAppend = isAppend && (cur.isBrowseLoading || !cur.browseHasMore)
            if (skipInitial || skipAppend) return@launch
            _uiState.update { it.copy(isBrowseLoading = true, browseError = null) }
            val results =
                coroutineScope {
                    val trendingDef = async { repository.getTrending(page = targetPage) }
                    val moviesDef = async { repository.getPopularMovies(page = targetPage) }
                    val tvDef = async { repository.getPopularTv(page = targetPage) }
                    val upMoviesDef = async { repository.getUpcomingMovies(page = targetPage) }
                    val upTvDef = async { repository.getUpcomingTv(page = targetPage) }
                    SeerrShelfFetchBundle(
                        trending = trendingDef.await(),
                        popularMovies = moviesDef.await(),
                        popularTv = tvDef.await(),
                        upcomingMovies = upMoviesDef.await(),
                        upcomingTv = upTvDef.await(),
                    )
                }
            _uiState.update { current -> reduceSeerrShelfBundle(current, results, page = targetPage, append = isAppend) }
        }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    fun updateSearch(
        query: String,
        typeFilter: SeerrSearchTypeFilter = _uiState.value.searchTypeFilter,
    ) {
        val trimmed = query.trim()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchTypeFilter = typeFilter,
                searchPage = 1,
                searchError = null,
            )
        }
        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(searchResults = emptyList(), searchTotalPages = 1, searchTotalResults = 0, isSearchLoading = false)
            }
        } else {
            runSearch(trimmed, page = 1, debounceMs = SEARCH_DEBOUNCE_MS)
        }
    }

    fun setSearchTypeFilter(filter: SeerrSearchTypeFilter) {
        _uiState.update { it.copy(searchTypeFilter = filter) }
    }

    fun setSearchPage(page: Int) {
        val cur = _uiState.value
        val trimmed = cur.searchQuery.trim()
        if (trimmed.isBlank()) return
        val clamped = page.coerceIn(1, cur.searchTotalPages.coerceAtLeast(1))
        _uiState.update { it.copy(searchPage = clamped) }
        runSearch(trimmed, clamped, debounceMs = 0L)
    }

    fun clearSearch(preserveTypeFilter: Boolean = false) {
        val cur = _uiState.value
        val alreadyEmpty = cur.searchQuery.isBlank() && cur.searchResults.isEmpty() && !cur.isSearchLoading
        if (preserveTypeFilter && alreadyEmpty && cur.searchError == null) return
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchTypeFilter = if (preserveTypeFilter) it.searchTypeFilter else SeerrSearchTypeFilter.ALL,
                searchResults = emptyList(),
                searchPage = 1,
                searchTotalPages = 1,
                searchTotalResults = 0,
                isSearchLoading = false,
                searchError = null,
            )
        }
    }

    private fun runSearch(
        query: String,
        page: Int,
        debounceMs: Long = 0L,
    ) {
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch(ioDispatcher) {
                if (!_uiState.value.isConfigured) return@launch
                if (debounceMs > 0L) kotlinx.coroutines.delay(debounceMs)
                _uiState.update { it.copy(isSearchLoading = true, searchError = null) }
                when (val res = repository.search(query = query, page = page)) {
                    is SeerrRepository.SeerrResult.Success -> {
                        val cards = res.data.results.mapNotNull { it.toCardUi() }
                        _uiState.update {
                            it.copy(
                                isConnected = true,
                                isUnauthorized = false,
                                searchResults = cards,
                                searchPage = res.data.page.coerceAtLeast(1),
                                searchTotalPages = res.data.totalPages.coerceAtLeast(1),
                                searchTotalResults = res.data.totalResults.coerceAtLeast(cards.size),
                                isSearchLoading = false,
                                searchError = null,
                            )
                        }
                    }
                    else ->
                        _uiState.update {
                            it.copy(
                                isSearchLoading = false,
                                isUnauthorized = res is SeerrRepository.SeerrResult.Unauthorized,
                                searchError = formatSeerrFailure(res),
                            )
                        }
                }
            }
    }

    fun refreshRequests(
        filter: SeerrRequestFilter = _uiState.value.requestFilter,
        page: Int = 1,
    ) {
        viewModelScope.launch(ioDispatcher) {
            val cur = _uiState.value
            if (!cur.isConfigured) return@launch
            val targetPage = page.coerceAtLeast(1)
            val isAppend = targetPage > 1
            if (isAppend && (cur.isRequestsLoading || !cur.requestsHasMore)) return@launch
            val skip = (targetPage - 1) * REQUESTS_PAGE_SIZE
            _uiState.update { it.copy(isRequestsLoading = true, requestsError = null) }
            when (val res = repository.getRequestsEnriched(filter = filter.apiValue, take = REQUESTS_PAGE_SIZE, skip = skip)) {
                is SeerrRepository.SeerrResult.Success -> {
                    val items = res.data.mapNotNull { it.toRequestItemUi() }
                    _uiState.update {
                        val merged =
                            if (isAppend) {
                                (it.requests + items).distinctBy { req -> req.requestId }
                            } else {
                                items
                            }
                        it.copy(
                            isConnected = true,
                            isUnauthorized = false,
                            requests = merged,
                            requestsPage = targetPage,
                            requestsHasMore = res.data.size >= REQUESTS_PAGE_SIZE,
                            isRequestsLoading = false,
                            requestsError = null,
                        )
                    }
                }
                else ->
                    _uiState.update {
                        it.copy(
                            isRequestsLoading = false,
                            isUnauthorized = res is SeerrRepository.SeerrResult.Unauthorized,
                            requestsError = formatSeerrFailure(res),
                        )
                    }
            }
        }
    }

    fun refreshActiveDownloads(isBackgroundPoll: Boolean = false) {
        viewModelScope.launch(ioDispatcher) {
            if (!_uiState.value.isConfigured) return@launch
            _uiState.update {
                it.copy(
                    isLiveDownloadsLoading = !isBackgroundPoll && it.liveDownloads.isEmpty(),
                    liveDownloadsError = null,
                )
            }
            when (val res = repository.getActiveDownloadRequests(take = ACTIVE_DOWNLOADS_LIMIT)) {
                is SeerrRepository.SeerrResult.Success -> {
                    val canManage = _uiState.value.permissions.canManageRequests || _uiState.value.permissions.isAdmin
                    val liveItems = buildSeerrLiveDownloads(res.data, canManage)
                    _uiState.update {
                        it.copy(
                            isConnected = true,
                            liveDownloads = liveItems,
                            isLiveDownloadsLoading = false,
                            liveDownloadsError = null,
                        )
                    }
                }
                else ->
                    _uiState.update {
                        it.copy(
                            isLiveDownloadsLoading = false,
                            liveDownloadsError = formatSeerrFailure(res),
                        )
                    }
            }
        }
    }

    fun openDetail(
        mediaType: SeerrMediaType,
        tmdbId: Int,
        seedCard: SeerrMediaCardUi? = null,
    ) {
        if (tmdbId <= 0) return
        if (seedCard != null) {
            _uiState.update {
                it.copy(
                    selectedDetail =
                        SeerrDetailUi(
                            tmdbId = seedCard.tmdbId,
                            mediaType = seedCard.mediaType,
                            title = seedCard.title,
                            year = seedCard.year,
                            overview = seedCard.overview,
                            voteAverage = seedCard.voteAverage,
                            posterUrl = seedCard.posterUrl,
                            backdropUrl = seedCard.backdropUrl,
                            mediaStatus = seedCard.mediaStatus,
                        ),
                    isDetailLoading = true,
                    detailError = null,
                )
            }
        } else {
            _uiState.update { it.copy(isDetailLoading = true, detailError = null) }
        }
        viewModelScope.launch(ioDispatcher) {
            when (mediaType) {
                SeerrMediaType.MOVIE ->
                    _uiState.update { reduceSeerrDetailResult(it, repository.getMovieDetail(tmdbId)) { d -> d.toDetailUi() } }
                SeerrMediaType.TV ->
                    _uiState.update { reduceSeerrDetailResult(it, repository.getTvDetail(tmdbId)) { d -> d.toDetailUi() } }
            }
        }
    }

    fun dismissDetail() {
        _uiState.update { it.copy(selectedDetail = null, isDetailLoading = false, detailError = null) }
    }

    fun requestMovie(
        tmdbId: Int,
        title: String,
        is4k: Boolean = false,
    ) {
        val qualitySuffix = if (is4k) " (4K)" else ""
        runMutation(
            actionKey = "request_movie:$tmdbId:$is4k",
            successMessage = "Requested \"$title\"$qualitySuffix in Seerr.",
            action = { repository.createMovieRequest(tmdbId, is4k = is4k) },
            onSuccessRefresh = { refreshAfterMutation(SeerrMediaType.MOVIE, tmdbId) },
        )
    }

    fun requestTvSeasons(
        tmdbId: Int,
        title: String,
        seasons: List<Int>,
        is4k: Boolean = false,
    ) {
        if (seasons.isEmpty()) return
        val qualitySuffix = if (is4k) " (4K)" else ""
        runMutation(
            actionKey = "request_tv:$tmdbId:$is4k",
            successMessage = "Requested ${seasons.size} season(s) of \"$title\"$qualitySuffix in Seerr.",
            action = { repository.createTvRequest(tmdbId, seasons.sorted(), is4k = is4k) },
            onSuccessRefresh = { refreshAfterMutation(SeerrMediaType.TV, tmdbId) },
        )
    }

    fun cancelRequest(
        requestId: Int,
        title: String = "",
    ) {
        val label = if (title.isNotBlank()) "Cancelled request for \"$title\"." else "Cancelled Seerr request."
        runMutation(
            actionKey = "cancel_req:$requestId",
            successMessage = label,
            action = { repository.deleteRequest(requestId) },
            onSuccessRefresh = {
                val active = _uiState.value.selectedDetail
                refreshAfterMutation(active?.mediaType, active?.tmdbId)
            },
        )
    }

    fun approveRequest(
        requestId: Int,
        title: String = "",
    ) {
        val label = if (title.isNotBlank()) "Approved \"$title\"." else "Approved Seerr request."
        runMutation(
            actionKey = "approve_req:$requestId",
            successMessage = label,
            action = { repository.approveRequest(requestId) },
            onSuccessRefresh = {
                val active = _uiState.value.selectedDetail
                refreshAfterMutation(active?.mediaType, active?.tmdbId)
            },
        )
    }

    fun declineRequest(
        requestId: Int,
        title: String = "",
    ) {
        val label = if (title.isNotBlank()) "Declined \"$title\"." else "Declined Seerr request."
        runMutation(
            actionKey = "decline_req:$requestId",
            successMessage = label,
            action = { repository.declineRequest(requestId) },
            onSuccessRefresh = {
                val active = _uiState.value.selectedDetail
                refreshAfterMutation(active?.mediaType, active?.tmdbId)
            },
        )
    }

    fun clearActionBanner() {
        _uiState.update { it.copy(actionMessage = null, actionError = null) }
    }

    private fun refreshAfterMutation(
        detailType: SeerrMediaType?,
        detailTmdbId: Int?,
    ) {
        if (detailType != null && detailTmdbId != null && _uiState.value.selectedDetail?.tmdbId == detailTmdbId) {
            openDetail(detailType, detailTmdbId)
        }
        refreshRequests()
        refreshActiveDownloads(isBackgroundPoll = true)
        if (_uiState.value.searchQuery.isNotBlank()) {
            runSearch(_uiState.value.searchQuery.trim(), _uiState.value.searchPage)
        } else {
            refreshBrowseShelves(force = true)
        }
    }

    private fun runMutation(
        actionKey: String,
        successMessage: String,
        action: suspend () -> SeerrRepository.SeerrResult<*>,
        onSuccessRefresh: () -> Unit,
    ) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { it.copy(busyActionKey = actionKey, actionMessage = null, actionError = null) }
            when (val res = action()) {
                is SeerrRepository.SeerrResult.Success -> {
                    _uiState.update { it.copy(busyActionKey = null, actionMessage = successMessage) }
                    onSuccessRefresh()
                }
                else ->
                    _uiState.update {
                        it.copy(
                            busyActionKey = null,
                            isUnauthorized = res is SeerrRepository.SeerrResult.Unauthorized,
                            actionError = formatSeerrFailure(res),
                        )
                    }
            }
        }
    }

    companion object {
        private const val REQUESTS_PAGE_SIZE = 40
        private const val ACTIVE_DOWNLOADS_LIMIT = 30
        internal const val SEARCH_DEBOUNCE_MS = 250L
    }
}

private typealias SeerrMediaPageResult = SeerrRepository.SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>>

private data class SeerrShelfFetchBundle(
    val trending: SeerrMediaPageResult,
    val popularMovies: SeerrMediaPageResult,
    val popularTv: SeerrMediaPageResult,
    val upcomingMovies: SeerrMediaPageResult,
    val upcomingTv: SeerrMediaPageResult,
)

private fun reduceSeerrConfigSnapshot(
    current: SeerrUiState,
    config: ServerConfigEntity?,
    extra: SeerrExtraConfig,
    hasApiKey: Boolean,
): SeerrUiState {
    val baseUrl = config?.baseUrl?.trim().orEmpty()
    val configured = baseUrl.isNotBlank() || extra.tailscaleUrl.isNotBlank()
    return if (!configured) {
        SeerrUiState(
            trustSelfSigned = config?.trustSelfSignedCerts ?: false,
            hasStoredApiKey = hasApiKey,
            connectionStatusMessage = current.connectionStatusMessage,
        )
    } else {
        current.copy(
            isConfigured = true,
            baseUrl = baseUrl,
            tailscaleUrl = extra.tailscaleUrl,
            connectionMode = extra.connectionMode,
            trustSelfSigned = config?.trustSelfSignedCerts ?: false,
            hasStoredApiKey = hasApiKey,
            username = config?.username.orEmpty().ifBlank { current.username },
            serverVersion = extra.serverVersion.ifBlank { current.serverVersion },
        )
    }
}

private fun reduceSeerrAuthCheckResult(
    current: SeerrUiState,
    result: SeerrAuthManager.AuthCheckResult,
    resolvedUrl: String,
    tailscaleUrl: String,
    connectionMode: String,
    trustSelfSigned: Boolean,
    hasKey: Boolean,
): SeerrUiState {
    val configured = resolvedUrl.isNotBlank() || tailscaleUrl.isNotBlank()
    return when (result) {
        is SeerrAuthManager.AuthCheckResult.Authenticated -> {
            val userName = result.user.resolvedName
            val versionSuffix = if (result.serverVersion.isNotBlank()) " • v${result.serverVersion}" else ""
            current.copy(
                isConfigured = configured,
                isConnected = true,
                baseUrl = resolvedUrl,
                tailscaleUrl = tailscaleUrl.trim().trimEnd('/'),
                connectionMode = connectionMode,
                trustSelfSigned = trustSelfSigned,
                hasStoredApiKey = hasKey,
                username = userName,
                serverVersion = result.serverVersion,
                permissions = resolveSeerrPermissions(result.user.permissions),
                isTestingConnection = false,
                isUnauthorized = false,
                connectionStatusMessage = "Connected${if (userName.isNotBlank()) " as $userName" else ""}$versionSuffix",
            )
        }
        is SeerrAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept ->
            current.copy(
                isConfigured = configured,
                isConnected = false,
                isTestingConnection = false,
                isUnauthorized = false,
                hasStoredApiKey = hasKey,
                connectionStatusMessage = result.message,
            )
        SeerrAuthManager.AuthCheckResult.RequiresReAuth ->
            current.copy(
                isConfigured = configured,
                isConnected = false,
                isTestingConnection = false,
                isUnauthorized = true,
                hasStoredApiKey = hasKey,
                connectionStatusMessage = "Authentication failed (401). Check your Seerr API key.",
            )
        is SeerrAuthManager.AuthCheckResult.NetworkError ->
            current.copy(
                isConfigured = configured,
                isConnected = false,
                isTestingConnection = false,
                hasStoredApiKey = hasKey,
                connectionStatusMessage = result.error.message,
            )
    }
}

private fun reduceSeerrShelfBundle(
    current: SeerrUiState,
    bundle: SeerrShelfFetchBundle,
    page: Int = 1,
    append: Boolean = false,
): SeerrUiState {
    val all = listOf(bundle.trending, bundle.popularMovies, bundle.popularTv, bundle.upcomingMovies, bundle.upcomingTv)
    val firstFailure = all.firstOrNull { it !is SeerrRepository.SeerrResult.Success }
    if (all.none { it is SeerrRepository.SeerrResult.Success } && firstFailure != null) {
        return current.copy(
            isBrowseLoading = false,
            isConnected = if (firstFailure is SeerrRepository.SeerrResult.Unauthorized) false else current.isConnected,
            isUnauthorized = firstFailure is SeerrRepository.SeerrResult.Unauthorized,
            browseError = formatSeerrFailure(firstFailure),
        )
    }
    val hasMore =
        all
            .filterIsInstance<SeerrRepository.SeerrResult.Success<SeerrPagedResponseDto<SeerrMediaResultDto>>>()
            .any { page < it.data.totalPages }
    return current.copy(
        isConnected = true,
        isUnauthorized = false,
        trending = extractSeerrCards(bundle.trending, null, current.trending, append),
        popularMovies = extractSeerrCards(bundle.popularMovies, SeerrMediaType.MOVIE, current.popularMovies, append),
        popularTv = extractSeerrCards(bundle.popularTv, SeerrMediaType.TV, current.popularTv, append),
        upcomingMovies = extractSeerrCards(bundle.upcomingMovies, SeerrMediaType.MOVIE, current.upcomingMovies, append),
        upcomingTv = extractSeerrCards(bundle.upcomingTv, SeerrMediaType.TV, current.upcomingTv, append),
        browsePage = page,
        browseHasMore = hasMore,
        isBrowseLoading = false,
        browseError = null,
    )
}

private fun <T> reduceSeerrDetailResult(
    current: SeerrUiState,
    result: SeerrRepository.SeerrResult<T>,
    mapper: (T) -> SeerrDetailUi,
): SeerrUiState =
    when (result) {
        is SeerrRepository.SeerrResult.Success ->
            current.copy(selectedDetail = mapper(result.data), isDetailLoading = false, detailError = null)
        else ->
            current.copy(isDetailLoading = false, detailError = formatSeerrFailure(result))
    }

private fun extractSeerrCards(
    result: SeerrMediaPageResult,
    fallbackType: SeerrMediaType?,
    existing: List<SeerrMediaCardUi>,
    append: Boolean = false,
): List<SeerrMediaCardUi> =
    if (result is SeerrRepository.SeerrResult.Success) {
        val fetched = result.data.results.mapNotNull { it.toCardUi(fallbackType) }
        val combined = if (append) existing + fetched else fetched
        combined.distinctBy { it.stableKey }
    } else {
        existing
    }

private fun formatSeerrFailure(result: SeerrRepository.SeerrResult<*>): String =
    when (result) {
        SeerrRepository.SeerrResult.Unauthorized ->
            "Seerr authentication failed (401). Check your API key in Settings → Jellyfin Media (Seerr)."
        is SeerrRepository.SeerrResult.Forbidden -> result.message
        is SeerrRepository.SeerrResult.Error -> result.error.message
        is SeerrRepository.SeerrResult.Success -> ""
    }
