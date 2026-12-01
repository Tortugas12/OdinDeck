package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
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
 * Uses cookie session auth via POST /api/login (never HTTP Basic Auth, which Apollo ignores).
 */
@Singleton
class ApolloAdminClient
    @Inject
    constructor(
        @param:Named("lan") private val lanClient: OkHttpClient,
        private val json: Json,
        private val secretStore: SecretStore,
        private val serverConfigDao: ServerConfigDao,
    ) {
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
        ) {
            if (password.isNotBlank()) {
                secretStore.put(SecretStore.KEY_APOLLO_PASSWORD, password)
            }
            val extra =
                json.encodeToString(
                    ApolloExtraConfig.serializer(),
                    ApolloExtraConfig(
                        steamBigPictureAppUuid = steamBigPictureUuid.trim(),
                        playniteFullscreenAppUuid = playniteFullscreenUuid.trim(),
                    ),
                )
            val existing = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
            serverConfigDao.upsert(
                (existing ?: ServerConfigEntity(key = CONFIG_KEY_APOLLO)).copy(
                    baseUrl = "https://${hostIp.trim()}:$port",
                    hostIp = hostIp.trim(),
                    port = port,
                    username = username.trim(),
                    macAddress = macAddress.trim(),
                    trustSelfSignedCerts = true,
                    extraJson = extra,
                    isEnabled = hostIp.isNotBlank(),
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

        suspend fun fetchApps(baseUrlOverride: String? = null): Result<ApolloAppsResponse> {
            val config = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)
            val baseUrl = (baseUrlOverride ?: config?.baseUrl).orEmpty().trimEnd('/')
            if (baseUrl.isBlank()) {
                return Result.failure(IllegalStateException("Apollo host is not configured."))
            }
            return runCatching {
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
        }

        suspend fun getExtraConfig(): ApolloExtraConfig {
            val raw = serverConfigDao.getByKey(CONFIG_KEY_APOLLO)?.extraJson ?: return ApolloExtraConfig()
            return runCatching { json.decodeFromString(ApolloExtraConfig.serializer(), raw) }
                .getOrDefault(ApolloExtraConfig())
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

        @Serializable
        data class ApolloExtraConfig(
            val hostUuid: String = "",
            val hostName: String = "",
            val steamBigPictureAppUuid: String = "",
            val playniteFullscreenAppUuid: String = "",
            val hdrEnabled: Boolean = false,
            val artemisPackageOverride: String = "",
        )

        companion object {
            const val CONFIG_KEY_APOLLO = "apollo"
            const val DEFAULT_APOLLO_PORT = 47990
            private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        }
    }
