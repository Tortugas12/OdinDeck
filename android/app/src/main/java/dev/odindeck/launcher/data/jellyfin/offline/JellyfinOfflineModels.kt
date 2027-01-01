package dev.odindeck.launcher.data.jellyfin.offline

import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import kotlinx.serialization.Serializable

@Serializable
enum class JellyfinDownloadFormat(
    val displayLabel: String,
    val subtitle: String,
    val supportsRangeResume: Boolean,
    val maxHeight: Int? = null,
    val maxStreamingBitrate: Long? = null,
    val fileExtension: String = "mp4",
) {
    ORIGINAL(
        displayLabel = "Original",
        subtitle = "Direct file download • Supports pause & resume",
        supportsRangeResume = true,
        fileExtension = "mkv",
    ),
    MP4_1080P(
        displayLabel = "1080p MP4",
        subtitle = "Transcoded H.264 • Restarts from 0% if interrupted",
        supportsRangeResume = false,
        maxHeight = 1080,
        maxStreamingBitrate = 8_000_000L,
        fileExtension = "mp4",
    ),
    MP4_720P(
        displayLabel = "720p MP4",
        subtitle = "Transcoded H.264 • Restarts from 0% if interrupted",
        supportsRangeResume = false,
        maxHeight = 720,
        maxStreamingBitrate = 4_000_000L,
        fileExtension = "mp4",
    ),
}

fun estimateTranscodedBytes(
    runtimeMs: Long,
    format: JellyfinDownloadFormat,
): Long {
    val bitrateBps = format.maxStreamingBitrate ?: return 0L
    if (runtimeMs <= 0L || bitrateBps <= 0L) return 0L
    return (runtimeMs / 1_000.0 * (bitrateBps / 8.0)).toLong().coerceAtLeast(0L)
}

@Serializable
enum class JellyfinOfflineDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
data class JellyfinOfflineDownloadRecord(
    val id: String,
    val itemId: String,
    val title: String,
    val mediaType: String = JellyfinMediaType.MOVIE.name,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val overview: String = "",
    val runtimeMs: Long = 0L,
    val format: JellyfinDownloadFormat = JellyfinDownloadFormat.ORIGINAL,
    val downloadUrl: String = "",
    val fileName: String = "",
    val documentUri: String? = null,
    val partFilePath: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val estimatedTotalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: JellyfinOfflineDownloadStatus = JellyfinOfflineDownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val primaryImageUrl: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val progressFraction: Float
        get() =
            when {
                status == JellyfinOfflineDownloadStatus.COMPLETED -> 1f
                totalBytes > 0L -> (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                estimatedTotalBytes > 0L -> (bytesDownloaded.toFloat() / estimatedTotalBytes.toFloat()).coerceIn(0f, 0.99f)
                else -> 0f
            }

    val isActiveOrQueued: Boolean
        get() =
            status == JellyfinOfflineDownloadStatus.QUEUED ||
                status == JellyfinOfflineDownloadStatus.DOWNLOADING
}

@Serializable
data class JellyfinLocalResumeRecord(
    val itemId: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlayed: Boolean = false,
    val updatedAt: Long = 0L,
    val syncedToServer: Boolean = false,
)

@Serializable
data class JellyfinPendingSyncRecord(
    val itemId: String,
    val positionMs: Long = 0L,
    val isPlayed: Boolean = false,
    val updatedAt: Long = 0L,
)

@Serializable
data class JellyfinOfflineManifest(
    val version: Int = CURRENT_VERSION,
    val downloads: List<JellyfinOfflineDownloadRecord> = emptyList(),
    val resumeByItemId: Map<String, JellyfinLocalResumeRecord> = emptyMap(),
    val pendingSync: List<JellyfinPendingSyncRecord> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

enum class LocalMediaFolderKind {
    MOVIE,
    TV,
    LEGACY,
}

data class ScannedLocalEntry(
    val entry: SafEntry,
    val folderKind: LocalMediaFolderKind = LocalMediaFolderKind.LEGACY,
    val relativeFolderPath: String = "",
)

data class LocalVideoFile(
    val id: String,
    val title: String,
    val uri: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val runtimeMs: Long = 0L,
    val resumePositionMs: Long = 0L,
    val isPlayed: Boolean = false,
    val isFromJellyfin: Boolean = false,
    val jellyfinItemId: String? = null,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val overview: String = "",
    val primaryImageUrl: String? = null,
    val formatLabel: String? = null,
    val relativeFolderPath: String = "",
    val folderKind: LocalMediaFolderKind = LocalMediaFolderKind.LEGACY,
) {
    fun toMediaItem(): JellyfinMediaItem =
        JellyfinMediaItem(
            id = jellyfinItemId ?: id,
            title = title,
            type = if (seriesName != null) JellyfinMediaType.EPISODE else JellyfinMediaType.MOVIE,
            overview = overview,
            runtimeMs = runtimeMs,
            resumePositionMs = resumePositionMs,
            isPlayed = isPlayed,
            playedPercentage =
                when {
                    runtimeMs > 0L && resumePositionMs > 0L -> (resumePositionMs.toFloat() / runtimeMs.toFloat()).coerceIn(0f, 1f)
                    isPlayed -> 1f
                    else -> 0f
                },
            seriesName = seriesName,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            primaryImageUrl = primaryImageUrl,
        )
}

enum class LocalFolderScanStatus {
    OK,
    NO_FOLDER,
    PERMISSION_REVOKED,
    FOLDER_UNAVAILABLE,
}

data class LocalFolderScanResult(
    val status: LocalFolderScanStatus,
    val videos: List<LocalVideoFile> = emptyList(),
    val folderDisplayName: String = "",
    val message: String? = null,
)

object JellyfinDownloadUrlBuilder {
    fun buildOriginalDownloadUrl(
        baseUrl: String,
        itemId: String,
    ): String = "${baseUrl.trimEnd('/')}/Items/$itemId/Download"

    fun buildTranscodedMp4Url(
        baseUrl: String,
        itemId: String,
        maxHeight: Int,
        maxStreamingBitrate: Long,
    ): String =
        "${baseUrl.trimEnd('/')}/Videos/$itemId/stream" +
            "?static=false&videoCodec=h264&audioCodec=aac" +
            "&maxHeight=$maxHeight&maxStreamingBitrate=$maxStreamingBitrate&container=mp4"

    fun buildUrlForFormat(
        baseUrl: String,
        itemId: String,
        format: JellyfinDownloadFormat,
    ): String =
        when (format) {
            JellyfinDownloadFormat.ORIGINAL -> buildOriginalDownloadUrl(baseUrl, itemId)
            JellyfinDownloadFormat.MP4_1080P,
            JellyfinDownloadFormat.MP4_720P,
            ->
                buildTranscodedMp4Url(
                    baseUrl = baseUrl,
                    itemId = itemId,
                    maxHeight = format.maxHeight ?: 1080,
                    maxStreamingBitrate = format.maxStreamingBitrate ?: 8_000_000L,
                )
        }

    private val CONTENT_TYPE_EXTENSIONS: Map<String, String> =
        mapOf(
            "video/mp4" to "mp4",
            "video/x-matroska" to "mkv",
            "video/mkv" to "mkv",
            "video/webm" to "webm",
            "video/x-m4v" to "m4v",
            "video/mp4v-es" to "m4v",
            "video/x-msvideo" to "avi",
            "video/avi" to "avi",
            "video/quicktime" to "mov",
        )

    fun resolveOriginalExtension(
        container: String? = null,
        contentType: String? = null,
        contentDisposition: String? = null,
        fallback: String = JellyfinDownloadFormat.ORIGINAL.fileExtension,
    ): String {
        val fromDisposition =
            contentDisposition
                ?.let { Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
                ?.substringAfterLast('.', "")
                ?.lowercase()
                ?.takeIf { it in LocalVideoScannerFilter.VIDEO_EXTENSIONS }
        val fromContainer =
            container
                ?.split(',')
                ?.firstOrNull()
                ?.trim()
                ?.lowercase()
                ?.takeIf { it in LocalVideoScannerFilter.VIDEO_EXTENSIONS }
        val normalizedMime = contentType?.substringBefore(';')?.trim()?.lowercase()
        val fromMime = normalizedMime?.let { CONTENT_TYPE_EXTENSIONS[it] }
        return fromDisposition ?: fromContainer ?: fromMime ?: fallback
    }

    fun replaceExtension(
        fileName: String,
        newExtension: String,
    ): String {
        val cleanExt = newExtension.trim().trimStart('.').lowercase()
        if (cleanExt.isBlank()) return fileName
        val base = fileName.substringBeforeLast('.', fileName)
        return "$base.$cleanExt"
    }

    fun sanitizeFileName(
        title: String,
        seriesName: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        format: JellyfinDownloadFormat = JellyfinDownloadFormat.ORIGINAL,
        extensionOverride: String? = null,
    ): String {
        val prefix =
            if (!seriesName.isNullOrBlank() && seasonNumber != null && episodeNumber != null) {
                val s = seasonNumber.toString().padStart(2, '0')
                val e = episodeNumber.toString().padStart(2, '0')
                "${seriesName}_S${s}E${e}_"
            } else {
                ""
            }
        val suffix =
            when (format) {
                JellyfinDownloadFormat.ORIGINAL -> ""
                JellyfinDownloadFormat.MP4_1080P -> "_1080p"
                JellyfinDownloadFormat.MP4_720P -> "_720p"
            }
        val cleaned =
            "$prefix$title$suffix"
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trimEnd('.')
                .ifBlank { "jellyfin_video" }
        val resolvedExt =
            if (format == JellyfinDownloadFormat.ORIGINAL && !extensionOverride.isNullOrBlank()) {
                resolveOriginalExtension(container = extensionOverride, fallback = format.fileExtension)
            } else {
                format.fileExtension
            }
        return "$cleaned.$resolvedExt"
    }
}

object LocalVideoScannerFilter {
    val VIDEO_EXTENSIONS: Set<String> = setOf("mp4", "mkv", "webm", "m4v", "avi", "mov")

    fun isSupportedVideoFile(
        fileName: String,
        mimeType: String?,
    ): Boolean {
        if (fileName.startsWith(".") || fileName.endsWith(".part", ignoreCase = true)) {
            return false
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mime = mimeType.orEmpty().lowercase()
        return ext in VIDEO_EXTENSIONS || mime.startsWith("video/")
    }

    internal fun normalizeSafUri(uri: String): String = uri.trim().trimEnd('/').lowercase()

    fun mergeLocalVideos(
        completedDownloads: List<JellyfinOfflineDownloadRecord>,
        scannedEntries: List<SafEntry>,
        resumeByItemId: Map<String, JellyfinLocalResumeRecord>,
    ): List<LocalVideoFile> =
        mergeScannedLocalVideos(
            completedDownloads = completedDownloads,
            scannedEntries = scannedEntries.map { ScannedLocalEntry(entry = it) },
            resumeByItemId = resumeByItemId,
        )

    fun mergeScannedLocalVideos(
        completedDownloads: List<JellyfinOfflineDownloadRecord>,
        scannedEntries: List<ScannedLocalEntry>,
        resumeByItemId: Map<String, JellyfinLocalResumeRecord>,
    ): List<LocalVideoFile> {
        val downloadsByUri =
            completedDownloads
                .filter { !it.documentUri.isNullOrBlank() }
                .associateBy { normalizeSafUri(it.documentUri!!) }
        val downloadsByItemId = completedDownloads.associateBy { it.itemId }
        val matchedDownloadIds = mutableSetOf<String>()

        val scannedVideos =
            scannedEntries
                .filter { !it.entry.isDirectory && isSupportedVideoFile(it.entry.name, it.entry.mimeType) }
                .map { scanned ->
                    val entry = scanned.entry
                    val tracked = downloadsByUri[normalizeSafUri(entry.uri)] ?: downloadsByItemId[entry.documentId]
                    if (tracked != null) {
                        matchedDownloadIds += tracked.id
                        buildFromTrackedDownload(
                            tracked = tracked,
                            uri = entry.uri,
                            sizeBytes = entry.sizeBytes,
                            mimeType = entry.mimeType,
                            resumeByItemId = resumeByItemId,
                            relativeFolderPath = scanned.relativeFolderPath,
                            folderKind = scanned.folderKind,
                        )
                    } else {
                        buildFromManualEntry(entry, resumeByItemId, scanned.relativeFolderPath, scanned.folderKind)
                    }
                }

        val orphanTracked =
            completedDownloads
                .filter { it.id !in matchedDownloadIds && !it.documentUri.isNullOrBlank() }
                .map { tracked ->
                    buildFromTrackedDownload(
                        tracked = tracked,
                        uri = tracked.documentUri!!,
                        sizeBytes = tracked.totalBytes.coerceAtLeast(tracked.bytesDownloaded),
                        mimeType = "video/${tracked.format.fileExtension}",
                        resumeByItemId = resumeByItemId,
                    )
                }

        return (scannedVideos + orphanTracked)
            .sortedWith(compareBy<LocalVideoFile>({ !it.isFromJellyfin }, { it.title.lowercase() }))
    }

    private fun buildFromTrackedDownload(
        tracked: JellyfinOfflineDownloadRecord,
        uri: String,
        sizeBytes: Long,
        mimeType: String,
        resumeByItemId: Map<String, JellyfinLocalResumeRecord>,
        relativeFolderPath: String = "",
        folderKind: LocalMediaFolderKind = LocalMediaFolderKind.LEGACY,
    ): LocalVideoFile {
        val resume = resumeByItemId[tracked.itemId]
        val inferredKind =
            if (folderKind == LocalMediaFolderKind.LEGACY) {
                if (tracked.mediaType == JellyfinMediaType.EPISODE.name || !tracked.seriesName.isNullOrBlank()) {
                    LocalMediaFolderKind.TV
                } else {
                    LocalMediaFolderKind.MOVIE
                }
            } else {
                folderKind
            }
        return LocalVideoFile(
            id = "jf:${tracked.id}",
            title = tracked.title,
            uri = uri,
            fileName = tracked.fileName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            runtimeMs = tracked.runtimeMs,
            resumePositionMs = resume?.positionMs ?: 0L,
            isPlayed = resume?.isPlayed ?: false,
            isFromJellyfin = true,
            jellyfinItemId = tracked.itemId,
            seriesName = tracked.seriesName,
            seasonNumber = tracked.seasonNumber,
            episodeNumber = tracked.episodeNumber,
            overview = tracked.overview,
            primaryImageUrl = tracked.primaryImageUrl,
            formatLabel = tracked.format.displayLabel,
            relativeFolderPath = relativeFolderPath,
            folderKind = inferredKind,
        )
    }

    private fun buildFromManualEntry(
        entry: SafEntry,
        resumeByItemId: Map<String, JellyfinLocalResumeRecord>,
        relativeFolderPath: String = "",
        folderKind: LocalMediaFolderKind = LocalMediaFolderKind.LEGACY,
    ): LocalVideoFile {
        val localKey = "local:${entry.uri}"
        val resume = resumeByItemId[localKey]
        val title =
            entry.name
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim()
                .ifBlank { entry.name }
                .let { name ->
                    // "Copper Valley (2018)/movie.mp4": only the folder says which film it is.
                    val folder = relativeFolderPath.substringAfterLast('/')
                    val folderNamesIt = folderKind == LocalMediaFolderKind.MOVIE && folder.isNotBlank()
                    if (folderNamesIt && name.lowercase() in GENERIC_FILM_NAMES) folder else name
                }
        return LocalVideoFile(
            id = localKey,
            title = title,
            uri = entry.uri,
            fileName = entry.name,
            mimeType = entry.mimeType,
            sizeBytes = entry.sizeBytes,
            runtimeMs = resume?.durationMs ?: 0L,
            resumePositionMs = resume?.positionMs ?: 0L,
            isPlayed = resume?.isPlayed ?: false,
            isFromJellyfin = false,
            jellyfinItemId = null,
            formatLabel =
                entry.name
                    .substringAfterLast('.', "")
                    .uppercase()
                    .takeIf { it.isNotBlank() },
            relativeFolderPath = relativeFolderPath,
            folderKind = folderKind,
        )
    }

    private val GENERIC_FILM_NAMES = setOf("movie", "film", "video", "main")
}
