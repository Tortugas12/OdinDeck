package dev.odindeck.launcher.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val SQLITE_BIND_CHUNK_SIZE = 500

@Dao
interface PlatformDao {
    @Query("SELECT * FROM platforms ORDER BY CASE WHEN sourceType = 'PLAYNITE_PC' THEN 0 ELSE 1 END, name ASC")
    fun observeAll(): Flow<List<PlatformEntity>>

    @Query("SELECT * FROM platforms ORDER BY name ASC")
    suspend fun getAll(): List<PlatformEntity>

    @Query("SELECT * FROM platforms WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PlatformEntity?

    @Query("SELECT * FROM platforms WHERE slug = :slug LIMIT 1")
    suspend fun getBySlug(slug: String): PlatformEntity?

    @Upsert
    suspend fun upsertAll(platforms: List<PlatformEntity>)

    @Upsert
    suspend fun upsert(platform: PlatformEntity)

    @Query("UPDATE platforms SET isPcHostOnline = :online WHERE sourceType = 'PLAYNITE_PC'")
    suspend fun updatePcOnlineState(online: Boolean)

    @Query(
        "UPDATE platforms SET installedCount = " +
            "(SELECT COUNT(*) FROM games WHERE games.platformId = platforms.id AND games.isInstalled = 1)",
    )
    suspend fun refreshInstalledCounts()

    @Query("UPDATE platforms SET customIconPath = :iconPath WHERE id = :platformId")
    suspend fun updateCustomIcon(
        platformId: String,
        iconPath: String?,
    )

    @Query("UPDATE platforms SET customIconPath = :iconPath WHERE id IN (:platformIds)")
    suspend fun updateCustomIconForIds(
        platformIds: List<String>,
        iconPath: String?,
    )

    @Query("DELETE FROM platforms WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Transaction
    suspend fun pruneMissingBySource(
        sourceType: String,
        keepIds: List<String>,
    ) {
        val keepSet = keepIds.toHashSet()
        val staleIds = getAll().filter { it.sourceType == sourceType && it.id !in keepSet }.map { it.id }
        staleIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk -> deleteByIds(chunk) }
    }

    @Query("DELETE FROM platforms WHERE sourceType = :sourceType")
    suspend fun deleteBySourceType(sourceType: String)
}

@Suppress("TooManyFunctions")
@Dao
interface GameDao {
    @Query("SELECT * FROM games WHERE platformId = :platformId ORDER BY sortTitle ASC")
    fun observeByPlatform(platformId: String): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 12): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE isHidden = 0 ORDER BY sortTitle ASC")
    fun observeAllVisible(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games ORDER BY sortTitle ASC")
    fun observeAllIncludingHidden(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE isHidden = 0 AND isFavorite = 1 ORDER BY sortTitle ASC")
    fun observeFavorites(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<GameEntity?>

    @Query("SELECT * FROM games WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): GameEntity?

    @Query("SELECT * FROM games WHERE sourceType = :sourceType")
    suspend fun getBySourceType(sourceType: String): List<GameEntity>

    @Upsert
    suspend fun upsertAll(games: List<GameEntity>)

    @Upsert
    suspend fun upsert(game: GameEntity)

    @Query(
        "UPDATE games SET isInstalled = :isInstalled, localPath = :localPath, " +
            "updatedAt = :updatedAt WHERE id = :gameId",
    )
    suspend fun updateInstallState(
        gameId: String,
        isInstalled: Boolean,
        localPath: String?,
        updatedAt: Long,
    )

    @Query("SELECT * FROM games WHERE isInstalled = 1 AND substr(localPath, 1, length(:pathPrefix)) = :pathPrefix")
    suspend fun getInstalledUnder(pathPrefix: String): List<GameEntity>

    @Transaction
    suspend fun updateInstallStatesBatch(
        updates: Map<String, String>,
        updatedAt: Long,
    ) {
        for ((gameId, localPath) in updates) {
            updateInstallState(gameId, isInstalled = true, localPath = localPath, updatedAt = updatedAt)
        }
    }

    @Query(
        "UPDATE games SET lastPlayedAt = :timestamp, playCount = playCount + 1, " +
            "playtimeSeconds = playtimeSeconds + :addedSeconds WHERE id = :gameId",
    )
    suspend fun recordPlaySession(
        gameId: String,
        timestamp: Long,
        addedSeconds: Long,
    )

    @Query("UPDATE games SET isFavorite = :favorite WHERE id = :gameId")
    suspend fun setFavorite(
        gameId: String,
        favorite: Boolean,
    )

    @Query("UPDATE games SET isHidden = :hidden WHERE id = :gameId")
    suspend fun setHidden(
        gameId: String,
        hidden: Boolean,
    )

    @Query("UPDATE games SET completionStatus = :status WHERE id = :gameId")
    suspend fun setCompletionStatus(
        gameId: String,
        status: String,
    )

    @Query("UPDATE games SET customCoverPath = :coverPath WHERE id = :gameId")
    suspend fun updateCustomCover(
        gameId: String,
        coverPath: String?,
    )

    @Query("UPDATE games SET customHeroPath = :heroPath WHERE id = :gameId")
    suspend fun updateCustomHero(
        gameId: String,
        heroPath: String?,
    )

    @Query(
        "UPDATE games SET " +
            "developer = CASE WHEN instr(editedDetails, 'developer') THEN developer ELSE COALESCE(:developer, developer) END, " +
            "publisher = CASE WHEN instr(editedDetails, 'publisher') THEN publisher ELSE COALESCE(:publisher, publisher) END, " +
            "releaseYear = CASE WHEN instr(editedDetails, 'releaseYear') THEN releaseYear ELSE COALESCE(:releaseYear, releaseYear) END, " +
            "genres = CASE WHEN instr(editedDetails, 'genres') THEN genres ELSE COALESCE(:genres, genres) END, " +
            "rating = COALESCE(:rating, rating), " +
            "clearLogoUrl = CASE WHEN instr(editedDetails, 'clearLogoUrl') THEN clearLogoUrl " +
            "ELSE COALESCE(:clearLogoUrl, clearLogoUrl) END, " +
            "screenshotUrlsJson = COALESCE(:screenshotUrlsJson, screenshotUrlsJson), " +
            "videoPreviewUrl = COALESCE(:videoPreviewUrl, videoPreviewUrl), " +
            "summary = CASE WHEN summaryEdited THEN summary ELSE COALESCE(summary, :summary) END, " +
            "updatedAt = :updatedAt WHERE id = :gameId",
    )
    suspend fun mergeScrapedMetadata(
        gameId: String,
        developer: String?,
        publisher: String?,
        releaseYear: Int?,
        genres: String?,
        rating: Float?,
        clearLogoUrl: String?,
        screenshotUrlsJson: String?,
        videoPreviewUrl: String?,
        summary: String?,
        updatedAt: Long,
    )

    @Query("UPDATE games SET raGameId = :raGameId, raHash = :raHash, raHashMatched = :raHashMatched WHERE id = :gameId")
    suspend fun updateRaMatch(
        gameId: String,
        raGameId: Int,
        raHash: String?,
        raHashMatched: Boolean,
    )

    @Query(
        "UPDATE games SET raEarnedCount = :earned, raTotalCount = :total WHERE raGameId = :raGameId",
    )
    suspend fun updateRaProgress(
        raGameId: Int,
        earned: Int,
        total: Int,
    )

    @Query("DELETE FROM games WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    /**
     * Saves a fresh listing for [sourceType]. The stored rows are read again inside the transaction, so anything the
     * user did while the listing was loading is kept. [seen] holds the rows the listing was built against.
     * Stored games the listing lacks are deleted only if [canPrune] allows it.
     */
    @Transaction
    suspend fun saveListing(
        sourceType: String,
        listed: List<GameEntity>,
        seen: Map<String, GameEntity>,
        canPrune: (GameEntity) -> Boolean,
    ) {
        val stored = getBySourceType(sourceType).associateBy { it.id }
        upsertAll(listed.map { it.mergedWithStored(stored[it.id], seen[it.id]) })
        val listedIds = listed.mapTo(HashSet(listed.size)) { it.id }
        stored.values
            .filter { it.id !in listedIds && canPrune(it) }
            .map { it.id }
            .chunked(SQLITE_BIND_CHUNK_SIZE)
            .forEach { deleteByIds(it) }
    }
}

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query(
        "SELECT * FROM download_tasks WHERE status IN " +
            "('QUEUED', 'DOWNLOADING', 'EXTRACTING', 'PAUSED') ORDER BY createdAt ASC",
    )
    fun observeActive(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getById(taskId: String): DownloadTaskEntity?

    @Query(
        "SELECT * FROM download_tasks WHERE gameId = :gameId AND status IN " +
            "('QUEUED', 'DOWNLOADING', 'EXTRACTING', 'PAUSED') LIMIT 1",
    )
    suspend fun getActiveForGame(gameId: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun getNextQueued(): DownloadTaskEntity?

    @Upsert
    suspend fun upsert(task: DownloadTaskEntity)

    @Query(
        "UPDATE download_tasks SET bytesDownloaded = :bytesDownloaded, totalBytes = :totalBytes, " +
            "etag = :etag, status = :status, updatedAt = :updatedAt WHERE taskId = :taskId",
    )
    suspend fun updateProgress(
        taskId: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        etag: String?,
        status: String,
        updatedAt: Long,
    )

    @Query(
        "UPDATE download_tasks SET status = :status, errorMessage = :errorMessage, " +
            "updatedAt = :updatedAt WHERE taskId = :taskId",
    )
    suspend fun updateStatus(
        taskId: String,
        status: String,
        errorMessage: String?,
        updatedAt: Long,
    )

    @Query("DELETE FROM download_tasks WHERE taskId = :taskId")
    suspend fun deleteById(taskId: String)

    @Query("DELETE FROM download_tasks WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinished(): Int
}

@Dao
interface SaveSyncDao {
    @Query("SELECT * FROM save_sync_states WHERE gameId = :gameId")
    fun observeForGame(gameId: String): Flow<List<SaveSyncStateEntity>>

    @Query("SELECT * FROM save_sync_states WHERE gameId = :gameId AND slot = :slot LIMIT 1")
    suspend fun getForGameSlot(
        gameId: String,
        slot: String = "autosave",
    ): SaveSyncStateEntity?

    @Query("SELECT * FROM save_sync_states WHERE pendingUpload = 1")
    suspend fun getPendingUploads(): List<SaveSyncStateEntity>

    @Query("SELECT * FROM save_sync_states WHERE conflictServerSaveId IS NOT NULL")
    fun observeConflicts(): Flow<List<SaveSyncStateEntity>>

    @Upsert
    suspend fun upsert(state: SaveSyncStateEntity)

    @Upsert
    suspend fun addPendingPlaySession(session: PendingPlaySessionEntity)

    @Query("SELECT * FROM pending_play_sessions ORDER BY startedAt")
    suspend fun getPendingPlaySessions(): List<PendingPlaySessionEntity>

    @Query("DELETE FROM pending_play_sessions WHERE id IN (:ids)")
    suspend fun deletePendingPlaySessions(ids: List<String>)
}

@Dao
interface EmulatorOverrideDao {
    @Query("SELECT * FROM emulator_overrides")
    fun observeAll(): Flow<List<EmulatorOverrideEntity>>

    @Query("SELECT * FROM emulator_overrides WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: String): EmulatorOverrideEntity?

    @Upsert
    suspend fun upsert(override: EmulatorOverrideEntity)

    @Query("DELETE FROM emulator_overrides WHERE `key` = :key")
    suspend fun deleteByKey(key: String)
}

@Dao
interface ServerConfigDao {
    @Query("SELECT * FROM server_configs")
    fun observeAll(): Flow<List<ServerConfigEntity>>

    @Query("SELECT * FROM server_configs WHERE `key` = :key LIMIT 1")
    fun observeByKey(key: String): Flow<ServerConfigEntity?>

    @Query("SELECT * FROM server_configs WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: String): ServerConfigEntity?

    @Upsert
    suspend fun upsert(config: ServerConfigEntity)
}

@Dao
interface RetroAchievementDao {
    @Query("SELECT * FROM retro_achievements WHERE raGameId = :raGameId ORDER BY displayOrder ASC")
    fun observeForGame(raGameId: Int): Flow<List<RetroAchievementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceForGame(items: List<RetroAchievementEntity>)

    @Query("DELETE FROM retro_achievements WHERE raGameId = :raGameId")
    suspend fun deleteForGame(raGameId: Int)
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY name ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collection_games")
    fun observeAllMemberships(): Flow<List<CollectionGameCrossRef>>

    @Upsert
    suspend fun upsertCollection(entity: CollectionEntity)

    @Query("UPDATE collections SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameCollection(
        id: String,
        name: String,
        updatedAt: Long,
    )

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: String)

    @Query("DELETE FROM collection_games WHERE collectionId = :collectionId")
    suspend fun deleteCollectionGames(collectionId: String)

    @Upsert
    suspend fun addGameToCollection(ref: CollectionGameCrossRef)

    @Query("DELETE FROM collection_games WHERE collectionId = :collectionId AND gameId = :gameId")
    suspend fun removeGameFromCollection(
        collectionId: String,
        gameId: String,
    )

    @Query("SELECT COUNT(*) FROM collection_games WHERE collectionId = :collectionId AND gameId = :gameId")
    suspend fun isGameInCollection(
        collectionId: String,
        gameId: String,
    ): Int
}

@Dao
interface PlaySessionDao {
    @Query("SELECT * FROM play_sessions ORDER BY startedAtMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<PlaySessionEntity>>

    @Query("SELECT * FROM play_sessions WHERE startedAtMs >= :sinceMs ORDER BY startedAtMs DESC")
    fun observeSince(sinceMs: Long): Flow<List<PlaySessionEntity>>

    @Query("SELECT * FROM play_sessions WHERE gameId = :gameId ORDER BY startedAtMs DESC")
    suspend fun getForGame(gameId: String): List<PlaySessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: PlaySessionEntity)

    @Query("DELETE FROM play_sessions WHERE gameId = :gameId")
    suspend fun deleteForGame(gameId: String)
}

@Dao
interface RomRootDao {
    @Query("SELECT * FROM rom_roots ORDER BY isPrimary DESC, label ASC")
    fun observeAll(): Flow<List<RomRootEntity>>

    @Query("SELECT * FROM rom_roots ORDER BY isPrimary DESC, label ASC")
    suspend fun getAll(): List<RomRootEntity>

    @Upsert
    suspend fun upsert(root: RomRootEntity)

    @Query("UPDATE rom_roots SET lastScannedAtMs = :scannedAtMs WHERE id = :id")
    suspend fun updateLastScanned(
        id: String,
        scannedAtMs: Long,
    )

    @Query("DELETE FROM rom_roots WHERE id = :id")
    suspend fun deleteById(id: String)
}
