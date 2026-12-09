package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.EndpointResolver
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.NetworkModule
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.PlatformEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.db.pruneMissingBySource
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.time.Instant
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Serializable
data class PlayniteHealthDto(
    val status: String = "ok",
    val playniteVersion: String = "",
    val gameCount: Int = 0,
    val steamBigPictureAppUuid: String? = null,
)

@Serializable
data class PlayniteGameDto(
    val id: String,
    val name: String,
    val isInstalled: Boolean = false,
    val isInstalling: Boolean = false,
    val lastActivity: String? = null,
    val playCount: Int = 0,
    val playtimeSeconds: Long = 0L,
    val source: String = "PC",
    val platforms: List<String> = emptyList(),
    val steamAppId: String? = null,
    val controllerSupport: String = "UNKNOWN",
    val rawFeatures: List<String> = emptyList(),
    val hasCover: Boolean = false,
    val updatedAt: String? = null,
)

@Serializable
data class PlayniteActionResponse(
    val ok: Boolean = true,
    val message: String = "",
)

@Serializable
data class PlayniteMouseMoveRequest(
    val dx: Int,
    val dy: Int,
)

@Serializable
data class PlayniteMouseClickRequest(
    val button: String,
)

@Serializable
data class PlayniteHotkeyRequest(
    val hotkey: String,
)

interface PlayniteBridgeApi {
    @GET("api/v1/health")
    suspend fun getHealth(
        @Header("Authorization") auth: String,
    ): Response<PlayniteHealthDto>

    @GET("api/v1/games")
    suspend fun getGames(
        @Header("Authorization") auth: String,
    ): Response<List<PlayniteGameDto>>

    @POST("api/v1/games/{gameId}/install")
    suspend fun triggerInstall(
        @Header("Authorization") auth: String,
        @Path("gameId") gameId: String,
    ): Response<PlayniteActionResponse>

    @POST("api/v1/games/{gameId}/launch")
    suspend fun triggerLaunch(
        @Header("Authorization") auth: String,
        @Path("gameId") gameId: String,
    ): Response<PlayniteActionResponse>

    @POST("api/v1/input/mouse/move")
    suspend fun sendMouseMove(
        @Header("Authorization") auth: String,
        @Body body: PlayniteMouseMoveRequest,
    ): Response<PlayniteActionResponse>

    @POST("api/v1/input/mouse/click")
    suspend fun sendMouseClick(
        @Header("Authorization") auth: String,
        @Body body: PlayniteMouseClickRequest,
    ): Response<PlayniteActionResponse>

    @POST("api/v1/input/hotkey")
    suspend fun sendHotkey(
        @Header("Authorization") auth: String,
        @Body body: PlayniteHotkeyRequest,
    ): Response<PlayniteActionResponse>
}

@Singleton
class PlayniteBridgeClient {
    private val lanClient: OkHttpClient
    private val json: Json
    private val secretStore: SecretStore
    private val serverConfigDao: ServerConfigDao
    private val platformDao: PlatformDao
    private val gameDao: GameDao
    private val apolloClient: ApolloAdminClient
    private val tailscaleManager: TailscaleManager?
    private val themeRepository: ThemePackRepository?

    @Inject
    constructor(
        @Named("lan") lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
        platformDao: PlatformDao,
        gameDao: GameDao,
        apolloClient: ApolloAdminClient,
        tailscaleManager: TailscaleManager,
        themeRepository: ThemePackRepository,
    ) {
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.apolloClient = apolloClient
        this.tailscaleManager = tailscaleManager
        this.themeRepository = themeRepository
    }

    constructor(
        lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
        platformDao: PlatformDao,
        gameDao: GameDao,
        apolloClient: ApolloAdminClient,
    ) {
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.platformDao = platformDao
        this.gameDao = gameDao
        this.apolloClient = apolloClient
        this.tailscaleManager = null
        this.themeRepository = null
    }

    @Serializable
    data class PlayniteExtraConfig(
        val tailscaleHost: String = "",
    )

    suspend fun saveConfig(
        hostIp: String,
        port: Int = DEFAULT_BRIDGE_PORT,
        lanToken: String,
        tailscaleHost: String = "",
    ) {
        if (lanToken.isNotBlank()) {
            secretStore.put(SecretStore.KEY_PLAYNITE_TOKEN, lanToken.trim())
        }
        val trimmedHost = hostIp.trim()
        val trimmedTsHost = tailscaleHost.trim()
        val extraJson =
            json.encodeToString(
                PlayniteExtraConfig.serializer(),
                PlayniteExtraConfig(tailscaleHost = trimmedTsHost),
            )
        val existing = serverConfigDao.getByKey(CONFIG_KEY_PLAYNITE)
        val baseUrl =
            if (trimmedHost.isNotBlank()) {
                EndpointResolver.normalizeHostToUrl(trimmedHost, "http", port)
            } else {
                ""
            }
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_PLAYNITE)).copy(
                baseUrl = baseUrl,
                hostIp = trimmedHost,
                port = port,
                extraJson = extraJson,
                isEnabled = trimmedHost.isNotBlank() || trimmedTsHost.isNotBlank(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun getTailscaleHost(config: ServerConfigEntity?): String {
        val raw = config?.extraJson ?: return ""
        return runCatching { json.decodeFromString(PlayniteExtraConfig.serializer(), raw).tailscaleHost }
            .getOrDefault("")
            .trim()
    }

    suspend fun checkHealth(baseUrlOverride: String? = null): Result<PlayniteHealthDto> {
        val (candidates, token) =
            resolveCandidatesAndToken(baseUrlOverride)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).getHealth("Bearer $token")
            if (resp.isSuccessful && resp.body() != null) {
                platformDao.updatePcOnlineState(true)
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }.onFailure {
            platformDao.updatePcOnlineState(false)
        }
    }

    suspend fun syncPcLibrary(baseUrlOverride: String? = null): Result<Int> {
        val (candidates, token) =
            resolveCandidatesAndToken(baseUrlOverride)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).getGames("Bearer $token")
            if (!resp.isSuccessful || resp.body() == null) {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
            persistSyncedGames(baseUrl, resp.body()!!)
        }.onFailure {
            platformDao.updatePcOnlineState(false)
        }
    }

    suspend fun triggerRemoteInstall(playniteGameId: String): Result<PlayniteActionResponse> {
        val (candidates, token) =
            resolveCandidatesAndToken(null)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).triggerInstall("Bearer $token", playniteGameId)
            if (resp.isSuccessful && resp.body() != null) {
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }

    suspend fun isConfigured(): Boolean {
        val config = serverConfigDao.getByKey(CONFIG_KEY_PLAYNITE) ?: return false
        return config.baseUrl.isNotBlank() || config.hostIp.isNotBlank() || getTailscaleHost(config).isNotBlank()
    }

    suspend fun syncApolloFallbackApps(apolloResponse: ApolloAppsResponse): Int {
        val existing = gameDao.getBySourceType(SourceType.PLAYNITE_PC.name).associateBy { it.id }
        val now = System.currentTimeMillis()
        val entities =
            apolloResponse.apps
                .filter { it.name.isNotBlank() || it.uuid.isNotBlank() }
                .map { app ->
                    val fallbackId = app.id?.trim().orEmpty()
                    val stableKey = app.uuid.trim().ifBlank { fallbackId.ifBlank { app.name.hashCode().toString() } }
                    val entityId = "pc_apollo_$stableKey"
                    val prev = existing[entityId]
                    val displayName = app.name.trim().ifBlank { "Apollo App" }
                    GameEntity(
                        id = entityId,
                        remoteId = stableKey,
                        platformId = PC_PLATFORM_ID,
                        platformSlug = PC_PLATFORM_SLUG,
                        sourceType = SourceType.PLAYNITE_PC.name,
                        title = displayName,
                        sortTitle = displayName,
                        isInstalled = true,
                        isInstalling = false,
                        coverUrl = prev?.coverUrl,
                        heroUrl = prev?.heroUrl,
                        customCoverPath = prev?.customCoverPath,
                        customHeroPath = prev?.customHeroPath,
                        lastPlayedAt = prev?.lastPlayedAt,
                        addedAt = prev?.addedAt ?: now,
                        playCount = prev?.playCount ?: 0,
                        playtimeSeconds = prev?.playtimeSeconds ?: 0L,
                        controllerSupport = prev?.controllerSupport ?: ControllerSupport.UNKNOWN.name,
                        apolloAppUuid = app.uuid.trim().takeIf { it.isNotBlank() },
                        apolloAppId = app.id?.trim()?.takeIf { it.isNotBlank() },
                        pcSourceStore = APOLLO_FALLBACK_STORE,
                        isFavorite = prev?.isFavorite ?: false,
                        isHidden = prev?.isHidden ?: false,
                        completionStatus = prev?.completionStatus ?: CompletionStatus.NONE.name,
                        updatedAt = now,
                    )
                }
        platformDao.upsert(
            PlatformEntity(
                id = PC_PLATFORM_ID,
                slug = PC_PLATFORM_SLUG,
                fsSlug = PC_PLATFORM_SLUG,
                name = "Streaming",
                abbreviation = "STR",
                sourceType = SourceType.PLAYNITE_PC.name,
                romCount = entities.size,
                installedCount = entities.size,
                totalSizeBytes = 0L,
                isPcHostOnline = true,
                updatedAt = now,
            ),
        )
        if (entities.isNotEmpty()) {
            gameDao.upsertAll(entities)
            gameDao.pruneMissingBySource(SourceType.PLAYNITE_PC.name, entities.map { it.id })
        } else {
            gameDao.deleteBySourceType(SourceType.PLAYNITE_PC.name)
        }
        return entities.size
    }

    suspend fun triggerRemoteLaunch(playniteGameId: String): Result<PlayniteActionResponse> {
        val (candidates, token) =
            resolveCandidatesAndToken(null)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).triggerLaunch("Bearer $token", playniteGameId)
            if (resp.isSuccessful && resp.body() != null) {
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }

    suspend fun sendMouseMove(
        dx: Int,
        dy: Int,
    ): Result<PlayniteActionResponse> {
        val (candidates, token) =
            resolveCandidatesAndToken(null)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).sendMouseMove("Bearer $token", PlayniteMouseMoveRequest(dx, dy))
            if (resp.isSuccessful && resp.body() != null) {
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }

    suspend fun sendMouseClick(rightClick: Boolean): Result<PlayniteActionResponse> {
        val (candidates, token) =
            resolveCandidatesAndToken(null)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        val button = if (rightClick) "right" else "left"
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).sendMouseClick("Bearer $token", PlayniteMouseClickRequest(button))
            if (resp.isSuccessful && resp.body() != null) {
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }

    suspend fun sendHotkey(hotkeyName: String): Result<PlayniteActionResponse> {
        val (candidates, token) =
            resolveCandidatesAndToken(null)
                ?: return Result.failure(IllegalStateException("Playnite Bridge not configured."))
        return executeAcrossCandidates(candidates) { baseUrl ->
            val resp = createApi(baseUrl).sendHotkey("Bearer $token", PlayniteHotkeyRequest(hotkeyName))
            if (resp.isSuccessful && resp.body() != null) {
                resp.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
        }
    }

    fun mapPlayniteGame(
        dto: PlayniteGameDto,
        baseUrl: String,
        apolloByUuid: Map<String, ApolloAppDto>,
        apolloByName: Map<String, ApolloAppDto>,
        existing: GameEntity?,
        now: Long,
    ): GameEntity {
        val matchedApollo =
            apolloByUuid[dto.id.uppercase()]
                ?: apolloByName[ParsingUtils.normalizeMatchKey(dto.name)]
        val support = resolveControllerSupport(dto)
        val coverUrl = if (dto.hasCover) "${baseUrl.trimEnd('/')}/api/v1/covers/${dto.id}" else null
        val lastPlayedMs =
            dto.lastActivity?.let {
                runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
            } ?: existing?.lastPlayedAt

        return GameEntity(
            id = "pc_${dto.id}",
            remoteId = dto.id,
            platformId = PC_PLATFORM_ID,
            platformSlug = PC_PLATFORM_SLUG,
            sourceType = SourceType.PLAYNITE_PC.name,
            title = dto.name,
            sortTitle = dto.name,
            isInstalled = dto.isInstalled,
            isInstalling = dto.isInstalling,
            coverUrl = coverUrl,
            heroUrl = existing?.heroUrl,
            customCoverPath = existing?.customCoverPath,
            customHeroPath = existing?.customHeroPath,
            lastPlayedAt = lastPlayedMs,
            addedAt = existing?.addedAt ?: now,
            playCount = maxOf(dto.playCount, existing?.playCount ?: 0),
            playtimeSeconds = maxOf(dto.playtimeSeconds, existing?.playtimeSeconds ?: 0L),
            controllerSupport = support.name,
            steamAppId = dto.steamAppId?.takeIf { it.isNotBlank() },
            apolloAppUuid = matchedApollo?.uuid,
            apolloAppId = matchedApollo?.id,
            pcSourceStore = dto.source,
            isFavorite = existing?.isFavorite ?: false,
            isHidden = existing?.isHidden ?: false,
            completionStatus = existing?.completionStatus ?: CompletionStatus.NONE.name,
            updatedAt = now,
        )
    }

    private suspend fun persistSyncedGames(
        baseUrl: String,
        remoteGames: List<PlayniteGameDto>,
    ): Int {
        val apolloApps =
            apolloClient
                .fetchApps()
                .getOrNull()
                ?.apps
                .orEmpty()
        val apolloByUuid = apolloApps.associateBy { it.uuid.uppercase() }
        val apolloByName = apolloApps.associateBy { ParsingUtils.normalizeMatchKey(it.name) }
        val existing = gameDao.getBySourceType(SourceType.PLAYNITE_PC.name).associateBy { it.id }
        val now = System.currentTimeMillis()
        val entities =
            remoteGames.map { dto ->
                mapPlayniteGame(dto, baseUrl, apolloByUuid, apolloByName, existing["pc_${dto.id}"], now)
            }
        platformDao.upsert(
            PlatformEntity(
                id = PC_PLATFORM_ID,
                slug = PC_PLATFORM_SLUG,
                fsSlug = PC_PLATFORM_SLUG,
                name = "Streaming",
                abbreviation = "STR",
                sourceType = SourceType.PLAYNITE_PC.name,
                romCount = entities.size,
                installedCount = entities.count { it.isInstalled },
                totalSizeBytes = 0L,
                isPcHostOnline = true,
                updatedAt = now,
            ),
        )
        if (entities.isNotEmpty()) {
            gameDao.upsertAll(entities)
            gameDao.pruneMissingBySource(SourceType.PLAYNITE_PC.name, entities.map { it.id })
        } else {
            gameDao.deleteBySourceType(SourceType.PLAYNITE_PC.name)
        }
        return entities.size
    }

    private fun resolveControllerSupport(dto: PlayniteGameDto): ControllerSupport {
        val parsedDirect = runCatching { ControllerSupport.valueOf(dto.controllerSupport.uppercase()) }.getOrNull()
        if (parsedDirect != null && parsedDirect != ControllerSupport.UNKNOWN) {
            return parsedDirect
        }
        return ParsingUtils.normalizeControllerSupport(dto.rawFeatures)
    }

    private suspend fun resolveCandidatesAndToken(baseUrlOverride: String?): Pair<List<String>, String>? {
        val token = secretStore.get(SecretStore.KEY_PLAYNITE_TOKEN).orEmpty()
        if (token.isBlank()) return null
        if (!baseUrlOverride.isNullOrBlank()) {
            return listOf(baseUrlOverride.trim().trimEnd('/')) to token
        }
        val config = serverConfigDao.getByKey(CONFIG_KEY_PLAYNITE) ?: return null
        val port = config.port.takeIf { it > 0 } ?: DEFAULT_BRIDGE_PORT
        val lan =
            config.baseUrl
                .trim()
                .trimEnd('/')
                .takeIf { it.isNotBlank() }
        val tsHost = getTailscaleHost(config)
        val ts =
            tsHost
                .takeIf { it.isNotBlank() }
                ?.let { EndpointResolver.normalizeHostToUrl(it, "http", port) }
        val tsStatus = tailscaleManager?.currentStatus()
        val onWifi = tailscaleManager?.isOnWifiOrEthernet() ?: true
        val mode = themeRepository?.currentTailscaleRoutingMode() ?: TailscaleRoutingMode.AUTO
        val candidates =
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = lan,
                tailscaleEndpoint = ts,
                isTailscaleConnected = tsStatus?.isConnected == true,
                mode = mode,
                isOnWifi = onWifi,
            )
        if (candidates.isEmpty()) return null
        return candidates to token
    }

    private suspend fun <T> executeAcrossCandidates(
        candidates: List<String>,
        block: suspend (String) -> T,
    ): Result<T> =
        runCatchingCancellable {
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt = runCatchingCancellable { block(candidate) }
                if (attempt.isSuccess) return@runCatchingCancellable attempt.getOrThrow()
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Could not reach Playnite Bridge.")
        }

    private fun createApi(baseUrl: String): PlayniteBridgeApi =
        NetworkModule.createRetrofit(baseUrl, lanClient, json).create(PlayniteBridgeApi::class.java)

    companion object {
        const val CONFIG_KEY_PLAYNITE = "playnite"
        const val DEFAULT_BRIDGE_PORT = 47995
        const val PC_PLATFORM_ID = "pc_artemis"
        const val PC_PLATFORM_SLUG = "pc_artemis"
        const val APOLLO_FALLBACK_STORE = "Apollo"
    }
}
