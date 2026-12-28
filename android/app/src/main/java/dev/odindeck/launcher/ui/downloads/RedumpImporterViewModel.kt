package dev.odindeck.launcher.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.redump.RedumpAuthManager
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.redump.RedumpRepository
import dev.odindeck.launcher.data.redump.RedumpUserDto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the optional Redump Importer integration in Downloads and Settings.
 * Kept isolated from SettingsViewModel to respect Detekt function ceilings and lifecycle polling.
 */
@HiltViewModel
class RedumpImporterViewModel(
    private val authManager: RedumpAuthManager,
    private val repository: RedumpRepository,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    @Inject
    constructor(
        authManager: RedumpAuthManager,
        repository: RedumpRepository,
    ) : this(authManager, repository, Dispatchers.IO)

    private val _uiState = MutableStateFlow(RedumpImporterUiState())
    val uiState: StateFlow<RedumpImporterUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { authManager.migrateRedumpPluginIfNeeded() }
        }
        observeServerConfig()
    }

    private fun observeServerConfig() {
        viewModelScope.launch(ioDispatcher) {
            authManager.observeConfig().collect { config ->
                applyConfigSnapshot(config)
            }
        }
    }

    private fun applyConfigSnapshot(config: ServerConfigEntity?) {
        val baseUrl = config?.baseUrl?.trim().orEmpty()
        val tailscaleUrl = authManager.getTailscaleUrl(config)
        val configured = baseUrl.isNotBlank() || tailscaleUrl.isNotBlank()
        val hasToken = !authManager.getStoredToken().isNullOrBlank()
        _uiState.update { current ->
            if (!configured) {
                RedumpImporterUiState(
                    baseUrl = "",
                    tailscaleUrl = "",
                    trustSelfSigned = config?.trustSelfSignedCerts ?: false,
                    hasStoredToken = hasToken,
                    connectionStatusMessage = current.connectionStatusMessage,
                )
            } else {
                current.copy(
                    isConfigured = true,
                    baseUrl = baseUrl,
                    tailscaleUrl = tailscaleUrl,
                    trustSelfSigned = config?.trustSelfSignedCerts ?: false,
                    hasStoredToken = hasToken,
                    username = config?.username.orEmpty().ifBlank { current.username },
                )
            }
        }
    }

    fun saveAndTestConnection(
        rawBaseUrl: String,
        rawToken: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
    ) {
        viewModelScope.launch(ioDispatcher) {
            val trimmedUrl = rawBaseUrl.trim()
            val trimmedTailscale = tailscaleUrl.trim()
            if (trimmedUrl.isBlank() && trimmedTailscale.isBlank()) {
                _uiState.update { it.copy(connectionStatusMessage = "Enter a Redump Importer server URL or Tailscale URL.") }
                return@launch
            }
            _uiState.update { it.copy(isTestingConnection = true, connectionStatusMessage = null, actionError = null) }
            val resolvedUrl =
                if (trimmedUrl.isNotBlank()) {
                    authManager.probeReachableBaseUrl(trimmedUrl, trustSelfSigned) ?: trimmedUrl
                } else {
                    ""
                }
            val resolvedTailscale =
                if (trimmedTailscale.isNotBlank() && trimmedUrl.isBlank()) {
                    authManager.probeReachableBaseUrl(trimmedTailscale, trustSelfSigned) ?: trimmedTailscale
                } else {
                    trimmedTailscale
                }
            authManager.saveCredentials(
                baseUrl = resolvedUrl,
                rawToken = rawToken,
                trustSelfSigned = trustSelfSigned,
                tailscaleUrl = resolvedTailscale,
            )
            val authResult = authManager.verifyCurrentConnection()
            applyAuthCheckResult(authResult, resolvedUrl, resolvedTailscale, trustSelfSigned)
        }
    }

    private suspend fun applyAuthCheckResult(
        result: RedumpAuthManager.AuthCheckResult,
        resolvedUrl: String,
        tailscaleUrl: String,
        trustSelfSigned: Boolean,
    ) {
        when (result) {
            is RedumpAuthManager.AuthCheckResult.Authenticated -> {
                applyAuthenticatedUser(result.user, resolvedUrl, tailscaleUrl, trustSelfSigned)
                loadCatalogsInternal()
            }
            is RedumpAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept -> {
                _uiState.update {
                    it.copy(
                        isConfigured = true,
                        isConnected = false,
                        isTestingConnection = false,
                        isUnauthorized = false,
                        hasStoredToken = !authManager.getStoredToken().isNullOrBlank(),
                        connectionStatusMessage = result.message,
                    )
                }
            }
            RedumpAuthManager.AuthCheckResult.RequiresReAuth -> {
                _uiState.update {
                    it.copy(
                        isConfigured = resolvedUrl.isNotBlank() || tailscaleUrl.isNotBlank(),
                        isConnected = false,
                        isTestingConnection = false,
                        isUnauthorized = true,
                        hasStoredToken = !authManager.getStoredToken().isNullOrBlank(),
                        permissions = RedumpPermissionsUi(),
                        connectionStatusMessage = "Authentication failed (401). Check your API token.",
                    )
                }
            }
            is RedumpAuthManager.AuthCheckResult.NetworkError -> {
                _uiState.update {
                    it.copy(
                        isConfigured = resolvedUrl.isNotBlank() || tailscaleUrl.isNotBlank(),
                        isConnected = false,
                        isTestingConnection = false,
                        hasStoredToken = !authManager.getStoredToken().isNullOrBlank(),
                        connectionStatusMessage = result.error.message,
                    )
                }
            }
        }
    }

    private fun applyAuthenticatedUser(
        user: RedumpUserDto,
        baseUrl: String,
        tailscaleUrl: String,
        trustSelfSigned: Boolean,
    ) {
        val perms = resolveRedumpPermissions(user)
        _uiState.update {
            it.copy(
                isConfigured = true,
                isConnected = true,
                baseUrl = baseUrl,
                tailscaleUrl = tailscaleUrl.trim().trimEnd('/'),
                trustSelfSigned = trustSelfSigned,
                hasStoredToken = true,
                username = user.username,
                role = user.role,
                permissions = perms,
                isTestingConnection = false,
                isUnauthorized = false,
                connectionStatusMessage = "Connected as ${user.username} (${user.role})",
            )
        }
    }

    fun disconnect() {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { authManager.disconnect() }
            _uiState.value = RedumpImporterUiState(connectionStatusMessage = "Disconnected from Redump Importer.")
        }
    }

    fun refreshSession() {
        viewModelScope.launch(ioDispatcher) {
            if (!_uiState.value.isConfigured) return@launch
            when (val meResult = repository.getMe()) {
                is RedumpRepository.RedumpResult.Success -> {
                    val user = meResult.data
                    _uiState.update {
                        it.copy(
                            isConnected = true,
                            isUnauthorized = false,
                            username = user.username,
                            role = user.role,
                            permissions = resolveRedumpPermissions(user),
                            liveError = null,
                        )
                    }
                    if (_uiState.value.catalogs.isEmpty()) {
                        loadCatalogsInternal()
                    }
                }
                RedumpRepository.RedumpResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            isConnected = false,
                            isUnauthorized = true,
                            hasStoredToken = !authManager.getStoredToken().isNullOrBlank(),
                            permissions = RedumpPermissionsUi(),
                        )
                    }
                }
                is RedumpRepository.RedumpResult.Forbidden -> {
                    _uiState.update { it.copy(actionError = meResult.message) }
                }
                is RedumpRepository.RedumpResult.Error -> {
                    _uiState.update { it.copy(isConnected = false, liveError = meResult.error.message) }
                }
            }
        }
    }

    fun refreshLiveStatus(isBackgroundPoll: Boolean = false) {
        viewModelScope.launch(ioDispatcher) {
            if (!_uiState.value.isConfigured) return@launch
            _uiState.update {
                it.copy(
                    isLiveLoading = !isBackgroundPoll && it.liveItems.isEmpty(),
                    isLiveRefreshing = isBackgroundPoll,
                )
            }
            if (_uiState.value.catalogs.isEmpty()) {
                loadCatalogsInternal()
            }
            val liveResult = repository.getLiveStatus()
            val queuedResult = repository.searchCatalog(status = "queued", pageSize = QUEUED_PAGE_SIZE)
            when (liveResult) {
                is RedumpRepository.RedumpResult.Success -> {
                    val queuedGames = (queuedResult as? RedumpRepository.RedumpResult.Success)?.data?.items.orEmpty()
                    val merged = mergeLiveQueueItems(liveResult.data.torrents, queuedGames, _uiState.value.catalogs)
                    _uiState.update {
                        it.copy(
                            isConnected = true,
                            isUnauthorized = false,
                            liveItems = merged,
                            isLiveLoading = false,
                            isLiveRefreshing = false,
                            liveError = null,
                        )
                    }
                }
                RedumpRepository.RedumpResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            isConnected = false,
                            isUnauthorized = true,
                            hasStoredToken = !authManager.getStoredToken().isNullOrBlank(),
                            permissions = RedumpPermissionsUi(),
                            isLiveLoading = false,
                            isLiveRefreshing = false,
                            liveError = "Session expired (401). Reconnect in Settings → RomM Server.",
                        )
                    }
                }
                is RedumpRepository.RedumpResult.Forbidden -> {
                    _uiState.update {
                        it.copy(isLiveLoading = false, isLiveRefreshing = false, liveError = liveResult.message)
                    }
                }
                is RedumpRepository.RedumpResult.Error -> {
                    _uiState.update {
                        it.copy(isLiveLoading = false, isLiveRefreshing = false, liveError = liveResult.error.message)
                    }
                }
            }
        }
    }

    fun updateBrowseFilters(
        query: String = _uiState.value.browseQuery,
        system: String = _uiState.value.browseSystem,
        status: String = _uiState.value.browseStatus,
        letter: String = _uiState.value.browseLetter,
    ) {
        _uiState.update {
            it.copy(
                browseQuery = query,
                browseSystem = system,
                browseStatus = status,
                browseLetter = letter,
                browsePage = 1,
            )
        }
        refreshBrowse(page = 1)
    }

    fun clearBrowseQuery() {
        val cur = _uiState.value
        if (cur.browseQuery.isBlank()) return
        updateBrowseFilters(
            query = "",
            system = cur.browseSystem,
            status = cur.browseStatus,
            letter = cur.browseLetter,
        )
    }

    fun setBrowsePage(page: Int) {
        val clamped = page.coerceIn(1, _uiState.value.browseTotalPages.coerceAtLeast(1))
        _uiState.update { it.copy(browsePage = clamped) }
        refreshBrowse(page = clamped)
    }

    fun refreshBrowse(page: Int = _uiState.value.browsePage) {
        viewModelScope.launch(ioDispatcher) {
            val state = _uiState.value
            if (!state.isConfigured) return@launch
            _uiState.update { it.copy(isBrowseLoading = true, browseError = null) }
            if (state.catalogs.isEmpty()) {
                loadCatalogsInternal()
            }
            val result =
                repository.searchCatalog(
                    query = state.browseQuery.trim(),
                    system = state.browseSystem,
                    status = state.browseStatus,
                    letter = state.browseLetter,
                    page = page.coerceAtLeast(1),
                    pageSize = BROWSE_PAGE_SIZE,
                )
            when (result) {
                is RedumpRepository.RedumpResult.Success -> {
                    val data = result.data
                    _uiState.update {
                        it.copy(
                            isConnected = true,
                            isUnauthorized = false,
                            browseItems = data.items,
                            browsePage = data.page,
                            browseTotalPages = data.totalPages.coerceAtLeast(1),
                            browseTotalItems = data.total,
                            isBrowseLoading = false,
                            browseError = null,
                        )
                    }
                }
                RedumpRepository.RedumpResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            isConnected = false,
                            isUnauthorized = true,
                            isBrowseLoading = false,
                            browseError = "Session expired (401). Reconnect in Settings → RomM Server.",
                        )
                    }
                }
                is RedumpRepository.RedumpResult.Forbidden -> {
                    _uiState.update { it.copy(isBrowseLoading = false, browseError = result.message) }
                }
                is RedumpRepository.RedumpResult.Error -> {
                    _uiState.update { it.copy(isBrowseLoading = false, browseError = result.error.message) }
                }
            }
        }
    }

    fun queueGameDownload(game: RedumpCatalogGameDto) {
        if (!_uiState.value.permissions.canDownload) {
            _uiState.update { it.copy(actionError = "Your account does not have permission to queue downloads.") }
            return
        }
        runMutation(
            actionKey = "queue:${game.catalogId}:${game.gameGroup}",
            successMessage = "Queued ${game.gameGroup} in qBittorrent.",
            action = { repository.queueDownload(game.catalogId, game.fileIndices) },
            onSuccessRefresh = {
                refreshLiveStatus(isBackgroundPoll = true)
                refreshBrowse()
            },
        )
    }

    fun cancelPriority(item: RedumpLiveQueueItemUi) {
        val catalogId = item.catalogId
        if (!_uiState.value.permissions.canDownload || catalogId == null || item.fileIndices.isEmpty()) {
            _uiState.update { it.copy(actionError = "Cannot cancel priority for this item.") }
            return
        }
        runMutation(
            actionKey = "cancel:${item.infoHash}:${item.title}",
            successMessage = "Cancelled priority for ${item.title}.",
            action = { repository.cancelPriority(catalogId, item.fileIndices) },
            onSuccessRefresh = {
                refreshLiveStatus(isBackgroundPoll = true)
                refreshBrowse()
            },
        )
    }

    fun stopTorrent(infoHash: String) {
        if (!_uiState.value.permissions.canDownload) {
            _uiState.update { it.copy(actionError = "Your account does not have permission to stop torrents.") }
            return
        }
        runMutation(
            actionKey = "stop:$infoHash",
            successMessage = "Stopped seeding torrent.",
            action = { repository.stopTorrent(infoHash) },
            onSuccessRefresh = { refreshLiveStatus(isBackgroundPoll = true) },
        )
    }

    fun refreshTrash() {
        viewModelScope.launch(ioDispatcher) {
            val state = _uiState.value
            if (!state.isConfigured || !state.permissions.canViewTrash) return@launch
            _uiState.update { it.copy(isTrashLoading = true, trashError = null) }
            when (val result = repository.listTrash()) {
                is RedumpRepository.RedumpResult.Success -> {
                    _uiState.update { it.copy(trashItems = result.data, isTrashLoading = false, trashError = null) }
                }
                RedumpRepository.RedumpResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            isConnected = false,
                            isUnauthorized = true,
                            isTrashLoading = false,
                            trashError = "Session expired (401). Reconnect in Settings → RomM Server.",
                        )
                    }
                }
                is RedumpRepository.RedumpResult.Forbidden -> {
                    _uiState.update { it.copy(isTrashLoading = false, trashError = result.message) }
                }
                is RedumpRepository.RedumpResult.Error -> {
                    _uiState.update { it.copy(isTrashLoading = false, trashError = result.error.message) }
                }
            }
        }
    }

    fun restoreTrashItem(trashId: String) {
        runMutation(
            actionKey = "restore:$trashId",
            successMessage = "Restored item from Trash.",
            action = { repository.restoreTrashItem(trashId) },
            onSuccessRefresh = {
                refreshTrash()
                refreshBrowse()
            },
        )
    }

    fun emptyTrash() {
        if (!_uiState.value.permissions.canEmptyTrash) {
            _uiState.update { it.copy(actionError = "Your account does not have permission to empty Trash.") }
            return
        }
        runMutation(
            actionKey = "empty_trash",
            successMessage = "Trash emptied permanently.",
            action = { repository.emptyTrash() },
            onSuccessRefresh = { refreshTrash() },
        )
    }

    fun clearActionBanner() {
        _uiState.update { it.copy(actionMessage = null, actionError = null) }
    }

    private suspend fun loadCatalogsInternal() {
        val result = repository.listCatalogs()
        if (result is RedumpRepository.RedumpResult.Success) {
            val systems =
                result.data
                    .map { it.systemSlug.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
            _uiState.update { it.copy(catalogs = result.data, availableSystems = systems) }
        }
    }

    private fun runMutation(
        actionKey: String,
        successMessage: String,
        action: suspend () -> RedumpRepository.RedumpResult<*>,
        onSuccessRefresh: () -> Unit,
    ) {
        viewModelScope.launch(ioDispatcher) {
            _uiState.update { it.copy(busyActionKey = actionKey, actionMessage = null, actionError = null) }
            when (val result = action()) {
                is RedumpRepository.RedumpResult.Success -> {
                    _uiState.update { it.copy(busyActionKey = null, actionMessage = successMessage) }
                    onSuccessRefresh()
                }
                is RedumpRepository.RedumpResult.Forbidden -> {
                    _uiState.update { it.copy(busyActionKey = null, actionError = result.message) }
                }
                RedumpRepository.RedumpResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            busyActionKey = null,
                            isConnected = false,
                            isUnauthorized = true,
                            actionError = "Session expired (401). Reconnect in Settings → RomM Server.",
                        )
                    }
                }
                is RedumpRepository.RedumpResult.Error -> {
                    _uiState.update { it.copy(busyActionKey = null, actionError = result.error.message) }
                }
            }
        }
    }

    companion object {
        private const val BROWSE_PAGE_SIZE = 30
        private const val QUEUED_PAGE_SIZE = 200
    }
}
