package dev.odindeck.launcher.data.seerr

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.db.ServerConfigEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import retrofit2.Response
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class SeerrMediaSummary(
    val tmdbId: Int,
    val mediaType: SeerrMediaType,
    val title: String,
    val year: Int?,
    val posterUrl: String?,
    val downloadStatus: List<SeerrDownloadStatusDto> = emptyList(),
)

data class SeerrEnrichedRequest(
    val request: SeerrRequestDto,
    val summary: SeerrMediaSummary?,
)

/**
 * Repository for Seerr (Jellyseerr / Overseerr API v1) discovery, search, detail, request
 * management, and active Radarr/Sonarr downloadStatus polling with LAN/Tailscale failover.
 */
@Singleton
class SeerrRepository
    @Inject
    constructor(
        private val authManager: SeerrAuthManager,
    ) {
        private val summaryCache = ConcurrentHashMap<String, SeerrMediaSummary>()

        sealed interface SeerrResult<out T> {
            data class Success<T>(
                val data: T,
                val resolvedBaseUrl: String,
            ) : SeerrResult<T>

            data class Forbidden(
                val message: String,
            ) : SeerrResult<Nothing>

            data object Unauthorized : SeerrResult<Nothing>

            data class Error(
                val error: ErrorUnwrapper.FriendlyError,
            ) : SeerrResult<Nothing>
        }

        suspend fun getMe(): SeerrResult<SeerrUserDto> = executeAuthorized { it.getMe() }

        suspend fun getStatus(): SeerrResult<SeerrStatusDto> = executeAuthorized { it.getStatus() }

        suspend fun getTrending(page: Int = 1): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.getTrending(page = page) }.also { cachePagedResults(summaryCache, it) }

        suspend fun getPopularMovies(page: Int = 1): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.getDiscoverMovies(page = page) }.also {
                cachePagedResults(summaryCache, it, SeerrMediaType.MOVIE)
            }

        suspend fun getPopularTv(page: Int = 1): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.getDiscoverTv(page = page) }.also {
                cachePagedResults(summaryCache, it, SeerrMediaType.TV)
            }

        suspend fun getUpcomingMovies(page: Int = 1): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.getUpcomingMovies(page = page) }.also {
                cachePagedResults(summaryCache, it, SeerrMediaType.MOVIE)
            }

        suspend fun getUpcomingTv(page: Int = 1): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.getUpcomingTv(page = page) }.also {
                cachePagedResults(summaryCache, it, SeerrMediaType.TV)
            }

        suspend fun search(
            query: String,
            page: Int = 1,
        ): SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>> =
            executeAuthorized { it.search(query = query, page = page) }.also { cachePagedResults(summaryCache, it) }

        suspend fun getMovieDetail(movieId: Int): SeerrResult<SeerrMovieDetailDto> =
            executeAuthorized { it.getMovieDetail(movieId) }.also { res ->
                if (res is SeerrResult.Success) {
                    val d = res.data
                    putSeerrSummary(
                        summaryCache,
                        SeerrMediaSummary(
                            tmdbId = d.id,
                            mediaType = SeerrMediaType.MOVIE,
                            title = d.title.ifBlank { d.originalTitle },
                            year = d.resolvedYear,
                            posterUrl = SeerrImageUrls.poster(d.posterPath),
                            downloadStatus = (d.mediaInfo?.downloadStatus.orEmpty() + d.mediaInfo?.downloadStatus4k.orEmpty()),
                        ),
                    )
                }
            }

        suspend fun getTvDetail(tvId: Int): SeerrResult<SeerrTvDetailDto> =
            executeAuthorized { it.getTvDetail(tvId) }.also { res ->
                if (res is SeerrResult.Success) {
                    val d = res.data
                    putSeerrSummary(
                        summaryCache,
                        SeerrMediaSummary(
                            tmdbId = d.id,
                            mediaType = SeerrMediaType.TV,
                            title = d.name.ifBlank { d.originalName },
                            year = d.resolvedYear,
                            posterUrl = SeerrImageUrls.poster(d.posterPath),
                            downloadStatus = (d.mediaInfo?.downloadStatus.orEmpty() + d.mediaInfo?.downloadStatus4k.orEmpty()),
                        ),
                    )
                }
            }

        suspend fun getRequests(
            filter: String = "all",
            take: Int = 30,
            skip: Int = 0,
        ): SeerrResult<SeerrRequestsPageDto> = executeAuthorized { it.getRequests(take = take, skip = skip, filter = filter) }

        suspend fun getRequestsEnriched(
            filter: String = "all",
            take: Int = 30,
            skip: Int = 0,
            forceRefreshDetails: Boolean = false,
        ): SeerrResult<List<SeerrEnrichedRequest>> {
            val pageResult = getRequests(filter = filter, take = take, skip = skip)
            if (pageResult !is SeerrResult.Success) {
                @Suppress("UNCHECKED_CAST")
                return pageResult as SeerrResult<List<SeerrEnrichedRequest>>
            }
            val enriched = enrichRequests(pageResult.data.results, forceRefreshDetails)
            return SeerrResult.Success(enriched, pageResult.resolvedBaseUrl)
        }

        suspend fun getActiveDownloadRequests(take: Int = 30): SeerrResult<List<SeerrEnrichedRequest>> {
            val pageResult = getRequests(filter = "all", take = take, skip = 0)
            if (pageResult !is SeerrResult.Success) {
                @Suppress("UNCHECKED_CAST")
                return pageResult as SeerrResult<List<SeerrEnrichedRequest>>
            }
            val candidates = pageResult.data.results.filter(::isActiveDownloadCandidate)
            val enriched = enrichRequests(candidates, forceRefreshDetails = true)
            return SeerrResult.Success(enriched, pageResult.resolvedBaseUrl)
        }

        suspend fun createMovieRequest(
            tmdbId: Int,
            is4k: Boolean = false,
        ): SeerrResult<SeerrRequestDto> =
            executeAuthorized {
                it.createRequest(
                    SeerrCreateRequestBody(
                        mediaType = SeerrMediaType.MOVIE.apiValue,
                        mediaId = tmdbId,
                        is4k = is4k,
                    ),
                )
            }

        suspend fun createTvRequest(
            tmdbId: Int,
            seasons: List<Int>,
            is4k: Boolean = false,
        ): SeerrResult<SeerrRequestDto> =
            executeAuthorized {
                it.createRequest(
                    SeerrCreateRequestBody(
                        mediaType = SeerrMediaType.TV.apiValue,
                        mediaId = tmdbId,
                        seasons = seasons,
                        is4k = is4k,
                    ),
                )
            }

        suspend fun deleteRequest(requestId: Int): SeerrResult<Unit> = executeAuthorized { it.deleteRequest(requestId) }

        suspend fun approveRequest(requestId: Int): SeerrResult<SeerrRequestDto> = executeAuthorized { it.approveRequest(requestId) }

        suspend fun declineRequest(requestId: Int): SeerrResult<SeerrRequestDto> = executeAuthorized { it.declineRequest(requestId) }

        private suspend fun enrichRequests(
            requests: List<SeerrRequestDto>,
            forceRefreshDetails: Boolean,
        ): List<SeerrEnrichedRequest> =
            coroutineScope {
                val semaphore = Semaphore(MAX_ENRICH_CONCURRENCY)
                requests
                    .map { req ->
                        async {
                            val mediaType =
                                SeerrMediaType.fromApi(req.type) ?: SeerrMediaType.fromApi(req.media?.mediaType)
                            val tmdbId = req.media?.tmdbId ?: 0
                            val summary =
                                if (mediaType != null && tmdbId > 0) {
                                    resolveMediaSummary(mediaType, tmdbId, forceRefreshDetails, semaphore)
                                } else {
                                    null
                                }
                            SeerrEnrichedRequest(request = req, summary = summary)
                        }
                    }.awaitAll()
            }

        private suspend fun resolveMediaSummary(
            mediaType: SeerrMediaType,
            tmdbId: Int,
            forceRefresh: Boolean,
            semaphore: Semaphore,
        ): SeerrMediaSummary? {
            val key = seerrCacheKey(mediaType, tmdbId)
            if (!forceRefresh) {
                summaryCache[key]?.let { return it }
            }
            return semaphore.withPermit {
                when (mediaType) {
                    SeerrMediaType.MOVIE -> (getMovieDetail(tmdbId) as? SeerrResult.Success)?.let { summaryCache[key] }
                    SeerrMediaType.TV -> (getTvDetail(tmdbId) as? SeerrResult.Success)?.let { summaryCache[key] }
                }
            }
        }

        suspend fun <T> executeAuthorized(call: suspend (SeerrApiService) -> Response<T>): SeerrResult<T> {
            val config = authManager.getConfig()
            val apiKey = authManager.getStoredApiKey()?.takeIf { it.isNotBlank() }
            val candidates = if (config != null && apiKey != null) authManager.resolveCandidateBaseUrls(config) else emptyList()
            if (config == null || apiKey == null || candidates.isEmpty()) {
                return SeerrResult.Unauthorized
            }
            return executeAcrossCandidates(candidates, config, apiKey, call)
        }

        private suspend fun <T> executeAcrossCandidates(
            candidates: List<String>,
            config: ServerConfigEntity,
            apiKey: String,
            call: suspend (SeerrApiService) -> Response<T>,
        ): SeerrResult<T> {
            var lastError: SeerrResult<T> = SeerrResult.Error(ErrorUnwrapper.mapHttpCode(0))
            for (candidate in candidates) {
                val timeoutSec = authManager.candidateConnectTimeoutSeconds(candidate, candidates)
                val outcome = runSingleCandidate(candidate, config, apiKey, timeoutSec, call)
                if (outcome !is CandidateOutcome.RetryNext) {
                    return (outcome as CandidateOutcome.Terminal).result
                }
                authManager.clearCachedBaseUrlIfMatches(candidate)
                lastError = outcome.fallback
            }
            return lastError
        }

        private sealed interface CandidateOutcome<out T> {
            data class Terminal<T>(
                val result: SeerrResult<T>,
            ) : CandidateOutcome<T>

            data class RetryNext<T>(
                val fallback: SeerrResult<T>,
            ) : CandidateOutcome<T>
        }

        private suspend fun <T> runSingleCandidate(
            candidate: String,
            config: ServerConfigEntity,
            apiKey: String,
            timeoutSec: Long?,
            call: suspend (SeerrApiService) -> Response<T>,
        ): CandidateOutcome<T> =
            runCatchingCancellable {
                val service = authManager.createService(candidate, config.trustSelfSignedCerts, apiKey, timeoutSec)
                val response = call(service)
                handleHttpResponse(candidate, config, response)
            }.getOrElse { err ->
                CandidateOutcome.RetryNext(SeerrResult.Error(ErrorUnwrapper.unwrap(err)))
            }

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T> handleHttpResponse(
            candidate: String,
            config: ServerConfigEntity,
            response: Response<T>,
        ): CandidateOutcome<T> =
            when {
                response.isSuccessful -> {
                    authManager.recordWorkingBaseUrl(config, candidate)
                    val body = response.body() ?: (Unit as T)
                    CandidateOutcome.Terminal(SeerrResult.Success(body, candidate))
                }
                response.code() == HTTP_UNAUTHORIZED || response.code() == HTTP_FORBIDDEN ->
                    CandidateOutcome.Terminal(mapSeerrAuthError(authManager, candidate, response.code(), config.trustSelfSignedCerts))
                else ->
                    CandidateOutcome.Terminal(SeerrResult.Error(ErrorUnwrapper.mapHttpCode(response.code())))
            }

        companion object {
            private const val HTTP_UNAUTHORIZED = 401
            private const val HTTP_FORBIDDEN = 403
            private const val MAX_ENRICH_CONCURRENCY = 5
        }
    }

private suspend fun <T> mapSeerrAuthError(
    authManager: SeerrAuthManager,
    baseUrl: String,
    code: Int,
    trustSelfSigned: Boolean,
): SeerrRepository.SeerrResult<T> =
    when (val verified = authManager.verifyAuthAfterHttpError(baseUrl, code, trustSelfSigned)) {
        SeerrAuthManager.AuthCheckResult.RequiresReAuth -> SeerrRepository.SeerrResult.Unauthorized
        is SeerrAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept -> SeerrRepository.SeerrResult.Forbidden(verified.message)
        is SeerrAuthManager.AuthCheckResult.NetworkError -> SeerrRepository.SeerrResult.Error(verified.error)
        is SeerrAuthManager.AuthCheckResult.Authenticated ->
            SeerrRepository.SeerrResult.Forbidden("Seerr denied that action (HTTP $code). Credentials kept.")
    }

private fun isActiveDownloadCandidate(req: SeerrRequestDto): Boolean {
    val reqStatus = SeerrRequestStatus.fromCode(req.status)
    val mediaStatus = SeerrMediaStatus.fromCode(req.media?.status)
    val hasInlineDownloads =
        !req.media?.downloadStatus.isNullOrEmpty() || !req.media?.downloadStatus4k.isNullOrEmpty()
    val isActiveMedia =
        mediaStatus == SeerrMediaStatus.PROCESSING ||
            mediaStatus == SeerrMediaStatus.PENDING ||
            mediaStatus == SeerrMediaStatus.PARTIALLY_AVAILABLE
    val isTerminalReq = reqStatus == SeerrRequestStatus.DECLINED || reqStatus == SeerrRequestStatus.FAILED
    return hasInlineDownloads || (!isTerminalReq && (reqStatus == SeerrRequestStatus.PENDING_APPROVAL || isActiveMedia))
}

private fun seerrCacheKey(
    type: SeerrMediaType,
    tmdbId: Int,
): String = "${type.apiValue}:$tmdbId"

private fun putSeerrSummary(
    cache: ConcurrentHashMap<String, SeerrMediaSummary>,
    summary: SeerrMediaSummary,
) {
    cache[seerrCacheKey(summary.mediaType, summary.tmdbId)] = summary
}

private fun cachePagedResults(
    cache: ConcurrentHashMap<String, SeerrMediaSummary>,
    result: SeerrRepository.SeerrResult<SeerrPagedResponseDto<SeerrMediaResultDto>>,
    fallbackType: SeerrMediaType? = null,
) {
    if (result !is SeerrRepository.SeerrResult.Success) return
    result.data.results.forEach { item ->
        val type = SeerrMediaType.fromApi(item.mediaType) ?: fallbackType ?: return@forEach
        if (item.id <= 0 || item.resolvedTitle.isBlank()) return@forEach
        val existing = cache[seerrCacheKey(type, item.id)]
        putSeerrSummary(
            cache,
            SeerrMediaSummary(
                tmdbId = item.id,
                mediaType = type,
                title = item.resolvedTitle,
                year = item.resolvedYear,
                posterUrl = SeerrImageUrls.poster(item.posterPath),
                downloadStatus = existing?.downloadStatus.orEmpty(),
            ),
        )
    }
}
