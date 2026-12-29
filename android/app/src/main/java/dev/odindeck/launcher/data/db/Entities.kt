package dev.odindeck.launcher.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType

@Entity(
    tableName = "platforms",
    indices = [Index(value = ["slug"], unique = true)],
)
data class PlatformEntity(
    @PrimaryKey val id: String,
    val slug: String,
    val fsSlug: String,
    val name: String,
    val abbreviation: String,
    val sourceType: String,
    val romCount: Int,
    val installedCount: Int,
    val totalSizeBytes: Long,
    val raPlatformId: Int? = null,
    val customIconPath: String? = null,
    val isPcHostOnline: Boolean = false,
    val updatedAt: Long = 0L,
) {
    fun toDomain(): PlatformItem =
        PlatformItem(
            id = id,
            slug = slug,
            fsSlug = fsSlug,
            name = name,
            abbreviation = abbreviation,
            sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.ROMM),
            romCount = romCount,
            installedCount = installedCount,
            totalSizeBytes = totalSizeBytes,
            raPlatformId = raPlatformId,
            customIconPath = customIconPath,
            isPcHostOnline = isPcHostOnline,
        )
}

@Entity(
    tableName = "games",
    indices = [
        Index(value = ["platformId"]),
        Index(value = ["sourceType"]),
        Index(value = ["isInstalled"]),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["discGroupKey"]),
        Index(value = ["isHidden", "sortTitle"]),
        Index(value = ["platformId", "sortTitle"]),
        Index(value = ["platformId", "isInstalled"]),
        Index(value = ["isHidden", "isFavorite", "sortTitle"]),
        Index(value = ["isHidden", "lastPlayedAt"]),
        Index(value = ["raGameId"]),
    ],
)
data class GameEntity(
    @PrimaryKey val id: String,
    val remoteId: String,
    val platformId: String,
    val platformSlug: String,
    val sourceType: String,
    val title: String,
    val sortTitle: String,
    val fileName: String = "",
    val isInstalled: Boolean = false,
    val isInstalling: Boolean = false,
    val localPath: String? = null,
    val coverUrl: String? = null,
    val heroUrl: String? = null,
    val customCoverPath: String? = null,
    val customHeroPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val lastPlayedAt: Long? = null,
    val addedAt: Long = 0L,
    val playCount: Int = 0,
    val playtimeSeconds: Long = 0L,
    val controllerSupport: String = ControllerSupport.UNKNOWN.name,
    val raGameId: Int? = null,
    val raHash: String? = null,
    val raHashMatched: Boolean = false,
    val raEarnedCount: Int = 0,
    val raTotalCount: Int = 0,
    val steamAppId: String? = null,
    val apolloAppUuid: String? = null,
    val apolloAppId: String? = null,
    val pcSourceStore: String? = null,
    val summary: String? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val completionStatus: String = CompletionStatus.NONE.name,
    val discGroupKey: String? = null,
    val discCount: Int = 1,
    val developer: String? = null,
    val publisher: String? = null,
    val releaseYear: Int? = null,
    val genres: String? = null,
    val rating: Float? = null,
    val clearLogoUrl: String? = null,
    val screenshotUrlsJson: String? = null,
    val videoPreviewUrl: String? = null,
    val updatedAt: Long = 0L,
) {
    fun toDomain(): GameItem =
        GameItem(
            id = id,
            remoteId = remoteId,
            platformId = platformId,
            platformSlug = platformSlug,
            sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.ROMM),
            title = title,
            sortTitle = sortTitle,
            isInstalled = isInstalled,
            isInstalling = isInstalling,
            localPath = localPath,
            coverUrl = coverUrl,
            heroUrl = heroUrl,
            customCoverPath = customCoverPath,
            customHeroPath = customHeroPath,
            fileSizeBytes = fileSizeBytes,
            lastPlayedAt = lastPlayedAt,
            addedAt = addedAt,
            playCount = playCount,
            playtimeSeconds = playtimeSeconds,
            controllerSupport =
                runCatching { ControllerSupport.valueOf(controllerSupport) }
                    .getOrDefault(ControllerSupport.UNKNOWN),
            raGameId = raGameId,
            raHash = raHash,
            raHashMatched = raHashMatched,
            raEarnedCount = raEarnedCount,
            raTotalCount = raTotalCount,
            steamAppId = steamAppId,
            apolloAppUuid = apolloAppUuid,
            apolloAppId = apolloAppId,
            pcSourceStore = pcSourceStore,
            summary = summary,
            isFavorite = isFavorite,
            isHidden = isHidden,
            completionStatus = CompletionStatus.fromName(completionStatus),
            discGroupKey = discGroupKey,
            discCount = discCount,
            developer = developer,
            publisher = publisher,
            releaseYear = releaseYear,
            genres = genres,
            rating = rating,
            clearLogoUrl = clearLogoUrl,
            screenshotUrls = parseScreenshotUrls(screenshotUrlsJson),
            videoPreviewUrl = videoPreviewUrl,
        )
}

internal fun parseScreenshotUrls(rawJson: String?): List<String> {
    if (rawJson.isNullOrBlank()) return emptyList()
    val trimmed = rawJson.trim()
    if (trimmed.startsWith("[")) {
        return runCatching {
            kotlinx.serialization.json.Json
                .decodeFromString<List<String>>(trimmed)
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }
    return trimmed
        .split('|', ',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
}

@Entity(
    tableName = "download_tasks",
    indices = [Index(value = ["gameId"]), Index(value = ["status"])],
)
data class DownloadTaskEntity(
    @PrimaryKey val taskId: String,
    val gameId: String,
    val romId: Long,
    val gameTitle: String,
    val platformSlug: String,
    val fileName: String,
    val downloadUrl: String,
    val targetPath: String,
    val partFilePath: String,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val etag: String? = null,
    val status: String = DownloadStatus.QUEUED.name,
    val errorMessage: String? = null,
    val extractArchive: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    EXTRACTING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Entity(
    tableName = "save_sync_states",
    indices = [Index(value = ["gameId"]), Index(value = ["pendingUpload"])],
)
data class SaveSyncStateEntity(
    @PrimaryKey val id: String,
    val gameId: String,
    val romId: Long,
    val slot: String = "autosave",
    val emulatorId: String,
    val localFilePath: String,
    val localMd5: String? = null,
    val remoteSaveId: Long? = null,
    val remoteMd5: String? = null,
    val lastSyncedAt: Long = 0L,
    val pendingUpload: Boolean = false,
    val conflictServerSaveId: Long? = null,
    val conflictServerUpdatedAt: String? = null,
    val lastStatus: String = "IDLE",
    val lastError: String? = null,
)

@Entity(tableName = "emulator_overrides")
data class EmulatorOverrideEntity(
    @PrimaryKey val key: String, // platformSlug or "game:<gameId>"
    val emulatorId: String,
    val customPackageName: String? = null,
    val customActivityName: String? = null,
    val customAction: String? = null,
    val customRomArgType: String? = null,
    val customExtraKey: String? = null,
    val retroArchCore: String? = null,
    val customSaveDir: String? = null,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "server_configs")
data class ServerConfigEntity(
    @PrimaryKey val key: String, // "romm", "apollo", "playnite", "ra", "scraper"
    val baseUrl: String = "",
    val hostIp: String = "",
    val port: Int = 0,
    val username: String = "",
    val macAddress: String = "",
    val trustSelfSignedCerts: Boolean = false,
    val deviceId: String = "",
    val extraJson: String = "{}",
    val isEnabled: Boolean = false,
    val lastSyncAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "retro_achievements",
    indices = [Index(value = ["raGameId"])],
)
data class RetroAchievementEntity(
    @PrimaryKey val key: String, // "<raGameId>:<achievementId>"
    val raGameId: Int,
    val achievementId: Int,
    val title: String,
    val description: String,
    val points: Int,
    val badgeName: String,
    val isEarned: Boolean,
    val isEarnedHardcore: Boolean,
    val earnedAt: String? = null,
    val displayOrder: Int = 0,
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "collection_games",
    primaryKeys = ["collectionId", "gameId"],
    indices = [Index(value = ["gameId"])],
)
data class CollectionGameCrossRef(
    val collectionId: String,
    val gameId: String,
    val addedAt: Long = 0L,
)

@Entity(
    tableName = "play_sessions",
    indices = [
        Index(value = ["gameId"]),
        Index(value = ["startedAtMs"]),
    ],
)
data class PlaySessionEntity(
    @PrimaryKey val id: String,
    val gameId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationMs: Long,
    val source: String = "LOCAL",
)

@Entity(
    tableName = "rom_roots",
    indices = [Index(value = ["treeUri"], unique = true)],
)
data class RomRootEntity(
    @PrimaryKey val id: String,
    val treeUri: String,
    val label: String,
    val isPrimary: Boolean = false,
    val lastScannedAtMs: Long = 0L,
)
