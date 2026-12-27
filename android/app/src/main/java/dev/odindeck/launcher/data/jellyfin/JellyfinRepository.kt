package dev.odindeck.launcher.data.jellyfin

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import okhttp3.OkHttpClient
import retrofit2.Response
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

sealed interface JellyfinResult<out T> {
    data class Success<T>(
        val data: T,
    ) : JellyfinResult<T>

    data object Unconfigured : JellyfinResult<Nothing>

    data class Unauthorized(
        val message: String,
    ) : JellyfinResult<Nothing>

    data class Error(
        val error: ErrorUnwrapper.FriendlyError,
    ) : JellyfinResult<Nothing>
}

/**
 * Repository for Jellyfin media catalog queries, Direct Play / HLS playback resolution,
 * live playback progress sync (ticks = ms * 10_000), and watched state mutations.
 */
@Singleton
class JellyfinRepository
    @Inject
    constructor(
        private val authManager: JellyfinAuthManager,
    ) {
        suspend fun buildPlayerOkHttpClient(): OkHttpClient? {
            val session = authManager.getCurrentSession() ?: return null
            return authManager.buildOkHttpClient(session.trustSelfSignedCerts, session.accessToken)
        }

        suspend fun getContinueWatching(limit: Int = 20): JellyfinResult<List<JellyfinMediaItem>> =
            executeMappedItems { session, api -> api.getResumeItems(userId = session.userId, limit = limit) }

        suspend fun getNextUp(limit: Int = 20): JellyfinResult<List<JellyfinMediaItem>> =
            executeMappedItems { session, api -> api.getNextUp(userId = session.userId, limit = limit) }

        suspend fun getMovies(limit: Int = 100): JellyfinResult<List<JellyfinMediaItem>> =
            fetchAllPagedItems(includeItemTypes = "Movie", pageSize = limit.coerceIn(1, 200))

        suspend fun getTvShows(limit: Int = 100): JellyfinResult<List<JellyfinMediaItem>> =
            fetchAllPagedItems(includeItemTypes = "Series", pageSize = limit.coerceIn(1, 200))

        private suspend fun fetchAllPagedItems(
            includeItemTypes: String,
            pageSize: Int,
        ): JellyfinResult<List<JellyfinMediaItem>> =
            withSession { session, api ->
                val collected = mutableListOf<JellyfinMediaItem>()
                var startIndex = 0
                var pagesFetched = 0
                while (pagesFetched < MAX_CATALOG_PAGES) {
                    val response =
                        api.getItems(
                            userId = session.userId,
                            includeItemTypes = includeItemTypes,
                            startIndex = startIndex,
                            limit = pageSize,
                        )
                    when {
                        response.code() == 401 -> return@withSession JellyfinResult.Unauthorized(ErrorUnwrapper.mapHttpCode(401).message)
                        !response.isSuccessful -> return@withSession JellyfinResult.Error(ErrorUnwrapper.mapHttpCode(response.code()))
                        response.body() == null ->
                            return@withSession JellyfinResult.Error(
                                ErrorUnwrapper.FriendlyError(ErrorUnwrapper.ErrorCategory.SERIALIZATION, "Empty response from Jellyfin."),
                            )
                    }
                    val body = response.body()!!
                    val mapped = body.items.map { it.toDomain(session.baseUrl) }
                    collected.addAll(mapped)
                    startIndex += mapped.size
                    pagesFetched++
                    val reachedEnd =
                        mapped.isEmpty() ||
                            mapped.size < pageSize ||
                            (body.totalRecordCount > 0 && startIndex >= body.totalRecordCount)
                    if (reachedEnd) break
                }
                JellyfinResult.Success(collected)
            }

        suspend fun getSeasons(seriesId: String): JellyfinResult<List<JellyfinMediaItem>> =
            executeMappedItems { session, api -> api.getSeasons(seriesId = seriesId, userId = session.userId) }

        suspend fun getEpisodes(
            seriesId: String,
            seasonId: String? = null,
        ): JellyfinResult<List<JellyfinMediaItem>> =
            executeMappedItems { session, api -> api.getEpisodes(seriesId = seriesId, userId = session.userId, seasonId = seasonId) }

        suspend fun search(
            query: String,
            limit: Int = 40,
        ): JellyfinResult<List<JellyfinMediaItem>> {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return JellyfinResult.Success(emptyList())
            return executeMappedItems { session, api ->
                api.getItems(userId = session.userId, includeItemTypes = "Movie,Series,Episode", searchTerm = trimmed, limit = limit)
            }
        }

        suspend fun getItemDetail(itemId: String): JellyfinResult<JellyfinMediaItem> =
            executeCall(
                call = { session, api -> api.getItem(userId = session.userId, itemId = itemId) },
                mapper = { session, dto -> dto.toDomain(session.baseUrl) },
            )

        suspend fun resolvePlaybackPlan(
            itemId: String,
            resumePositionMs: Long = 0L,
        ): JellyfinResult<JellyfinPlaybackPlan> =
            executeCall(
                call = { session, api ->
                    api.getPlaybackInfo(itemId, session.userId, JellyfinPlaybackInfoRequestDto(userId = session.userId))
                },
                mapper = { session, response -> buildPlaybackPlan(session, itemId, response, resumePositionMs) },
            )

        suspend fun getMediaSegments(itemId: String): JellyfinResult<List<JellyfinMediaSegment>> =
            executeCall(
                call = { _, api -> api.getMediaSegments(itemId) },
                mapper = { _, response ->
                    response.items
                        .map { dto ->
                            JellyfinMediaSegment(
                                id = dto.id.ifBlank { "${dto.type}:${dto.startTicks}" },
                                type = JellyfinMediaSegmentType.fromApiType(dto.type),
                                startMs = JellyfinAuthHeaderBuilder.ticksToMs(dto.startTicks),
                                endMs = JellyfinAuthHeaderBuilder.ticksToMs(dto.endTicks),
                            )
                        }.filter { it.endMs > it.startMs }
                        .sortedBy { it.startMs }
                },
            )

        suspend fun reportPlaybackStart(
            plan: JellyfinPlaybackPlan,
            positionMs: Long,
        ): JellyfinResult<Unit> =
            executeUnitCall { _, api ->
                api.reportPlaybackStart(
                    JellyfinPlaybackStartDto(
                        itemId = plan.itemId,
                        mediaSourceId = plan.mediaSourceId,
                        playSessionId = plan.playSessionId,
                        positionTicks = JellyfinAuthHeaderBuilder.msToTicks(positionMs),
                        playMethod = if (plan.isDirectPlay) "DirectPlay" else "Transcode",
                    ),
                )
            }

        suspend fun reportPlaybackProgress(
            plan: JellyfinPlaybackPlan,
            positionMs: Long,
            isPaused: Boolean,
        ): JellyfinResult<Unit> =
            executeUnitCall { _, api ->
                api.reportPlaybackProgress(
                    JellyfinPlaybackProgressDto(
                        itemId = plan.itemId,
                        mediaSourceId = plan.mediaSourceId,
                        playSessionId = plan.playSessionId,
                        positionTicks = JellyfinAuthHeaderBuilder.msToTicks(positionMs),
                        isPaused = isPaused,
                        playMethod = if (plan.isDirectPlay) "DirectPlay" else "Transcode",
                    ),
                )
            }

        suspend fun reportPlaybackStopped(
            plan: JellyfinPlaybackPlan,
            positionMs: Long,
        ): JellyfinResult<Unit> =
            executeUnitCall { _, api ->
                api.reportPlaybackStopped(
                    JellyfinPlaybackStopDto(
                        itemId = plan.itemId,
                        mediaSourceId = plan.mediaSourceId,
                        playSessionId = plan.playSessionId,
                        positionTicks = JellyfinAuthHeaderBuilder.msToTicks(positionMs),
                    ),
                )
            }

        suspend fun setPlayed(
            itemId: String,
            played: Boolean,
        ): JellyfinResult<Boolean> =
            executeCall(
                call = { session, api -> if (played) api.markPlayed(session.userId, itemId) else api.markUnplayed(session.userId, itemId) },
                mapper = { _, dto -> dto.played },
            )

        private suspend fun executeMappedItems(
            call: suspend (JellyfinSession, JellyfinApi) -> Response<JellyfinItemsResponseDto>,
        ): JellyfinResult<List<JellyfinMediaItem>> =
            executeCall(call = call, mapper = { session, body -> body.items.map { it.toDomain(session.baseUrl) } })

        private suspend fun <R, T> executeCall(
            call: suspend (JellyfinSession, JellyfinApi) -> Response<R>,
            mapper: (JellyfinSession, R) -> T,
        ): JellyfinResult<T> =
            withSession { session, api ->
                val response = call(session, api)
                when {
                    response.code() == 401 -> JellyfinResult.Unauthorized(ErrorUnwrapper.mapHttpCode(401).message)
                    !response.isSuccessful -> JellyfinResult.Error(ErrorUnwrapper.mapHttpCode(response.code()))
                    response.body() == null ->
                        JellyfinResult.Error(
                            ErrorUnwrapper.FriendlyError(ErrorUnwrapper.ErrorCategory.SERIALIZATION, "Empty response from Jellyfin."),
                        )
                    else -> JellyfinResult.Success(mapper(session, response.body()!!))
                }
            }

        private suspend fun executeUnitCall(call: suspend (JellyfinSession, JellyfinApi) -> Response<Unit>): JellyfinResult<Unit> =
            withSession { session, api ->
                val response = call(session, api)
                when {
                    response.code() == 401 -> JellyfinResult.Unauthorized(ErrorUnwrapper.mapHttpCode(401).message)
                    response.isSuccessful -> JellyfinResult.Success(Unit)
                    else -> JellyfinResult.Error(ErrorUnwrapper.mapHttpCode(response.code()))
                }
            }

        private suspend fun <T> withSession(block: suspend (JellyfinSession, JellyfinApi) -> JellyfinResult<T>): JellyfinResult<T> {
            val candidates =
                authManager
                    .getSessionCandidates()
                    .ifEmpty { listOfNotNull(authManager.getCurrentSession()) }
            if (candidates.isEmpty()) return JellyfinResult.Unconfigured
            val candidateUrls = candidates.map { it.baseUrl }
            var lastResult: JellyfinResult<T>? = null
            for (session in candidates) {
                val timeoutSec = JellyfinAuthManager.candidateConnectTimeoutSeconds(session.baseUrl, candidateUrls)
                val api = authManager.createApi(session.baseUrl, session.trustSelfSignedCerts, session.accessToken, timeoutSec)
                val result =
                    runCatchingCancellable { block(session, api) }
                        .getOrElse { err ->
                            authManager.clearCachedBaseUrlIfMatches(session.baseUrl)
                            JellyfinResult.Error(ErrorUnwrapper.unwrap(err))
                        }
                if (result is JellyfinResult.Success) {
                    authManager.recordWorkingBaseUrl(session.baseUrl)
                    return result
                }
                lastResult = result
                val isRetryableNetwork =
                    result is JellyfinResult.Error &&
                        result.error.category in
                        setOf(
                            ErrorUnwrapper.ErrorCategory.TIMEOUT,
                            ErrorUnwrapper.ErrorCategory.CONNECTION_RESET,
                            ErrorUnwrapper.ErrorCategory.UNREACHABLE_HOST,
                            ErrorUnwrapper.ErrorCategory.TLS_CERTIFICATE,
                        )
                if (!isRetryableNetwork) {
                    return result
                }
            }
            return lastResult ?: JellyfinResult.Unconfigured
        }

        private fun buildPlaybackPlan(
            session: JellyfinSession,
            itemId: String,
            response: JellyfinPlaybackInfoResponseDto,
            resumePositionMs: Long,
        ): JellyfinPlaybackPlan {
            val source = response.mediaSources.firstOrNull() ?: error("Jellyfin returned no playable media sources for item $itemId.")
            val sourceId = source.id.ifBlank { itemId }
            val encodedSourceId = URLEncoder.encode(sourceId, StandardCharsets.UTF_8.name())
            val base = session.baseUrl.trimEnd('/')
            val directPlayUrl = "$base/Videos/$itemId/stream?static=true&mediaSourceId=$encodedSourceId"
            val transcodeRaw = source.transcodingUrl?.takeIf { it.isNotBlank() }
            val useDirectPlay = source.supportsDirectPlay || (source.supportsDirectStream && transcodeRaw == null)
            val isHls = !useDirectPlay && transcodeRaw != null
            val playSessionId = response.playSessionId.orEmpty()
            val encodedSessionId = URLEncoder.encode(playSessionId, StandardCharsets.UTF_8.name())
            val defaultHlsUrl =
                "$base/Videos/$itemId/master.m3u8?MediaSourceId=$encodedSourceId" +
                    "&PlaySessionId=$encodedSessionId&VideoCodec=h264&AudioCodec=aac"
            val resolvedHlsUrl = transcodeRaw?.let { resolveTranscodeUrl(base, it) } ?: defaultHlsUrl
            val streamUrl =
                if (!useDirectPlay && transcodeRaw != null) {
                    resolvedHlsUrl
                } else {
                    directPlayUrl
                }
            return JellyfinPlaybackPlan(
                itemId = itemId,
                mediaSourceId = sourceId,
                playSessionId = playSessionId,
                streamUrl = streamUrl,
                isDirectPlay = !isHls,
                isHls = isHls,
                resumePositionMs = resumePositionMs.coerceAtLeast(0L),
                audioTracks = extractTracks(source.mediaStreams, "Audio", JellyfinTrackType.AUDIO, base, itemId, encodedSourceId),
                subtitleTracks = extractTracks(source.mediaStreams, "Subtitle", JellyfinTrackType.SUBTITLE, base, itemId, encodedSourceId),
                hlsFallbackUrl = if (isHls) null else resolvedHlsUrl,
            )
        }

        private fun resolveTranscodeUrl(
            baseUrl: String,
            transcodingUrl: String,
        ): String =
            if (transcodingUrl.startsWith("http://", ignoreCase = true) || transcodingUrl.startsWith("https://", ignoreCase = true)) {
                transcodingUrl
            } else {
                "$baseUrl${if (transcodingUrl.startsWith("/")) transcodingUrl else "/$transcodingUrl"}"
            }

        private fun extractTracks(
            streams: List<JellyfinMediaStreamDto>,
            apiType: String,
            trackType: JellyfinTrackType,
            baseUrl: String,
            itemId: String,
            encodedSourceId: String,
        ): List<JellyfinTrackOption> =
            streams
                .filter { it.type.equals(apiType, ignoreCase = true) }
                .map { stream ->
                    val fallbackPrefix = trackType.name.lowercase().replaceFirstChar(Char::uppercase)
                    val label =
                        stream.displayTitle?.takeIf { it.isNotBlank() }
                            ?: listOfNotNull(stream.language, stream.codec)
                                .joinToString(" · ")
                                .ifBlank { "$fallbackPrefix #${stream.index}" }
                    val resolvedDeliveryUrl =
                        if (trackType == JellyfinTrackType.SUBTITLE && stream.isExternal) {
                            val ext = subtitleExtForCodec(stream.codec)
                            stream.deliveryUrl?.takeIf { it.isNotBlank() }?.let { resolveTranscodeUrl(baseUrl, it) }
                                ?: "$baseUrl/Videos/$itemId/$encodedSourceId/Subtitles/${stream.index}/Stream.$ext"
                        } else {
                            null
                        }
                    JellyfinTrackOption(
                        index = stream.index,
                        type = trackType,
                        label = label,
                        language = stream.language,
                        codec = stream.codec,
                        isDefault = stream.isDefault,
                        isExternal = stream.isExternal,
                        deliveryUrl = resolvedDeliveryUrl,
                    )
                }

        companion object {
            private const val MAX_CATALOG_PAGES = 20
        }

        private fun JellyfinItemDto.toDomain(baseUrl: String): JellyfinMediaItem {
            val runtimeMs = JellyfinAuthHeaderBuilder.ticksToMs(runTimeTicks)
            val resumeMs = JellyfinAuthHeaderBuilder.ticksToMs(userData?.playbackPositionTicks)
            val played = userData?.played == true
            val progress =
                when {
                    userData?.playedPercentage != null -> (userData.playedPercentage / 100.0).toFloat().coerceIn(0f, 1f)
                    runtimeMs > 0L && resumeMs > 0L -> (resumeMs.toFloat() / runtimeMs.toFloat()).coerceIn(0f, 1f)
                    played -> 1f
                    else -> 0f
                }
            val primaryTargetId = if (imageTags.containsKey("Primary") || seriesId.isNullOrBlank()) id else seriesId
            val backdropTargetId = if (backdropImageTags.isNotEmpty() || seriesId.isNullOrBlank()) id else seriesId
            return JellyfinMediaItem(
                id = id,
                title = name,
                type = JellyfinMediaType.fromApiType(type),
                overview = overview.orEmpty(),
                genres = genres,
                year = productionYear,
                communityRating = communityRating,
                runtimeMs = runtimeMs,
                resumePositionMs = resumeMs,
                isPlayed = played,
                playedPercentage = progress,
                seriesId = seriesId,
                seriesName = seriesName,
                seasonId = seasonId,
                seasonNumber = parentIndexNumber,
                episodeNumber = indexNumber,
                primaryImageUrl = JellyfinAuthHeaderBuilder.primaryImageUrl(baseUrl, primaryTargetId),
                backdropImageUrl = JellyfinAuthHeaderBuilder.backdropImageUrl(baseUrl, backdropTargetId),
                sizeBytes = mediaSources.firstOrNull { (it.size ?: 0L) > 0L }?.size,
                tmdbId =
                    providerIds.entries
                        .firstOrNull { it.key.equals("tmdb", ignoreCase = true) }
                        ?.value
                        ?.trim()
                        ?.toIntOrNull(),
            )
        }
    }

private fun subtitleExtForCodec(codec: String?): String =
    when (codec?.trim()?.lowercase()) {
        "vtt", "webvtt" -> "vtt"
        "ass", "ssa" -> "ass"
        "ttml" -> "ttml"
        else -> "srt"
    }
