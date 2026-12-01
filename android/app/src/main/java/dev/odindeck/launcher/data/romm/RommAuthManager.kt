package dev.odindeck.launcher.data.romm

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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Manages RomM authentication (QR device flow, 8-digit pairing exchange, manual rmm_ token),
 * smart http/https URL probing, dual LAN/Tailscale endpoint fallback, and the strict 403 non-wipe guard.
 */
@Singleton
class RommAuthManager {
    private val defaultClient: OkHttpClient
    private val lanClient: OkHttpClient
    private val json: Json
    private val secretStore: SecretStore
    private val serverConfigDao: ServerConfigDao
    private val tailscaleManager: TailscaleManager?
    private val themeRepository: ThemePackRepository?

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

    @Serializable
    data class RommExtraConfig(
        val tailscaleUrl: String = "",
    )

    sealed interface AuthCheckResult {
        data class Authenticated(
            val baseUrl: String,
            val user: RommUserDto,
        ) : AuthCheckResult

        data object RequiresReAuth : AuthCheckResult

        data class ScopeForbiddenCredentialsKept(
            val message: String,
        ) : AuthCheckResult

        data class NetworkError(
            val error: ErrorUnwrapper.FriendlyError,
        ) : AuthCheckResult
    }

    fun getStoredToken(): String? = secretStore.get(SecretStore.KEY_ROMM_TOKEN)

    fun buildBearerHeader(token: String): String = if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer $token"

    fun getTailscaleUrl(config: ServerConfigEntity?): String {
        val raw = config?.extraJson ?: return ""
        return runCatching { json.decodeFromString(RommExtraConfig.serializer(), raw).tailscaleUrl }
            .getOrDefault("")
            .trim()
            .trimEnd('/')
    }

    suspend fun resolveCandidateBaseUrls(config: ServerConfigEntity?): List<String> {
        if (config == null) return emptyList()
        val lan =
            config.baseUrl
                .trim()
                .trimEnd('/')
                .takeIf { it.isNotBlank() }
        val tsRaw = getTailscaleUrl(config)
        val ts =
            if (tsRaw.isBlank()) {
                null
            } else {
                TlsHelper.buildProbeUrls(tsRaw).firstOrNull()
            }
        val tsStatus = tailscaleManager?.currentStatus()
        val onWifi = tailscaleManager?.isOnWifiOrEthernet() ?: true
        val mode = themeRepository?.currentTailscaleRoutingMode() ?: TailscaleRoutingMode.AUTO
        return EndpointResolver.resolveOrderedEndpoints(
            lanEndpoint = lan,
            tailscaleEndpoint = ts,
            isTailscaleConnected = tsStatus?.isConnected == true,
            mode = mode,
            isOnWifi = onWifi,
        )
    }

    fun createService(
        baseUrl: String,
        trustSelfSigned: Boolean,
    ): RommApiService {
        val client = if (trustSelfSigned) lanClient else defaultClient
        return NetworkModule
            .createRetrofit(baseUrl, client, json)
            .create(RommApiService::class.java)
    }

    suspend fun probeReachableBaseUrl(
        rawUrl: String,
        trustSelfSigned: Boolean,
    ): String? {
        val candidates = TlsHelper.buildProbeUrls(rawUrl)
        for (candidate in candidates) {
            val reachable =
                runCatching {
                    val service = createService(candidate, trustSelfSigned)
                    val response = service.getMe("")
                    // Any HTTP response (including 401/403) proves the server is reachable on this scheme.
                    response.code() in 200..499
                }.getOrDefault(false)
            if (reachable) return candidate
        }
        return candidates.firstOrNull()
    }

    suspend fun startQrDeviceAuth(
        baseUrl: String,
        trustSelfSigned: Boolean,
    ): Result<DeviceAuthStartResponse> =
        runCatching {
            val response = createService(baseUrl, trustSelfSigned).startDeviceAuth()
            if (response.isSuccessful && response.body() != null) {
                response.body()!!
            } else {
                error(ErrorUnwrapper.mapHttpCode(response.code()).message)
            }
        }

    suspend fun pollQrDeviceAuth(
        baseUrl: String,
        deviceCode: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
    ): Result<String?> =
        runCatching {
            val response =
                createService(baseUrl, trustSelfSigned)
                    .pollDeviceAuth(DeviceAuthPollRequest(deviceCode))
            val token = response.body()?.resolvedToken
            if (response.isSuccessful && !token.isNullOrBlank()) {
                saveCredentials(baseUrl, token, trustSelfSigned, tailscaleUrl = tailscaleUrl)
                token
            } else {
                null
            }
        }

    suspend fun exchangePairingCode(
        baseUrl: String,
        eightDigitCode: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String = "",
    ): Result<String> =
        runCatching {
            val cleaned = eightDigitCode.replace("-", "").trim()
            val response =
                createService(baseUrl, trustSelfSigned)
                    .exchangePairingCode(TokenExchangeRequest(cleaned))
            val token = response.body()?.resolvedToken
            if (response.isSuccessful && !token.isNullOrBlank()) {
                saveCredentials(baseUrl, token, trustSelfSigned, tailscaleUrl = tailscaleUrl)
                token
            } else {
                error(ErrorUnwrapper.mapHttpCode(response.code()).message)
            }
        }

    suspend fun saveCredentials(
        baseUrl: String,
        rawToken: String,
        trustSelfSigned: Boolean,
        username: String? = null,
        tailscaleUrl: String? = null,
    ) {
        if (rawToken.isNotBlank()) {
            secretStore.put(SecretStore.KEY_ROMM_TOKEN, rawToken.trim())
        }
        val existing = serverConfigDao.getByKey(CONFIG_KEY_ROMM)
        val resolvedTailscaleUrl =
            if (tailscaleUrl != null) {
                tailscaleUrl.trim().trimEnd('/')
            } else {
                getTailscaleUrl(existing)
            }
        val extraJson =
            json.encodeToString(
                RommExtraConfig.serializer(),
                RommExtraConfig(tailscaleUrl = resolvedTailscaleUrl),
            )
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_ROMM)).copy(
                baseUrl = baseUrl.trim().trimEnd('/'),
                username = username?.takeIf { it.isNotBlank() } ?: existing?.username.orEmpty(),
                trustSelfSignedCerts = trustSelfSigned,
                extraJson = extraJson,
                isEnabled = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun verifyCurrentConnection(): AuthCheckResult {
        val config = serverConfigDao.getByKey(CONFIG_KEY_ROMM)
        val token = getStoredToken()?.takeIf { it.isNotBlank() }
        val candidates = if (config != null && token != null) resolveCandidateBaseUrls(config) else emptyList()
        if (config == null || token == null || candidates.isEmpty()) {
            return AuthCheckResult.RequiresReAuth
        }
        return verifyAcrossCandidates(candidates, config, token)
    }

    private suspend fun verifyAcrossCandidates(
        candidates: List<String>,
        config: ServerConfigEntity,
        token: String,
    ): AuthCheckResult {
        var lastResult: AuthCheckResult = AuthCheckResult.RequiresReAuth
        for (candidate in candidates) {
            val result =
                verifyMeEndpoint(
                    baseUrl = candidate,
                    token = token,
                    trustSelfSigned = config.trustSelfSignedCerts,
                    originatedFromForbidden = false,
                )
            if (result is AuthCheckResult.Authenticated) {
                serverConfigDao.upsert(
                    config.copy(
                        username = result.user.username,
                        isEnabled = true,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                return result
            }
            lastResult = result
            if (result !is AuthCheckResult.NetworkError) return result
        }
        return lastResult
    }

    suspend fun disconnect() {
        secretStore.remove(SecretStore.KEY_ROMM_TOKEN)
        val existing = serverConfigDao.getByKey(CONFIG_KEY_ROMM)
        if (existing != null) {
            serverConfigDao.upsert(
                existing.copy(
                    isEnabled = false,
                    username = "",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    /**
     * Handles an HTTP error code from any RomM API call while enforcing the strict 403 non-wipe guard:
     * NEVER auto-wipe credentials on 403. Only prompt re-auth after confirming 401 on /api/users/me.
     */
    suspend fun verifyAuthAfterHttpError(
        baseUrl: String,
        failedHttpCode: Int,
        trustSelfSigned: Boolean,
    ): AuthCheckResult {
        val token = getStoredToken() ?: return AuthCheckResult.RequiresReAuth
        if (failedHttpCode == 403) {
            return verifyMeEndpoint(baseUrl, token, trustSelfSigned, originatedFromForbidden = true)
        }
        if (failedHttpCode == 401) {
            return verifyMeEndpoint(baseUrl, token, trustSelfSigned, originatedFromForbidden = false)
        }
        return AuthCheckResult.NetworkError(ErrorUnwrapper.mapHttpCode(failedHttpCode))
    }

    private suspend fun verifyMeEndpoint(
        baseUrl: String,
        token: String,
        trustSelfSigned: Boolean,
        originatedFromForbidden: Boolean,
    ): AuthCheckResult =
        runCatching {
            val response = createService(baseUrl, trustSelfSigned).getMe(buildBearerHeader(token))
            when {
                response.isSuccessful && response.body() != null -> {
                    if (originatedFromForbidden) {
                        AuthCheckResult.ScopeForbiddenCredentialsKept(
                            "Token is valid, but missing a scope for that endpoint (403). Credentials kept.",
                        )
                    } else {
                        AuthCheckResult.Authenticated(baseUrl, response.body()!!)
                    }
                }
                response.code() == 401 -> {
                    secretStore.remove(SecretStore.KEY_ROMM_TOKEN)
                    AuthCheckResult.RequiresReAuth
                }
                response.code() == 403 ->
                    AuthCheckResult.ScopeForbiddenCredentialsKept(
                        "RomM returned 403 Forbidden. Credentials were NOT wiped.",
                    )
                else -> AuthCheckResult.NetworkError(ErrorUnwrapper.mapHttpCode(response.code()))
            }
        }.getOrElse { err ->
            AuthCheckResult.NetworkError(ErrorUnwrapper.unwrap(err))
        }

    companion object {
        const val CONFIG_KEY_ROMM = "romm"
    }
}
