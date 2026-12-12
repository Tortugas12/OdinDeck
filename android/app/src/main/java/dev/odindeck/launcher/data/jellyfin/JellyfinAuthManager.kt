package dev.odindeck.launcher.data.jellyfin

import android.os.Build
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.NetworkModule
import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import retrofit2.Response
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class JellyfinServerProbe(
    val baseUrl: String,
    val info: JellyfinPublicSystemInfoDto,
)

/**
 * Manages Jellyfin server probing, Quick Connect & password authentication,
 * encrypted SecretStore credential persistence, ServerConfigEntity("jellyfin") storage,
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
) {
    @Inject
    constructor(
        defaultClient: OkHttpClient,
        @Named("lan") lanClient: OkHttpClient,
        json: Json,
        secretStore: SecretStore,
        serverConfigDao: ServerConfigDao,
    ) : this(
        defaultClient = defaultClient,
        lanClient = lanClient,
        json = json,
        secretStore = secretStore,
        serverConfigDao = serverConfigDao,
        deviceNameProvider = { Build.MODEL.orEmpty().ifBlank { "Android" } },
        appVersion = BuildConfig.VERSION_NAME,
    )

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
    ): OkHttpClient {
        val baseBuilder = (if (trustSelfSigned) lanClient else defaultClient).newBuilder()
        if (trustSelfSigned) TlsHelper.applyLanSelfSignedTrust(baseBuilder)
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
    ): JellyfinApi =
        NetworkModule
            .createRetrofit(baseUrl, buildOkHttpClient(trustSelfSigned, accessToken), json)
            .create(JellyfinApi::class.java)

    suspend fun probeServer(
        rawUrl: String,
        trustSelfSigned: Boolean = false,
    ): Result<JellyfinServerProbe> {
        val candidates = TlsHelper.buildProbeUrls(rawUrl)
        if (candidates.isEmpty()) return Result.failure(IllegalArgumentException("Server URL cannot be empty."))
        var lastError: Throwable = IllegalStateException("Unable to reach Jellyfin server.")
        for (candidate in candidates) {
            val attempt =
                runCatchingCancellable {
                    val response = createApi(candidate, trustSelfSigned, accessToken = null).getPublicSystemInfo()
                    val body = response.body()
                    if (response.isSuccessful && body != null) {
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
    ): Result<JellyfinSession> =
        runCatchingCancellable {
            val response =
                createApi(baseUrl, trustSelfSigned, accessToken = null)
                    .authenticateWithQuickConnect(JellyfinQuickConnectAuthRequest(secret = secret))
            persistAuthResponse(baseUrl, response, trustSelfSigned, fallbackUsername = "", serverName = serverName)
        }

    suspend fun authenticateByName(
        baseUrl: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean = false,
        serverName: String = "",
    ): Result<JellyfinSession> =
        runCatchingCancellable {
            val trimmedUser = username.trim()
            val response =
                createApi(baseUrl, trustSelfSigned, accessToken = null)
                    .authenticateByName(JellyfinAuthByNameRequest(username = trimmedUser, pw = password))
            persistAuthResponse(baseUrl, response, trustSelfSigned, fallbackUsername = trimmedUser, serverName = serverName)
        }

    suspend fun getCurrentSession(): JellyfinSession? {
        val config = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN) ?: return null
        val token = getStoredToken()?.takeIf { it.isNotBlank() } ?: return null
        val extra = parseExtraConfig(config)
        val userId = getStoredUserId()?.takeIf { it.isNotBlank() } ?: extra.userId.takeIf { it.isNotBlank() } ?: return null
        val baseUrl = config.baseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) return null
        val deviceId = config.deviceId.takeIf { it.isNotBlank() } ?: getOrCreateDeviceId()
        return JellyfinSession(baseUrl, userId, token, deviceId, config.username, extra.serverName, config.trustSelfSignedCerts)
    }

    suspend fun disconnect() {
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
        baseUrl: String,
        response: Response<JellyfinAuthResponseDto>,
        trustSelfSigned: Boolean,
        fallbackUsername: String,
        serverName: String,
    ): JellyfinSession {
        val body = response.body()
        if (!response.isSuccessful || body == null || body.accessToken.isBlank()) {
            error(ErrorUnwrapper.mapHttpCode(response.code()).message)
        }
        val user = body.user
        val userId = user?.id.orEmpty().trim()
        if (userId.isBlank()) error("Jellyfin authentication response did not include a user ID.")
        val username = user?.name?.takeIf { it.isNotBlank() } ?: fallbackUsername
        val deviceId = getOrCreateDeviceId()
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        val existing = serverConfigDao.getByKey(CONFIG_KEY_JELLYFIN)
        val existingExtra = parseExtraConfig(existing)
        val resolvedServerName = serverName.ifBlank { existingExtra.serverName }
        val extra =
            existingExtra.copy(
                userId = userId,
                serverName = resolvedServerName,
                serverId = body.serverId.orEmpty().ifBlank { existingExtra.serverId },
            )
        val token = body.accessToken.trim()
        secretStore.put(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN, token)
        secretStore.put(SecretStore.KEY_JELLYFIN_USER_ID, userId)
        secretStore.put(SecretStore.KEY_JELLYFIN_DEVICE_ID, deviceId)
        serverConfigDao.upsert(
            (existing ?: ServerConfigEntity(key = CONFIG_KEY_JELLYFIN)).copy(
                baseUrl = normalizedUrl,
                username = username,
                trustSelfSignedCerts = trustSelfSigned,
                deviceId = deviceId,
                extraJson = json.encodeToString(JellyfinExtraConfig.serializer(), extra),
                isEnabled = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return JellyfinSession(normalizedUrl, userId, token, deviceId, username, resolvedServerName, trustSelfSigned)
    }

    companion object {
        const val CONFIG_KEY_JELLYFIN = "jellyfin"
    }
}
