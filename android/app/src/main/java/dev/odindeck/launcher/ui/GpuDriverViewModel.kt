package dev.odindeck.launcher.ui

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.drivers.DriverCompatibility
import dev.odindeck.launcher.data.drivers.DriverInstallResult
import dev.odindeck.launcher.data.drivers.EmulatorDriverTarget
import dev.odindeck.launcher.data.drivers.GpuDriverDefaults
import dev.odindeck.launcher.data.drivers.GpuDriverFeed
import dev.odindeck.launcher.data.drivers.GpuDriverFeedRepository
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverInstaller
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence
import dev.odindeck.launcher.data.drivers.GpuDriverUpdateWorker
import dev.odindeck.launcher.data.drivers.GpuHardwareDetector
import dev.odindeck.launcher.data.drivers.GpuHardwareInfo
import dev.odindeck.launcher.data.drivers.resolveSafeChildFile
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class DriverFilterTab(
    val label: String,
) {
    RECOMMENDED("Recommended"),
    COMPATIBLE("Compatible"),
    INSTALLED("Installed"),
    ALL("All"),
}

@Immutable
data class GpuDriverActions(
    val onSelectFilter: (DriverFilterTab) -> Unit = {},
    val onToggleUntagged: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onPruneOld: () -> Unit = {},
    val onPickDriversFolder: () -> Unit = {},
    val onOpenFeedsEditor: () -> Unit = {},
    val onDismissFeedsEditor: () -> Unit = {},
    val onToggleFeed: (String) -> Unit = {},
    val onAddFeed: (String) -> Unit = {},
    val onRemoveFeed: (String) -> Unit = {},
    val onSelectUpdateCadence: (GpuDriverUpdateCadence) -> Unit = {},
    val onDownloadOnly: (GpuDriverRelease) -> Unit = {},
    val onRequestInstall: (GpuDriverRelease) -> Unit = {},
    val onConfirmInstallTargets: (GpuDriverRelease, List<EmulatorDriverTarget>) -> Unit = { _, _ -> },
    val onDismissTargetPicker: () -> Unit = {},
    val onDismissSafHandoff: () -> Unit = {},
    val onLaunchEmulatorPackage: (String) -> Unit = {},
    val onUninstallRecord: (GpuDriverInstallRecord) -> Unit = {},
    val onRollbackRecord: (GpuDriverInstallRecord) -> Unit = {},
    val onBack: () -> Unit = {},
)

@Immutable
data class GpuDriverUiState(
    val hardware: GpuHardwareInfo = GpuHardwareInfo(),
    val releases: List<GpuDriverRelease> = emptyList(),
    val feeds: List<GpuDriverFeed> = GpuDriverDefaults.DEFAULT_FEEDS,
    val installHistory: List<GpuDriverInstallRecord> = emptyList(),
    val installedTargets: List<EmulatorDriverTarget> = emptyList(),
    val hasPrivilegedAccess: Boolean = false,
    val safFolderConfigured: Boolean = false,
    val updateCadence: GpuDriverUpdateCadence = GpuDriverUpdateCadence.DAILY,
    val selectedFilter: DriverFilterTab = DriverFilterTab.RECOMMENDED,
    val showUntaggedExperimental: Boolean = false,
    val isLoading: Boolean = false,
    val busyReleaseId: String? = null,
    val rateLimited: Boolean = false,
    val statusMessage: String? = null,
    val pendingTargetPickerRelease: GpuDriverRelease? = null,
    val pendingSafHandoff: DriverInstallResult.SafFallbackRequired? = null,
    val showFeedsEditor: Boolean = false,
)

fun filterGpuDriverReleases(
    releases: List<GpuDriverRelease>,
    installHistory: List<GpuDriverInstallRecord>,
    filter: DriverFilterTab,
    showUntagged: Boolean,
): List<GpuDriverRelease> {
    val installedIds = installHistory.mapTo(mutableSetOf()) { it.releaseId }
    return when (filter) {
        DriverFilterTab.RECOMMENDED ->
            releases.filter {
                it.compatibility == DriverCompatibility.RECOMMENDED ||
                    (showUntagged && it.compatibility == DriverCompatibility.UNTAGGED)
            }
        DriverFilterTab.COMPATIBLE ->
            releases.filter {
                it.compatibility == DriverCompatibility.RECOMMENDED ||
                    it.compatibility == DriverCompatibility.COMPATIBLE ||
                    (showUntagged && it.compatibility == DriverCompatibility.UNTAGGED)
            }
        DriverFilterTab.INSTALLED ->
            releases.filter { it.id in installedIds }
        DriverFilterTab.ALL ->
            if (showUntagged) {
                releases
            } else {
                releases.filter {
                    it.compatibility == DriverCompatibility.RECOMMENDED ||
                        it.compatibility == DriverCompatibility.COMPATIBLE
                }
            }
    }
}

@HiltViewModel
class GpuDriverViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val hardwareDetector: GpuHardwareDetector,
        private val feedRepository: GpuDriverFeedRepository,
        private val installer: GpuDriverInstaller,
        private val prefsRepo: ThemePackRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(GpuDriverUiState())
        val uiState: StateFlow<GpuDriverUiState> = mutableState.asStateFlow()
        private var refreshJob: Job? = null

        init {
            refresh()
        }

        fun refresh() {
            refreshJob?.cancel()
            refreshJob =
                viewModelScope.launch {
                    mutableState.update { it.copy(isLoading = true, statusMessage = null) }
                    val snapshot =
                        withContext(Dispatchers.IO) {
                            val hardware = hardwareDetector.detect()
                            val feeds = feedRepository.getFeeds()
                            val history = installer.getInstallHistory()
                            val targets = installer.detectInstalledTargets()
                            val privileged = installer.hasPrivilegedAccess()
                            val fetched = feedRepository.fetchAllReleases(hardware)
                            GpuDriverRefreshSnapshot(
                                hardware = hardware,
                                feeds = feeds,
                                history = history,
                                targets = targets,
                                privileged = privileged,
                                releases = fetched.releases,
                                rateLimited = fetched.rateLimited,
                            )
                        }
                    val prefs = prefsRepo.observePreferences().first()
                    val cadence =
                        GpuDriverUpdateCadence.entries.firstOrNull {
                            it.name.equals(prefs.gpuDriverUpdateCadence, ignoreCase = true)
                        } ?: GpuDriverUpdateCadence.DAILY
                    mutableState.update {
                        it.copy(
                            hardware = snapshot.hardware,
                            feeds = snapshot.feeds,
                            installHistory = snapshot.history,
                            installedTargets = snapshot.targets,
                            hasPrivilegedAccess = snapshot.privileged,
                            safFolderConfigured = !prefs.gpuDriverSafTreeUri.isNullOrBlank(),
                            updateCadence = cadence,
                            releases = snapshot.releases,
                            rateLimited = snapshot.rateLimited,
                            isLoading = false,
                        )
                    }
                }
        }

        fun selectFilter(tab: DriverFilterTab) {
            mutableState.update { it.copy(selectedFilter = tab) }
        }

        fun toggleShowUntagged() {
            mutableState.update { it.copy(showUntaggedExperimental = !it.showUntaggedExperimental) }
        }

        fun openTargetPicker(release: GpuDriverRelease) {
            mutableState.update { it.copy(pendingTargetPickerRelease = release) }
        }

        fun dismissTargetPicker() {
            mutableState.update { it.copy(pendingTargetPickerRelease = null) }
        }

        fun dismissSafHandoff() {
            mutableState.update { it.copy(pendingSafHandoff = null) }
        }

        fun openFeedsEditor() {
            mutableState.update { it.copy(showFeedsEditor = true) }
        }

        fun dismissFeedsEditor() {
            mutableState.update { it.copy(showFeedsEditor = false) }
        }

        fun setUpdateCadence(cadence: GpuDriverUpdateCadence) {
            mutableState.update { it.copy(updateCadence = cadence) }
            viewModelScope.launch {
                prefsRepo.updatePreferences { it.copy(gpuDriverUpdateCadence = cadence.name) }
                runCatching { GpuDriverUpdateWorker.schedule(context, cadence) }
            }
        }

        fun downloadOnly(release: GpuDriverRelease) {
            viewModelScope.launch {
                refreshJob?.join()
                mutableState.update { it.copy(busyReleaseId = release.id, statusMessage = null) }
                val destZip = resolveSafeChildFile(File(context.cacheDir, "gpu_driver_dl"), release.assetName)
                val zipFile =
                    feedRepository.downloadDriverZip(release, destZip).getOrElse { err ->
                        mutableState.update {
                            it.copy(busyReleaseId = null, statusMessage = err.message ?: "Download failed")
                        }
                        return@launch
                    }
                when (val result = installer.downloadToDriversFolder(release, zipFile)) {
                    is DriverInstallResult.DownloadedToFolder -> {
                        val updatedHistory = installer.getInstallHistory()
                        mutableState.update {
                            it.copy(
                                busyReleaseId = null,
                                installHistory = updatedHistory,
                                statusMessage = "Saved ${result.safFileName} to Drivers folder",
                            )
                        }
                    }
                    is DriverInstallResult.Failure -> {
                        mutableState.update {
                            it.copy(busyReleaseId = null, statusMessage = result.message)
                        }
                    }
                    else -> {
                        mutableState.update { it.copy(busyReleaseId = null) }
                    }
                }
            }
        }

        fun installToTargets(
            release: GpuDriverRelease,
            targets: List<EmulatorDriverTarget>,
        ) {
            viewModelScope.launch {
                mutableState.update {
                    it.copy(pendingTargetPickerRelease = null, busyReleaseId = release.id, statusMessage = null)
                }
                val destZip = resolveSafeChildFile(File(context.cacheDir, "gpu_driver_dl"), release.assetName)
                val downloadResult = feedRepository.downloadDriverZip(release, destZip)
                val zipFile =
                    downloadResult.getOrElse { err ->
                        mutableState.update {
                            it.copy(busyReleaseId = null, statusMessage = err.message ?: "Download failed")
                        }
                        return@launch
                    }
                when (val result = installer.installDriver(release, zipFile, targets)) {
                    is DriverInstallResult.Installed -> {
                        val updatedHistory = installer.getInstallHistory()
                        mutableState.update {
                            it.copy(
                                busyReleaseId = null,
                                installHistory = updatedHistory,
                                statusMessage = "Installed to ${result.targets.size} emulator(s)",
                            )
                        }
                    }
                    is DriverInstallResult.SafFallbackRequired -> {
                        val updatedHistory = installer.getInstallHistory()
                        mutableState.update {
                            it.copy(
                                busyReleaseId = null,
                                installHistory = updatedHistory,
                                pendingSafHandoff = result,
                            )
                        }
                    }
                    is DriverInstallResult.DownloadedToFolder -> {
                        val updatedHistory = installer.getInstallHistory()
                        mutableState.update {
                            it.copy(
                                busyReleaseId = null,
                                installHistory = updatedHistory,
                                statusMessage = "Saved ${result.safFileName} to Drivers folder",
                            )
                        }
                    }
                    is DriverInstallResult.Failure -> {
                        mutableState.update {
                            it.copy(busyReleaseId = null, statusMessage = result.message)
                        }
                    }
                }
            }
        }

        fun uninstallRecord(record: GpuDriverInstallRecord) {
            viewModelScope.launch {
                installer.uninstallRecord(record)
                val updatedHistory = installer.getInstallHistory()
                mutableState.update {
                    it.copy(installHistory = updatedHistory, statusMessage = "Removed ${record.assetName}")
                }
            }
        }

        fun rollbackRecord(record: GpuDriverInstallRecord) {
            viewModelScope.launch {
                val ok = installer.rollbackRecord(record)
                mutableState.update {
                    it.copy(
                        statusMessage =
                            if (ok) "Rolled back ${record.assetName}" else "Rollback copy unavailable",
                    )
                }
            }
        }

        fun pruneOldDownloads() {
            viewModelScope.launch {
                val deleted = installer.pruneOldDownloads()
                mutableState.update {
                    it.copy(statusMessage = "Pruned $deleted cached driver archive(s)")
                }
            }
        }

        fun toggleFeed(feedId: String) {
            viewModelScope.launch {
                val updated =
                    mutableState.value.feeds.map { feed ->
                        if (feed.id == feedId) feed.copy(enabled = !feed.enabled) else feed
                    }
                feedRepository.saveFeeds(updated)
                mutableState.update { it.copy(feeds = updated) }
            }
        }

        fun addCustomFeed(rawOwnerRepo: String) {
            val cleaned = rawOwnerRepo.trim().removePrefix("https://github.com/").trim('/')
            if (!cleaned.contains('/') || cleaned.count { it == '/' } != 1) return
            viewModelScope.launch {
                val current = mutableState.value.feeds
                if (current.any { it.ownerRepo.equals(cleaned, ignoreCase = true) }) return@launch
                val newFeed =
                    GpuDriverFeed(
                        id = "custom_${cleaned.lowercase().replace('/', '_')}",
                        ownerRepo = cleaned,
                        displayName = cleaned,
                        enabled = true,
                        isBuiltIn = false,
                    )
                val updated = current + newFeed
                feedRepository.saveFeeds(updated)
                mutableState.update { it.copy(feeds = updated) }
            }
        }

        fun removeFeed(feedId: String) {
            viewModelScope.launch {
                val updated = mutableState.value.feeds.filterNot { it.id == feedId && !it.isBuiltIn }
                feedRepository.saveFeeds(updated)
                mutableState.update { it.copy(feeds = updated) }
            }
        }
    }

private data class GpuDriverRefreshSnapshot(
    val hardware: GpuHardwareInfo,
    val feeds: List<GpuDriverFeed>,
    val history: List<GpuDriverInstallRecord>,
    val targets: List<EmulatorDriverTarget>,
    val privileged: Boolean,
    val releases: List<GpuDriverRelease>,
    val rateLimited: Boolean,
)
