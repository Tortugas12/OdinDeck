package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadQueueManager
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineStore
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoScanner
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class JellyfinDownloadsUiState(
    val downloads: List<JellyfinOfflineDownloadRecord> = emptyList(),
    val localVideos: List<LocalVideoFile> = emptyList(),
    val scanStatus: LocalFolderScanStatus = LocalFolderScanStatus.NO_FOLDER,
    val folderDisplayName: String = "",
    val scanMessage: String? = null,
    val isScanning: Boolean = false,
    val wifiOnly: Boolean = true,
    val localFolderUri: String? = null,
    val moviesFolderUri: String? = null,
    val tvFolderUri: String? = null,
    val legacyFolderUri: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
) {
    val activeDownloadCount: Int
        get() = downloads.count { it.isActiveOrQueued }

    val hasAnyDownloadsOrLocalFolder: Boolean
        get() =
            downloads.isNotEmpty() ||
                !moviesFolderUri.isNullOrBlank() ||
                !tvFolderUri.isNullOrBlank() ||
                !legacyFolderUri.isNullOrBlank() ||
                !localFolderUri.isNullOrBlank()
}

@HiltViewModel
class JellyfinDownloadsViewModel(
    private val store: JellyfinOfflineStore,
    private val queueManager: JellyfinDownloadQueueManager,
    private val scanner: LocalVideoScanner,
    private val themeRepository: ThemePackRepository,
    private val jellyfinRepository: JellyfinRepository,
    private val playbackStore: JellyfinPlaybackSessionStore,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    @Inject
    constructor(
        store: JellyfinOfflineStore,
        queueManager: JellyfinDownloadQueueManager,
        scanner: LocalVideoScanner,
        themeRepository: ThemePackRepository,
        jellyfinRepository: JellyfinRepository,
        playbackStore: JellyfinPlaybackSessionStore,
    ) : this(
        store = store,
        queueManager = queueManager,
        scanner = scanner,
        themeRepository = themeRepository,
        jellyfinRepository = jellyfinRepository,
        playbackStore = playbackStore,
        ioDispatcher = Dispatchers.IO,
    )

    private val _uiState = MutableStateFlow(JellyfinDownloadsUiState())
    val uiState: StateFlow<JellyfinDownloadsUiState> = _uiState.asStateFlow()

    init {
        observeStore()
        observePreferences()
    }

    private fun observeStore() {
        viewModelScope.launch(ioDispatcher) {
            store.manifest.collect { manifest ->
                _uiState.update { it.copy(downloads = manifest.downloads) }
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch(ioDispatcher) {
            themeRepository.observePreferences().collect { prefs ->
                val prev = _uiState.value
                val folderChanged =
                    prev.moviesFolderUri != prefs.jellyfinMoviesFolderUri ||
                        prev.tvFolderUri != prefs.jellyfinTvFolderUri ||
                        prev.legacyFolderUri != prefs.jellyfinLocalFolderUri
                val primaryUri = prefs.effectiveJellyfinMoviesFolderUri() ?: prefs.effectiveJellyfinTvFolderUri()
                _uiState.update {
                    it.copy(
                        wifiOnly = prefs.jellyfinDownloadWifiOnly,
                        localFolderUri = primaryUri,
                        moviesFolderUri = prefs.jellyfinMoviesFolderUri,
                        tvFolderUri = prefs.jellyfinTvFolderUri,
                        legacyFolderUri = prefs.jellyfinLocalFolderUri,
                    )
                }
                if (folderChanged || _uiState.value.localVideos.isEmpty()) {
                    scanLocalVideosInternal(
                        moviesFolderUri = prefs.jellyfinMoviesFolderUri,
                        tvFolderUri = prefs.jellyfinTvFolderUri,
                        legacyFolderUri = prefs.jellyfinLocalFolderUri,
                    )
                }
            }
        }
    }

    fun enqueueDownload(
        item: JellyfinMediaItem,
        format: JellyfinDownloadFormat,
    ) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { queueManager.enqueueDownload(item, format) }
                .onSuccess { result ->
                    result
                        .onSuccess { rec ->
                            _uiState.update {
                                it.copy(
                                    actionMessage = "Queued ${rec.title} (${rec.format.displayLabel}) for offline download.",
                                    actionError = null,
                                )
                            }
                        }.onFailure { err ->
                            _uiState.update { it.copy(actionError = ErrorUnwrapper.unwrap(err).message) }
                        }
                }.onFailure { err ->
                    _uiState.update { it.copy(actionError = ErrorUnwrapper.unwrap(err).message) }
                }
        }
    }

    fun pauseDownload(downloadId: String) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { queueManager.pauseDownload(downloadId) }
        }
    }

    fun resumeDownload(downloadId: String) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { queueManager.resumeDownload(downloadId) }
        }
    }

    fun cancelDownload(downloadId: String) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { queueManager.cancelDownload(downloadId) }
        }
    }

    fun removeDownload(downloadId: String) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { queueManager.removeDownload(downloadId, deleteLocalFile = false) }
            rescanCurrentFolders()
        }
    }

    fun deleteLocalVideo(video: LocalVideoFile) {
        viewModelScope.launch(ioDispatcher) {
            val deleted =
                runCatchingCancellable { scanner.deleteLocalFile(video.uri) }
                    .getOrDefault(false)
            if (deleted) {
                if (video.isFromJellyfin) {
                    val downloadId =
                        video.id.removePrefix("jf:").takeIf { video.id.startsWith("jf:") }
                            ?: _uiState.value.downloads
                                .firstOrNull {
                                    it.itemId == video.jellyfinItemId ||
                                        (!it.documentUri.isNullOrBlank() && it.documentUri == video.uri)
                                }?.id
                    if (downloadId != null) {
                        runCatchingCancellable { queueManager.removeDownload(downloadId, deleteLocalFile = false) }
                    }
                }
                _uiState.update {
                    it.copy(
                        actionMessage = "Deleted local file: ${video.fileName}",
                        actionError = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        actionMessage = null,
                        actionError = "Could not delete local file: ${video.fileName}",
                    )
                }
            }
            rescanCurrentFolders()
        }
    }

    fun clearFinishedDownloads() {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable { store.clearFinishedDownloads() }
        }
    }

    fun refreshLocalVideos() {
        viewModelScope.launch(ioDispatcher) {
            rescanCurrentFolders()
        }
    }

    private fun rescanCurrentFolders() {
        val state = _uiState.value
        scanLocalVideosInternal(
            moviesFolderUri = state.moviesFolderUri,
            tvFolderUri = state.tvFolderUri,
            legacyFolderUri = state.legacyFolderUri,
        )
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable {
                themeRepository.updatePreferences { it.copy(jellyfinDownloadWifiOnly = enabled) }
            }
            _uiState.update { it.copy(wifiOnly = enabled) }
        }
    }

    fun playLocalVideo(video: LocalVideoFile) {
        val resumeMs = store.getLocalResume(video.jellyfinItemId ?: video.id)?.positionMs ?: video.resumePositionMs
        val plan = buildLocalPlaybackPlan(video, resumeMs)
        playbackStore.startSession(plan, video.toMediaItem())
    }

    fun playCompletedDownload(record: JellyfinOfflineDownloadRecord) {
        val uri = record.documentUri ?: return
        val resumeMs = store.getLocalResume(record.itemId)?.positionMs ?: 0L
        val video =
            LocalVideoFile(
                id = "jf:${record.id}",
                title = record.title,
                uri = uri,
                fileName = record.fileName,
                mimeType = "video/${record.format.fileExtension}",
                sizeBytes = record.totalBytes.coerceAtLeast(record.bytesDownloaded),
                runtimeMs = record.runtimeMs,
                resumePositionMs = resumeMs,
                isFromJellyfin = true,
                jellyfinItemId = record.itemId,
                seriesName = record.seriesName,
                seasonNumber = record.seasonNumber,
                episodeNumber = record.episodeNumber,
                overview = record.overview,
                primaryImageUrl = record.primaryImageUrl,
                formatLabel = record.format.displayLabel,
            )
        playLocalVideo(video)
    }

    fun saveLocalResumePosition(
        itemId: String,
        positionMs: Long,
        durationMs: Long,
        isJellyfinItem: Boolean,
    ) {
        viewModelScope.launch(ioDispatcher) {
            runCatchingCancellable {
                store.saveLocalResume(
                    itemId = itemId,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    enqueueServerSync = isJellyfinItem,
                )
            }
        }
    }

    fun flushPendingSyncToServer() {
        viewModelScope.launch(ioDispatcher) {
            val pending = store.getPendingSyncItems()
            pending.forEach { entry ->
                val result =
                    runCatchingCancellable {
                        val stopPlan =
                            JellyfinPlaybackPlan(
                                itemId = entry.itemId,
                                mediaSourceId = entry.itemId,
                                playSessionId = "offline-sync-${entry.itemId}",
                                streamUrl = "",
                                isDirectPlay = true,
                                isHls = false,
                                resumePositionMs = entry.positionMs,
                            )
                        val stopped = jellyfinRepository.reportPlaybackStopped(stopPlan, entry.positionMs)
                        val playedOk =
                            if (entry.isPlayed) {
                                jellyfinRepository.setPlayed(entry.itemId, true) is JellyfinResult.Success
                            } else {
                                true
                            }
                        if (stopped is JellyfinResult.Success && playedOk) {
                            store.markPendingSynced(entry.itemId, entry.updatedAt)
                        }
                    }
                result.onFailure { /* Best-effort: retry next time connectivity is available. */ }
            }
        }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null, actionError = null) }
    }

    private fun scanLocalVideosInternal(
        moviesFolderUri: String?,
        tvFolderUri: String?,
        legacyFolderUri: String?,
    ) {
        _uiState.update { it.copy(isScanning = true) }
        val result =
            runCatchingCancellable { scanner.scanFolders(moviesFolderUri, tvFolderUri, legacyFolderUri) }
                .getOrElse { err ->
                    return _uiState.update {
                        it.copy(
                            isScanning = false,
                            scanStatus = LocalFolderScanStatus.FOLDER_UNAVAILABLE,
                            scanMessage = err.message ?: "Unable to read Local Video Folder.",
                        )
                    }
                }
        _uiState.update {
            it.copy(
                isScanning = false,
                localVideos = result.videos,
                scanStatus = result.status,
                folderDisplayName = result.folderDisplayName,
                scanMessage = result.message,
            )
        }
    }

    companion object {
        fun buildLocalPlaybackPlan(
            video: LocalVideoFile,
            resumePositionMs: Long = video.resumePositionMs,
        ): JellyfinPlaybackPlan =
            JellyfinPlaybackPlan(
                itemId = video.jellyfinItemId ?: video.id,
                mediaSourceId = "local",
                playSessionId = LOCAL_SESSION_ID,
                streamUrl = video.uri,
                isDirectPlay = true,
                isHls = false,
                resumePositionMs = resumePositionMs.coerceAtLeast(0L),
            )

        const val LOCAL_SESSION_ID = "odindeck_local_offline"

        fun isLocalPlaybackPlan(plan: JellyfinPlaybackPlan): Boolean =
            plan.playSessionId == LOCAL_SESSION_ID ||
                plan.streamUrl.startsWith("content://", ignoreCase = true) ||
                plan.streamUrl.startsWith("file://", ignoreCase = true)

        fun isCompleted(record: JellyfinOfflineDownloadRecord): Boolean = record.status == JellyfinOfflineDownloadStatus.COMPLETED
    }
}
