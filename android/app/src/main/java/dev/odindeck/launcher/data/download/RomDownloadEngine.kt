package dev.odindeck.launcher.data.download

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

internal class SystemPreemptionCancellationException(
    message: String = "Download job preempted by system",
) : CancellationException(message)

@Immutable
data class DownloadProgress(
    val taskId: String,
    val gameId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: DownloadStatus,
    val bytesPerSec: Long = 0L,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class DownloadTelemetrySnapshot(
    val currentBytesPerSec: Long = 0L,
    val peakBytesPerSec: Long = 0L,
    val sessionDownloadedBytes: Long = 0L,
    val speedHistoryBytesPerSec: List<Long> = emptyList(),
)

internal class DownloadTelemetryTracker(
    private val maxSamples: Int = 60,
) {
    private var windowStartMs: Long = 0L
    private var windowBytes: Long = 0L
    private var sessionBytes: Long = 0L
    private var peakBytesPerSec: Long = 0L
    private val history = ArrayDeque<Long>(maxSamples)

    private val _snapshot = MutableStateFlow(DownloadTelemetrySnapshot())
    val snapshot: StateFlow<DownloadTelemetrySnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun onBytesTransferred(
        deltaBytes: Long,
        nowMs: Long,
    ): Long {
        if (deltaBytes <= 0L) return _snapshot.value.currentBytesPerSec
        sessionBytes += deltaBytes
        if (windowStartMs == 0L) {
            windowStartMs = nowMs
        }
        windowBytes += deltaBytes
        val elapsedMs = nowMs - windowStartMs
        return if (elapsedMs >= SAMPLE_WINDOW_MS) {
            val speed = (windowBytes * 1_000L) / elapsedMs.coerceAtLeast(1L)
            peakBytesPerSec = maxOf(peakBytesPerSec, speed)
            if (history.size >= maxSamples) history.removeFirst()
            history.addLast(speed)
            windowStartMs = nowMs
            windowBytes = 0L
            _snapshot.value =
                DownloadTelemetrySnapshot(
                    currentBytesPerSec = speed,
                    peakBytesPerSec = peakBytesPerSec,
                    sessionDownloadedBytes = sessionBytes,
                    speedHistoryBytesPerSec = history.toList(),
                )
            speed
        } else {
            _snapshot.value.currentBytesPerSec
        }
    }

    @Synchronized
    fun onDownloadIdle(nowMs: Long = 0L) {
        if (windowBytes > 0L && windowStartMs > 0L && nowMs > windowStartMs) {
            val elapsedMs = (nowMs - windowStartMs).coerceAtLeast(MIN_ESTIMATE_WINDOW_MS)
            val finalSpeed = (windowBytes * 1_000L) / elapsedMs
            peakBytesPerSec = maxOf(peakBytesPerSec, finalSpeed)
            if (history.size >= maxSamples) history.removeFirst()
            history.addLast(finalSpeed)
        }
        windowStartMs = 0L
        windowBytes = 0L
        _snapshot.value =
            _snapshot.value.copy(
                currentBytesPerSec = 0L,
                peakBytesPerSec = peakBytesPerSec,
                sessionDownloadedBytes = sessionBytes,
                speedHistoryBytesPerSec = history.toList(),
            )
    }

    companion object {
        private const val SAMPLE_WINDOW_MS = 1_000L
        private const val MIN_ESTIMATE_WINDOW_MS = 200L
    }
}

internal interface RomRetryCountStore {
    fun get(taskId: String): Int

    fun put(
        taskId: String,
        count: Int,
    )

    fun remove(taskId: String)
}

internal class InMemoryRomRetryCountStore : RomRetryCountStore {
    private val map = ConcurrentHashMap<String, Int>()

    override fun get(taskId: String): Int = map[taskId] ?: 0

    override fun put(
        taskId: String,
        count: Int,
    ) {
        map[taskId] = count
    }

    override fun remove(taskId: String) {
        map.remove(taskId)
    }
}

internal class SharedPrefsRomRetryCountStore(
    private val prefs: SharedPreferences,
) : RomRetryCountStore {
    override fun get(taskId: String): Int = prefs.getInt(taskId, 0)

    override fun put(
        taskId: String,
        count: Int,
    ) {
        prefs.edit().putInt(taskId, count).apply()
    }

    override fun remove(taskId: String) {
        prefs.edit().remove(taskId).apply()
    }
}

@Singleton
class RomDownloadEngine {
    private val standardHttpClient: OkHttpClient
    private val lanHttpClient: OkHttpClient
    private val downloadTaskDao: DownloadTaskDao
    private val gameDao: GameDao
    private val platformDao: PlatformDao
    private val archiveExtractor: ArchiveExtractor
    private val multiDiscManager: MultiDiscManager
    private val diskSpaceGuard: DiskSpaceGuard
    private val safHelper: SafDirectoryHelper
    private val themeRepository: ThemePackRepository
    private val authManager: RommAuthManager?
    private val serverConfigDao: ServerConfigDao?
    private val retryCountStore: RomRetryCountStore

    @Inject
    constructor(
        @ApplicationContext context: Context,
        standardHttpClient: OkHttpClient,
        @Named("lan") lanHttpClient: OkHttpClient,
        downloadTaskDao: DownloadTaskDao,
        gameDao: GameDao,
        platformDao: PlatformDao,
        archiveExtractor: ArchiveExtractor,
        multiDiscManager: MultiDiscManager,
        diskSpaceGuard: DiskSpaceGuard,
        safHelper: SafDirectoryHelper,
        themeRepository: ThemePackRepository,
        authManager: RommAuthManager,
        serverConfigDao: ServerConfigDao,
    ) {
        this.standardHttpClient = standardHttpClient
        this.lanHttpClient = lanHttpClient
        this.downloadTaskDao = downloadTaskDao
        this.gameDao = gameDao
        this.platformDao = platformDao
        this.archiveExtractor = archiveExtractor
        this.multiDiscManager = multiDiscManager
        this.diskSpaceGuard = diskSpaceGuard
        this.safHelper = safHelper
        this.themeRepository = themeRepository
        this.authManager = authManager
        this.serverConfigDao = serverConfigDao
        this.retryCountStore =
            SharedPrefsRomRetryCountStore(context.getSharedPreferences(PREFS_ROM_RETRIES, Context.MODE_PRIVATE))
    }

    constructor(
        httpClient: OkHttpClient,
        downloadTaskDao: DownloadTaskDao,
        gameDao: GameDao,
        platformDao: PlatformDao,
        archiveExtractor: ArchiveExtractor,
        multiDiscManager: MultiDiscManager,
        diskSpaceGuard: DiskSpaceGuard,
        safHelper: SafDirectoryHelper,
        themeRepository: ThemePackRepository,
    ) {
        this.standardHttpClient = httpClient
        this.lanHttpClient = httpClient
        this.downloadTaskDao = downloadTaskDao
        this.gameDao = gameDao
        this.platformDao = platformDao
        this.archiveExtractor = archiveExtractor
        this.multiDiscManager = multiDiscManager
        this.diskSpaceGuard = diskSpaceGuard
        this.safHelper = safHelper
        this.themeRepository = themeRepository
        this.authManager = null
        this.serverConfigDao = null
        this.retryCountStore = InMemoryRomRetryCountStore()
    }

    private data class StagedOutcome(
        val primaryFile: File,
        val extractDir: File?,
        val extractedFileCount: Int,
    )

    private val _liveProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val liveProgress: StateFlow<Map<String, DownloadProgress>> = _liveProgress.asStateFlow()

    private val telemetryTracker = DownloadTelemetryTracker()
    val telemetry: StateFlow<DownloadTelemetrySnapshot> = telemetryTracker.snapshot
    private val activeSafDocumentUris = ConcurrentHashMap<String, String>()

    suspend fun executeTask(
        task: DownloadTaskEntity,
        authHeader: String?,
        onProgressNotification: (DownloadProgress) -> Unit = {},
    ): Result<File> {
        val baseRomTreeUriStr =
            runCatchingCancellable { themeRepository.observePreferences().first().baseRomTreeUri }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        val isArchiveToExtract = task.extractArchive && archiveExtractor.isSupportedArchive(task.fileName)
        val candidateUrls = resolveCandidateDownloadUrls(task)

        return try {
            if (baseRomTreeUriStr != null && !isArchiveToExtract) {
                executeDirectToSaf(task, Uri.parse(baseRomTreeUriStr), candidateUrls, authHeader, onProgressNotification)
            } else {
                executeStagedTask(task, baseRomTreeUriStr, isArchiveToExtract, candidateUrls, authHeader, onProgressNotification)
            }
        } finally {
            _liveProgress.update { current ->
                val existing = current[task.taskId]
                if (existing != null && existing.status == DownloadStatus.DOWNLOADING) {
                    current - task.taskId
                } else {
                    current
                }
            }
            resetTelemetryIfIdle(_liveProgress.value, telemetryTracker)
        }
    }

    suspend fun cancelAndCleanup(taskId: String) {
        retryCountStore.remove(taskId)
        val activeSafUri = activeSafDocumentUris.remove(taskId)
        val task = downloadTaskDao.getById(taskId) ?: return
        cleanupRomStaging(File(task.partFilePath))
        if (task.status != DownloadStatus.COMPLETED.name) {
            cleanupPartialSafDocument(task, activeSafUri)
        }
        downloadTaskDao.updateStatus(taskId, DownloadStatus.CANCELLED.name, null, System.currentTimeMillis())
        _liveProgress.update { it - taskId }
        resetTelemetryIfIdle(_liveProgress.value, telemetryTracker)
    }

    private suspend fun cleanupPartialSafDocument(
        task: DownloadTaskEntity,
        knownSafUri: String? = null,
    ) {
        if (!knownSafUri.isNullOrBlank()) {
            safHelper.deleteDocument(knownSafUri)
            return
        }
        val baseRomTreeUriStr =
            runCatchingCancellable { themeRepository.observePreferences().first().baseRomTreeUri }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return
        val existing = safHelper.findChildDocument(Uri.parse(baseRomTreeUriStr), task.platformSlug, task.fileName)
        if (existing != null) {
            safHelper.deleteDocument(existing.uri)
        }
    }

    suspend fun clearFinishedTasks(): Int {
        val deleted = downloadTaskDao.clearFinished()
        _liveProgress.update { current ->
            current.filterValues {
                it.status != DownloadStatus.COMPLETED &&
                    it.status != DownloadStatus.FAILED &&
                    it.status != DownloadStatus.CANCELLED
            }
        }
        return deleted
    }

    suspend fun removeFinishedTask(taskId: String) {
        retryCountStore.remove(taskId)
        val task = downloadTaskDao.getById(taskId) ?: return
        val isFinished =
            task.status == DownloadStatus.COMPLETED.name ||
                task.status == DownloadStatus.FAILED.name ||
                task.status == DownloadStatus.CANCELLED.name
        if (!isFinished) return
        downloadTaskDao.deleteById(taskId)
        _liveProgress.update { it - taskId }
    }

    fun resetRetryCount(taskId: String) {
        retryCountStore.remove(taskId)
    }

    fun markPausedInLiveProgress(taskId: String) {
        _liveProgress.update { current ->
            val existing = current[taskId] ?: return@update current
            current + (taskId to existing.copy(status = DownloadStatus.PAUSED, bytesPerSec = 0L))
        }
        resetTelemetryIfIdle(_liveProgress.value, telemetryTracker)
    }

    private suspend fun executeDirectToSaf(
        task: DownloadTaskEntity,
        treeUri: Uri,
        candidateUrls: List<String>,
        authHeader: String?,
        onProgressNotification: (DownloadProgress) -> Unit,
    ): Result<File> {
        var createdSafUri: String? = null
        var existingOffset = 0L
        return try {
            val safEntry = openOrCreateDirectSafRomEntry(safHelper, task, treeUri)
            createdSafUri = safEntry.uri
            activeSafDocumentUris[task.taskId] = safEntry.uri
            existingOffset = safEntry.sizeBytes.coerceAtLeast(0L)

            if (!hasEnoughDirectSafRomSpace(diskSpaceGuard, task, treeUri, existingOffset)) {
                if (existingOffset == 0L) safHelper.deleteDocument(safEntry.uri)
                return failInsufficientSpace(task)
            }

            val finalBytes =
                executeRomUrlFailover(candidateUrls) { url ->
                    streamDirectToSafDocument(task, url, safEntry.uri, existingOffset, authHeader, onProgressNotification)
                }
            val finalSize = finalBytes.coerceAtLeast(task.totalBytes)
            markCompleted(task, safEntry.uri, finalSize, onProgressNotification)
            Result.success(File(task.targetPath))
        } catch (ce: CancellationException) {
            handleDirectSafCancellation(task.taskId, ce, createdSafUri)
            throw ce
        } catch (err: Exception) {
            val nextStatus = handleFailure(task.taskId, err)
            val bytesPersisted = downloadTaskDao.getById(task.taskId)?.bytesDownloaded ?: existingOffset
            if (createdSafUri != null && shouldDeleteRomSafOnFailure(nextStatus, existingOffset, bytesPersisted)) {
                safHelper.deleteDocument(createdSafUri)
            }
            Result.failure(err)
        } finally {
            activeSafDocumentUris.remove(task.taskId)
        }
    }

    private suspend fun handleDirectSafCancellation(
        taskId: String,
        ce: CancellationException,
        createdSafUri: String?,
    ) {
        handleCancellation(taskId, ce)
        withContext(NonCancellable) {
            val currentStatus = downloadTaskDao.getById(taskId)?.status
            if (currentStatus == DownloadStatus.CANCELLED.name && createdSafUri != null) {
                safHelper.deleteDocument(createdSafUri)
            }
        }
    }

    private suspend fun executeStagedTask(
        task: DownloadTaskEntity,
        baseRomTreeUriStr: String?,
        isArchiveToExtract: Boolean,
        candidateUrls: List<String>,
        authHeader: String?,
        onProgressNotification: (DownloadProgress) -> Unit,
    ): Result<File> {
        val partFile = File(task.partFilePath)
        val targetFile = File(task.targetPath)
        partFile.parentFile?.mkdirs()
        targetFile.parentFile?.mkdirs()

        if (!hasEnoughStagedRomSpace(diskSpaceGuard, task, partFile, targetFile, baseRomTreeUriStr, isArchiveToExtract)) {
            return failInsufficientSpace(task)
        }

        var cleanupStagingOnExit = false
        return try {
            val downloadedFile =
                executeRomUrlFailover(candidateUrls) { url ->
                    downloadWithResume(task, url, partFile, targetFile, authHeader, onProgressNotification)
                }
            val stagedOutcome = finalizeDownloadedFile(task, downloadedFile)
            val finalSize = stagedOutcome.primaryFile.length().coerceAtLeast(task.totalBytes)
            val persistedPathOrUri =
                commitStagedRomToSafIfConfigured(
                    safHelper = safHelper,
                    platformSlug = task.platformSlug,
                    primaryFile = stagedOutcome.primaryFile,
                    extractDir = stagedOutcome.extractDir,
                    extractedFileCount = stagedOutcome.extractedFileCount,
                    baseRomTreeUriStr = baseRomTreeUriStr,
                )
            cleanupStagingOnExit = baseRomTreeUriStr != null
            markCompleted(task, persistedPathOrUri, finalSize, onProgressNotification)
            Result.success(stagedOutcome.primaryFile)
        } catch (ce: CancellationException) {
            handleCancellation(task.taskId, ce)
            throw ce
        } catch (err: Exception) {
            val nextStatus = handleFailure(task.taskId, err)
            if (nextStatus == DownloadStatus.FAILED && !ErrorUnwrapper.unwrap(err).isRetryable) {
                cleanupStagingOnExit = true
            }
            Result.failure(err)
        } finally {
            if (cleanupStagingOnExit) {
                cleanupRomStaging(partFile)
            }
        }
    }

    private suspend fun handleCancellation(
        taskId: String,
        ce: CancellationException,
    ) {
        withContext(NonCancellable) {
            val currentStatus = downloadTaskDao.getById(taskId)?.status
            val nextStatus =
                resolveRommCancellationStatus(
                    isSystemPreemption = ce is SystemPreemptionCancellationException,
                    currentStatus = currentStatus,
                )
            if (nextStatus != null) {
                downloadTaskDao.updateStatus(
                    taskId = taskId,
                    status = nextStatus.name,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    private suspend fun handleFailure(
        taskId: String,
        err: Exception,
    ): DownloadStatus {
        val friendly = ErrorUnwrapper.unwrap(err)
        val attempts = retryCountStore.get(taskId)
        val nextStatus = resolveRommFailureStatus(friendly.isRetryable, attempts)
        if (nextStatus == DownloadStatus.QUEUED) {
            retryCountStore.put(taskId, attempts + 1)
        } else {
            retryCountStore.remove(taskId)
        }
        downloadTaskDao.updateStatus(
            taskId = taskId,
            status = nextStatus.name,
            errorMessage = if (nextStatus == DownloadStatus.FAILED) friendly.message else null,
            updatedAt = System.currentTimeMillis(),
        )
        return nextStatus
    }

    private suspend fun failInsufficientSpace(task: DownloadTaskEntity): Result<File> {
        val msg = "Insufficient storage space for ${task.gameTitle}."
        downloadTaskDao.updateStatus(task.taskId, DownloadStatus.FAILED.name, msg, System.currentTimeMillis())
        return Result.failure(IllegalStateException(msg))
    }

    private suspend fun resolveCandidateDownloadUrls(task: DownloadTaskEntity): List<String> {
        val config = serverConfigDao?.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
        val baseCandidates =
            if (config != null && authManager != null && task.romId > 0L) {
                authManager.resolveCandidateBaseUrls(config)
            } else {
                emptyList()
            }
        val fromCandidates =
            baseCandidates.map { base ->
                DownloadQueueManager.buildRomDownloadUrl(base, task.romId, task.fileName)
            }
        return (fromCandidates + task.downloadUrl).filter { it.isNotBlank() }.distinct()
    }

    private suspend fun resolveHttpClient(): OkHttpClient {
        val trustSelfSigned = serverConfigDao?.getByKey(RommAuthManager.CONFIG_KEY_ROMM)?.trustSelfSignedCerts == true
        return if (trustSelfSigned) lanHttpClient else standardHttpClient
    }

    private suspend fun streamDirectToSafDocument(
        task: DownloadTaskEntity,
        url: String,
        documentUriString: String,
        existingOffset: Long,
        authHeader: String?,
        onProgressNotification: (DownloadProgress) -> Unit,
        hasRetriedFromZero: Boolean = false,
    ): Long {
        val request = buildDownloadRequest(url, task.etag, existingOffset, authHeader)
        var action416: Range416Action? = null
        resolveHttpClient().newCall(request).execute().use { response ->
            if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                val serverTotal = parseContentRangeTotalBytes(response.header("Content-Range"))
                action416 = decideRangeNotSatisfiableAction(existingOffset, serverTotal, hasRetriedFromZero)
            } else {
                validateRomDownloadResponse(response)
                val isPartial = response.code == 206 && existingOffset > 0L
                val startOffset = if (isPartial) existingOffset else 0L
                val body = response.body
                val totalBytes = resolveTotalBytes(isPartial, startOffset, body.contentLength(), task.totalBytes)
                val etag = response.header("ETag") ?: task.etag
                return openSafOutputAndStream(
                    safHelper = safHelper,
                    documentUriString = documentUriString,
                    openMode = if (isPartial) "wa" else "w",
                    fileName = task.fileName,
                    input = body.byteStream(),
                    offset = startOffset,
                    totalBytes = totalBytes,
                    etag = etag,
                    progressSink = createProgressSink(task, onProgressNotification),
                )
            }
        }
        return when (action416) {
            Range416Action.FINALIZE_COMPLETE -> existingOffset
            Range416Action.RESTART_FROM_ZERO -> {
                resetDownloadTaskOffsetAndEtag(downloadTaskDao, task)
                streamDirectToSafDocument(task.copy(etag = null), url, documentUriString, 0L, authHeader, onProgressNotification, true)
            }
            else -> error(ErrorUnwrapper.mapHttpCode(HTTP_RANGE_NOT_SATISFIABLE).message)
        }
    }

    private suspend fun markCompleted(
        task: DownloadTaskEntity,
        persistedPathOrUri: String,
        finalSize: Long,
        onProgressNotification: (DownloadProgress) -> Unit,
    ) {
        val now = System.currentTimeMillis()
        retryCountStore.remove(task.taskId)
        downloadTaskDao.updateProgress(
            taskId = task.taskId,
            bytesDownloaded = finalSize,
            totalBytes = finalSize,
            etag = task.etag,
            status = DownloadStatus.COMPLETED.name,
            updatedAt = now,
        )
        gameDao.updateInstallState(
            gameId = task.gameId,
            isInstalled = true,
            localPath = persistedPathOrUri,
            updatedAt = now,
        )
        platformDao.refreshInstalledCounts()
        emitProgress(
            DownloadProgress(
                taskId = task.taskId,
                gameId = task.gameId,
                bytesDownloaded = finalSize.coerceAtLeast(1L),
                totalBytes = finalSize.coerceAtLeast(1L),
                status = DownloadStatus.COMPLETED,
            ),
            onProgressNotification,
        )
    }

    private suspend fun downloadWithResume(
        task: DownloadTaskEntity,
        url: String,
        partFile: File,
        targetFile: File,
        authHeader: String?,
        onProgressNotification: (DownloadProgress) -> Unit,
        hasRetriedFromZero: Boolean = false,
    ): File {
        var offset = if (partFile.exists()) partFile.length() else 0L
        val request = buildDownloadRequest(url, task.etag, offset, authHeader)
        var action416: Range416Action? = null

        resolveHttpClient().newCall(request).execute().use { response ->
            if (response.code == HTTP_RANGE_NOT_SATISFIABLE) {
                val serverTotal = parseContentRangeTotalBytes(response.header("Content-Range"))
                action416 = decideRangeNotSatisfiableAction(offset, serverTotal, hasRetriedFromZero)
            } else {
                validateRomDownloadResponse(response)
                val isPartial = response.code == 206
                if (!isPartial && offset > 0L) {
                    offset = 0L
                    partFile.delete()
                }
                val body = response.body
                val totalBytes = resolveTotalBytes(isPartial, offset, body.contentLength(), task.totalBytes)
                val etag = response.header("ETag") ?: task.etag

                streamToRomPartFile(
                    input = body.byteStream(),
                    partFile = partFile,
                    offset = offset,
                    totalBytes = totalBytes,
                    etag = etag,
                    progressSink = createProgressSink(task, onProgressNotification),
                )
            }
        }

        return when (action416) {
            Range416Action.FINALIZE_COMPLETE, null -> promoteRomPartFile(partFile, targetFile)
            Range416Action.RESTART_FROM_ZERO -> {
                partFile.delete()
                resetDownloadTaskOffsetAndEtag(downloadTaskDao, task)
                downloadWithResume(task.copy(etag = null), url, partFile, targetFile, authHeader, onProgressNotification, true)
            }
            Range416Action.FAIL -> error(ErrorUnwrapper.mapHttpCode(HTTP_RANGE_NOT_SATISFIABLE).message)
        }
    }

    private fun createProgressSink(
        task: DownloadTaskEntity,
        onProgressNotification: (DownloadProgress) -> Unit,
    ): RomStreamProgressSink =
        object : RomStreamProgressSink {
            override fun onBytesTransferred(
                deltaBytes: Long,
                nowMs: Long,
            ) {
                telemetryTracker.onBytesTransferred(deltaBytes, nowMs)
            }

            override suspend fun onPersistProgress(
                bytesWritten: Long,
                totalBytes: Long,
                bytesPerSec: Long,
                etag: String?,
                nowMs: Long,
            ) {
                persistProgress(task, bytesWritten, totalBytes, bytesPerSec, etag, nowMs, onProgressNotification)
            }

            override fun onLiveProgressOnly(
                bytesWritten: Long,
                totalBytes: Long,
                bytesPerSec: Long,
            ) {
                emitLiveProgressOnly(task, bytesWritten, totalBytes, bytesPerSec)
            }
        }

    private fun emitLiveProgressOnly(
        task: DownloadTaskEntity,
        bytesWritten: Long,
        totalBytes: Long,
        bytesPerSec: Long,
    ) {
        _liveProgress.update {
            it +
                (
                    task.taskId to
                        DownloadProgress(
                            taskId = task.taskId,
                            gameId = task.gameId,
                            bytesDownloaded = bytesWritten,
                            totalBytes = totalBytes,
                            status = DownloadStatus.DOWNLOADING,
                            bytesPerSec = bytesPerSec,
                        )
                )
        }
    }

    private suspend fun persistProgress(
        task: DownloadTaskEntity,
        bytesWritten: Long,
        totalBytes: Long,
        bytesPerSec: Long,
        etag: String?,
        now: Long,
        onProgressNotification: (DownloadProgress) -> Unit,
    ) {
        if (bytesWritten > 0L) {
            retryCountStore.remove(task.taskId)
        }
        downloadTaskDao.updateProgress(
            taskId = task.taskId,
            bytesDownloaded = bytesWritten,
            totalBytes = totalBytes,
            etag = etag,
            status = DownloadStatus.DOWNLOADING.name,
            updatedAt = now,
        )
        emitProgress(
            DownloadProgress(
                taskId = task.taskId,
                gameId = task.gameId,
                bytesDownloaded = bytesWritten,
                totalBytes = totalBytes,
                status = DownloadStatus.DOWNLOADING,
                bytesPerSec = bytesPerSec,
            ),
            onProgressNotification,
        )
    }

    private suspend fun finalizeDownloadedFile(
        task: DownloadTaskEntity,
        downloadedFile: File,
    ): StagedOutcome {
        if (!task.extractArchive || !archiveExtractor.isSupportedArchive(downloadedFile.name)) {
            return StagedOutcome(primaryFile = downloadedFile, extractDir = null, extractedFileCount = 1)
        }
        downloadTaskDao.updateStatus(
            taskId = task.taskId,
            status = DownloadStatus.EXTRACTING.name,
            errorMessage = null,
            updatedAt = System.currentTimeMillis(),
        )
        val extractDir = File(downloadedFile.parentFile, downloadedFile.nameWithoutExtension)
        val job = currentCoroutineContext()[Job]
        val extractedFiles = archiveExtractor.extract(downloadedFile, extractDir) { job?.ensureActive() }
        downloadedFile.delete()

        val m3u = multiDiscManager.generateM3uIfMultiDisc(extractDir, task.gameTitle)
        val primary = m3u ?: extractedFiles.maxByOrNull { it.length() } ?: extractDir
        val totalCount = extractDir.walkTopDown().count { it.isFile }
        return StagedOutcome(primaryFile = primary, extractDir = extractDir, extractedFileCount = totalCount)
    }

    private fun emitProgress(
        progress: DownloadProgress,
        callback: (DownloadProgress) -> Unit,
    ) {
        _liveProgress.update { it + (progress.taskId to progress) }
        callback(progress)
    }

    companion object {
        private const val PREFS_ROM_RETRIES = "rom_download_retries"
    }
}
