package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.network.EndpointResolver
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Serializable
data class ApolloLoginRequest(
    val username: String,
    val password: String,
)

@Serializable
data class ApolloAppDto(
    val uuid: String = "",
    val name: String = "",
    val id: String? = null,
    @SerialName("image-path") val imagePath: String? = null,
)

@Serializable
data class ApolloAppsResponse(
    @SerialName("host_uuid") val hostUuid: String = "",
    @SerialName("host_name") val hostName: String = "",
    @SerialName("current_app") val currentApp: String? = null,
    val apps: List<ApolloAppDto> = emptyList(),
)

/**
 * Apollo Web Admin API client (HTTPS port 47990, self-signed cert supported).
 * Uses cookie session auth via POST /api/login (never HTTP Basic Auth, which Apollo ignores)
 * and supports automatic LAN/Tailscale endpoint fallback.
 */
@Singleton
class ApolloAdminClient {
    private val lanClient: OkHttpClient
    private val json: Json
    private val secretStore: SecretStore
    private val serverConfigDao: ServerConfigDao
    private val tailscaleManager: TailscaleManager?
    private val themeRepository: ThemePackRepository?

    @Inject
    constructor(
        @Named("lan") lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
        tailscaleManager: TailscaleManager,
        themeRepository: ThemePackRepository,
    ) {
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.tailscaleManager = tailscaleManager
        this.themeRepository = themeRepository
    }

    constructor(
        lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
    ) {
        this.lanClient = lanClient
        this.json = json
        this.secretStore = secretStore
        this.serverConfigDao = serverConfigDao
        this.tailscaleManager = null
        this.themeRepository = null
    }

    private class ApolloCookieJar(
        private val secretStore: SecretStore,
    ) : CookieJar {
        override fun saveFromResponse(
            url: HttpUrl,
            cookies: List<Cookie>,
        ) {
            val authCookie =
                cookies.firstOrNull { it.name.equals("auth", ignoreCase = true) }
                    ?: cookies.firstOrNull()
            if (authCookie != null) {
                secretStore.put(SecretStore.KEY_APOLLO_COOKIE, "${authCookie.name}=${authCookie.value}")
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val stored =
                secretStore.get(SecretStore.KEY_APOLLO_COOKIE)?.takeIf { it.contains('=') }
                    ?: return emptyList()
            val name = stored.substringBefore('=')
            val value = stored.substringAfter('=')
            return listOf(
                Cookie
                    .Builder()
                    .name(name)
                    .value(value)
                    .domain(url.host)
                    .path("/")
                    .build(),
            )
        }
    }

    private val cookieClient: OkHttpClient by lazy {
        lanClient
            .newBuilder()
            .cookieJar(ApolloCookieJar(secretStore))
            .build()
    }

    suspend fun saveConfig(
        hostIp: String,
        port: Int = DEFAULT_APOLLO_PORT,
        username: String,
        password: String,
        macAddress: String = "",
        steamBigPictureUuid: String = "",
        playniteFullscreenUuid: String = "",
        tailscaleHost: String = "",
    ) {
        if (password.isNotBlank()) {
            secretStore.put(SecretStore.KEY_APOLLO_PASSWORD, password)
        }
        val existingExtra = getExtraConfig()
        val trimmedHost = hostIp.trim()
        val trimmedTsHost = tailscaleHost.trim()
        val extra =
            json.encodeToString(
                ApolloExtraConfig.serializer(),
                existingExtra.copy(
                    steamBigPictureAppUuid = steamBigPictureUuid.trim(),
                    playniteFullscreenAppUuid = playniteFullscreenUuid.trim(),
                    tailscaleHost = trimmedTsHost,
                ),
            )
        val existing = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
        val baseUrl =
            if (trimmedHost.isNotBlank()) {
                EndpointResolver.normalizeHostToUrl(trimmedHost, "https", port)
            } else {
                ""
            }
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_APOLLO)).copy(
                baseUrl = baseUrl,
                hostIp = trimmedHost,
                port = port,
                username = username.trim(),
                macAddress = macAddress.trim(),
                trustSelfSignedCerts = true,
                extraJson = extra,
                isEnabled = trimmedHost.isNotBlank() || trimmedTsHost.isNotBlank(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): Result<Unit> =
        runCatching {
            val url = "${baseUrl.trimEnd('/')}/api/login"
            val payload = json.encodeToString(ApolloLoginRequest.serializer(), ApolloLoginRequest(username, password))
            val request =
                Request
                    .Builder()
                    .url(url)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            cookieClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error(ErrorUnwrapper.mapHttpCode(response.code).message)
                }
            }
        }

    suspend fun isConfigured(): Boolean {
        val config = serverConfigDao.getByKey(CONFIG_KEY_APOLLO) ?: return false
        val extra = decodeExtra(config.extraJson)
        return config.baseUrl.isNotBlank() || config.hostIp.isNotBlank() || extra.tailscaleHost.isNotBlank()
    }

    suspend fun fetchApps(baseUrlOverride: String? = null): Result<ApolloAppsResponse> {
        val config = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
        val candidates =
            if (!baseUrlOverride.isNullOrBlank()) {
                listOf(baseUrlOverride.trim().trimEnd('/'))
            } else {
                resolveCandidateBaseUrls(config)
            }
        if (candidates.isEmpty()) {
            return Result.failure(IllegalStateException("Apollo host is not configured."))
        }
        return runCatching {
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt = fetchAppsFromEndpoint(candidate, config)
                if (attempt.isSuccess) {
                    val response = attempt.getOrThrow()
                    persistAutoDetectedMetadata(response, config)
                    return@runCatching response
                }
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Unable to reach Apollo host.")
        }
    }

    suspend fun resolveCandidateBaseUrls(config: ServerConfigEntity?): List<String> {
        if (config == null) return emptyList()
        val port = config.port.takeIf { it > 0 } ?: DEFAULT_APOLLO_PORT
        val lan =
            config.baseUrl
                .trim()
                .trimEnd('/')
                .takeIf { it.isNotBlank() }
        val extra = decodeExtra(config.extraJson)
        val ts =
            extra.tailscaleHost
                .takeIf { it.isNotBlank() }
                ?.let { EndpointResolver.normalizeHostToUrl(it, "https", port) }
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

    suspend fun getExtraConfig(): ApolloExtraConfig {
        val raw = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)?.extraJson ?: return ApolloExtraConfig()
        return decodeExtra(raw)
    }

    fun decodeExtra(raw: String?): ApolloExtraConfig {
        if (raw.isNullOrBlank()) return ApolloExtraConfig()
        return runCatching { json.decodeFromString(ApolloExtraConfig.serializer(), raw) }
            .getOrDefault(ApolloExtraConfig())
    }

    private suspend fun persistAutoDetectedMetadata(
        response: ApolloAppsResponse,
        existing: ServerConfigEntity?,
    ) {
        val config = existing ?: serverConfigDao.getByKey(CONFIG_KEY_APOLLO) ?: return
        val currentExtra = decodeExtra(config.extraJson)
        val detected = autoDetectUuids(response.apps)
        val updatedExtra =
            currentExtra.copy(
                hostUuid = response.hostUuid.trim().ifBlank { currentExtra.hostUuid },
                hostName = response.hostName.trim().ifBlank { currentExtra.hostName },
                steamBigPictureAppUuid =
                    currentExtra.steamBigPictureAppUuid.ifBlank { detected.steamBigPictureAppUuid },
                playniteFullscreenAppUuid =
                    currentExtra.playniteFullscreenAppUuid.ifBlank { detected.playniteFullscreenAppUuid },
            )
        if (updatedExtra != currentExtra) {
            val encoded = json.encodeToString(ApolloExtraConfig.serializer(), updatedExtra)
            serverConfigDao.upsert(config.copy(extraJson = encoded, updatedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun fetchAppsFromEndpoint(
        baseUrl: String,
        config: ServerConfigEntity?,
    ): Result<ApolloAppsResponse> =
        runCatching {
            val firstAttempt = executeGetApps(baseUrl)
            if (firstAttempt.isSuccess) {
                firstAttempt.getOrThrow()
            } else {
                val username = config?.username.orEmpty()
                val password = secretStore.get(SecretStore.KEY_APOLLO_PASSWORD).orEmpty()
                if (username.isNotBlank() && password.isNotBlank()) {
                    login(baseUrl, username, password).getOrThrow()
                    executeGetApps(baseUrl).getOrThrow()
                } else {
                    throw firstAttempt.exceptionOrNull()!!
                }
            }
        }

    private fun executeGetApps(baseUrl: String): Result<ApolloAppsResponse> =
        runCatching {
            val request =
                Request
                    .Builder()
                    .url("$baseUrl/api/apps")
                    .get()
                    .build()
            cookieClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error(ErrorUnwrapper.mapHttpCode(response.code).message)
                }
                val bodyStr = response.body.string()
                json.decodeFromString(ApolloAppsResponse.serializer(), bodyStr)
            }
        }

    data class ApolloDetectedUuids(
        val steamBigPictureAppUuid: String = "",
        val playniteFullscreenAppUuid: String = "",
    )

    @Serializable
    data class ApolloExtraConfig(
        val hostUuid: String = "",
        val hostName: String = "",
        val steamBigPictureAppUuid: String = "",
        val playniteFullscreenAppUuid: String = "",
        val hdrEnabled: Boolean = false,
        val artemisPackageOverride: String = "",
        val tailscaleHost: String = "",
    )

    companion object {
        const val CONFIG_KEY_APOLLO = "apollo"
        const val DEFAULT_APOLLO_PORT = 47990
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun autoDetectUuids(apps: List<ApolloAppDto>): ApolloDetectedUuids {
            val steamBp =
                apps.firstOrNull { app ->
                    val name = app.name.lowercase()
                    name.contains("steam") && name.contains("big picture")
                } ?: apps.firstOrNull { it.name.contains("steam", ignoreCase = true) }
            val playnite =
                apps.firstOrNull { it.name.contains("playnite", ignoreCase = true) }
            return ApolloDetectedUuids(
                steamBigPictureAppUuid = steamBp?.let { it.uuid.trim().ifBlank { it.id.orEmpty().trim() } }.orEmpty(),
                playniteFullscreenAppUuid = playnite?.let { it.uuid.trim().ifBlank { it.id.orEmpty().trim() } }.orEmpty(),
            )
        }
    }
}
