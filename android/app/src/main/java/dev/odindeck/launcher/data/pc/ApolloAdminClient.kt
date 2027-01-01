package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.model.runCatchingCancellable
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
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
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

data class ApolloServerInfo(
    val hostUuid: String,
    val hostName: String,
)

/**
 * Apollo / Sunshine Web Admin API client (HTTPS port 47990, self-signed cert supported).
 * Uses strict `application/json` cookie session auth via POST /api/login with automatic
 * Sunshine HTTP Basic Auth fallback, `:47989/serverinfo` host UUID auto-capture, and
 * LAN/Tailscale endpoint failover.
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
        trustSelfSignedCerts: Boolean = false,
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
                trustSelfSignedCerts = trustSelfSignedCerts,
                extraJson = extra,
                isEnabled = trimmedHost.isNotBlank() || trimmedTsHost.isNotBlank(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun setPcStreamingClientId(clientId: String) {
        val normalized = clientId.trim().ifBlank { PcStreamingClientRegistry.CLIENT_AUTO }
        val existing = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
        val existingExtra = getExtraConfig()
        val extra =
            json.encodeToString(
                ApolloExtraConfig.serializer(),
                existingExtra.copy(pcStreamingClientId = normalized),
            )
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_APOLLO)).copy(
                extraJson = extra,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): Result<Unit> =
        runCatchingCancellable {
            val url = "${baseUrl.trimEnd('/')}/api/login"
            val payload = json.encodeToString(ApolloLoginRequest.serializer(), ApolloLoginRequest(username, password))
            // Encode UTF-8 bytes explicitly so OkHttp sends exact `application/json` (no `; charset=utf-8`),
            // which Apollo/Sunshine strictly requires in check_content_type().
            val body = payload.toByteArray(Charsets.UTF_8).toRequestBody(JSON_MEDIA_TYPE)
            val request =
                Request
                    .Builder()
                    .url(url)
                    .post(body)
                    .build()
            cookieClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error(formatHttpError(response))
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
                    persistAutoDetectedMetadata(response)
                    val enriched = enrichHostMetadataFromServerInfo(response, config)
                    return@runCatching enriched
                }
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) throw lastError else error("Unable to reach Apollo host.")
        }
    }

    /**
     * Queries Apollo/Sunshine's unauthenticated GameStream `/serverinfo` endpoint
     * (`http://<host>:47989/serverinfo`, fallback `https://<host>:47984/serverinfo`)
     * to capture the real `<uniqueid>` and `<hostname>` required by Artemis ShortcutTrampoline.
     */
    suspend fun fetchServerInfo(
        hostOverride: String? = null,
        baseUrlOverride: String? = null,
    ): Result<ApolloServerInfo> {
        val probeUrls =
            if (!baseUrlOverride.isNullOrBlank()) {
                listOf("${baseUrlOverride.trim().trimEnd('/')}/serverinfo")
            } else {
                resolveCandidateServerInfoUrls(hostOverride)
            }
        if (probeUrls.isEmpty()) {
            return Result.failure(IllegalStateException("No Apollo/PC host configured to query :47989/serverinfo."))
        }
        return runCatching {
            var lastError: Throwable? = null
            for (url in probeUrls) {
                val attempt = queryServerInfoUrl(url)
                if (attempt.isSuccess) {
                    val info = attempt.getOrThrow()
                    persistServerInfo(info)
                    return@runCatching info
                }
                lastError = attempt.exceptionOrNull()
            }
            if (lastError != null) {
                throw lastError
            } else {
                error("Could not retrieve Host UUID from Apollo (:47989/serverinfo).")
            }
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

    private suspend fun resolveCandidateServerInfoUrls(hostOverride: String?): List<String> {
        val hosts = resolveCandidateHosts(hostOverride)
        return hosts.flatMap { host ->
            listOf(
                EndpointResolver.normalizeHostToUrl(host, "http", SERVERINFO_HTTP_PORT) + "/serverinfo",
                EndpointResolver.normalizeHostToUrl(host, "https", SERVERINFO_HTTPS_PORT) + "/serverinfo",
            )
        }
    }

    private suspend fun resolveCandidateHosts(hostOverride: String?): List<String> {
        if (!hostOverride.isNullOrBlank()) {
            return listOf(extractRawHost(hostOverride)).filter { it.isNotBlank() }
        }
        val apolloConfig = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
        val playniteConfig = serverConfigDao.getByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE)
        val apolloExtra = decodeExtra(apolloConfig?.extraJson)
        val playniteTs =
            playniteConfig
                ?.extraJson
                ?.let { raw ->
                    runCatching { json.decodeFromString(PlayniteBridgeClient.PlayniteExtraConfig.serializer(), raw).tailscaleHost }
                        .getOrDefault("")
                }.orEmpty()

        val lanHost =
            apolloConfig?.hostIp?.trim()?.takeIf { it.isNotBlank() }
                ?: apolloConfig?.baseUrl?.let(::extractRawHost)?.takeIf { it.isNotBlank() }
                ?: playniteConfig?.hostIp?.trim()?.takeIf { it.isNotBlank() }
                ?: playniteConfig?.baseUrl?.let(::extractRawHost)?.takeIf { it.isNotBlank() }
        val tsHost =
            apolloExtra.tailscaleHost.trim().takeIf { it.isNotBlank() }
                ?: playniteTs.trim().takeIf { it.isNotBlank() }

        val tsStatus = tailscaleManager?.currentStatus()
        val onWifi = tailscaleManager?.isOnWifiOrEthernet() ?: true
        val mode = themeRepository?.currentTailscaleRoutingMode() ?: TailscaleRoutingMode.AUTO
        return EndpointResolver
            .resolveOrderedEndpoints(
                lanEndpoint = lanHost,
                tailscaleEndpoint = tsHost,
                isTailscaleConnected = tsStatus?.isConnected == true,
                mode = mode,
                isOnWifi = onWifi,
            ).map(::extractRawHost)
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun queryServerInfoUrl(url: String): Result<ApolloServerInfo> =
        runCatching {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .get()
                    .build()
            lanClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error(formatHttpError(response))
                }
                val xml = response.body.string()
                parseServerInfoXml(xml) ?: error("Apollo /serverinfo response omitted <uniqueid>.")
            }
        }

    private suspend fun enrichHostMetadataFromServerInfo(
        response: ApolloAppsResponse,
        existing: ServerConfigEntity?,
    ): ApolloAppsResponse {
        val currentExtra = decodeExtra(existing?.extraJson)
        if (response.hostUuid.isNotBlank() || currentExtra.hostUuid.isNotBlank()) {
            return response.copy(
                hostUuid = response.hostUuid.trim().ifBlank { currentExtra.hostUuid },
                hostName = response.hostName.trim().ifBlank { currentExtra.hostName },
            )
        }
        val info = fetchServerInfo().getOrNull() ?: return response
        return response.copy(
            hostUuid = info.hostUuid,
            hostName = response.hostName.trim().ifBlank { info.hostName },
        )
    }

    private suspend fun persistServerInfo(info: ApolloServerInfo) {
        val config = serverConfigDao.getByKey(CONFIG_KEY_APOLLO) ?: return
        val currentExtra = decodeExtra(config.extraJson)
        val updatedExtra =
            currentExtra.copy(
                hostUuid = info.hostUuid.trim().ifBlank { currentExtra.hostUuid },
                hostName = info.hostName.trim().ifBlank { currentExtra.hostName },
            )
        if (updatedExtra != currentExtra) {
            val encoded = json.encodeToString(ApolloExtraConfig.serializer(), updatedExtra)
            serverConfigDao.upsert(config.copy(extraJson = encoded, updatedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun persistAutoDetectedMetadata(response: ApolloAppsResponse) {
        // Read again: the settings may have changed while the request was on its way.
        val config = serverConfigDao.getByKey(CONFIG_KEY_APOLLO) ?: return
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
        runCatchingCancellable {
            val firstAttempt = executeGetApps(baseUrl)
            if (firstAttempt.isSuccess) return@runCatchingCancellable firstAttempt.getOrThrow()

            val username = config?.username.orEmpty()
            val password = secretStore.get(SecretStore.KEY_APOLLO_PASSWORD).orEmpty()
            if (username.isBlank() || password.isBlank()) {
                throw firstAttempt.exceptionOrNull()!!
            }

            val loginResult = login(baseUrl, username, password)
            if (loginResult.isSuccess) {
                val cookieAttempt = executeGetApps(baseUrl)
                if (cookieAttempt.isSuccess) return@runCatchingCancellable cookieAttempt.getOrThrow()
            }

            // Sunshine (or older Apollo builds) uses HTTP Basic Auth on /api/apps instead of POST /api/login cookies.
            val basicAttempt = executeGetApps(baseUrl, Credentials.basic(username, password))
            if (basicAttempt.isSuccess) {
                basicAttempt.getOrThrow()
            } else {
                throw (loginResult.exceptionOrNull() ?: basicAttempt.exceptionOrNull()!!)
            }
        }

    private fun executeGetApps(
        baseUrl: String,
        authorizationHeader: String? = null,
    ): Result<ApolloAppsResponse> =
        runCatching {
            val builder =
                Request
                    .Builder()
                    .url("$baseUrl/api/apps")
                    .get()
            if (!authorizationHeader.isNullOrBlank()) {
                builder.header("Authorization", authorizationHeader)
            }
            cookieClient.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    error(formatHttpError(response))
                }
                val bodyStr = response.body.string()
                json.decodeFromString(ApolloAppsResponse.serializer(), bodyStr)
            }
        }

    private fun formatHttpError(response: Response): String {
        val base = ErrorUnwrapper.mapHttpCode(response.code).message
        val detail = readErrorDetail(response)
        return if (detail.isNotBlank()) "$base ($detail)" else base
    }

    private fun readErrorDetail(response: Response): String =
        runCatching {
            response.body
                .string()
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(MAX_ERROR_DETAIL_CHARS)
        }.getOrDefault("")

    private fun extractRawHost(rawHostOrUrl: String): String {
        val stripped =
            rawHostOrUrl
                .trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
        return if (stripped.startsWith("[")) {
            stripped.substringBefore(']') + "]"
        } else {
            stripped.substringBefore(':')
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
        val pcStreamingClientId: String = PcStreamingClientRegistry.CLIENT_AUTO,
    )

    companion object {
        const val CONFIG_KEY_APOLLO = "apollo"
        const val DEFAULT_APOLLO_PORT = 47990
        const val SERVERINFO_HTTP_PORT = 47989
        const val SERVERINFO_HTTPS_PORT = 47984
        private const val MAX_ERROR_DETAIL_CHARS = 300
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val UNIQUE_ID_REGEX = Regex("""<uniqueid>\s*([^<]+?)\s*</uniqueid>""", RegexOption.IGNORE_CASE)
        private val HOSTNAME_REGEX = Regex("""<hostname>\s*([^<]+?)\s*</hostname>""", RegexOption.IGNORE_CASE)

        fun parseServerInfoXml(xml: String): ApolloServerInfo? {
            if (xml.isBlank()) return null
            val uniqueId =
                UNIQUE_ID_REGEX
                    .find(xml)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim()
                    .orEmpty()
            if (uniqueId.isBlank()) return null
            val hostName =
                HOSTNAME_REGEX
                    .find(xml)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim()
                    .orEmpty()
            return ApolloServerInfo(hostUuid = uniqueId, hostName = hostName)
        }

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
