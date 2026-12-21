package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.offline.LocalMediaFolderKind
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import java.util.Locale

/**
 * Pure models and helpers for unified Movies / TV Shows catalog merging,
 * TV episode filename/folder parsing, source filtering, and detail action resolution.
 */
data class ParsedEpisodeInfo(
    val seriesName: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
)

data class MediaTitleYearKey(
    val normalizedTitle: String,
    val year: Int?,
)

data class UnifiedMediaItem(
    val item: JellyfinMediaItem,
    val isStreaming: Boolean,
    val isLocal: Boolean,
    val localFile: LocalVideoFile? = null,
    val localEpisodes: List<LocalVideoFile> = emptyList(),
)

data class UnifiedMediaCatalog(
    val movies: List<UnifiedMediaItem> = emptyList(),
    val tvShows: List<UnifiedMediaItem> = emptyList(),
)

data class UnifiedEpisodeEntry(
    val item: JellyfinMediaItem,
    val isStreaming: Boolean,
    val isLocal: Boolean,
    val localFile: LocalVideoFile? = null,
)

data class MediaDetailActionSpec(
    val showStreamButton: Boolean,
    val streamLabel: String,
    val showPlayLocalButton: Boolean,
    val localLabel: String,
    val showDownloadOfflineButton: Boolean,
    val deleteLocalLabel: String?,
)

private val EPISODE_PATTERN_SXXEXX = Regex("(?i)(?:^|[\\s._\\-/])S(\\d{1,2})\\s*E(\\d{1,3})(?:[\\s._\\-]|$)")
private val EPISODE_PATTERN_NXNN = Regex("(?i)(?:^|[\\s._\\-/])(\\d{1,2})x(\\d{1,3})(?:[\\s._\\-]|$)")
private val YEAR_IN_TITLE_PATTERN = Regex("\\((19\\d{2}|20\\d{2})\\)|\\[(19\\d{2}|20\\d{2})]|(?:^|[\\s._])(19\\d{2}|20\\d{2})(?:$|[\\s._])")
private val RELEASE_TAG_PATTERN =
    Regex("(?i)\\b(2160p|1080p|720p|480p|4k|uhd|hdr|x264|x265|h264|h265|hevc|av1|aac|ac3|dts|bluray|bdrip|brrip|webrip|web-dl|remux)\\b")
private val SEASON_FOLDER_PATTERN = Regex("(?i)^(?:season|s)\\s*0?\\d+$")
private val BRACKET_TAG_PATTERN = Regex("\\[[^\\]]*]|\\([^)]*\\)")

fun normalizeMediaTitle(raw: String): String {
    val withoutExt =
        raw.substringBeforeLast('.').let { base ->
            if (raw.substringAfterLast('.', "").lowercase(Locale.US) in KNOWN_VIDEO_EXTENSIONS) base else raw
        }
    return withoutExt
        .replace(BRACKET_TAG_PATTERN, " ")
        .replace('_', ' ')
        .replace('.', ' ')
        .replace('-', ' ')
        .replace(RELEASE_TAG_PATTERN, " ")
        .replace(Regex("[^A-Za-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase(Locale.US)
}

fun extractYearFromTitle(raw: String): Int? =
    YEAR_IN_TITLE_PATTERN
        .find(raw)
        ?.groupValues
        ?.drop(1)
        ?.firstOrNull { it.isNotBlank() }
        ?.toIntOrNull()

fun parseLocalEpisodeMetadata(
    fileName: String,
    relativeFolderPath: String? = null,
): ParsedEpisodeInfo? {
    val baseName = fileName.substringBeforeLast('.').trim()
    val match = EPISODE_PATTERN_SXXEXX.find(baseName) ?: EPISODE_PATTERN_NXNN.find(baseName) ?: return null
    val season = match.groupValues[1].toIntOrNull() ?: return null
    val episode = match.groupValues[2].toIntOrNull() ?: return null

    val beforeToken = cleanDisplaySegment(baseName.substring(0, match.range.first))
    val afterToken = cleanDisplaySegment(baseName.substring(match.range.last + 1))
    val folderShowName = extractShowNameFromFolder(relativeFolderPath)

    val seriesName =
        when {
            beforeToken.isNotBlank() -> beforeToken
            !folderShowName.isNullOrBlank() -> folderShowName
            else -> "Unknown Show"
        }
    val episodeTitle = afterToken.ifBlank { "Episode $episode" }
    return ParsedEpisodeInfo(
        seriesName = seriesName,
        seasonNumber = season,
        episodeNumber = episode,
        episodeTitle = episodeTitle,
    )
}

private fun extractShowNameFromFolder(relativeFolderPath: String?): String? {
    if (relativeFolderPath.isNullOrBlank()) return null
    val segments =
        relativeFolderPath
            .split('/', '\\')
            .map { it.trim() }
            .filter { it.isNotBlank() }
    val candidate = segments.lastOrNull { !SEASON_FOLDER_PATTERN.matches(it) } ?: return null
    return cleanDisplaySegment(candidate).takeIf { it.isNotBlank() }
}

private fun cleanDisplaySegment(raw: String): String =
    raw
        .replace('_', ' ')
        .replace('.', ' ')
        .replace(Regex("^[-–—:\\s]+|[-–—:\\s]+$"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

fun classifyLocalVideo(video: LocalVideoFile): JellyfinMediaType {
    if (video.folderKind == LocalMediaFolderKind.TV) return JellyfinMediaType.EPISODE
    if (!video.seriesName.isNullOrBlank() || video.seasonNumber != null || video.episodeNumber != null) {
        return JellyfinMediaType.EPISODE
    }
    if (parseLocalEpisodeMetadata(video.fileName, video.relativeFolderPath) != null) {
        return JellyfinMediaType.EPISODE
    }
    return JellyfinMediaType.MOVIE
}

fun buildUnifiedMediaCatalog(
    streamingMovies: List<JellyfinMediaItem>,
    streamingShows: List<JellyfinMediaItem>,
    localVideos: List<LocalVideoFile>,
): UnifiedMediaCatalog {
    val localMovies = mutableListOf<LocalVideoFile>()
    val localEpisodes = mutableListOf<LocalVideoFile>()
    localVideos.forEach { video ->
        if (classifyLocalVideo(video) == JellyfinMediaType.EPISODE) {
            localEpisodes += enrichEpisodeFromMetadata(video)
        } else {
            localMovies += video
        }
    }
    return UnifiedMediaCatalog(
        movies = mergeUnifiedMovies(streamingMovies, localMovies),
        tvShows = mergeUnifiedShows(streamingShows, localEpisodes),
    )
}

private fun enrichEpisodeFromMetadata(video: LocalVideoFile): LocalVideoFile {
    if (!video.seriesName.isNullOrBlank() && video.seasonNumber != null && video.episodeNumber != null) {
        return video
    }
    val parsed = parseLocalEpisodeMetadata(video.fileName, video.relativeFolderPath) ?: return video
    return video.copy(
        seriesName = video.seriesName?.takeIf { it.isNotBlank() } ?: parsed.seriesName,
        seasonNumber = video.seasonNumber ?: parsed.seasonNumber,
        episodeNumber = video.episodeNumber ?: parsed.episodeNumber,
        title = if (video.isFromJellyfin) video.title else parsed.episodeTitle,
    )
}

private fun mergeUnifiedMovies(
    streamingMovies: List<JellyfinMediaItem>,
    localMovies: List<LocalVideoFile>,
): List<UnifiedMediaItem> {
    val streamingById = streamingMovies.associateBy { it.id }
    val streamingByKey =
        streamingMovies
            .groupBy { MediaTitleYearKey(normalizeMediaTitle(it.title), it.year) }
            .filterKeys { it.normalizedTitle.isNotBlank() }
    val streamingByTitleOnly =
        streamingMovies
            .groupBy { normalizeMediaTitle(it.title) }
            .filterKeys { it.isNotBlank() }

    val matchedLocalByStreamingId = mutableMapOf<String, LocalVideoFile>()
    val unmatchedLocalMovies = mutableListOf<LocalVideoFile>()

    localMovies.forEach { video ->
        val idMatch = video.jellyfinItemId?.let { streamingById[it] }
        val localYear = extractYearFromTitle(video.title) ?: extractYearFromTitle(video.fileName)
        val normalizedLocalTitle = normalizeMediaTitle(video.title)
        val titleYearMatch =
            if (idMatch == null && normalizedLocalTitle.isNotBlank()) {
                streamingByKey[MediaTitleYearKey(normalizedLocalTitle, localYear)]?.firstOrNull()
                    ?: if (localYear == null) {
                        streamingByTitleOnly[normalizedLocalTitle]?.singleOrNull()
                    } else {
                        null
                    }
            } else {
                null
            }
        val match = idMatch ?: titleYearMatch
        if (match != null) {
            matchedLocalByStreamingId.putIfAbsent(match.id, video)
        } else {
            unmatchedLocalMovies += video
        }
    }

    val mergedStreaming =
        streamingMovies.map { movie ->
            val local = matchedLocalByStreamingId[movie.id]
            UnifiedMediaItem(
                item = movie,
                isStreaming = true,
                isLocal = local != null,
                localFile = local,
            )
        }
    val localOnly =
        unmatchedLocalMovies.map { video ->
            val baseItem = video.toMediaItem().copy(type = JellyfinMediaType.MOVIE)
            UnifiedMediaItem(
                item = baseItem,
                isStreaming = false,
                isLocal = true,
                localFile = video,
            )
        }
    return mergedStreaming + localOnly
}

private fun mergeUnifiedShows(
    streamingShows: List<JellyfinMediaItem>,
    localEpisodes: List<LocalVideoFile>,
): List<UnifiedMediaItem> {
    val streamingByTitleYear =
        streamingShows
            .groupBy { MediaTitleYearKey(normalizeMediaTitle(it.title), it.year) }
            .filterKeys { it.normalizedTitle.isNotBlank() }
    val streamingByTitle =
        streamingShows
            .groupBy { normalizeMediaTitle(it.title) }
            .filterKeys { it.isNotBlank() }

    val matchedEpisodesByShowId = mutableMapOf<String, MutableList<LocalVideoFile>>()
    val unmatchedEpisodesByShowKey = linkedMapOf<String, MutableList<LocalVideoFile>>()

    localEpisodes.forEach { ep ->
        val rawShow = ep.seriesName?.takeIf { it.isNotBlank() } ?: ep.title
        val showKey = normalizeMediaTitle(rawShow)
        val year = extractYearFromTitle(rawShow)
        val matchedShow =
            streamingByTitleYear[MediaTitleYearKey(showKey, year)]?.firstOrNull()
                ?: streamingByTitle[showKey]?.firstOrNull()
        if (matchedShow != null) {
            matchedEpisodesByShowId.getOrPut(matchedShow.id) { mutableListOf() }.add(ep)
        } else {
            val groupKey = showKey.ifBlank { rawShow.lowercase(Locale.US) }
            unmatchedEpisodesByShowKey.getOrPut(groupKey) { mutableListOf() }.add(ep)
        }
    }

    val mergedStreaming =
        streamingShows.map { show ->
            val eps = matchedEpisodesByShowId[show.id].orEmpty()
            UnifiedMediaItem(
                item = show,
                isStreaming = true,
                isLocal = eps.isNotEmpty(),
                localEpisodes = sortLocalEpisodes(eps),
            )
        }
    val localOnlyShows =
        unmatchedEpisodesByShowKey.map { (groupKey, eps) ->
            val sorted = sortLocalEpisodes(eps)
            val first = sorted.first()
            val showTitle = first.seriesName?.takeIf { it.isNotBlank() } ?: first.title
            val syntheticItem =
                JellyfinMediaItem(
                    id = "local_series:$groupKey",
                    title = showTitle,
                    type = JellyfinMediaType.SERIES,
                    primaryImageUrl = first.primaryImageUrl,
                )
            UnifiedMediaItem(
                item = syntheticItem,
                isStreaming = false,
                isLocal = true,
                localEpisodes = sorted,
            )
        }
    return mergedStreaming + localOnlyShows
}

private fun sortLocalEpisodes(episodes: List<LocalVideoFile>): List<LocalVideoFile> =
    episodes.sortedWith(
        compareBy<LocalVideoFile>(
            { it.seasonNumber ?: Int.MAX_VALUE },
            { it.episodeNumber ?: Int.MAX_VALUE },
            { it.title.lowercase(Locale.US) },
        ),
    )

fun mergeSeriesEpisodes(
    streamingEpisodes: List<JellyfinMediaItem>,
    localEpisodes: List<LocalVideoFile>,
): List<UnifiedEpisodeEntry> {
    val matchedLocalByStreamId = mutableMapOf<String, LocalVideoFile>()
    val unmatchedLocal = mutableListOf<LocalVideoFile>()
    val streamById = streamingEpisodes.associateBy { it.id }
    val streamBySeasonEp =
        streamingEpisodes
            .filter { it.seasonNumber != null && it.episodeNumber != null }
            .associateBy { it.seasonNumber!! to it.episodeNumber!! }

    localEpisodes.forEach { local ->
        val match =
            local.jellyfinItemId?.let { streamById[it] }
                ?: if (local.seasonNumber != null && local.episodeNumber != null) {
                    streamBySeasonEp[local.seasonNumber to local.episodeNumber]
                } else {
                    null
                }
        if (match != null) {
            matchedLocalByStreamId.putIfAbsent(match.id, local)
        } else {
            unmatchedLocal += local
        }
    }

    val mergedStreaming =
        streamingEpisodes.map { ep ->
            val local = matchedLocalByStreamId[ep.id]
            UnifiedEpisodeEntry(
                item = ep,
                isStreaming = true,
                isLocal = local != null,
                localFile = local,
            )
        }
    val localOnly =
        unmatchedLocal.map { local ->
            UnifiedEpisodeEntry(
                item = local.toMediaItem().copy(type = JellyfinMediaType.EPISODE),
                isStreaming = false,
                isLocal = true,
                localFile = local,
            )
        }
    return (mergedStreaming + localOnly).sortedWith(
        compareBy<UnifiedEpisodeEntry>(
            { it.item.seasonNumber ?: Int.MAX_VALUE },
            { it.item.episodeNumber ?: Int.MAX_VALUE },
            { it.item.title.lowercase(Locale.US) },
        ),
    )
}

fun buildLocalSeasons(localEpisodes: List<LocalVideoFile>): List<JellyfinMediaItem> =
    localEpisodes
        .mapNotNull { it.seasonNumber }
        .distinct()
        .sorted()
        .map { seasonNum ->
            JellyfinMediaItem(
                id = "local_season:$seasonNum",
                title = "Season $seasonNum",
                type = JellyfinMediaType.SEASON,
                seasonNumber = seasonNum,
            )
        }

fun resolveMediaDetailActions(
    isStreaming: Boolean,
    isLocal: Boolean,
    isPlayable: Boolean,
    streamResumeMs: Long,
    localResumeMs: Long,
): MediaDetailActionSpec {
    if (!isPlayable) {
        return MediaDetailActionSpec(
            showStreamButton = false,
            streamLabel = "Stream",
            showPlayLocalButton = false,
            localLabel = "Play Local",
            showDownloadOfflineButton = false,
            deleteLocalLabel = null,
        )
    }
    val streamLabel = if (streamResumeMs > 0L) "Resume Stream" else "Stream"
    val localLabel = if (localResumeMs > 0L) "Resume Local" else "Play Local"
    return when {
        isStreaming && isLocal ->
            MediaDetailActionSpec(
                showStreamButton = true,
                streamLabel = streamLabel,
                showPlayLocalButton = true,
                localLabel = localLabel,
                showDownloadOfflineButton = false,
                deleteLocalLabel = "Delete Local Copy",
            )
        isStreaming ->
            MediaDetailActionSpec(
                showStreamButton = true,
                streamLabel = streamLabel,
                showPlayLocalButton = false,
                localLabel = localLabel,
                showDownloadOfflineButton = true,
                deleteLocalLabel = null,
            )
        else ->
            MediaDetailActionSpec(
                showStreamButton = false,
                streamLabel = streamLabel,
                showPlayLocalButton = true,
                localLabel = localLabel,
                showDownloadOfflineButton = false,
                deleteLocalLabel = "Delete Local File",
            )
    }
}

sealed class MediaPrimaryPlayTarget {
    data class PlayLocal(
        val file: LocalVideoFile,
        val startOver: Boolean = false,
    ) : MediaPrimaryPlayTarget()

    data class PlayStream(
        val item: JellyfinMediaItem,
        val startOver: Boolean = false,
    ) : MediaPrimaryPlayTarget()

    data class OpenDetails(
        val item: JellyfinMediaItem,
    ) : MediaPrimaryPlayTarget()
}

fun resolveMediaPrimaryPlayTarget(
    unified: UnifiedMediaItem,
    seriesEpisodes: List<JellyfinMediaItem> = emptyList(),
): MediaPrimaryPlayTarget =
    when {
        unified.item.type == JellyfinMediaType.SERIES -> resolveSeriesPrimaryPlayTarget(unified, seriesEpisodes)
        unified.isLocal && unified.localFile != null -> MediaPrimaryPlayTarget.PlayLocal(unified.localFile, startOver = false)
        unified.isStreaming -> MediaPrimaryPlayTarget.PlayStream(unified.item, startOver = false)
        else -> MediaPrimaryPlayTarget.OpenDetails(unified.item)
    }

private fun resolveSeriesPrimaryPlayTarget(
    unified: UnifiedMediaItem,
    seriesEpisodes: List<JellyfinMediaItem>,
): MediaPrimaryPlayTarget {
    val mergedEpisodes = mergeSeriesEpisodes(seriesEpisodes, unified.localEpisodes)
    val target =
        mergedEpisodes.firstOrNull(::isEpisodeInProgress)
            ?: mergedEpisodes.firstOrNull { !isEpisodePlayed(it) }
            ?: return MediaPrimaryPlayTarget.OpenDetails(unified.item)
    return when {
        target.isLocal && target.localFile != null -> MediaPrimaryPlayTarget.PlayLocal(target.localFile, startOver = false)
        target.isStreaming -> MediaPrimaryPlayTarget.PlayStream(target.item, startOver = false)
        else -> MediaPrimaryPlayTarget.OpenDetails(unified.item)
    }
}

private fun isEpisodeInProgress(entry: UnifiedEpisodeEntry): Boolean {
    val local = entry.localFile
    val localInProgress = local != null && !local.isPlayed && local.resumePositionMs > 0L
    val streamInProgress = entry.isStreaming && !entry.item.isPlayed && entry.item.resumePositionMs > 0L
    return localInProgress || streamInProgress
}

private fun isEpisodePlayed(entry: UnifiedEpisodeEntry): Boolean {
    val local = entry.localFile
    return if (local != null && !entry.isStreaming) local.isPlayed else entry.item.isPlayed
}

fun resolveInitialMediaSubTab(isConnected: Boolean): MediaSubTab = if (isConnected) MediaSubTab.DISCOVER else MediaSubTab.MOVIES

fun formatLocalFileSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "Unknown size"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        sizeBytes >= gb -> String.format(Locale.US, "%.2f GB", sizeBytes / gb)
        sizeBytes >= mb -> String.format(Locale.US, "%.1f MB", sizeBytes / mb)
        sizeBytes >= kb -> String.format(Locale.US, "%.0f KB", sizeBytes / kb)
        else -> "$sizeBytes B"
    }
}

private val KNOWN_VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "m4v", "avi", "mov")
