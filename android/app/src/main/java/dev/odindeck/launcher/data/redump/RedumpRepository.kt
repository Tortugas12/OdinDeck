package dev.odindeck.launcher.data.redump

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.data.db.ServerConfigEntity
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for optional Redump Importer v1.4.1+ endpoints.
 * Iterates LAN/Tailscale candidates, delegates 401/403 to [RedumpAuthManager], and maps errors cleanly.
 */
@Singleton
class RedumpRepository
    @Inject
    constructor(
        private val authManager: RedumpAuthManager,
    ) {
        sealed interface RedumpResult<out T> {
            data class Success<T>(
                val data: T,
                val resolvedBaseUrl: String,
            ) : RedumpResult<T>

            data class Forbidden(
                val message: String,
            ) : RedumpResult<Nothing>

            data object Unauthorized : RedumpResult<Nothing>

            data class Error(
                val error: ErrorUnwrapper.FriendlyError,
            ) : RedumpResult<Nothing>
        }

        suspend fun getMe(): RedumpResult<RedumpUserDto> = executeAuthorized { service, bearer -> service.getMe(bearer) }

        suspend fun listCatalogs(): RedumpResult<List<RedumpCatalogDto>> =
            executeAuthorized { service, bearer -> service.listCatalogs(bearer) }

        suspend fun searchCatalog(
            query: String = "",
            system: String = "",
            status: String = "",
            letter: String = "",
            sort: String = "name_asc",
            page: Int = 1,
            pageSize: Int = 30,
        ): RedumpResult<RedumpCatalogSearchResponseDto> =
            executeAuthorized { service, bearer ->
                service.searchCatalog(
                    bearer = bearer,
                    query = query,
                    system = system,
                    status = status,
                    letter = letter,
                    sort = sort,
                    page = page,
                    pageSize = pageSize,
                )
            }

        suspend fun getLiveStatus(): RedumpResult<RedumpLiveStatusResponseDto> =
            executeAuthorized { service, bearer -> service.getLiveStatus(bearer) }

        suspend fun queueDownload(
            catalogId: Int,
            fileIndices: List<Int>,
        ): RedumpResult<RedumpActionResponseDto> =
            executeAuthorized { service, bearer ->
                service.queueDownload(bearer, RedumpCatalogDownloadRequest(catalogId, fileIndices))
            }

        suspend fun cancelPriority(
            catalogId: Int,
            fileIndices: List<Int>,
        ): RedumpResult<RedumpActionResponseDto> =
            executeAuthorized { service, bearer ->
                service.cancelPriority(bearer, RedumpCatalogCancelRequest(catalogId, fileIndices))
            }

        suspend fun stopTorrent(infoHash: String): RedumpResult<RedumpActionResponseDto> =
            executeAuthorized { service, bearer ->
                service.stopTorrent(bearer, RedumpStopTorrentRequest(infoHash))
            }

        suspend fun listTrash(): RedumpResult<List<RedumpTrashItemDto>> = executeAuthorized { service, bearer -> service.listTrash(bearer) }

        suspend fun restoreTrashItem(trashId: String): RedumpResult<RedumpActionResponseDto> =
            executeAuthorized { service, bearer -> service.restoreTrashItem(bearer, trashId) }

        suspend fun emptyTrash(): RedumpResult<RedumpActionResponseDto> =
            executeAuthorized { service, bearer -> service.emptyTrash(bearer) }

        suspend fun <T> executeAuthorized(call: suspend (RedumpApiService, String) -> Response<T>): RedumpResult<T> {
            val config = authManager.getConfig()
            val token = authManager.getStoredToken()?.takeIf { it.isNotBlank() }
            val candidates = if (config != null && token != null) authManager.resolveCandidateBaseUrls(config) else emptyList()
            if (config == null || token == null || candidates.isEmpty()) {
                return RedumpResult.Unauthorized
            }
            val bearer = authManager.buildBearerHeader(token)
            return executeAcrossCandidates(candidates, config, bearer, call)
        }

        private suspend fun <T> executeAcrossCandidates(
            candidates: List<String>,
            config: ServerConfigEntity,
            bearer: String,
            call: suspend (RedumpApiService, String) -> Response<T>,
        ): RedumpResult<T> {
            var lastError: RedumpResult<T> = RedumpResult.Unauthorized
            for (candidate in candidates) {
                val timeoutSec = authManager.candidateConnectTimeoutSeconds(candidate, candidates)
                val result = executeOnCandidate(candidate, config.trustSelfSignedCerts, bearer, timeoutSec, call)
                if (result is RedumpResult.Success) {
                    authManager.recordWorkingBaseUrl(config, candidate)
                    return result
                }
                if (result !is RedumpResult.Error) return result
                authManager.clearCachedBaseUrlIfMatches(candidate)
                lastError = result
            }
            return lastError
        }

        private suspend fun <T> executeOnCandidate(
            baseUrl: String,
            trustSelfSigned: Boolean,
            bearer: String,
            connectTimeoutSeconds: Long?,
            call: suspend (RedumpApiService, String) -> Response<T>,
        ): RedumpResult<T> =
            runCatchingCancellable {
                val service = authManager.createService(baseUrl, trustSelfSigned, connectTimeoutSeconds)
                val response = call(service, bearer)
                val body = response.body()
                when {
                    response.isSuccessful && body != null -> RedumpResult.Success(body, baseUrl)
                    response.code() == HTTP_UNAUTHORIZED || response.code() == HTTP_FORBIDDEN -> {
                        val check = authManager.verifyAuthAfterHttpError(baseUrl, response.code(), trustSelfSigned)
                        mapAuthCheckToResult(check)
                    }
                    else -> RedumpResult.Error(ErrorUnwrapper.mapHttpCode(response.code()))
                }
            }.getOrElse { err ->
                RedumpResult.Error(ErrorUnwrapper.unwrap(err))
            }

        private fun <T> mapAuthCheckToResult(check: RedumpAuthManager.AuthCheckResult): RedumpResult<T> =
            when (check) {
                is RedumpAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept ->
                    RedumpResult.Forbidden(check.message)
                RedumpAuthManager.AuthCheckResult.RequiresReAuth ->
                    RedumpResult.Unauthorized
                is RedumpAuthManager.AuthCheckResult.NetworkError ->
                    RedumpResult.Error(check.error)
                is RedumpAuthManager.AuthCheckResult.Authenticated ->
                    RedumpResult.Error(ErrorUnwrapper.mapHttpCode(HTTP_UNAUTHORIZED))
            }

        companion object {
            private const val HTTP_UNAUTHORIZED = 401
            private const val HTTP_FORBIDDEN = 403
            private const val SECONDS_PER_MINUTE = 60L
            private const val SECONDS_PER_HOUR = 3_600L
            private const val SECONDS_PER_DAY = 86_400L
            private const val MAX_DISPLAYABLE_ETA_SECONDS = 8_640_000

            val SEEDING_STATES: Set<String> =
                setOf("stalledup", "uploading", "queuedup", "forcedup")

            val ACTIVE_DL_STATES: Set<String> =
                setOf("downloading", "forceddl", "metadl", "stalleddl", "queueddl", "checkingdl", "allocating")

            fun isSeedingState(state: String): Boolean = state.trim().lowercase() in SEEDING_STATES

            fun isActivelyDownloading(live: RedumpLiveTorrentDto): Boolean {
                val normalized = live.state.trim().lowercase()
                return normalized in ACTIVE_DL_STATES || (live.downloadSpeed > 0L && !isSeedingState(normalized))
            }

            fun isImportingAt100(
                live: RedumpLiveTorrentDto,
                isQueuedInCatalog: Boolean,
            ): Boolean = live.progressPct >= 100.0 && !isSeedingState(live.state) && isQueuedInCatalog

            fun formatSeedTime(seconds: Long): String {
                if (seconds <= 0L) return "0s"
                val days = seconds / SECONDS_PER_DAY
                val hours = (seconds % SECONDS_PER_DAY) / SECONDS_PER_HOUR
                val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
                return when {
                    days > 0L -> if (hours > 0L) "${days}d ${hours}h" else "${days}d"
                    hours > 0L -> if (minutes > 0L) "${hours}h ${minutes}m" else "${hours}h"
                    minutes > 0L -> "${minutes}m"
                    else -> "${seconds}s"
                }
            }

            fun formatEta(seconds: Int): String {
                if (seconds <= 0 || seconds >= MAX_DISPLAYABLE_ETA_SECONDS) return ""
                return formatSeedTime(seconds.toLong())
            }
        }
    }
