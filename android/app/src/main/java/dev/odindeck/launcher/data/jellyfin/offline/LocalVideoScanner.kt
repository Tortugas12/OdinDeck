package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans a user-picked SAF tree URI for video files (both Jellyfin-tracked downloads and
 * manually dropped files) using SafDirectoryHelper's single-IPC ContentResolver query.
 * Gracefully handles missing folder, revoked SAF permissions, or ejected microSD cards.
 */
@Singleton
class LocalVideoScanner
    @Inject
    constructor(
        private val safHelper: SafDirectoryHelper,
        private val store: JellyfinOfflineStore,
    ) {
        fun scanFolder(treeUriString: String?): LocalFolderScanResult {
            val manifest = store.manifest.value
            val completedDownloads =
                manifest.downloads.filter { it.status == JellyfinOfflineDownloadStatus.COMPLETED }

            if (treeUriString.isNullOrBlank()) {
                val trackedOnly =
                    LocalVideoScannerFilter.mergeLocalVideos(
                        completedDownloads = completedDownloads,
                        scannedEntries = emptyList(),
                        resumeByItemId = manifest.resumeByItemId,
                    )
                return LocalFolderScanResult(
                    status = LocalFolderScanStatus.NO_FOLDER,
                    videos = trackedOnly,
                    message = "Pick a Local Video Folder in Settings → Jellyfin Media to store offline downloads and scan local videos.",
                )
            }

            if (!safHelper.hasPersistedPermission(treeUriString)) {
                return LocalFolderScanResult(
                    status = LocalFolderScanStatus.PERMISSION_REVOKED,
                    videos = emptyList(),
                    message = "Folder access permission was revoked. Re-select your Local Video Folder in Settings → Jellyfin Media.",
                )
            }

            val treeUri =
                runCatchingCancellable { Uri.parse(treeUriString) }.getOrNull()
                    ?: return LocalFolderScanResult(
                        status = LocalFolderScanStatus.FOLDER_UNAVAILABLE,
                        videos = emptyList(),
                        message = "Saved Local Video Folder URI is invalid. Please pick a new folder.",
                    )

            val folderName = safHelper.resolveTreeDisplayName(treeUri)
            val entries =
                runCatchingCancellable { safHelper.listChildren(treeUri) }.getOrNull()
                    ?: return LocalFolderScanResult(
                        status = LocalFolderScanStatus.FOLDER_UNAVAILABLE,
                        videos = emptyList(),
                        folderDisplayName = folderName,
                        message = "Local Video Folder is unavailable (microSD card ejected or folder deleted).",
                    )

            val videos =
                LocalVideoScannerFilter.mergeLocalVideos(
                    completedDownloads = completedDownloads,
                    scannedEntries = entries,
                    resumeByItemId = manifest.resumeByItemId,
                )
            return LocalFolderScanResult(
                status = LocalFolderScanStatus.OK,
                videos = videos,
                folderDisplayName = folderName,
            )
        }
    }
