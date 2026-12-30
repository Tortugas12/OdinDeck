package dev.odindeck.launcher.data.jellyfin.offline

import android.net.Uri
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans user-picked Movies and TV SAF tree URIs (plus optional legacy single folder URI)
 * for video files (both Jellyfin-tracked downloads and manually dropped files).
 * Supports 2-level nested subfolders (`Show Name / Season XX / SxxExx.mkv`) for TV/legacy folders.
 */
@Singleton
class LocalVideoScanner
    @Inject
    constructor(
        private val safHelper: SafDirectoryHelper,
        private val store: JellyfinOfflineStore,
    ) {
        fun scanFolder(treeUriString: String?): LocalFolderScanResult =
            scanFolders(
                moviesFolderUri = null,
                tvFolderUri = null,
                legacyFolderUri = treeUriString,
            )

        fun scanFolders(
            moviesFolderUri: String?,
            tvFolderUri: String?,
            legacyFolderUri: String? = null,
        ): LocalFolderScanResult {
            val manifest = store.manifest.value
            val completedDownloads =
                manifest.downloads.filter { it.status == JellyfinOfflineDownloadStatus.COMPLETED }
            val targets = buildFolderTargets(moviesFolderUri, tvFolderUri, legacyFolderUri)

            if (targets.isEmpty()) {
                val trackedOnly =
                    LocalVideoScannerFilter.mergeScannedLocalVideos(
                        completedDownloads = completedDownloads,
                        scannedEntries = emptyList(),
                        resumeByItemId = manifest.resumeByItemId,
                    )
                return LocalFolderScanResult(
                    status = LocalFolderScanStatus.NO_FOLDER,
                    videos = trackedOnly,
                    message =
                        "Pick Movies or TV Shows folders in Settings → Jellyfin Media " +
                            "to store offline downloads and scan local videos.",
                )
            }

            val outcomes = targets.map { (uriString, kind) -> scanSingleFolder(uriString, kind) }
            val merged = mergeFolderOutcomes(outcomes)
            val videos =
                LocalVideoScannerFilter.mergeScannedLocalVideos(
                    completedDownloads = completedDownloads,
                    scannedEntries = merged.entries,
                    resumeByItemId = manifest.resumeByItemId,
                )
            return LocalFolderScanResult(
                status = merged.status,
                videos = videos,
                folderDisplayName = merged.folderDisplayName,
                message = merged.message,
            )
        }

        private fun mergeFolderOutcomes(outcomes: List<SingleFolderScanOutcome>): SingleFolderScanOutcome {
            val allEntries = mutableListOf<ScannedLocalEntry>()
            val seenUris = mutableSetOf<String>()
            val folderNames = mutableListOf<String>()
            var lastError: SingleFolderScanOutcome? = null

            outcomes.forEach { outcome ->
                if (outcome.status != LocalFolderScanStatus.OK) {
                    lastError = outcome
                    return@forEach
                }
                if (outcome.folderDisplayName.isNotBlank()) folderNames += outcome.folderDisplayName
                outcome.entries
                    .filter { seenUris.add(LocalVideoScannerFilter.normalizeSafUri(it.entry.uri)) }
                    .forEach { allEntries += it }
            }
            val status = if (folderNames.isNotEmpty() || lastError == null) LocalFolderScanStatus.OK else lastError.status
            return SingleFolderScanOutcome(
                status = status,
                entries = allEntries,
                folderDisplayName = folderNames.distinct().joinToString(" • "),
                message = if (status != LocalFolderScanStatus.OK) lastError?.message else null,
            )
        }

        fun deleteLocalFile(uriString: String): Boolean = runCatchingCancellable { safHelper.deleteDocument(uriString) }.getOrDefault(false)

        private fun buildFolderTargets(
            moviesFolderUri: String?,
            tvFolderUri: String?,
            legacyFolderUri: String?,
        ): List<Pair<String, LocalMediaFolderKind>> {
            val result = mutableListOf<Pair<String, LocalMediaFolderKind>>()
            val seen = mutableSetOf<String>()

            fun addIfUnique(
                uri: String?,
                kind: LocalMediaFolderKind,
            ) {
                val trimmed = uri?.trim().orEmpty()
                if (trimmed.isNotEmpty() && seen.add(LocalVideoScannerFilter.normalizeSafUri(trimmed))) {
                    result += trimmed to kind
                }
            }
            addIfUnique(moviesFolderUri, LocalMediaFolderKind.MOVIE)
            addIfUnique(tvFolderUri, LocalMediaFolderKind.TV)
            addIfUnique(legacyFolderUri, LocalMediaFolderKind.LEGACY)
            return result
        }

        private fun scanSingleFolder(
            treeUriString: String,
            kind: LocalMediaFolderKind,
        ): SingleFolderScanOutcome {
            if (!safHelper.hasPersistedPermission(treeUriString)) {
                return SingleFolderScanOutcome(
                    status = LocalFolderScanStatus.PERMISSION_REVOKED,
                    message = "Folder access permission was revoked. Re-select your folder in Settings → Jellyfin Media.",
                )
            }
            val treeUri =
                runCatchingCancellable { Uri.parse(treeUriString) }.getOrNull()
                    ?: return SingleFolderScanOutcome(
                        status = LocalFolderScanStatus.FOLDER_UNAVAILABLE,
                        message = "Saved Local Video Folder URI is invalid. Please pick a new folder.",
                    )
            val folderName = safHelper.resolveTreeDisplayName(treeUri)
            val rootChildren =
                safHelper.readChildren(treeUri)
                    ?: return SingleFolderScanOutcome(
                        status = LocalFolderScanStatus.FOLDER_UNAVAILABLE,
                        folderDisplayName = folderName,
                        message = "Local Video Folder is unavailable (microSD card ejected or folder deleted).",
                    )
            val collected = mutableListOf<ScannedLocalEntry>()
            val maxDepth = if (kind == LocalMediaFolderKind.MOVIE) MAX_MOVIE_SCAN_DEPTH else MAX_TV_SCAN_DEPTH
            collectEntriesRecursive(
                treeUri = treeUri,
                entries = rootChildren,
                kind = kind,
                relativePath = "",
                depth = 0,
                maxDepth = maxDepth,
                out = collected,
            )
            return SingleFolderScanOutcome(
                status = LocalFolderScanStatus.OK,
                entries = collected,
                folderDisplayName = folderName,
            )
        }

        private fun collectEntriesRecursive(
            treeUri: Uri,
            entries: List<dev.odindeck.launcher.core.storage.SafEntry>,
            kind: LocalMediaFolderKind,
            relativePath: String,
            depth: Int,
            maxDepth: Int,
            out: MutableList<ScannedLocalEntry>,
        ) {
            entries.forEach { entry ->
                if (!entry.isDirectory) {
                    if (kind == LocalMediaFolderKind.MOVIE && depth > 0 && EXTRA_VIDEO.containsMatchIn(entry.name)) return@forEach
                    out +=
                        ScannedLocalEntry(
                            entry = entry,
                            folderKind = kind,
                            relativeFolderPath = relativePath,
                        )
                } else if (depth < maxDepth) {
                    val subPath = if (relativePath.isBlank()) entry.name else "$relativePath/${entry.name}"
                    val subChildren =
                        runCatchingCancellable {
                            safHelper.listChildren(treeUri, entry.documentId)
                        }.getOrNull().orEmpty()
                    collectEntriesRecursive(
                        treeUri = treeUri,
                        entries = subChildren,
                        kind = kind,
                        relativePath = subPath,
                        depth = depth + 1,
                        maxDepth = maxDepth,
                        out = out,
                    )
                }
            }
        }

        private data class SingleFolderScanOutcome(
            val status: LocalFolderScanStatus,
            val entries: List<ScannedLocalEntry> = emptyList(),
            val folderDisplayName: String = "",
            val message: String? = null,
        )

        companion object {
            /** One level, for folders such as "Movie (2019)". */
            private const val MAX_MOVIE_SCAN_DEPTH = 1
            private const val MAX_TV_SCAN_DEPTH = 2

            /** Trailers and samples that sit next to the movie in its folder. */
            private val EXTRA_VIDEO = Regex("(^|[-._ ])(trailer|sample)\\.[^.]+$", RegexOption.IGNORE_CASE)
        }
    }
