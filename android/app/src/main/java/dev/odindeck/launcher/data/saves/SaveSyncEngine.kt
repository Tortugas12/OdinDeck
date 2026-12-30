package dev.odindeck.launcher.data.saves

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SaveStorageAdapter
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.SaveSyncStateEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.NegotiateSaveDecision
import dev.odindeck.launcher.data.romm.NegotiateSaveItem
import dev.odindeck.launcher.data.romm.NegotiateSyncRequest
import dev.odindeck.launcher.data.romm.PlaySessionReport
import dev.odindeck.launcher.data.romm.RegisterDeviceRequest
import dev.odindeck.launcher.data.romm.RommApiService
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSaveDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

enum class ConflictResolution {
    KEEP_LOCAL,
    USE_SERVER,
    BACKUP_BOTH_KEEP_LOCAL,
}

enum class SyncDirection {
    BIDIRECTIONAL,
    PULL_PRE_LAUNCH,
    PUSH_POST_EXIT,
}

@Immutable
data class SaveConflict(
    val gameId: String,
    val romId: Long,
    val slot: String,
    val localFilePath: String,
    val emulatorId: String,
    val serverSaveId: Long?,
    val serverUpdatedAt: String?,
)

sealed interface SaveSyncOutcome {
    data object UpToDate : SaveSyncOutcome

    data class Uploaded(
        val saveId: Long,
    ) : SaveSyncOutcome

    data class Downloaded(
        val saveId: Long,
    ) : SaveSyncOutcome

    data class ConflictDetected(
        val conflict: SaveConflict,
    ) : SaveSyncOutcome

    data class QueuedOffline(
        val reason: String,
    ) : SaveSyncOutcome

    data class BlockedByHardcore(
        val reason: String,
    ) : SaveSyncOutcome

    data class Failed(
        val message: String,
    ) : SaveSyncOutcome
}

@Singleton
class SaveSyncEngine
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val authManager: RommAuthManager,
        private val serverConfigDao: ServerConfigDao,
        private val saveSyncDao: SaveSyncDao,
        private val storageRouter: SaveStorageRouter,
        private val backupManager: SaveBackupManager,
        private val discoveryService: SaveDiscoveryService,
    ) {
        private data class SyncContext(
            val service: RommApiService,
            val authHeader: String,
            val deviceId: String,
            val sessionId: String,
            val gameId: String,
            val romId: Long,
            val slot: String,
            val emulatorId: String,
            val localFilePath: String,
            val allowRoot: Boolean,
            val allowShizuku: Boolean,
        )

        private val playSessions = PlaySessionReporter(saveSyncDao)
        private val _activeConflict = MutableStateFlow<SaveConflict?>(null)
        val activeConflict: StateFlow<SaveConflict?> = _activeConflict.asStateFlow()

        fun backupsRootDir(): File = File(context.filesDir, "save_backups")

        suspend fun bootstrapAndSyncGame(
            game: GameItem,
            direction: SyncDirection = SyncDirection.BIDIRECTIONAL,
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
            isRaHardcoreActive: Boolean = false,
            playSession: PlaySessionReport? = null,
        ): SaveSyncOutcome {
            if (game.sourceType != SourceType.ROMM) {
                return SaveSyncOutcome.Failed("Cloud save sync is only available for RomM games.")
            }
            val romId =
                game.remoteId.toLongOrNull()
                    ?: return SaveSyncOutcome.Failed("Invalid RomM ID for ${game.title}.")
            if (direction != SyncDirection.PULL_PRE_LAUNCH) playSession?.let { playSessions.remember(it) }
            val discovered =
                discoveryService.discoverSaveForGame(game, allowRoot, allowShizuku)
                    ?: saveSyncDao.getForGameSlot(game.id, DEFAULT_SLOT)?.takeIf { it.localFilePath.isNotBlank() }?.let {
                        DiscoveredSave(
                            emulatorId = it.emulatorId,
                            localFilePath = it.localFilePath,
                            slot = it.slot,
                            isNewlyDiscovered = false,
                        )
                    }
                    ?: return SaveSyncOutcome.Failed(
                        "No save path discovered for ${game.title}. Launch once or set a custom save folder.",
                    )
            return syncGameSave(
                gameId = game.id,
                romId = romId,
                emulatorId = discovered.emulatorId,
                localFilePath = discovered.localFilePath,
                slot = discovered.slot,
                allowRoot = allowRoot,
                allowShizuku = allowShizuku,
                isRaHardcoreActive = isRaHardcoreActive,
            )
        }

        suspend fun syncGameSave(
            gameId: String,
            romId: Long,
            emulatorId: String,
            localFilePath: String,
            slot: String = DEFAULT_SLOT,
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
            isRaHardcoreActive: Boolean = false,
            playSession: PlaySessionReport? = null,
        ): SaveSyncOutcome {
            playSession?.let { playSessions.remember(it) }
            val resolvedSlot = slot.ifBlank { DEFAULT_SLOT }
            val adapter =
                storageRouter.resolveAdapter(localFilePath, allowRoot, allowShizuku)
                    ?: return SaveSyncOutcome.Failed(
                        "Android/data save directory is locked. Enable Root or Shizuku in Settings, or use a shared save folder.",
                    )

            val localBytes = adapter.readBytes(localFilePath)
            val localMd5 = localBytes?.let(backupManager::md5Hex).orEmpty()
            val config = serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
            val token = authManager.getStoredToken()
            val candidates = if (config != null) authManager.resolveCandidateBaseUrls(config) else emptyList()

            if (config == null || candidates.isEmpty() || token.isNullOrBlank()) {
                return queueOfflineSave(gameId, romId, resolvedSlot, emulatorId, localFilePath, localMd5, "RomM offline")
            }

            val authHeader = authManager.buildBearerHeader(token)
            val req =
                SyncRequest(
                    gameId = gameId,
                    romId = romId,
                    slot = resolvedSlot,
                    emulatorId = emulatorId,
                    localFilePath = localFilePath,
                    localBytes = localBytes,
                    localMd5 = localMd5,
                    allowRoot = allowRoot,
                    allowShizuku = allowShizuku,
                    isRaHardcoreActive = isRaHardcoreActive,
                )

            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, config.trustSelfSignedCerts)
                        runNegotiatedSync(service, candidate, authHeader, config, adapter, req)
                    }
                if (attempt.isSuccess) return attempt.getOrThrow()
                lastError = attempt.exceptionOrNull()
            }
            return queueOfflineSave(
                gameId,
                romId,
                resolvedSlot,
                emulatorId,
                localFilePath,
                localMd5,
                lastError?.let { ErrorUnwrapper.unwrap(it).message } ?: "RomM offline",
            )
        }

        /** Closes the question without touching either save. The next sync of this game raises it again. */
        fun postponeConflict() {
            _activeConflict.value = null
        }

        suspend fun resolveConflict(
            conflict: SaveConflict,
            resolution: ConflictResolution,
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
        ): SaveSyncOutcome {
            val adapter = storageRouter.resolveAdapter(conflict.localFilePath, allowRoot, allowShizuku)
            val config = serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
            val token = authManager.getStoredToken()
            val candidates = if (config != null) authManager.resolveCandidateBaseUrls(config) else emptyList()
            if (adapter == null || config == null) {
                return SaveSyncOutcome.Failed("Save sync prerequisites unavailable.")
            }
            if (candidates.isEmpty() || token.isNullOrBlank()) {
                return SaveSyncOutcome.Failed("Save sync prerequisites unavailable.")
            }

            val authHeader = authManager.buildBearerHeader(token)
            var lastError: Throwable? = null
            for (candidate in candidates) {
                val attempt =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, config.trustSelfSignedCerts)
                        val deviceId = ensureDeviceRegistered(service, authHeader, config)
                        val ctx =
                            SyncContext(
                                service = service,
                                authHeader = authHeader,
                                deviceId = deviceId,
                                sessionId = "resolve-${System.currentTimeMillis()}",
                                gameId = conflict.gameId,
                                romId = conflict.romId,
                                slot = conflict.slot,
                                emulatorId = conflict.emulatorId,
                                localFilePath = conflict.localFilePath,
                                allowRoot = allowRoot,
                                allowShizuku = allowShizuku,
                            )
                        executeConflictResolution(ctx, adapter, resolution, conflict.serverSaveId)
                    }
                if (attempt.isSuccess) {
                    val outcome = attempt.getOrThrow()
                    // Anything else means the two saves still differ, so the choice stays open.
                    if (outcome is SaveSyncOutcome.Uploaded || outcome is SaveSyncOutcome.Downloaded) {
                        _activeConflict.value = null
                    }
                    return outcome
                }
                lastError = attempt.exceptionOrNull()
            }
            return SaveSyncOutcome.Failed(lastError?.let { ErrorUnwrapper.unwrap(it).message } ?: "Could not reach RomM server.")
        }

        private suspend fun executeConflictResolution(
            ctx: SyncContext,
            adapter: SaveStorageAdapter,
            resolution: ConflictResolution,
            serverSaveId: Long?,
        ): SaveSyncOutcome =
            when (resolution) {
                ConflictResolution.KEEP_LOCAL -> resolveKeepLocal(ctx, adapter, backupServerCopy = false, serverSaveId)
                ConflictResolution.BACKUP_BOTH_KEEP_LOCAL ->
                    resolveKeepLocal(ctx, adapter, backupServerCopy = true, serverSaveId)
                ConflictResolution.USE_SERVER -> {
                    val saveId = serverSaveId ?: findServerSaveId(ctx)
                    if (saveId == null) {
                        SaveSyncOutcome.Failed("Couldn't find the server's save. Nothing was changed.")
                    } else {
                        downloadAndApplySave(
                            ctx = ctx,
                            saveId = saveId,
                            expectedMd5 = null,
                            existingLocalBytes = adapter.readBytes(ctx.localFilePath),
                        )
                    }
                }
            }

        suspend fun flushPendingUploads(
            allowRoot: Boolean = false,
            allowShizuku: Boolean = false,
        ): Int {
            val pending = saveSyncDao.getPendingUploads()
            var syncedCount = 0
            for (item in pending) {
                val outcome =
                    syncGameSave(
                        gameId = item.gameId,
                        romId = item.romId,
                        emulatorId = item.emulatorId,
                        localFilePath = item.localFilePath,
                        slot = item.slot,
                        allowRoot = allowRoot,
                        allowShizuku = allowShizuku,
                    )
                if (outcome is SaveSyncOutcome.Uploaded || outcome is SaveSyncOutcome.UpToDate) {
                    syncedCount++
                }
            }
            sendWaitingPlaySessions()
            return syncedCount
        }

        private data class SyncRequest(
            val gameId: String,
            val romId: Long,
            val slot: String,
            val emulatorId: String,
            val localFilePath: String,
            val localBytes: ByteArray?,
            val localMd5: String,
            val allowRoot: Boolean,
            val allowShizuku: Boolean,
            val isRaHardcoreActive: Boolean,
        )

        private suspend fun runNegotiatedSync(
            service: RommApiService,
            activeBaseUrl: String,
            authHeader: String,
            config: ServerConfigEntity,
            adapter: SaveStorageAdapter,
            req: SyncRequest,
        ): SaveSyncOutcome {
            val deviceId = ensureDeviceRegistered(service, authHeader, config)
            val updatedAtIso =
                Instant
                    .ofEpochMilli(
                        adapter.lastModified(req.localFilePath).takeIf { it > 0L } ?: System.currentTimeMillis(),
                    ).toString()

            val negotiateResp =
                service.negotiateSync(
                    authHeader = authHeader,
                    request =
                        NegotiateSyncRequest(
                            deviceId = deviceId,
                            saves =
                                listOf(
                                    NegotiateSaveItem(
                                        romId = req.romId,
                                        fileName = File(req.localFilePath).name,
                                        slot = req.slot,
                                        emulator = req.emulatorId,
                                        contentHash = req.localMd5,
                                        updatedAt = updatedAtIso,
                                        fileSizeBytes = req.localBytes?.size?.toLong() ?: 0L,
                                    ),
                                ),
                        ),
                )
            if (!negotiateResp.isSuccessful || negotiateResp.body() == null) {
                authManager.verifyAuthAfterHttpError(activeBaseUrl, negotiateResp.code(), config.trustSelfSignedCerts)
                return queueOfflineSave(
                    req.gameId,
                    req.romId,
                    req.slot,
                    req.emulatorId,
                    req.localFilePath,
                    req.localMd5,
                    ErrorUnwrapper.mapHttpCode(negotiateResp.code()).message,
                )
            }

            val body = negotiateResp.body()!!
            val decision = body.decisions.firstOrNull { it.romId == req.romId }
            if (decision == null) {
                playSessions.completeSync(service, authHeader, deviceId, body.sessionId)
                return SaveSyncOutcome.UpToDate
            }
            val ctx =
                SyncContext(
                    service = service,
                    authHeader = authHeader,
                    deviceId = deviceId,
                    sessionId = body.sessionId,
                    gameId = req.gameId,
                    romId = req.romId,
                    slot = req.slot,
                    emulatorId = req.emulatorId,
                    localFilePath = req.localFilePath,
                    allowRoot = req.allowRoot,
                    allowShizuku = req.allowShizuku,
                )
            val outcome = executeDecision(ctx, decision, req.localBytes, req.localMd5, req.isRaHardcoreActive)
            playSessions.completeSync(service, authHeader, deviceId, body.sessionId)
            return outcome
        }

        /** For games without a save to sync: a sync with no saves in it, only to hand over play time. */
        private suspend fun sendWaitingPlaySessions() {
            if (!playSessions.hasWaiting()) return
            val config = serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) ?: return
            val token = authManager.getStoredToken().takeUnless { it.isNullOrBlank() } ?: return
            val authHeader = authManager.buildBearerHeader(token)
            for (candidate in authManager.resolveCandidateBaseUrls(config)) {
                val sent =
                    runCatchingCancellable {
                        val service = authManager.createService(candidate, config.trustSelfSignedCerts)
                        val deviceId = ensureDeviceRegistered(service, authHeader, config)
                        val session = service.negotiateSync(authHeader, NegotiateSyncRequest(deviceId, emptyList())).body()
                        if (session != null) playSessions.completeSync(service, authHeader, deviceId, session.sessionId)
                    }
                if (sent.isSuccess) return
            }
        }

        private suspend fun resolveKeepLocal(
            ctx: SyncContext,
            adapter: SaveStorageAdapter,
            backupServerCopy: Boolean,
            serverSaveId: Long?,
        ): SaveSyncOutcome {
            val localBytes =
                adapter.readBytes(ctx.localFilePath)
                    ?: return SaveSyncOutcome.Failed("Local save file missing.")
            backupManager.createRollingBackup(
                backupsRootDir(),
                ctx.romId,
                File(ctx.localFilePath).name,
                localBytes,
            )
            if (backupServerCopy && !backupServerSave(ctx, serverSaveId ?: findServerSaveId(ctx))) {
                return SaveSyncOutcome.Failed("Couldn't back up the server's save, so it wasn't replaced. Try again.")
            }
            return uploadWithOverwrite(ctx, localBytes, overwrite = true)
        }

        private suspend fun backupServerSave(
            ctx: SyncContext,
            serverSaveId: Long?,
        ): Boolean {
            if (serverSaveId == null) return false
            val resp =
                ctx.service.downloadSaveContent(
                    ctx.authHeader,
                    serverSaveId,
                    ctx.deviceId,
                    ctx.sessionId,
                    optimistic = false,
                )
            val serverBytes = resp.body()?.takeIf { resp.isSuccessful }?.bytes() ?: return false
            backupManager.createRollingBackup(
                backupsRootDir(),
                ctx.romId,
                "server_${File(ctx.localFilePath).name}",
                serverBytes,
                timestampMs = System.currentTimeMillis() + 1L,
            )
            return true
        }

        /** A rejected upload (HTTP 409) doesn't say which save it clashed with, so ask for the newest one in this slot. */
        private suspend fun findServerSaveId(ctx: SyncContext): Long? {
            val resp = ctx.service.getSaves(ctx.authHeader, ctx.romId, ctx.slot, ctx.deviceId)
            if (!resp.isSuccessful) return null
            return resp
                .body()
                .orEmpty()
                .filter { it.slot == ctx.slot }
                .maxWithOrNull(compareBy<RommSaveDto> { it.updatedAt.orEmpty() }.thenBy { it.id })
                ?.id
        }

        private suspend fun executeDecision(
            ctx: SyncContext,
            decision: NegotiateSaveDecision,
            localBytes: ByteArray?,
            localMd5: String,
            isRaHardcoreActive: Boolean,
        ): SaveSyncOutcome =
            when (decision.action.lowercase()) {
                "upload" -> {
                    if (localBytes == null) {
                        SaveSyncOutcome.UpToDate
                    } else {
                        backupManager.createRollingBackup(
                            backupsRootDir(),
                            ctx.romId,
                            File(ctx.localFilePath).name,
                            localBytes,
                        )
                        uploadWithOverwrite(ctx, localBytes, overwrite = false)
                    }
                }
                "download" -> {
                    when {
                        isRaHardcoreActive ->
                            SaveSyncOutcome.BlockedByHardcore(
                                "RetroAchievements Hardcore mode is enabled; automatic save overwrite paused.",
                            )
                        decision.saveId == null -> SaveSyncOutcome.Failed("Server omitted save_id.")
                        else -> downloadAndApplySave(ctx, decision.saveId, decision.serverHash, localBytes)
                    }
                }
                "conflict" -> emitConflictState(ctx, localMd5, decision.saveId, decision.serverUpdatedAt)
                else -> {
                    saveSyncDao.upsert(
                        SaveSyncStateEntity(
                            id = "${ctx.gameId}:${ctx.slot}",
                            gameId = ctx.gameId,
                            romId = ctx.romId,
                            slot = ctx.slot,
                            emulatorId = ctx.emulatorId,
                            localFilePath = ctx.localFilePath,
                            localMd5 = localMd5,
                            remoteSaveId = decision.saveId,
                            remoteMd5 = decision.serverHash,
                            lastSyncedAt = System.currentTimeMillis(),
                            pendingUpload = false,
                            lastStatus = "UP_TO_DATE",
                        ),
                    )
                    SaveSyncOutcome.UpToDate
                }
            }

        private suspend fun uploadWithOverwrite(
            ctx: SyncContext,
            bytes: ByteArray,
            overwrite: Boolean,
        ): SaveSyncOutcome {
            val md5 = backupManager.md5Hex(bytes)
            val part =
                MultipartBody.Part.createFormData(
                    name = "saveFile",
                    filename = File(ctx.localFilePath).name,
                    body = bytes.toRequestBody("application/octet-stream".toMediaType()),
                )
            val resp =
                ctx.service.uploadSave(
                    authHeader = ctx.authHeader,
                    romId = ctx.romId,
                    slot = ctx.slot,
                    deviceId = ctx.deviceId,
                    sessionId = ctx.sessionId,
                    contentHash = md5,
                    overwrite = overwrite,
                    autoCleanup = true,
                    autoCleanupLimit = 10,
                    saveFile = part,
                )
            if (resp.code() == 409) {
                return emitConflictState(ctx, md5, null, null)
            }
            val uploaded = resp.body()
            if (!resp.isSuccessful || uploaded == null) {
                val error = ErrorUnwrapper.mapHttpCode(resp.code())
                // A failed answer to a conflict stays an open conflict; only an ordinary upload waits its turn.
                if (overwrite || !(error.isRetryable || resp.isSuccessful)) return SaveSyncOutcome.Failed(error.message)
                return queueOfflineSave(ctx.gameId, ctx.romId, ctx.slot, ctx.emulatorId, ctx.localFilePath, md5, error.message)
            }
            saveSyncDao.upsert(
                SaveSyncStateEntity(
                    id = "${ctx.gameId}:${ctx.slot}",
                    gameId = ctx.gameId,
                    romId = ctx.romId,
                    slot = ctx.slot,
                    emulatorId = ctx.emulatorId,
                    localFilePath = ctx.localFilePath,
                    localMd5 = md5,
                    remoteSaveId = uploaded.id,
                    remoteMd5 = md5,
                    lastSyncedAt = System.currentTimeMillis(),
                    pendingUpload = false,
                    lastStatus = "UPLOADED",
                ),
            )
            return SaveSyncOutcome.Uploaded(uploaded.id)
        }

        private suspend fun downloadAndApplySave(
            ctx: SyncContext,
            saveId: Long,
            expectedMd5: String?,
            existingLocalBytes: ByteArray?,
        ): SaveSyncOutcome {
            val adapter =
                storageRouter.resolveAdapter(ctx.localFilePath, ctx.allowRoot, ctx.allowShizuku)
                    ?: return SaveSyncOutcome.Failed("Save storage adapter unavailable.")
            val resp =
                ctx.service.downloadSaveContent(
                    ctx.authHeader,
                    saveId,
                    ctx.deviceId,
                    ctx.sessionId,
                    optimistic = false,
                )
            if (!resp.isSuccessful || resp.body() == null) {
                return SaveSyncOutcome.Failed(ErrorUnwrapper.mapHttpCode(resp.code()).message)
            }
            val downloadedBytes = resp.body()!!.bytes()
            val actualMd5 = backupManager.md5Hex(downloadedBytes)
            if (!expectedMd5.isNullOrBlank() && !actualMd5.equals(expectedMd5, ignoreCase = true)) {
                return SaveSyncOutcome.Failed("Downloaded save MD5 checksum mismatch; local save untouched.")
            }
            if (existingLocalBytes != null) {
                backupManager.createRollingBackup(
                    backupsRootDir(),
                    ctx.romId,
                    File(ctx.localFilePath).name,
                    existingLocalBytes,
                )
            }
            if (!adapter.writeBytesAtomically(ctx.localFilePath, downloadedBytes)) {
                return SaveSyncOutcome.Failed("Failed to write downloaded save atomically.")
            }
            ctx.service.acknowledgeSaveDownloaded(ctx.authHeader, saveId, ctx.deviceId, ctx.sessionId)
            saveSyncDao.upsert(
                SaveSyncStateEntity(
                    id = "${ctx.gameId}:${ctx.slot}",
                    gameId = ctx.gameId,
                    romId = ctx.romId,
                    slot = ctx.slot,
                    emulatorId = ctx.emulatorId,
                    localFilePath = ctx.localFilePath,
                    localMd5 = actualMd5,
                    remoteSaveId = saveId,
                    remoteMd5 = actualMd5,
                    lastSyncedAt = System.currentTimeMillis(),
                    pendingUpload = false,
                    lastStatus = "DOWNLOADED",
                ),
            )
            return SaveSyncOutcome.Downloaded(saveId)
        }

        private suspend fun emitConflictState(
            ctx: SyncContext,
            localMd5: String,
            serverSaveId: Long?,
            serverUpdatedAt: String?,
        ): SaveSyncOutcome {
            val conflict =
                SaveConflict(
                    gameId = ctx.gameId,
                    romId = ctx.romId,
                    slot = ctx.slot,
                    localFilePath = ctx.localFilePath,
                    emulatorId = ctx.emulatorId,
                    serverSaveId = serverSaveId,
                    serverUpdatedAt = serverUpdatedAt,
                )
            _activeConflict.value = conflict
            saveSyncDao.upsert(
                SaveSyncStateEntity(
                    id = "${ctx.gameId}:${ctx.slot}",
                    gameId = ctx.gameId,
                    romId = ctx.romId,
                    slot = ctx.slot,
                    emulatorId = ctx.emulatorId,
                    localFilePath = ctx.localFilePath,
                    localMd5 = localMd5,
                    conflictServerSaveId = serverSaveId,
                    conflictServerUpdatedAt = serverUpdatedAt,
                    pendingUpload = false,
                    lastStatus = "CONFLICT",
                ),
            )
            return SaveSyncOutcome.ConflictDetected(conflict)
        }

        private suspend fun queueOfflineSave(
            gameId: String,
            romId: Long,
            slot: String,
            emulatorId: String,
            localFilePath: String,
            localMd5: String,
            reason: String,
        ): SaveSyncOutcome {
            saveSyncDao.upsert(
                SaveSyncStateEntity(
                    id = "$gameId:$slot",
                    gameId = gameId,
                    romId = romId,
                    slot = slot,
                    emulatorId = emulatorId,
                    localFilePath = localFilePath,
                    localMd5 = localMd5,
                    pendingUpload = true,
                    lastStatus = "QUEUED_OFFLINE",
                    lastError = reason,
                ),
            )
            return SaveSyncOutcome.QueuedOffline(reason)
        }

        private suspend fun ensureDeviceRegistered(
            service: RommApiService,
            authHeader: String,
            config: ServerConfigEntity,
        ): String {
            if (config.deviceId.isNotBlank()) return config.deviceId
            val deviceName = "${BrandConfig.appName}-${Build.MODEL ?: "Handheld"}"
            val resp =
                service.registerDevice(
                    authHeader = authHeader,
                    request =
                        RegisterDeviceRequest(
                            name = deviceName,
                            platform = "android",
                            syncMode = "api",
                            client = BrandConfig.appName,
                        ),
                )
            val registeredId =
                resp.body()?.id?.takeIf { it.isNotBlank() }
                    ?: error("Failed to register device with RomM (${resp.code()}).")
            serverConfigDao.upsert(config.copy(deviceId = registeredId, updatedAt = System.currentTimeMillis()))
            return registeredId
        }

        companion object {
            const val DEFAULT_SLOT = "autosave"
        }
    }
