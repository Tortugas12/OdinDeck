package dev.odindeck.launcher.data.jellyfin.offline

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic JSON manifest repository for Jellyfin offline downloads, local playback resume
 * positions, and pending server sync-back items.
 * Stored under filesDir/jellyfin_offline/index.json so zero Room schema migration is required.
 * Disconnecting from Jellyfin never wipes downloaded files or local resume positions.
 */
@Singleton
class JellyfinOfflineStore(
    private val storageDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(File(context.filesDir, DEFAULT_DIR_NAME))

    private val mutex = Mutex()
    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    private val indexFile: File
        get() = File(storageDir, INDEX_FILE_NAME)
    private val tempFile: File
        get() = File(storageDir, "$INDEX_FILE_NAME.tmp")

    private val _manifest = MutableStateFlow(readFromDisk())
    val manifest: StateFlow<JellyfinOfflineManifest> = _manifest.asStateFlow()

    suspend fun upsertDownload(record: JellyfinOfflineDownloadRecord) {
        updateManifest { current ->
            val updated = current.downloads.filterNot { it.id == record.id } + record
            current.copy(downloads = updated.sortedByDescending { it.createdAt })
        }
    }

    suspend fun getDownload(id: String): JellyfinOfflineDownloadRecord? =
        mutex.withLock {
            _manifest.value.downloads.firstOrNull {
                it.id ==
                    id
            }
        }

    suspend fun updateDownloadProgress(
        id: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
    ) {
        updateManifest { current ->
            val now = clock()
            val updated =
                current.downloads.map { item ->
                    if (item.id == id) {
                        item.copy(
                            bytesDownloaded = bytesDownloaded,
                            totalBytes = if (totalBytes > 0L) totalBytes else item.totalBytes,
                            speedBytesPerSec = speedBytesPerSec,
                            status = JellyfinOfflineDownloadStatus.DOWNLOADING,
                            updatedAt = now,
                        )
                    } else {
                        item
                    }
                }
            current.copy(downloads = updated)
        }
    }

    suspend fun updateDownloadStatus(
        id: String,
        status: JellyfinOfflineDownloadStatus,
        errorMessage: String? = null,
        documentUri: String? = null,
        bytesDownloaded: Long? = null,
        totalBytes: Long? = null,
    ) {
        updateManifest { current ->
            val now = clock()
            val updated =
                current.downloads.map { item ->
                    if (item.id == id) {
                        item.copy(
                            status = status,
                            errorMessage = errorMessage,
                            documentUri = documentUri ?: item.documentUri,
                            bytesDownloaded = bytesDownloaded ?: item.bytesDownloaded,
                            totalBytes = totalBytes?.takeIf { it > 0L } ?: item.totalBytes,
                            speedBytesPerSec = 0L,
                            updatedAt = now,
                        )
                    } else {
                        item
                    }
                }
            current.copy(downloads = updated)
        }
    }

    suspend fun removeDownload(id: String): JellyfinOfflineDownloadRecord? {
        var removed: JellyfinOfflineDownloadRecord? = null
        updateManifest { current ->
            removed = current.downloads.firstOrNull { it.id == id }
            current.copy(downloads = current.downloads.filterNot { it.id == id })
        }
        return removed
    }

    suspend fun clearFinishedDownloads() {
        val terminal =
            setOf(
                JellyfinOfflineDownloadStatus.COMPLETED,
                JellyfinOfflineDownloadStatus.FAILED,
                JellyfinOfflineDownloadStatus.CANCELLED,
            )
        updateManifest { current ->
            current.copy(downloads = current.downloads.filterNot { it.status in terminal })
        }
    }

    suspend fun saveLocalResume(
        itemId: String,
        positionMs: Long,
        durationMs: Long = 0L,
        isPlayed: Boolean = false,
        enqueueServerSync: Boolean = true,
    ) {
        updateManifest { current ->
            val now = clock()
            val computedPlayed =
                isPlayed || (durationMs > 0L && positionMs >= (durationMs * WATCHED_THRESHOLD_RATIO).toLong())
            val record =
                JellyfinLocalResumeRecord(
                    itemId = itemId,
                    positionMs = positionMs.coerceAtLeast(0L),
                    durationMs = durationMs.coerceAtLeast(0L),
                    isPlayed = computedPlayed,
                    updatedAt = now,
                    syncedToServer = !enqueueServerSync,
                )
            val updatedResume = current.resumeByItemId + (itemId to record)
            val updatedPending =
                if (enqueueServerSync) {
                    val entry =
                        JellyfinPendingSyncRecord(
                            itemId = itemId,
                            positionMs = record.positionMs,
                            isPlayed = computedPlayed,
                            updatedAt = now,
                        )
                    current.pendingSync.filterNot { it.itemId == itemId } + entry
                } else {
                    current.pendingSync
                }
            current.copy(resumeByItemId = updatedResume, pendingSync = updatedPending)
        }
    }

    suspend fun markPendingSynced(
        itemId: String,
        syncedUpdatedAt: Long,
    ) {
        updateManifest { current ->
            val remainingPending =
                current.pendingSync.filterNot { it.itemId == itemId && it.updatedAt <= syncedUpdatedAt }
            val existingResume = current.resumeByItemId[itemId]
            val updatedResume =
                if (existingResume != null && existingResume.updatedAt <= syncedUpdatedAt) {
                    current.resumeByItemId + (itemId to existingResume.copy(syncedToServer = true))
                } else {
                    current.resumeByItemId
                }
            current.copy(resumeByItemId = updatedResume, pendingSync = remainingPending)
        }
    }

    fun getLocalResume(itemId: String): JellyfinLocalResumeRecord? = _manifest.value.resumeByItemId[itemId]

    fun getCompletedDownloads(): List<JellyfinOfflineDownloadRecord> =
        _manifest.value.downloads.filter { it.status == JellyfinOfflineDownloadStatus.COMPLETED }

    fun getPendingSyncItems(): List<JellyfinPendingSyncRecord> = _manifest.value.pendingSync

    private suspend fun updateManifest(transform: (JellyfinOfflineManifest) -> JellyfinOfflineManifest) {
        mutex.withLock {
            val next = transform(_manifest.value)
            writeToDisk(next)
            _manifest.value = next
        }
    }

    private fun readFromDisk(): JellyfinOfflineManifest =
        runCatchingCancellable {
            if (!indexFile.exists()) return JellyfinOfflineManifest()
            json.decodeFromString<JellyfinOfflineManifest>(indexFile.readText())
        }.getOrDefault(JellyfinOfflineManifest())

    private fun writeToDisk(manifest: JellyfinOfflineManifest) {
        if (!storageDir.exists()) storageDir.mkdirs()
        val encoded = json.encodeToString(manifest)
        tempFile.writeText(encoded)
        if (!tempFile.renameTo(indexFile)) {
            indexFile.writeText(encoded)
            tempFile.delete()
        }
    }

    companion object {
        const val DEFAULT_DIR_NAME = "jellyfin_offline"
        const val INDEX_FILE_NAME = "index.json"
        const val WATCHED_THRESHOLD_RATIO = 0.90
    }
}
