package dev.odindeck.launcher.ui.discover

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.data.seerr.SeerrDownloadStatusDto
import dev.odindeck.launcher.data.seerr.SeerrEnrichedRequest
import dev.odindeck.launcher.data.seerr.SeerrExtraConfig
import dev.odindeck.launcher.data.seerr.SeerrImageUrls
import dev.odindeck.launcher.data.seerr.SeerrMediaResultDto
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.data.seerr.SeerrMovieDetailDto
import dev.odindeck.launcher.data.seerr.SeerrPermission
import dev.odindeck.launcher.data.seerr.SeerrRequestDto
import dev.odindeck.launcher.data.seerr.SeerrRequestStatus
import dev.odindeck.launcher.data.seerr.SeerrTvDetailDto
import dev.odindeck.launcher.ui.downloads.RedumpLiveItemKind
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.downloads.formatRedumpBytes
import java.util.Locale

enum class DiscoverSubTab(
    val label: String,
    val subtitle: String,
) {
    MOVIES_TV("Movies/TV", "Seerr • Movies & TV"),
    ROMS("ROMs", "Redump Catalog • Unraid"),
    REQUESTS("Requests", "Requested & Active"),
}

fun resolveVisibleDiscoverSubTabs(
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
): List<DiscoverSubTab> =
    buildList {
        if (isSeerrActive) add(DiscoverSubTab.MOVIES_TV)
        if (isRedumpActive) add(DiscoverSubTab.ROMS)
        if (isSeerrActive || isRedumpActive) add(DiscoverSubTab.REQUESTS)
    }

fun sanitizeSelectedDiscoverSubTab(
    selected: DiscoverSubTab,
    visible: List<DiscoverSubTab>,
): DiscoverSubTab = if (selected in visible) selected else visible.firstOrNull() ?: DiscoverSubTab.MOVIES_TV

enum class SeerrMoviesTvViewMode(
    val label: String,
) {
    BROWSE("Browse"),
    REQUESTS("Requests"),
}

enum class SeerrRequestFilter(
    val apiValue: String,
    val label: String,
) {
    ACTIVE("all", "Active"),
    ALL("all", "All"),
    PENDING("pending", "Pending"),
    PROCESSING("processing", "Processing"),
    APPROVED("approved", "Approved"),
    AVAILABLE("available", "Available"),
}

enum class SeerrSearchTypeFilter(
    val label: String,
) {
    ALL("All"),
    MOVIE("Movies"),
    TV("TV Shows"),
}

@Immutable
data class SeerrPermissionsUi(
    val isAdmin: Boolean = false,
    val canManageRequests: Boolean = false,
    val canRequestMovie: Boolean = true,
    val canRequestTv: Boolean = true,
    val canRequest4kMovie: Boolean = false,
    val canRequest4kTv: Boolean = false,
)

@Immutable
data class SeerrMediaCardUi(
    val tmdbId: Int,
    val mediaType: SeerrMediaType,
    val title: String,
    val year: Int? = null,
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val voteAverage: Double? = null,
    val mediaStatus: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
) {
    val stableKey: String get() = "${mediaType.apiValue}:$tmdbId"
}

@Immutable
data class SeerrSeasonUi(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val status: SeerrMediaStatus,
) {
    val isRequestable: Boolean
        get() =
            seasonNumber > 0 &&
                (status == SeerrMediaStatus.UNKNOWN || status == SeerrMediaStatus.PARTIALLY_AVAILABLE)
}

@Immutable
data class SeerrDetailRequestUi(
    val id: Int,
    val status: SeerrRequestStatus,
    val requestedBy: String,
    val seasons: List<Int>,
    val is4k: Boolean,
)

data class SeerrDetailActions(
    val onRequestMovie: (tmdbId: Int, title: String, is4k: Boolean) -> Unit = { _, _, _ -> },
    val onRequestTvSeasons: (tmdbId: Int, title: String, seasons: List<Int>, is4k: Boolean) -> Unit = { _, _, _, _ -> },
    val onCancelRequest: (requestId: Int, title: String) -> Unit = { _, _ -> },
    val onApproveRequest: (requestId: Int, title: String) -> Unit = { _, _ -> },
    val onDeclineRequest: (requestId: Int, title: String) -> Unit = { _, _ -> },
    val onOpenInJellyfin: ((JellyfinMediaItem) -> Unit)? = null,
    val onDismiss: () -> Unit = {},
    val onDialogOpenChanged: (Boolean) -> Unit = {},
)

@Immutable
data class SeerrDetailUi(
    val tmdbId: Int,
    val mediaType: SeerrMediaType,
    val title: String,
    val year: Int? = null,
    val overview: String = "",
    val tagline: String = "",
    val runtimeMinutes: Int? = null,
    val voteAverage: Double? = null,
    val genres: List<String> = emptyList(),
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val mediaStatus: SeerrMediaStatus = SeerrMediaStatus.UNKNOWN,
    val seasons: List<SeerrSeasonUi> = emptyList(),
    val requests: List<SeerrDetailRequestUi> = emptyList(),
)

@Immutable
data class SeerrRequestItemUi(
    val requestId: Int,
    val tmdbId: Int,
    val mediaType: SeerrMediaType,
    val title: String,
    val year: Int? = null,
    val posterUrl: String? = null,
    val requestStatus: SeerrRequestStatus,
    val mediaStatus: SeerrMediaStatus,
    val requestedBy: String,
    val seasons: List<Int> = emptyList(),
    val is4k: Boolean = false,
)

@Immutable
data class SeerrLiveDownloadUi(
    val key: String,
    val requestId: Int?,
    val tmdbId: Int,
    val mediaType: SeerrMediaType,
    val title: String,
    val releaseTitle: String,
    val statusText: String,
    val sizeBytes: Long,
    val sizeLeftBytes: Long,
    val progressPct: Double?,
    val timeLeftText: String,
    val canCancel: Boolean,
)

@Immutable
data class SeerrUiState(
    val isConfigured: Boolean = false,
    val isConnected: Boolean = false,
    val baseUrl: String = "",
    val tailscaleUrl: String = "",
    val connectionMode: String = SeerrExtraConfig.CONNECTION_MODE_AUTO,
    val trustSelfSigned: Boolean = false,
    val hasStoredApiKey: Boolean = false,
    val username: String = "",
    val serverVersion: String = "",
    val permissions: SeerrPermissionsUi = SeerrPermissionsUi(),
    val isTestingConnection: Boolean = false,
    val connectionStatusMessage: String? = null,
    val isUnauthorized: Boolean = false,
    val viewMode: SeerrMoviesTvViewMode = SeerrMoviesTvViewMode.BROWSE,
    val trending: List<SeerrMediaCardUi> = emptyList(),
    val popularMovies: List<SeerrMediaCardUi> = emptyList(),
    val popularTv: List<SeerrMediaCardUi> = emptyList(),
    val upcomingMovies: List<SeerrMediaCardUi> = emptyList(),
    val upcomingTv: List<SeerrMediaCardUi> = emptyList(),
    val browsePage: Int = 1,
    val browseHasMore: Boolean = true,
    val isBrowseLoading: Boolean = false,
    val browseError: String? = null,
    val searchQuery: String = "",
    val searchTypeFilter: SeerrSearchTypeFilter = SeerrSearchTypeFilter.ALL,
    val searchResults: List<SeerrMediaCardUi> = emptyList(),
    val searchPage: Int = 1,
    val searchTotalPages: Int = 1,
    val searchTotalResults: Int = 0,
    val isSearchLoading: Boolean = false,
    val searchError: String? = null,
    val requestFilter: SeerrRequestFilter = SeerrRequestFilter.ACTIVE,
    val requests: List<SeerrRequestItemUi> = emptyList(),
    val requestsPage: Int = 1,
    val requestsHasMore: Boolean = false,
    val isRequestsLoading: Boolean = false,
    val requestsError: String? = null,
    val liveDownloads: List<SeerrLiveDownloadUi> = emptyList(),
    val isLiveDownloadsLoading: Boolean = false,
    val liveDownloadsError: String? = null,
    val selectedDetail: SeerrDetailUi? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val busyActionKey: String? = null,
    val actionMessage: String? = null,
    val actionError: String? = null,
) {
    val activeDownloadCount: Int get() = liveDownloads.size
    val pendingRequestCount: Int get() = requests.count { it.requestStatus == SeerrRequestStatus.PENDING_APPROVAL }
    val hasBrowseShelves: Boolean
        get() =
            trending.isNotEmpty() ||
                popularMovies.isNotEmpty() ||
                popularTv.isNotEmpty() ||
                upcomingMovies.isNotEmpty() ||
                upcomingTv.isNotEmpty()
    val filteredSearchResults: List<SeerrMediaCardUi>
        get() =
            when (searchTypeFilter) {
                SeerrSearchTypeFilter.ALL -> searchResults
                SeerrSearchTypeFilter.MOVIE -> searchResults.filter { it.mediaType == SeerrMediaType.MOVIE }
                SeerrSearchTypeFilter.TV -> searchResults.filter { it.mediaType == SeerrMediaType.TV }
            }
}

fun resolveSeerrPermissions(permissionMask: Long): SeerrPermissionsUi =
    SeerrPermissionsUi(
        isAdmin = (permissionMask and SeerrPermission.ADMIN) != 0L,
        canManageRequests = SeerrPermission.canManageRequests(permissionMask),
        canRequestMovie = SeerrPermission.canRequestMovie(permissionMask),
        canRequestTv = SeerrPermission.canRequestTv(permissionMask),
        canRequest4kMovie = SeerrPermission.canRequest4kMovie(permissionMask),
        canRequest4kTv = SeerrPermission.canRequest4kTv(permissionMask),
    )

fun SeerrMediaResultDto.toCardUi(fallbackType: SeerrMediaType? = null): SeerrMediaCardUi? {
    val resolvedType = SeerrMediaType.fromApi(mediaType) ?: fallbackType ?: return null
    val resolvedName = resolvedTitle
    if (id <= 0 || resolvedName.isBlank()) return null
    return SeerrMediaCardUi(
        tmdbId = id,
        mediaType = resolvedType,
        title = resolvedName,
        year = resolvedYear,
        overview = overview.orEmpty(),
        posterUrl = SeerrImageUrls.poster(posterPath),
        backdropUrl = SeerrImageUrls.backdrop(backdropPath),
        voteAverage = voteAverage?.takeIf { it > 0.0 },
        mediaStatus = SeerrMediaStatus.fromCode(mediaInfo?.status),
    )
}

fun SeerrMovieDetailDto.toDetailUi(): SeerrDetailUi =
    SeerrDetailUi(
        tmdbId = id,
        mediaType = SeerrMediaType.MOVIE,
        title = title.ifBlank { originalTitle },
        year = resolvedYear,
        overview = overview,
        tagline = tagline.orEmpty(),
        runtimeMinutes = runtime?.takeIf { it > 0 },
        voteAverage = voteAverage?.takeIf { it > 0.0 },
        genres = genres.map { it.name }.filter { it.isNotBlank() },
        posterUrl = SeerrImageUrls.poster(posterPath),
        backdropUrl = SeerrImageUrls.backdrop(backdropPath),
        mediaStatus = SeerrMediaStatus.fromCode(mediaInfo?.status),
        requests = mediaInfo?.requests.orEmpty().map { it.toDetailRequestUi() },
    )

fun SeerrTvDetailDto.toDetailUi(): SeerrDetailUi {
    val statusBySeason = mediaInfo?.seasons.orEmpty().associate { it.seasonNumber to SeerrMediaStatus.fromCode(it.status) }
    val seasonItems =
        seasons
            .filter { it.seasonNumber > 0 }
            .sortedBy { it.seasonNumber }
            .map { season ->
                SeerrSeasonUi(
                    seasonNumber = season.seasonNumber,
                    name = season.name.ifBlank { "Season ${season.seasonNumber}" },
                    episodeCount = season.episodeCount,
                    status = statusBySeason[season.seasonNumber] ?: SeerrMediaStatus.UNKNOWN,
                )
            }
    return SeerrDetailUi(
        tmdbId = id,
        mediaType = SeerrMediaType.TV,
        title = name.ifBlank { originalName },
        year = resolvedYear,
        overview = overview,
        tagline = tagline.orEmpty(),
        voteAverage = voteAverage?.takeIf { it > 0.0 },
        genres = genres.map { it.name }.filter { it.isNotBlank() },
        posterUrl = SeerrImageUrls.poster(posterPath),
        backdropUrl = SeerrImageUrls.backdrop(backdropPath),
        mediaStatus = SeerrMediaStatus.fromCode(mediaInfo?.status),
        seasons = seasonItems,
        requests = mediaInfo?.requests.orEmpty().map { it.toDetailRequestUi() },
    )
}

private fun SeerrRequestDto.toDetailRequestUi(): SeerrDetailRequestUi =
    SeerrDetailRequestUi(
        id = id,
        status = SeerrRequestStatus.fromCode(status),
        requestedBy = requestedBy?.resolvedName.orEmpty(),
        seasons = seasons.map { it.seasonNumber }.filter { it > 0 }.sorted(),
        is4k = is4k,
    )

fun SeerrEnrichedRequest.toRequestItemUi(): SeerrRequestItemUi? {
    val type = SeerrMediaType.fromApi(request.type) ?: SeerrMediaType.fromApi(request.media?.mediaType) ?: summary?.mediaType ?: return null
    val tmdbId = request.media?.tmdbId?.takeIf { it > 0 } ?: summary?.tmdbId ?: 0
    val displayTitle = summary?.title?.takeIf { it.isNotBlank() } ?: "${type.label} #$tmdbId"
    return SeerrRequestItemUi(
        requestId = request.id,
        tmdbId = tmdbId,
        mediaType = type,
        title = displayTitle,
        year = summary?.year,
        posterUrl = summary?.posterUrl,
        requestStatus = SeerrRequestStatus.fromCode(request.status),
        mediaStatus = SeerrMediaStatus.fromCode(request.media?.status),
        requestedBy = request.requestedBy?.resolvedName.orEmpty(),
        seasons =
            request.seasons
                .map { it.seasonNumber }
                .filter { it > 0 }
                .sorted(),
        is4k = request.is4k,
    )
}

fun filterActiveDetailRequests(requests: List<SeerrDetailRequestUi>): List<SeerrDetailRequestUi> =
    requests.filter {
        it.status != SeerrRequestStatus.COMPLETED && it.status != SeerrRequestStatus.DECLINED
    }

fun filterDisplayedSeerrRequests(
    requests: List<SeerrRequestItemUi>,
    filter: SeerrRequestFilter,
): List<SeerrRequestItemUi> =
    if (filter == SeerrRequestFilter.ACTIVE) {
        requests.filter { item ->
            item.requestStatus != SeerrRequestStatus.DECLINED &&
                item.requestStatus != SeerrRequestStatus.COMPLETED &&
                item.mediaStatus != SeerrMediaStatus.AVAILABLE
        }
    } else {
        requests
    }

@Immutable
data class RedumpRequestedRomUi(
    val key: String,
    val title: String,
    val systemSlug: String,
    val sizeText: String,
    val statusText: String,
    val progressPct: Double?,
    val downloadSpeed: Long,
    val etaText: String,
    val liveItem: RedumpLiveQueueItemUi?,
)

fun buildRedumpRequestedRoms(
    liveItems: List<RedumpLiveQueueItemUi>,
    browseItems: List<RedumpCatalogGameDto>,
): List<RedumpRequestedRomUi> {
    val activeLive =
        liveItems.filter {
            it.kind == RedumpLiveItemKind.ACTIVE_DOWNLOAD ||
                it.kind == RedumpLiveItemKind.IMPORTING
        }
    val seenTitles = HashSet<String>()
    val out = mutableListOf<RedumpRequestedRomUi>()
    activeLive.forEachIndexed { idx, item ->
        seenTitles.add(normalizeMediaTitle(item.title))
        val statusLabel =
            if (item.kind == RedumpLiveItemKind.IMPORTING) {
                "Importing… (100%)"
            } else {
                String.format(Locale.US, "Downloading • %.1f%%", item.progressPct)
            }
        out.add(
            RedumpRequestedRomUi(
                key = "live:${item.infoHash}:${item.title}:$idx",
                title = item.title,
                systemSlug = item.systemSlug,
                sizeText = "",
                statusText = statusLabel,
                progressPct = item.progressPct,
                downloadSpeed = item.downloadSpeed,
                etaText = item.etaText,
                liveItem = item,
            ),
        )
    }
    browseItems
        .filter { it.status.equals("queued", ignoreCase = true) }
        .forEach { game ->
            val norm = normalizeMediaTitle(game.gameGroup)
            if (norm.isNotBlank() && seenTitles.add(norm)) {
                out.add(
                    RedumpRequestedRomUi(
                        key = "queued:${game.catalogId}:${game.gameGroup}",
                        title = game.gameGroup,
                        systemSlug = game.systemSlug,
                        sizeText = formatRedumpBytes(game.totalSize),
                        statusText = "Queued in qBittorrent",
                        progressPct = null,
                        downloadSpeed = 0L,
                        etaText = "--",
                        liveItem = null,
                    ),
                )
            }
        }
    return out
}

fun buildSeerrLiveDownloads(
    enrichedRequests: List<SeerrEnrichedRequest>,
    canManageRequests: Boolean,
): List<SeerrLiveDownloadUi> {
    val seenKeys = LinkedHashSet<String>()
    val items = mutableListOf<SeerrLiveDownloadUi>()
    enrichedRequests.forEach { entry ->
        appendLiveDownloadsForRequest(entry, canManageRequests, seenKeys, items)
    }
    return items
}

private fun appendLiveDownloadsForRequest(
    entry: SeerrEnrichedRequest,
    canManageRequests: Boolean,
    seenKeys: MutableSet<String>,
    out: MutableList<SeerrLiveDownloadUi>,
) {
    val req = entry.request
    val mediaType = SeerrMediaType.fromApi(req.type) ?: SeerrMediaType.fromApi(req.media?.mediaType) ?: entry.summary?.mediaType
    val tmdbId = req.media?.tmdbId?.takeIf { it > 0 } ?: entry.summary?.tmdbId ?: 0
    if (mediaType == null || tmdbId <= 0) return
    val title = entry.summary?.title?.takeIf { it.isNotBlank() } ?: "${mediaType.label} #$tmdbId"
    val downloads = resolveDownloadStatuses(req, entry)
    if (downloads.isNotEmpty()) {
        downloads.forEachIndexed { idx, dl ->
            val dlKey = "seerr:${mediaType.apiValue}:$tmdbId:${dl.externalId ?: idx}:${dl.title}"
            if (seenKeys.add(dlKey)) {
                out.add(buildDownloadStatusCard(dlKey, req.id, tmdbId, mediaType, title, dl, canManageRequests))
            }
        }
        return
    }
    if (!isActiveQueuedRequest(req)) return
    val reqKey = "seerr:req:${req.id}"
    if (!seenKeys.add(reqKey)) return
    val reqStatus = SeerrRequestStatus.fromCode(req.status)
    val statusLabel =
        if (reqStatus == SeerrRequestStatus.PENDING_APPROVAL) "Pending Approval" else "Searching / Queued in Radarr·Sonarr"
    out.add(
        SeerrLiveDownloadUi(
            key = reqKey,
            requestId = req.id,
            tmdbId = tmdbId,
            mediaType = mediaType,
            title = title,
            releaseTitle = "",
            statusText = statusLabel,
            sizeBytes = 0L,
            sizeLeftBytes = 0L,
            progressPct = null,
            timeLeftText = "--",
            canCancel = canManageRequests,
        ),
    )
}

private fun resolveDownloadStatuses(
    req: SeerrRequestDto,
    entry: SeerrEnrichedRequest,
): List<SeerrDownloadStatusDto> {
    val fromReq = req.media?.downloadStatus.orEmpty() + req.media?.downloadStatus4k.orEmpty()
    return fromReq.ifEmpty { entry.summary?.downloadStatus.orEmpty() }
}

private fun isActiveQueuedRequest(req: SeerrRequestDto): Boolean {
    val mediaStatus = SeerrMediaStatus.fromCode(req.media?.status)
    val reqStatus = SeerrRequestStatus.fromCode(req.status)
    return mediaStatus == SeerrMediaStatus.PROCESSING ||
        mediaStatus == SeerrMediaStatus.PENDING ||
        reqStatus == SeerrRequestStatus.PENDING_APPROVAL
}

private fun buildDownloadStatusCard(
    key: String,
    requestId: Int,
    tmdbId: Int,
    mediaType: SeerrMediaType,
    title: String,
    dl: SeerrDownloadStatusDto,
    canManageRequests: Boolean,
): SeerrLiveDownloadUi {
    val progress =
        if (dl.size > 0L) {
            ((dl.size - dl.sizeLeft).coerceIn(0L, dl.size).toDouble() / dl.size.toDouble() * 100.0).coerceIn(0.0, 100.0)
        } else {
            null
        }
    val statusLabel =
        dl.status
            .trim()
            .replaceFirstChar { it.titlecase(Locale.US) }
            .ifBlank { "Downloading" }
    return SeerrLiveDownloadUi(
        key = key,
        requestId = requestId,
        tmdbId = tmdbId,
        mediaType = mediaType,
        title = title,
        releaseTitle = dl.title,
        statusText = statusLabel,
        sizeBytes = dl.size.coerceAtLeast(0L),
        sizeLeftBytes = dl.sizeLeft.coerceAtLeast(0L),
        progressPct = progress,
        timeLeftText = dl.timeLeft?.takeIf { it.isNotBlank() } ?: "--",
        canCancel = canManageRequests,
    )
}

/**
 * Matches an Available / Partially Available Seerr item to an item in OdinDeck's connected Jellyfin library.
 * Matches by TMDB ID first, falling back to normalized title + optional release year.
 */
fun findMatchingJellyfinItem(
    detail: SeerrDetailUi,
    jellyfinMovies: List<JellyfinMediaItem>,
    jellyfinShows: List<JellyfinMediaItem>,
): JellyfinMediaItem? {
    val candidates =
        when (detail.mediaType) {
            SeerrMediaType.MOVIE -> jellyfinMovies.filter { it.type == JellyfinMediaType.MOVIE }
            SeerrMediaType.TV -> jellyfinShows.filter { it.type == JellyfinMediaType.SERIES }
        }
    if (candidates.isEmpty()) return null
    if (detail.tmdbId > 0) {
        candidates.firstOrNull { it.tmdbId == detail.tmdbId }?.let { return it }
    }
    val targetTitle = normalizeMediaTitle(detail.title)
    if (targetTitle.isBlank()) return null
    val sameTitle = candidates.filter { normalizeMediaTitle(it.title) == targetTitle }
    return when {
        sameTitle.isEmpty() -> null
        sameTitle.size == 1 -> sameTitle.first()
        detail.year != null -> sameTitle.firstOrNull { it.year == detail.year } ?: sameTitle.first()
        else -> sameTitle.first()
    }
}

private fun normalizeMediaTitle(raw: String): String =
    raw
        .trim()
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
