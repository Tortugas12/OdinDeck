package dev.odindeck.launcher.data.seerr

import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.EndpointResolver
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.NetworkModule
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Manages Seerr (Jellyseerr / Overseerr API v1) X-Api-Key authentication, dual LAN/Tailscale
 * endpoint resolution with Auto/LAN/Tailscale mode, working-endpoint caching, and 403 non-wipe guard.
 */
@Singleton
class SeerrAuthManager {
    private val defaultClient: OkHttpClient
    private val lanClient: OkHttpClient
    private val json: Json
    private val secretStore: SecretStore
    private val serverConfigDao: ServerConfigDao
    private val tailscaleManager: TailscaleManager?
    private val themeRepository: ThemePackRepository?

    @Volatile
    private var cachedWorkingBaseUrl: String? = null

    @Volatile
    private var cachedWorkingAtMs: Long = 0L

    @Volatile
    private var cachedConfigKey: String? = null

    internal var nowMs: () -> Long = System::currentTimeMillis

    @Inject
    constructor(
        defaultClient: OkHttpClient,
        @Named("lan") lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
        tailscaleManager: TailscaleManager,
        themeRepository: ThemePackRepository,
    ) {
        this.defaultClient = defaultClient
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.tailscaleManager = tailscaleManager
        this.themeRepository = themeRepository
    }

    constructor(
        defaultClient: OkHttpClient,
        lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
    ) {
        this.defaultClient = defaultClient
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.tailscaleManager = null
        this.themeRepository = null
    }

    sealed interface AuthCheckResult {
        data class Authenticated(
            val baseUrl: String,
            val user: SeerrUserDto,
            val serverVersion: String,
        ) : AuthCheckResult

        data object RequiresReAuth : AuthCheckResult

        data class ScopeForbiddenCredentialsKept(
            val message: String,
        ) : AuthCheckResult

        data class NetworkError(
            val error: ErrorUnwrapper.FriendlyError,
        ) : AuthCheckResult
    }

    fun observeConfig(): Flow<ServerConfigEntity?> = serverConfigDao.observeByKey(CONFIG_KEY_SEERR)

    suspend fun getConfig(): ServerConfigEntity? = serverConfigDao.getByKey(CONFIG_KEY_SEERR)

    fun getStoredApiKey(): String? = secretStore.get(SecretStore.KEY_SEERR_API_KEY)

    fun parseExtraConfig(config: ServerConfigEntity?): SeerrExtraConfig {
        val raw = config?.extraJson ?: return SeerrExtraConfig()
        val parsed =
            runCatching { json.decodeFromString(SeerrExtraConfig.serializer(), raw) }
                .getOrDefault(SeerrExtraConfig())
        return parsed.copy(
            tailscaleUrl = parsed.tailscaleUrl.trim().trimEnd('/'),
            connectionMode = SeerrExtraConfig.normalizeConnectionMode(parsed.connectionMode),
        )
    }

    suspend fun resolveCandidateBaseUrls(config: ServerConfigEntity?): List<String> {
        if (config == null) return emptyList()
        val extra = parseExtraConfig(config)
        val ordered = resolveCandidateBaseUrls(config.baseUrl, extra.tailscaleUrl, extra.connectionMode)
        return prioritizeCachedEndpoint(config, extra, ordered)
    }

    suspend fun resolveCandidateBaseUrls(
        lanRaw: String,
        tailscaleRaw: String,
        connectionMode: String = SeerrExtraConfig.CONNECTION_MODE_AUTO,
    ): List<String> {
        val lanClean = lanRaw.trim().trimEnd('/')
        val lanCandidates = if (lanClean.isBlank()) emptyList() else TlsHelper.buildProbeUrls(lanClean)
        val lanPrimary = lanCandidates.firstOrNull()
        val tsClean = tailscaleRaw.trim().trimEnd('/')
        val tsCandidates = if (tsClean.isBlank()) emptyList() else TlsHelper.buildProbeUrls(tsClean)
        val tsPrimary = tsCandidates.firstOrNull()
        val tsStatus = tailscaleManager?.currentStatus()
        val onWifi = tailscaleManager?.isOnWifiOrEthernet() ?: true
        val mode =
            when (SeerrExtraConfig.normalizeConnectionMode(connectionMode)) {
                SeerrExtraConfig.CONNECTION_MODE_LAN -> TailscaleRoutingMode.PREFER_LAN
                SeerrExtraConfig.CONNECTION_MODE_TAILSCALE -> TailscaleRoutingMode.FORCE_TAILSCALE
                else -> themeRepository?.currentTailscaleRoutingMode() ?: TailscaleRoutingMode.AUTO
            }
        return EndpointResolver
            .resolveOrderedEndpoints(
                lanEndpoint = lanPrimary,
                tailscaleEndpoint = tsPrimary,
                isTailscaleConnected = tsStatus?.isConnected == true,
                mode = mode,
                isOnWifi = onWifi,
            ).flatMap { endpoint ->
                when {
                    lanPrimary != null && endpoint == lanPrimary -> lanCandidates
                    tsPrimary != null && endpoint == tsPrimary -> tsCandidates
                    else -> listOf(endpoint)
                }
            }.distinct()
    }

    internal fun prioritizeCachedEndpoint(
        config: ServerConfigEntity,
        extra: SeerrExtraConfig,
        candidates: List<String>,
    ): List<String> {
        val cached = cachedWorkingBaseUrl ?: return candidates
        val key = endpointCacheKey(config, extra)
        val isFresh = nowMs() - cachedWorkingAtMs in 0L..ENDPOINT_CACHE_TTL_MS
        if (cachedConfigKey != key || !isFresh || cached !in candidates) {
            return candidates
        }
        return listOf(cached) + candidates.filter { it != cached }
    }

    internal fun recordWorkingBaseUrl(
        config: ServerConfigEntity,
        baseUrl: String,
    ) {
        cachedConfigKey = endpointCacheKey(config, parseExtraConfig(config))
        cachedWorkingBaseUrl = baseUrl
        cachedWorkingAtMs = nowMs()
    }

    internal fun clearCachedBaseUrl() {
        cachedConfigKey = null
        cachedWorkingBaseUrl = null
        cachedWorkingAtMs = 0L
    }

    internal fun clearCachedBaseUrlIfMatches(baseUrl: String) {
        if (cachedWorkingBaseUrl == baseUrl) {
            clearCachedBaseUrl()
        }
    }

    internal fun candidateConnectTimeoutSeconds(
        candidate: String,
        candidates: List<String>,
    ): Long? {
        val hasTailscaleFallback = candidates.size > 1 && candidates.any { EndpointResolver.isTailscaleAddress(it) }
        return if (hasTailscaleFallback && !EndpointResolver.isTailscaleAddress(candidate)) {
            FAST_FAIL_LAN_CONNECT_TIMEOUT_SECONDS
        } else {
            null
        }
    }

    private fun endpointCacheKey(
        config: ServerConfigEntity,
        extra: SeerrExtraConfig,
    ): String = "${config.baseUrl.trim().trimEnd('/')}|${extra.tailscaleUrl}|${extra.connectionMode}"

    fun createService(
        baseUrl: String,
        trustSelfSigned: Boolean,
        apiKey: String? = getStoredApiKey(),
        connectTimeoutSeconds: Long? = null,
    ): SeerrApiService {
        val builder = (if (trustSelfSigned) lanClient else defaultClient).newBuilder()
        if (connectTimeoutSeconds != null) {
            builder.connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        }
        val cleanKey = apiKey?.trim().orEmpty()
        if (cleanKey.isNotBlank()) {
            builder.addInterceptor { chain ->
                val req =
                    chain
                        .request()
                        .newBuilder()
                        .header("X-Api-Key", cleanKey)
                        .build()
                chain.proceed(req)
            }
        }
        return NetworkModule
            .createRetrofit(baseUrl, builder.build(), json)
            .create(SeerrApiService::class.java)
    }

    suspend fun probeReachableBaseUrl(
        rawUrl: String,
        trustSelfSigned: Boolean,
    ): String? {
        val candidates = TlsHelper.buildProbeUrls(rawUrl)
        for (candidate in candidates) {
            val reachable =
                runCatchingCancellable {
                    val response = createService(candidate, trustSelfSigned, apiKey = null).getStatus()
                    response.code() in 200..499
                }.getOrDefault(false)
            if (reachable) return candidate
        }
        return candidates.firstOrNull()
    }

    suspend fun saveCredentials(
        baseUrl: String,
        rawApiKey: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String? = null,
        connectionMode: String? = null,
        username: String? = null,
        serverVersion: String? = null,
    ) {
        if (rawApiKey.isNotBlank()) {
            secretStore.put(SecretStore.KEY_SEERR_API_KEY, rawApiKey.trim())
        }
        val existing = serverConfigDao.getByKey(CONFIG_KEY_SEERR)
        val existingExtra = parseExtraConfig(existing)
        val resolvedTailscale =
            tailscaleUrl?.trim()?.trimEnd('/') ?: existingExtra.tailscaleUrl
        val resolvedMode =
            SeerrExtraConfig.normalizeConnectionMode(connectionMode ?: existingExtra.connectionMode)
        val resolvedVersion =
            serverVersion?.takeIf { it.isNotBlank() } ?: existingExtra.serverVersion
        val extraJson =
            json.encodeToString(
                SeerrExtraConfig.serializer(),
                SeerrExtraConfig(
                    tailscaleUrl = resolvedTailscale,
                    connectionMode = resolvedMode,
                    serverVersion = resolvedVersion,
                ),
            )
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_SEERR)).copy(
                baseUrl = normalizedUrl,
                username = username?.takeIf { it.isNotBlank() } ?: existing?.username.orEmpty(),
                trustSelfSignedCerts = trustSelfSigned,
                extraJson = extraJson,
                isEnabled = normalizedUrl.isNotBlank() || resolvedTailscale.isNotBlank(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        clearCachedBaseUrl()
    }

    suspend fun verifyCurrentConnection(): AuthCheckResult {
        val config = serverConfigDao.getByKey(CONFIG_KEY_SEERR)
        val apiKey = getStoredApiKey()?.takeIf { it.isNotBlank() }
        val candidates = if (config != null && apiKey != null) resolveCandidateBaseUrls(config) else emptyList()
        if (config == null || apiKey == null || candidates.isEmpty()) {
            return AuthCheckResult.RequiresReAuth
        }
        return verifyAcrossCandidates(candidates, config, apiKey)
    }

    internal suspend fun verifyAcrossCandidates(
        candidates: List<String>,
        config: ServerConfigEntity,
        apiKey: String,
    ): AuthCheckResult {
        var lastResult: AuthCheckResult = AuthCheckResult.RequiresReAuth
        candidates.forEach { candidate ->
            val timeoutSec = candidateConnectTimeoutSeconds(candidate, candidates)
            val result = verifyMeEndpoint(candidate, apiKey, config.trustSelfSignedCerts, originatedFromForbidden = false, timeoutSec)
            when (result) {
                is AuthCheckResult.Authenticated -> {
                    persistVerifiedMetadata(config, candidate, result)
                    return result
                }
                AuthCheckResult.RequiresReAuth,
                is AuthCheckResult.ScopeForbiddenCredentialsKept,
                -> lastResult = result
                is AuthCheckResult.NetworkError -> {
                    clearCachedBaseUrlIfMatches(candidate)
                    lastResult = result
                }
            }
        }
        return lastResult
    }

    private suspend fun persistVerifiedMetadata(
        config: ServerConfigEntity,
        workingBaseUrl: String,
        result: AuthCheckResult.Authenticated,
    ) {
        recordWorkingBaseUrl(config, workingBaseUrl)
        val existingExtra = parseExtraConfig(config)
        val updatedExtra =
            if (result.serverVersion.isNotBlank()) {
                existingExtra.copy(serverVersion = result.serverVersion)
            } else {
                existingExtra
            }
        serverConfigDao.upsert(
            config.copy(
                username = result.user.resolvedName.ifBlank { config.username },
                extraJson = json.encodeToString(SeerrExtraConfig.serializer(), updatedExtra),
                isEnabled = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun disconnect() {
        clearCachedBaseUrl()
        secretStore.remove(SecretStore.KEY_SEERR_API_KEY)
        val existing = serverConfigDao.getByKey(CONFIG_KEY_SEERR)
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_SEERR)).copy(
                baseUrl = "",
                username = "",
                extraJson = "{}",
                isEnabled = false,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Enforces strict 403 non-wipe guard: never auto-wipe credentials on 403.
     */
    suspend fun verifyAuthAfterHttpError(
        baseUrl: String,
        failedHttpCode: Int,
        trustSelfSigned: Boolean,
    ): AuthCheckResult {
        val apiKey = getStoredApiKey() ?: return AuthCheckResult.RequiresReAuth
        return when (failedHttpCode) {
            HTTP_FORBIDDEN ->
                verifyMeEndpoint(baseUrl, apiKey, trustSelfSigned, originatedFromForbidden = true)
            HTTP_UNAUTHORIZED ->
                verifyMeEndpoint(baseUrl, apiKey, trustSelfSigned, originatedFromForbidden = false)
            else -> AuthCheckResult.NetworkError(ErrorUnwrapper.mapHttpCode(failedHttpCode))
        }
    }

    private suspend fun verifyMeEndpoint(
        baseUrl: String,
        apiKey: String,
        trustSelfSigned: Boolean,
        originatedFromForbidden: Boolean,
        connectTimeoutSeconds: Long? = null,
    ): AuthCheckResult =
        runCatchingCancellable {
            val service = createService(baseUrl, trustSelfSigned, apiKey, connectTimeoutSeconds)
            val response = service.getMe()
            when {
                response.isSuccessful && response.body() != null -> {
                    if (originatedFromForbidden) {
                        AuthCheckResult.ScopeForbiddenCredentialsKept(
                            "API key is valid, but missing permission for that action (403). Credentials kept.",
                        )
                    } else {
                        val version =
                            runCatchingCancellable {
                                service
                                    .getStatus()
                                    .body()
                                    ?.version
                                    .orEmpty()
                            }.getOrDefault("")
                        AuthCheckResult.Authenticated(baseUrl, response.body()!!, version)
                    }
                }
                response.code() == HTTP_UNAUTHORIZED -> AuthCheckResult.RequiresReAuth
                response.code() == HTTP_FORBIDDEN ->
                    AuthCheckResult.ScopeForbiddenCredentialsKept(
                        "Seerr returned 403 Forbidden. Credentials were kept.",
                    )
                else -> AuthCheckResult.NetworkError(ErrorUnwrapper.mapHttpCode(response.code()))
            }
        }.getOrElse { err ->
            AuthCheckResult.NetworkError(ErrorUnwrapper.unwrap(err))
        }

    companion object {
        const val CONFIG_KEY_SEERR = "seerr"
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        internal const val FAST_FAIL_LAN_CONNECT_TIMEOUT_SECONDS = 2L
        internal const val ENDPOINT_CACHE_TTL_MS = 5 * 60 * 1_000L
    }
}
