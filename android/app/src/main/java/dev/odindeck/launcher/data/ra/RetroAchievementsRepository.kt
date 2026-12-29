package dev.odindeck.launcher.data.ra

import dev.odindeck.launcher.core.network.NetworkModule
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.RetroAchievementDao
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class RaUserProfileDto(
    @SerialName("User") val user: String = "",
    @SerialName("TotalPoints") val totalPoints: Int = 0,
    @SerialName("TotalSoftcorePoints") val totalSoftcorePoints: Int = 0,
    @SerialName("Rank") val rank: Int? = null,
    @SerialName("UserPic") val userPic: String? = null,
)

@Serializable
data class RaAchievementDto(
    @SerialName("ID") val id: Int = 0,
    @SerialName("Title") val title: String = "",
    @SerialName("Description") val description: String = "",
    @SerialName("Points") val points: Int = 0,
    @SerialName("BadgeName") val badgeName: String = "",
    @SerialName("DisplayOrder") val displayOrder: Int = 0,
    @SerialName("DateEarned") val dateEarned: String? = null,
    @SerialName("DateEarnedHardcore") val dateEarnedHardcore: String? = null,
)

@Serializable
data class RaGameProgressDto(
    @SerialName("ID") val id: Int = 0,
    @SerialName("Title") val title: String = "",
    @SerialName("NumAchievements") val numAchievements: Int = 0,
    @SerialName("NumAwardedToUser") val numAwardedToUser: Int = 0,
    @SerialName("NumAwardedToUserHardcore") val numAwardedToUserHardcore: Int = 0,
    @SerialName("Achievements") val achievements: Map<String, RaAchievementDto> = emptyMap(),
)

interface RetroAchievementsApiService {
    @GET("API/API_GetUserProfile.php")
    suspend fun getUserProfile(
        @Query("u") targetUser: String,
        @Query("z") authUser: String,
        @Query("y") apiKey: String,
    ): Response<RaUserProfileDto>

    @GET("API/API_GetGameInfoAndUserProgress.php")
    suspend fun getGameInfoAndUserProgress(
        @Query("g") gameId: Int,
        @Query("u") targetUser: String,
        @Query("a") includeAwards: Int = 1,
        @Query("z") authUser: String,
        @Query("y") apiKey: String,
    ): Response<RaGameProgressDto>

    @GET("dorequest.php")
    suspend fun resolveGameIdByHash(
        @Query("r") request: String = "gameid",
        @Query("m") md5Hash: String,
    ): Response<RaGameIdLookupDto>
}

@Serializable
data class RaGameIdLookupDto(
    @SerialName("Success") val success: Boolean = false,
    @SerialName("GameID") val gameId: Int = 0,
)

@Singleton
class RetroAchievementsRepository
    @Inject
    constructor(
        private val okHttpClient: OkHttpClient,
        private val json: Json,
        private val secretStore: SecretStore,
        private val serverConfigDao: ServerConfigDao,
        private val raDao: RetroAchievementDao,
        private val gameDao: GameDao,
    ) {
        fun observeAchievements(raGameId: Int): Flow<List<RetroAchievementEntity>> = raDao.observeForGame(raGameId)

        suspend fun saveCredentials(
            username: String,
            apiKey: String,
        ) {
            secretStore.put(SecretStore.KEY_RA_API_KEY, apiKey.trim())
            val existing = serverConfigDao.getByKey(CONFIG_KEY_RA)
            serverConfigDao.upsert(
                (existing ?: ServerConfigEntity(key = CONFIG_KEY_RA)).copy(
                    baseUrl = DEFAULT_RA_BASE_URL,
                    username = username.trim(),
                    isEnabled = username.isNotBlank() && apiKey.isNotBlank(),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }

        /**
         * Refreshes direct RetroAchievements Web API progress for a ROM, strictly enforcing
         * the RomM hash_match != false guard before querying RA.
         */
        suspend fun refreshGameProgress(
            raGameId: Int,
            hashMatched: Boolean,
            baseUrlOverride: String? = null,
        ): Result<RaGameProgressDto> {
            if (!hashMatched) {
                return Result.failure(
                    IllegalStateException("ROM hash does not match RetroAchievements database (hash_match=false)."),
                )
            }
            val config = serverConfigDao.getByKey(CONFIG_KEY_RA)
            val username =
                config?.username?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("RetroAchievements username not configured."))
            val apiKey =
                secretStore.get(SecretStore.KEY_RA_API_KEY)?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("RetroAchievements API key not configured."))

            val baseUrl = baseUrlOverride ?: config.baseUrl.ifBlank { DEFAULT_RA_BASE_URL }
            val service =
                NetworkModule
                    .createRetrofit(baseUrl, okHttpClient, json)
                    .create(RetroAchievementsApiService::class.java)

            return runCatching {
                val resp =
                    service.getGameInfoAndUserProgress(
                        gameId = raGameId,
                        targetUser = username,
                        includeAwards = 1,
                        authUser = username,
                        apiKey = apiKey,
                    )
                if (!resp.isSuccessful || resp.body() == null) {
                    error("RetroAchievements API returned HTTP ${resp.code()}")
                }
                val dto = resp.body()!!
                val entities =
                    dto.achievements.values
                        .sortedBy { it.displayOrder }
                        .map { ach ->
                            val earnedHardcore = !ach.dateEarnedHardcore.isNullOrBlank()
                            val earned = earnedHardcore || !ach.dateEarned.isNullOrBlank()
                            RetroAchievementEntity(
                                key = "$raGameId:${ach.id}",
                                raGameId = raGameId,
                                achievementId = ach.id,
                                title = ach.title,
                                description = ach.description,
                                points = ach.points,
                                badgeName = ach.badgeName,
                                isEarned = earned,
                                isEarnedHardcore = earnedHardcore,
                                earnedAt = ach.dateEarnedHardcore ?: ach.dateEarned,
                                displayOrder = ach.displayOrder,
                            )
                        }
                raDao.deleteForGame(raGameId)
                raDao.replaceForGame(entities)
                val earnedCount = entities.count { it.isEarned }.coerceAtLeast(dto.numAwardedToUser)
                val totalCount = entities.size.coerceAtLeast(dto.numAchievements)
                gameDao.updateRaProgress(raGameId, earnedCount, totalCount)
                dto
            }
        }

        suspend fun fetchUserProfile(baseUrlOverride: String? = null): Result<RaUserProfileDto> {
            val config = serverConfigDao.getByKey(CONFIG_KEY_RA)
            val username =
                config?.username?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("RetroAchievements username not configured."))
            val apiKey =
                secretStore.get(SecretStore.KEY_RA_API_KEY)?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("RetroAchievements API key not configured."))
            val baseUrl = baseUrlOverride ?: config.baseUrl.ifBlank { DEFAULT_RA_BASE_URL }
            val service =
                NetworkModule
                    .createRetrofit(baseUrl, okHttpClient, json)
                    .create(RetroAchievementsApiService::class.java)

            return runCatching {
                val resp = service.getUserProfile(username, username, apiKey)
                if (resp.isSuccessful && resp.body() != null) {
                    resp.body()!!
                } else {
                    error("RetroAchievements profile API returned HTTP ${resp.code()}")
                }
            }
        }

        suspend fun resolveLocalGameByHash(
            gameId: String,
            md5Hash: String,
            baseUrlOverride: String? = null,
        ): Result<Int?> {
            val cleanHash = md5Hash.trim().lowercase()
            if (cleanHash.length != 32) {
                return Result.failure(IllegalArgumentException("Invalid MD5 hash length: ${cleanHash.length}"))
            }
            val config = serverConfigDao.getByKey(CONFIG_KEY_RA)
            val baseUrl = baseUrlOverride ?: config?.baseUrl?.takeIf { it.isNotBlank() } ?: DEFAULT_RA_BASE_URL
            val service =
                NetworkModule
                    .createRetrofit(baseUrl, okHttpClient, json)
                    .create(RetroAchievementsApiService::class.java)

            return runCatching {
                val resp = service.resolveGameIdByHash(md5Hash = cleanHash)
                if (!resp.isSuccessful || resp.body() == null) {
                    error("RetroAchievements hash lookup returned HTTP ${resp.code()}")
                }
                val dto = resp.body()!!
                val raId = dto.gameId.takeIf { dto.success && it > 0 }
                if (raId != null) {
                    gameDao.updateRaMatch(
                        gameId = gameId,
                        raGameId = raId,
                        raHash = cleanHash,
                        raHashMatched = true,
                    )
                }
                raId
            }
        }

        companion object {
            const val CONFIG_KEY_RA = "ra"
            const val DEFAULT_RA_BASE_URL = "https://retroachievements.org/"
        }
    }
