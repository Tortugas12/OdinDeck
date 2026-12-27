package dev.odindeck.launcher.data.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.romm.PlaySessionReport
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.saves.SyncDirection
import kotlinx.coroutines.flow.first
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

private val Context.sessionDataStore by preferencesDataStore(name = "odindeck_active_session")

data class ActivePlaySession(
    val gameId: String,
    val remoteId: String,
    val title: String,
    val platformSlug: String,
    val sourceType: SourceType,
    val startedAtMs: Long,
)

data class CompletedPlaySession(
    val gameId: String,
    val title: String,
    val elapsedSeconds: Long,
    val triggeredSaveSync: Boolean,
)

/**
 * Tracks real gameplay duration across emulator/Artemis handoffs using DataStore so sessions
 * survive process death, then records elapsed time and triggers post-exit RomM save sync on resume.
 */
@Singleton
class PlaySessionTracker
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val gameDao: GameDao,
        private val saveSyncDao: SaveSyncDao,
        private val saveSyncEngine: SaveSyncEngine,
    ) {
        private val keyGameId = stringPreferencesKey("active_game_id")
        private val keyRemoteId = stringPreferencesKey("active_remote_id")
        private val keyTitle = stringPreferencesKey("active_title")
        private val keyPlatformSlug = stringPreferencesKey("active_platform_slug")
        private val keySourceType = stringPreferencesKey("active_source_type")
        private val keyStartedAt = longPreferencesKey("active_started_at")

        suspend fun startSession(
            game: GameItem,
            startedAtMs: Long = System.currentTimeMillis(),
        ) {
            context.sessionDataStore.edit { prefs ->
                prefs[keyGameId] = game.id
                prefs[keyRemoteId] = game.remoteId
                prefs[keyTitle] = game.title
                prefs[keyPlatformSlug] = game.platformSlug
                prefs[keySourceType] = game.sourceType.name
                prefs[keyStartedAt] = startedAtMs
            }
        }

        suspend fun finishSessionOnResume(
            nowMs: Long = System.currentTimeMillis(),
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
            isRaHardcoreActive: Boolean = false,
        ): CompletedPlaySession? {
            val active = consumeActiveSession() ?: return null
            return finalizeSession(active, nowMs, allowRoot, allowShizuku, isRaHardcoreActive)
        }

        internal suspend fun finalizeSession(
            active: ActivePlaySession,
            nowMs: Long,
            allowRoot: Boolean,
            allowShizuku: Boolean,
            isRaHardcoreActive: Boolean,
        ): CompletedPlaySession? {
            val elapsedSeconds = computeBoundedSessionSeconds(active.startedAtMs, nowMs)
            if (elapsedSeconds <= 0L) return null

            gameDao.recordPlaySession(
                gameId = active.gameId,
                timestamp = nowMs,
                addedSeconds = elapsedSeconds,
            )

            val syncedSaves =
                if (active.sourceType == SourceType.ROMM) {
                    syncPostExitRommSave(active, nowMs, elapsedSeconds, allowRoot, allowShizuku, isRaHardcoreActive)
                } else {
                    false
                }

            return CompletedPlaySession(
                gameId = active.gameId,
                title = active.title,
                elapsedSeconds = elapsedSeconds,
                triggeredSaveSync = syncedSaves,
            )
        }

        private suspend fun syncPostExitRommSave(
            active: ActivePlaySession,
            nowMs: Long,
            elapsedSeconds: Long,
            allowRoot: Boolean,
            allowShizuku: Boolean,
            isRaHardcoreActive: Boolean,
        ): Boolean {
            val romId = active.remoteId.toLongOrNull() ?: return false
            val report =
                PlaySessionReport(
                    romId = romId,
                    startedAt = Instant.ofEpochMilli(active.startedAtMs).toString(),
                    endedAt = Instant.ofEpochMilli(nowMs).toString(),
                    durationSeconds = elapsedSeconds,
                )
            val saveState = saveSyncDao.getForGameSlot(active.gameId, SaveSyncEngine.DEFAULT_SLOT)
            if (saveState != null && saveState.localFilePath.isNotBlank()) {
                saveSyncEngine.syncGameSave(
                    gameId = active.gameId,
                    romId = romId,
                    emulatorId = saveState.emulatorId,
                    localFilePath = saveState.localFilePath,
                    slot = saveState.slot,
                    allowRoot = allowRoot,
                    allowShizuku = allowShizuku,
                    isRaHardcoreActive = isRaHardcoreActive,
                    playSession = report,
                )
                return true
            }
            val game = gameDao.getById(active.gameId)?.toDomain() ?: return false
            saveSyncEngine.bootstrapAndSyncGame(
                game = game,
                direction = SyncDirection.PUSH_POST_EXIT,
                allowRoot = allowRoot,
                allowShizuku = allowShizuku,
                isRaHardcoreActive = isRaHardcoreActive,
                playSession = report,
            )
            return true
        }

        private suspend fun consumeActiveSession(): ActivePlaySession? {
            val prefs = context.sessionDataStore.data.first()
            val gameId = prefs[keyGameId]?.takeIf { it.isNotBlank() } ?: return null
            val startedAt = prefs[keyStartedAt] ?: return null
            val session =
                ActivePlaySession(
                    gameId = gameId,
                    remoteId = prefs[keyRemoteId].orEmpty(),
                    title = prefs[keyTitle].orEmpty(),
                    platformSlug = prefs[keyPlatformSlug].orEmpty(),
                    sourceType =
                        runCatching { SourceType.valueOf(prefs[keySourceType].orEmpty()) }
                            .getOrDefault(SourceType.ROMM),
                    startedAtMs = startedAt,
                )
            context.sessionDataStore.edit { it.clear() }
            return session
        }

        companion object {
            const val MIN_SESSION_SECONDS = 5L
            const val MAX_SESSION_SECONDS = 12L * 3600L // 12h cap against overnight sleep inflation

            fun computeBoundedSessionSeconds(
                startedAtMs: Long,
                endedAtMs: Long,
            ): Long {
                if (endedAtMs <= startedAtMs) return 0L
                val rawSeconds = (endedAtMs - startedAtMs) / 1000L
                return when {
                    rawSeconds < MIN_SESSION_SECONDS -> 0L
                    rawSeconds > MAX_SESSION_SECONDS -> MAX_SESSION_SECONDS
                    else -> rawSeconds
                }
            }
        }
    }
