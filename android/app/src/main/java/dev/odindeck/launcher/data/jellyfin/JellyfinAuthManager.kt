package dev.odindeck.launcher.data.jellyfin

import android.os.Build
import dev.odindeck.launcher.BuildConfig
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
import retrofit2.HttpException
import retrofit2.Response
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class JellyfinServerProbe(
    val baseUrl: String,
    val info: JellyfinPublicSystemInfoDto,
)

/**
 * Manages Jellyfin server probing, dual LAN/Tailscale endpoint resolution, Quick Connect & password
 * authentication, encrypted SecretStore credential persistence, ServerConfigEntity("jellyfin") storage,
 * and shared OkHttpClient creation (LAN-only self-signed TLS + MediaBrowser auth header).
 */
@Singleton
class JellyfinAuthManager(
    private val defaultClient: OkHttpClient,
    private val lanClient: OkHttpClient,
    private val json: Json,
    private val secretStore: SecretStore,
    private val serverConfigDao: ServerConfigDao,
    private val deviceNameProvider: () -> String,
    private val appVersion: String,
    private val tailscaleManager: TailscaleManager? = null,
    private val themeRepository: ThemePackRepository? = null,
) {
    @Inject
    constructor(
        defaultClient: OkHttpClient,
        @Named("lan") lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
        tailscaleManager: TailscaleManager,
        themeRepository: ThemePackRepository,
    ) : this(
        defaultClient = defaultClient,
        lanClient = lanClient,
        json = json,
        secretStore = secretStore,
        serverConfigDao = serverConfigDao,
        deviceNameProvider = { Build.MODEL.orEmpty().ifBlank { "Android" } },
        appVersion = BuildConfig.VERSION_NAME,
        tailscaleManager = tailscaleManager,
        themeRepository = themeRepository,
    )

    @Volatile
    private var cachedWorkingBaseUrl: String? = null

    @Volatile
    private var cachedWorkingAtMs: Long = 0L

    @Volatile
    private var cachedConfigKey: String? = null

    internal var nowMs: () -> Long = System::currentTimeMillis

    fun observeConfig(): Flow<ServerConfigEntity?> = serverConfigDao.observeByKey(CONFIG_KEY_JELLYFIN)

    fun getStoredToken(): String? = secretStore.get(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN)

    fun getStoredUserId(): String? = secretStore.get(SecretStore.KEY_JELLYFIN_USER_ID)

    fun getOrCreateDeviceId(): String {
        val existing = secretStore.get(SecretStore.KEY_JELLYFIN_DEVICE_ID)
        if (!existing.isNullOrBlank()) return existing
        return UUID.randomUUID().toString().also { secretStore.put(SecretStore.KEY_JELLYFIN_DEVICE_ID, it) }
    }

    fun buildAuthorizationHeader(accessToken: String? = getStoredToken()): String =
        JellyfinAuthHeaderBuilder.build(
            deviceName = deviceNameProvider(),
            deviceId = getOrCreateDeviceId(),
            version = appVersion,
            accessToken = accessToken,
        )

    fun buildOkHttpClient(
        trustSelfSigned: Boolean = false,
        accessToken: String? = getStoredToken(),
        connectTimeoutSeconds: Long? = null,
    ): OkHttpClient {
        val baseBuilder = (if (trustSelfSigned) lanClient else defaultClient).newBuilder()
        if (trustSelfSigned) TlsHelper.applyLanSelfSignedTrust(baseBuilder)
        if (connectTimeoutSeconds != null) {
            baseBuilder.connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        }
        val authHeader = buildAuthorizationHeader(accessToken)
        return baseBuilder
            .addInterceptor { chain ->
                val req =
                    chain
                        .request()
                        .newBuilder()
                        .header("Authorization", authHeader)
                        .build()
                chain.proceed(req)
            }.build()
    }

    fun createApi(
        baseUrl: String,
        trustSelfSigned: Boolean = false,
        accessToken: String? = getStoredToken(),
        connectTimeoutSeconds: Long? = null,
    ): JellyfinApi =
        NetworkModule
            .createRetrofit(baseUrl, buildOkHttpClient(trustSelfSigned, accessToken, connectTimeoutSeconds), json)
            .create(JellyfinApi::class.java)

    suspend fun resolveCandidateBaseUrls(config: ServerConfigEntity?): List<String> {
        if (config == null) return emptyList()
        val extra = parseExtraConfig(config)
        val ordered = resolveCandidateBaseUrls(config.baseUrl, extra.tailscaleUrl, extra.connectionMode)
        return prioritizeCachedEndpoint(config.baseUrl, extra.tailscaleUrl, ordered)
    }

    suspend fun resolveCandidateBaseUrls(
        lanRaw: String,
        tailscaleRaw: String,
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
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
            when (JellyfinExtraConfig.normalizeConnectionMode(connectionMode)) {
                JellyfinExtraConfig.CONNECTION_MODE_LAN -> TailscaleRoutingMode.PREFER_LAN
                JellyfinExtraConfig.CONNECTION_MODE_TAILSCALE -> TailscaleRoutingMode.FORCE_TAILSCALE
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
                    tsPrimary != null && endpoint == tsPrimary -> tsCandidates
                    lanPrimary != null && endpoint == lanPrimary -> lanCandidates
                    else -> listOf(endpoint)
                }
            }.distinct()
    }

    internal fun prioritizeCachedEndpoint(
        lanUrl: String,
        tailscaleUrl: String,
        candidates: List<String>,
    ): List<String> {
        val cached = cachedWorkingBaseUrl ?: return candidates
        val key = endpointCacheKey(lanUrl, tailscaleUrl)
        val isFresh = nowMs() - cachedWorkingAtMs in 0L..ENDPOINT_CACHE_TTL_MS
        if (cachedConfigKey != key || !isFresh || cached !in candidates) {
            return candidates
        }
        return listOf(cached) + candidates.filter { it != cached }
    }

    internal fun recordWorkingBaseUrl(
        lanUrl: String,
        tailscaleUrl: String,
        baseUrl: String,
    ) {
        cachedConfigKey = endpointCacheKey(lanUrl, tailscaleUrl)
        cachedWorkingBaseUrl = baseUrl.trim().trimEnd('/')
        cachedWorkingAtMs = nowMs()
    }

    internal suspend fun recordWorkingBaseUrl(baseUrl: String) {
        val config = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN) ?: return
        recordWorkingBaseUrl(config.baseUrl, parseExtraConfig(config).tailscaleUrl.trim().trimEnd('/'), baseUrl)
    }

    internal fun clearCachedBaseUrl() {
        cachedConfigKey = null
        cachedWorkingBaseUrl = null
        cachedWorkingAtMs = 0L
    }

    internal fun clearCachedBaseUrlIfMatches(baseUrl: String) {
        if (cachedWorkingBaseUrl == baseUrl.trim().trimEnd('/')) {
            clearCachedBaseUrl()
        }
    }

    suspend fun probeServer(
        rawUrl: String,
        trustSelfSigned: Boolean = false,
        tailscaleUrl: String = "",
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    ): Result<JellyfinServerProbe> {
        val candidates = resolveCandidateBaseUrls(rawUrl, tailscaleUrl, connectionMode)
        if (candidates.isEmpty()) return Result.failure(IllegalArgumentException("Server URL cannot be empty."))
        var lastError: Throwable = IllegalStateException("Unable to reach Jellyfin server.")
        for (candidate in candidates) {
            val timeoutSec = candidateConnectTimeoutSeconds(candidate, candidates)
            val attempt =
                runCatchingCancellable {
                    val response =
                        createApi(
                            baseUrl = candidate,
                            trustSelfSigned = trustSelfSigned,
                            accessToken = null,
                            connectTimeoutSeconds = timeoutSec,
                        ).getPublicSystemInfo()
                    val body = response.body()
                    if (response.isSuccessful && body != null) {
                        recordWorkingBaseUrl(rawUrl, tailscaleUrl, candidate)
                        JellyfinServerProbe(baseUrl = candidate, info = body)
                    } else {
                        error(ErrorUnwrapper.mapHttpCode(response.code()).message)
                    }
                }
            if (attempt.isSuccess) return attempt
            attempt.exceptionOrNull()?.let { lastError = it }
        }
        return Result.failure(lastError)
    }

    suspend fun initiateQuickConnect(
        baseUrl: String,
        trustSelfSigned: Boolean = false,
    ): Result<JellyfinQuickConnectStateDto> =
        runCatchingCancellable {
            val response = createApi(baseUrl, trustSelfSigned, accessToken = null).initiateQuickConnect()
            val body = response.body()
            if (response.isSuccessful && body != null && body.secret.isNotBlank()) {
                body
            } else {
                error(ErrorUnwrapper.mapHttpCode(response.code()).message)
            }
        }

    suspend fun pollQuickConnect(
        baseUrl: String,
        secret: String,
        trustSelfSigned: Boolean = false,
    ): Result<JellyfinQuickConnectStateDto> =
        runCatchingCancellable {
            val response = createApi(baseUrl, trustSelfSigned, accessToken = null).checkQuickConnect(secret)
            val body = response.body()
            if (response.isSuccessful && body != null) body else error(ErrorUnwrapper.mapHttpCode(response.code()).message)
        }

    suspend fun authenticateWithQuickConnect(
        baseUrl: String,
        secret: String,
        trustSelfSigned: Boolean = false,
        serverName: String = "",
        lanUrl: String? = null,
        tailscaleUrl: String = "",
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    ): Result<JellyfinSession> =
        runCatchingCancellable {
            val response =
                createApi(baseUrl, trustSelfSigned, accessToken = null)
                    .authenticateWithQuickConnect(JellyfinQuickConnectAuthRequest(secret = secret))
            persistAuthResponse(
                resolvedBaseUrl = baseUrl,
                response = response,
                trustSelfSigned = trustSelfSigned,
                fallbackUsername = "",
                serverName = serverName,
                lanUrl = lanUrl,
                tailscaleUrl = tailscaleUrl,
                connectionMode = connectionMode,
            )
        }

    suspend fun authenticateByName(
        baseUrl: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean = false,
        serverName: String = "",
        lanUrl: String? = null,
        tailscaleUrl: String = "",
        connectionMode: String = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
    ): Result<JellyfinSession> =
        runCatchingCancellable {
            val trimmedUser = username.trim()
            val response =
                createApi(baseUrl, trustSelfSigned, accessToken = null)
                    .authenticateByName(JellyfinAuthByNameRequest(username = trimmedUser, pw = password))
            persistAuthResponse(
                resolvedBaseUrl = baseUrl,
                response = response,
                trustSelfSigned = trustSelfSigned,
                fallbackUsername = trimmedUser,
                serverName = serverName,
                lanUrl = lanUrl,
                tailscaleUrl = tailscaleUrl,
                connectionMode = connectionMode,
            )
        }

    suspend fun getSessionCandidates(): List<JellyfinSession> {
        val config = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN) ?: return emptyList()
        val token = getStoredToken()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val extra = parseExtraConfig(config)
        val userId = getStoredUserId()?.takeIf { it.isNotBlank() } ?: extra.userId.takeIf { it.isNotBlank() } ?: return emptyList()
        val candidates = resolveCandidateBaseUrls(config)
        if (candidates.isEmpty()) return emptyList()
        val deviceId = config.deviceId.takeIf { it.isNotBlank() } ?: getOrCreateDeviceId()
        val tsUrl = extra.tailscaleUrl.trim().trimEnd('/')
        val mode = JellyfinExtraConfig.normalizeConnectionMode(extra.connectionMode)
        return candidates.map { candidate ->
            JellyfinSession(
                baseUrl = candidate,
                userId = userId,
                accessToken = token,
                deviceId = deviceId,
                username = config.username,
                serverName = extra.serverName,
                trustSelfSignedCerts = config.trustSelfSignedCerts,
                tailscaleUrl = tsUrl,
                connectionMode = mode,
            )
        }
    }

    suspend fun getCurrentSession(): JellyfinSession? = getSessionCandidates().firstOrNull()

    suspend fun disconnect() {
        clearCachedBaseUrl()
        secretStore.remove(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN)
        secretStore.remove(SecretStore.KEY_JELLYFIN_USER_ID)
        val existing = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN) ?: return
        serverConfigDao.upsert(existing.copy(isEnabled = false, username = "", updatedAt = System.currentTimeMillis()))
    }

    fun parseExtraConfig(config: ServerConfigEntity?): JellyfinExtraConfig {
        val raw = config?.extraJson ?: return JellyfinExtraConfig()
        return runCatching { json.decodeFromString(JellyfinExtraConfig.serializer(), raw) }
            .getOrDefault(JellyfinExtraConfig())
    }

    private suspend fun persistAuthResponse(
        resolvedBaseUrl: String,
        response: Response<JellyfinAuthResponseDto>,
        trustSelfSigned: Boolean,
        fallbackUsername: String,
        serverName: String,
        lanUrl: String?,
        tailscaleUrl: String,
        connectionMode: String,
    ): JellyfinSession {
        val body = response.body()
        if (!response.isSuccessful || body == null || body.accessToken.isBlank()) {
            throw HttpException(response)
        }
        val userId =
            body.user
                ?.id
                .orEmpty()
                .trim()
        if (userId.isBlank()) error("Jellyfin authentication response did not include a user ID.")
        val username = body.user?.name?.takeIf { it.isNotBlank() } ?: fallbackUsername
        val deviceId = getOrCreateDeviceId()
        val normalizedResolved = resolvedBaseUrl.trim().trimEnd('/')
        val normalizedLan = (lanUrl ?: normalizedResolved).trim().trimEnd('/')
        val normalizedTs = tailscaleUrl.trim().trimEnd('/')
        val normalizedMode = JellyfinExtraConfig.normalizeConnectionMode(connectionMode)
        val existing = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN)
        val existingExtra = parseExtraConfig(existing)
        val resolvedServerName = serverName.ifBlank { existingExtra.serverName }
        val extra =
            existingExtra.copy(
                userId = userId,
                serverName = resolvedServerName,
                serverId = body.serverId.orEmpty().ifBlank { existingExtra.serverId },
                tailscaleUrl = normalizedTs,
                connectionMode = normalizedMode,
            )
        val token = body.accessToken.trim()
        secretStore.put(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN, token)
        secretStore.put(SecretStore.KEY_JELLYFIN_USER_ID, userId)
        secretStore.put(SecretStore.KEY_JELLYFIN_DEVICE_ID, deviceId)
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_JELLYFIN)).copy(
                baseUrl = normalizedLan,
                username = username,
                trustSelfSignedCerts = trustSelfSigned,
                deviceId = deviceId,
                extraJson = json.encodeToString(JellyfinExtraConfig.serializer(), extra),
                isEnabled = normalizedLan.isNotBlank() || normalizedTs.isNotBlank(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        recordWorkingBaseUrl(normalizedLan, normalizedTs, normalizedResolved)
        return JellyfinSession(
            baseUrl = normalizedResolved,
            userId = userId,
            accessToken = token,
            deviceId = deviceId,
            username = username,
            serverName = resolvedServerName,
            trustSelfSignedCerts = trustSelfSigned,
            tailscaleUrl = normalizedTs,
            connectionMode = normalizedMode,
        )
    }

    companion object {
        const val CONFIG_KEY_JELLYFIN = "jellyfin"
        internal const val FAST_FAIL_LAN_CONNECT_TIMEOUT_SECONDS = 2L
        internal const val ENDPOINT_CACHE_TTL_MS = 5 * 60 * 1_000L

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
            lanUrl: String,
            tailscaleUrl: String,
        ): String = "${lanUrl.trim().trimEnd('/')}|${tailscaleUrl.trim().trimEnd('/')}"
    }
}
