package dev.odindeck.launcher.data.jellyfin.offline

import android.app.Notification
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import android.util.Log
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.download.ActiveDownloadJobs
import dev.odindeck.launcher.data.download.WaitingDownloadWatch
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthHeaderBuilder
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal const val MAX_JELLYFIN_TRANSIENT_RETRIES = 3
internal const val MAX_CONCURRENT_JELLYFIN_DOWNLOADS = 1
internal const val JELLYFIN_DOWNLOAD_JOB_ID_MIN = 50_000
internal const val JELLYFIN_DOWNLOAD_JOB_ID_SPAN = 20_000
internal const val JELLYFIN_DOWNLOAD_JOB_ID_MAX = JELLYFIN_DOWNLOAD_JOB_ID_MIN + JELLYFIN_DOWNLOAD_JOB_ID_SPAN - 1

internal fun jellyfinDownloadJobIdFor(downloadId: String): Int =
    JELLYFIN_DOWNLOAD_JOB_ID_MIN + ((downloadId.hashCode() and 0x7FFFFFFF) % JELLYFIN_DOWNLOAD_JOB_ID_SPAN)

internal fun selectJellyfinDownloadsToStart(
    records: List<JellyfinOfflineDownloadRecord>,
    maxConcurrent: Int = MAX_CONCURRENT_JELLYFIN_DOWNLOADS,
    activeIds: Set<String> = emptySet(),
    backoffIds: Set<String> = emptySet(),
): List<JellyfinOfflineDownloadRecord> {
    val limit = maxConcurrent.coerceAtLeast(1)
    val runnable = records.filter { it.isActiveOrQueued }
    val runningCount =
        runnable.count { it.id in activeIds && it.id !in backoffIds }
    val availableSlots = (limit - runningCount).coerceAtLeast(0)
    if (availableSlots == 0) return emptyList()
    return runnable
        .filter { it.id !in activeIds && it.id !in backoffIds }
        .sortedBy { it.createdAt }
        .take(availableSlots)
}

object JellyfinStorageFallbackNotice {
    private val mutableWarning = MutableStateFlow<String?>(null)
    val warningMessage: StateFlow<String?> = mutableWarning.asStateFlow()

    fun report(
        fileName: String,
        reason: String,
    ) {
        mutableWarning.value = "Saved $fileName to internal storage ($reason)."
    }

    fun clear() {
        mutableWarning.value = null
    }
}

internal interface RetryCountStore {
    fun get(downloadId: String): Int

    fun put(
        downloadId: String,
        count: Int,
    )

    fun remove(downloadId: String)
}

internal class SharedPrefsRetryCountStore(
    private val prefs: SharedPreferences,
) : RetryCountStore {
    override fun get(downloadId: String): Int = prefs.getInt(downloadId, 0)

    override fun put(
        downloadId: String,
        count: Int,
    ) {
        prefs.edit().putInt(downloadId, count).apply()
    }

    override fun remove(downloadId: String) {
        prefs.edit().remove(downloadId).apply()
    }
}

internal class JellyfinRetryTracker(
    private val store: RetryCountStore,
) {
    fun recordFailure(downloadId: String): Int {
        val next = store.get(downloadId) + 1
        store.put(downloadId, next)
        return next
    }

    fun clear(downloadId: String) {
        store.remove(downloadId)
    }

    fun currentCount(downloadId: String): Int = store.get(downloadId)
}

internal fun shouldRescheduleJellyfinDownloadJob(
    isFailure: Boolean,
    currentStatus: JellyfinOfflineDownloadStatus?,
    attemptCount: Int = 0,
    maxRetries: Int = MAX_JELLYFIN_TRANSIENT_RETRIES,
): Boolean = isFailure && currentStatus == JellyfinOfflineDownloadStatus.QUEUED && attemptCount < maxRetries

internal fun copyPartFileAndCleanup(
    partFile: File,
    targetFile: File,
): Boolean {
    if (partFile.renameTo(targetFile)) return true
    val expectedSize = partFile.length()
    partFile.copyTo(targetFile, overwrite = true)
    val copyVerified = targetFile.exists() && targetFile.length() == expectedSize
    if (copyVerified) {
        partFile.delete()
    }
    return copyVerified
}

internal fun resolveDownloadFolderUri(
    record: JellyfinOfflineDownloadRecord,
    moviesFolderUri: String?,
    tvFolderUri: String?,
    legacyFolderUri: String?,
): String? {
    val isTv =
        record.mediaType == dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.EPISODE.name ||
            record.mediaType == dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.SERIES.name ||
            !record.seriesName.isNullOrBlank()
    val preferred = if (isTv) tvFolderUri else moviesFolderUri
    return preferred?.takeIf { it.isNotBlank() } ?: legacyFolderUri?.takeIf { it.isNotBlank() }
}

internal fun resolveTvSubfolderPath(record: JellyfinOfflineDownloadRecord): String? {
    val series = record.seriesName?.trim().orEmpty()
    if (series.isBlank()) return null
    val season = record.seasonNumber
    val cleanSeries = series.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifBlank { return null }
    return if (season != null) "$cleanSeries/Season ${season.toString().padStart(2, '0')}" else cleanSeries
}

internal fun canRunFallbackDownloadOnNetwork(
    wifiOnly: Boolean,
    isUnmeteredNetwork: Boolean,
    hasInternet: Boolean,
): Boolean = hasInternet && (!wifiOnly || isUnmeteredNetwork)

internal fun queryAvailableSpaceBytes(
    context: Context,
    safFolderUri: String?,
): Long {
    if (!safFolderUri.isNullOrBlank()) {
        val safAvailable =
            runCatchingCancellable {
                val treeUri = Uri.parse(safFolderUri)
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                context.contentResolver.openFileDescriptor(docUri, "r")?.use { pfd ->
                    val stat = Os.fstatvfs(pfd.fileDescriptor)
                    stat.f_bavail * stat.f_bsize
                }
            }.getOrNull()
        if (safAvailable != null && safAvailable >= 0L) {
            return safAvailable
        }
    }
    return runCatchingCancellable { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
}

/**
 * Android 15 User-Initiated Data Transfer (UIDT) JobService for Jellyfin offline downloads.
 * Supports Wi-Fi-only gating via NET_CAPABILITY_NOT_METERED and notification Pause/Resume/Cancel actions.
 */
@AndroidEntryPoint
class JellyfinDownloadJobService : JobService() {
    @Inject
    lateinit var downloadEngine: JellyfinDownloadEngine

    @Inject
    lateinit var store: JellyfinOfflineStore

    @Inject
    lateinit var authManager: JellyfinAuthManager

    @Inject
    lateinit var safHelper: SafDirectoryHelper

    @Inject
    lateinit var themeRepository: ThemePackRepository

    @Inject
    lateinit var queueManager: JellyfinDownloadQueueManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs get() = queueManager.activeJobs
    private val retryTracker: JellyfinRetryTracker by lazy {
        val prefs = getSharedPreferences(RETRY_PREFS_NAME, Context.MODE_PRIVATE)
        JellyfinRetryTracker(SharedPrefsRetryCountStore(prefs))
    }

    override fun onStartJob(params: JobParameters): Boolean {
        val downloadId = params.extras.getString(EXTRA_DOWNLOAD_ID) ?: return false
        // Android ends the whole app if this is not shown within ten seconds, so it cannot wait for the queue or the store.
        val knownTitle = params.extras.getString(EXTRA_TITLE).orEmpty()
        postNotification(params, downloadId, knownTitle, 0, true, isPaused = false, removeWhenDone = true)
        queueManager.onDownloadStarted(downloadId)
        activeJobs.start(
            scope = serviceScope,
            id = downloadId,
            stopCause = { CancellationException("restarted") },
            onNeverRan = { queueManager.onDownloadNeverRan(downloadId) },
        ) { runJob(params, downloadId) }
        return true
    }

    private suspend fun runJob(
        params: JobParameters,
        downloadId: String,
    ) {
        var shouldCallFinished = false
        val transferLocks = acquireJellyfinTransferLocks(this, serviceScope)
        try {
            val record = store.getDownload(downloadId)
            if (record == null || !record.isActiveOrQueued) {
                shouldCallFinished = true
                jobFinished(params, false)
                return
            }
            postNotification(params, record.id, record.title, 0, true, isPaused = false)
            val result = runDownload(params, record)
            val attemptCount =
                if (result.isFailure) {
                    retryTracker.recordFailure(downloadId)
                } else {
                    retryTracker.clear(downloadId)
                    0
                }
            val currentStatus = store.getDownload(downloadId)?.status
            val shouldReschedule =
                shouldRescheduleJellyfinDownloadJob(
                    isFailure = result.isFailure,
                    currentStatus = currentStatus,
                    attemptCount = attemptCount,
                )
            if (!shouldReschedule && result.isFailure && currentStatus == JellyfinOfflineDownloadStatus.QUEUED) {
                retryTracker.clear(downloadId)
                store.updateDownloadStatus(
                    id = downloadId,
                    status = JellyfinOfflineDownloadStatus.FAILED,
                    errorMessage = "Download failed after $attemptCount transient network retries.",
                )
            }
            shouldCallFinished = !shouldReschedule
            jobFinished(params, shouldReschedule)
        } finally {
            transferLocks.release()
            val isLatestRun = activeJobs.finish(downloadId, currentCoroutineContext()[Job])
            withContext(NonCancellable) {
                if (!isLatestRun) return@withContext
                if (shouldCallFinished) {
                    queueManager.onDownloadFinished(downloadId)
                } else {
                    queueManager.onDownloadStoppedForRetry(downloadId)
                }
            }
        }
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val downloadId = params.extras.getString(EXTRA_DOWNLOAD_ID)
        activeJobs.stop(downloadId, CancellationException("stopped"))
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runDownload(
        params: JobParameters,
        record: JellyfinOfflineDownloadRecord,
    ): Result<JellyfinOfflineDownloadRecord> {
        val candidates =
            authManager
                .getSessionCandidates()
                .ifEmpty { listOfNotNull(authManager.getCurrentSession()) }
        val prefs = themeRepository.observePreferences().first()
        val folderUri =
            resolveDownloadFolderUri(
                record = record,
                moviesFolderUri = prefs.jellyfinMoviesFolderUri,
                tvFolderUri = prefs.jellyfinTvFolderUri,
                legacyFolderUri = prefs.jellyfinLocalFolderUri,
            )
        val directSafDestination =
            if (
                record.format == JellyfinDownloadFormat.ORIGINAL &&
                !folderUri.isNullOrBlank() &&
                safHelper.hasPersistedPermission(folderUri)
            ) {
                JellyfinDirectSafDestination(
                    treeUri = Uri.parse(folderUri),
                    subFolderPath = resolveTvSubfolderPath(record),
                )
            } else {
                null
            }
        if (candidates.isEmpty()) {
            return downloadEngine.executeDownload(
                record = record,
                okHttpClient = authManager.buildOkHttpClient(false, null),
                authHeader = null,
                freeSpaceBytesProvider = { queryAvailableSpaceBytes(this@JellyfinDownloadJobService, folderUri) },
                exportToDestination = { partFile, rec -> exportDownloadedFile(partFile, rec, folderUri) },
                onProgress = { progress ->
                    postNotification(params, record.id, record.title, (progress.fraction * 100).toInt(), false, isPaused = false)
                },
                directSafDestination = directSafDestination,
            )
        }
        val candidateUrls = candidates.map { it.baseUrl }
        var lastResult: Result<JellyfinOfflineDownloadRecord>? = null
        for (session in candidates) {
            val timeoutSec = JellyfinAuthManager.candidateConnectTimeoutSeconds(session.baseUrl, candidateUrls)
            val okHttpClient = authManager.buildOkHttpClient(session.trustSelfSignedCerts, session.accessToken, timeoutSec)
            val authHeader =
                JellyfinAuthHeaderBuilder.build(
                    deviceName = Build.MODEL.orEmpty(),
                    deviceId = session.deviceId,
                    version = BuildConfig.VERSION_NAME,
                    accessToken = session.accessToken,
                )
            val candidateRecord =
                record.copy(
                    downloadUrl = JellyfinDownloadUrlBuilder.buildUrlForFormat(session.baseUrl, record.itemId, record.format),
                )
            val result =
                downloadEngine.executeDownload(
                    record = candidateRecord,
                    okHttpClient = okHttpClient,
                    authHeader = authHeader,
                    freeSpaceBytesProvider = { queryAvailableSpaceBytes(this@JellyfinDownloadJobService, folderUri) },
                    exportToDestination = { partFile, rec -> exportDownloadedFile(partFile, rec, folderUri) },
                    onProgress = { progress ->
                        postNotification(params, record.id, record.title, (progress.fraction * 100).toInt(), false, isPaused = false)
                    },
                    directSafDestination = directSafDestination,
                )
            if (result.isSuccess) {
                authManager.recordWorkingBaseUrl(session.baseUrl)
                return result
            }
            authManager.clearCachedBaseUrlIfMatches(session.baseUrl)
            lastResult = result
        }
        return lastResult ?: Result.failure(IllegalStateException("Jellyfin server is not configured."))
    }

    private fun exportDownloadedFile(
        partFile: File,
        record: JellyfinOfflineDownloadRecord,
        folderUri: String?,
    ): String {
        if (!folderUri.isNullOrBlank() && safHelper.hasPersistedPermission(folderUri)) {
            val availableOnSaf = queryAvailableSpaceBytes(this, folderUri)
            check(availableOnSaf >= partFile.length()) {
                "Not enough storage space on selected Local Video Folder."
            }
            val treeUri = Uri.parse(folderUri)
            val subFolder = resolveTvSubfolderPath(record)
            val mimeType = if (record.format == JellyfinDownloadFormat.ORIGINAL) "video/*" else "video/mp4"
            val exported = safHelper.copyFileToSaf(treeUri, subFolder, partFile, record.fileName, mimeType).getOrNull()
            if (!exported.isNullOrBlank()) {
                return exported
            }
            Log.w(TAG, "SAF export failed for ${record.fileName}; falling back to internal app storage")
            JellyfinStorageFallbackNotice.report(record.fileName, "SAF export failed")
        } else if (!folderUri.isNullOrBlank()) {
            Log.w(TAG, "SAF permission missing for $folderUri; saving ${record.fileName} to internal app storage")
            JellyfinStorageFallbackNotice.report(record.fileName, "SAF permission missing")
        }
        val fallbackDir = File(filesDir, "jellyfin_offline/media").apply { mkdirs() }
        val target = File(fallbackDir, record.fileName)
        check(copyPartFileAndCleanup(partFile, target)) {
            "Failed to verify internal copy for ${record.fileName}."
        }
        return Uri.fromFile(target).toString()
    }

    private fun postNotification(
        params: JobParameters,
        downloadId: String,
        title: String,
        percent: Int,
        indeterminate: Boolean,
        isPaused: Boolean,
        removeWhenDone: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setNotification(
                params,
                NOTIFICATION_ID_BASE + (downloadId.hashCode() and 0x0FFF),
                buildProgressNotification(downloadId, title, percent, indeterminate, isPaused),
                if (removeWhenDone) JOB_END_NOTIFICATION_POLICY_REMOVE else JOB_END_NOTIFICATION_POLICY_DETACH,
            )
        }
    }

    private fun buildProgressNotification(
        downloadId: String,
        title: String,
        percent: Int,
        indeterminate: Boolean,
        isPaused: Boolean,
    ): Notification {
        val toggleAction =
            if (isPaused) {
                buildActionIntent(downloadId, ACTION_RESUME, 1)
            } else {
                buildActionIntent(downloadId, ACTION_PAUSE, 2)
            }
        val cancelAction = buildActionIntent(downloadId, ACTION_CANCEL, 3)
        return NotificationCompat
            .Builder(this, BrandConfig.downloadNotificationChannelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${BrandConfig.appName} — Offline Media")
            .setContentText(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, indeterminate)
            .addAction(0, if (isPaused) "Resume" else "Pause", toggleAction)
            .addAction(0, "Cancel", cancelAction)
            .build()
    }

    private fun buildActionIntent(
        downloadId: String,
        action: String,
        codeOffset: Int,
    ): PendingIntent {
        val intent =
            Intent(this, JellyfinDownloadActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val requestCode = (downloadId.hashCode() and 0x0FFF) * 10 + codeOffset
        return PendingIntent.getBroadcast(this, requestCode, intent, flags)
    }

    companion object {
        const val EXTRA_DOWNLOAD_ID = "extra_jellyfin_download_id"
        const val EXTRA_TITLE = "extra_title"
        const val ACTION_PAUSE = "dev.odindeck.launcher.action.JELLYFIN_PAUSE"
        const val ACTION_RESUME = "dev.odindeck.launcher.action.JELLYFIN_RESUME"
        const val ACTION_CANCEL = "dev.odindeck.launcher.action.JELLYFIN_CANCEL"
        private const val TAG = "JellyfinDownloadJob"
        private const val NOTIFICATION_ID_BASE = 5100
        private const val RETRY_PREFS_NAME = "jellyfin_download_retries"
    }
}

@AndroidEntryPoint
class JellyfinDownloadActionReceiver : BroadcastReceiver() {
    @Inject
    lateinit var queueManager: JellyfinDownloadQueueManager

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val downloadId = intent.getStringExtra(JellyfinDownloadJobService.EXTRA_DOWNLOAD_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    JellyfinDownloadJobService.ACTION_PAUSE -> queueManager.pauseDownload(downloadId)
                    JellyfinDownloadJobService.ACTION_RESUME -> queueManager.resumeDownload(downloadId)
                    JellyfinDownloadJobService.ACTION_CANCEL -> queueManager.cancelDownload(downloadId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@Singleton
class JellyfinDownloadQueueManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val store: JellyfinOfflineStore,
        private val authManager: JellyfinAuthManager,
        private val safHelper: SafDirectoryHelper,
        private val downloadEngine: JellyfinDownloadEngine,
        private val themeRepository: ThemePackRepository,
    ) {
        private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val activeFallbackJobs = ConcurrentHashMap<String, Job>()
        private val scheduledOrRunningIds = ConcurrentHashMap.newKeySet<String>()
        private val backoffPendingIds = ConcurrentHashMap.newKeySet<String>()
        private val queuePumpMutex = Mutex()
        internal val activeJobs = ActiveDownloadJobs()
        private val waitingWatch = WaitingDownloadWatch(fallbackScope, isWaiting = ::isWaitingForJob, startAgain = ::startAgain)

        fun onDownloadStarted(downloadId: String) {
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.add(downloadId)
        }

        suspend fun onDownloadStoppedForRetry(downloadId: String) {
            scheduledOrRunningIds.remove(downloadId)
            backoffPendingIds.add(downloadId)
            waitingWatch.watch(downloadId)
            pumpQueue()
        }

        fun onDownloadNeverRan(downloadId: String) {
            fallbackScope.launch { onDownloadStoppedForRetry(downloadId) }
        }

        private suspend fun isWaitingForJob(downloadId: String): Boolean =
            !isRunningNow(downloadId) &&
                store.getDownload(downloadId)?.isActiveOrQueued == true

        private fun isRunningNow(downloadId: String): Boolean =
            activeJobs.isRunning(downloadId) || activeFallbackJobs[downloadId]?.isActive == true

        private suspend fun startAgain(downloadId: String) {
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.remove(downloadId)
            pumpQueue()
        }

        suspend fun onDownloadFinished(downloadId: String) {
            waitingWatch.forget(downloadId)
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.remove(downloadId)
            val prefs = runCatchingCancellable { themeRepository.observePreferences().first() }.getOrNull()
            if (prefs != null && (prefs.jellyfinOfflineStorageCapGb > 0 || prefs.jellyfinAutoDeleteWatchedEpisodes)) {
                store.enforceOfflineQuota(
                    storageCapBytes = storageCapGbToBytes(prefs.jellyfinOfflineStorageCapGb),
                    autoDeleteWatchedEpisodes = prefs.jellyfinAutoDeleteWatchedEpisodes,
                ) { pruned ->
                    if (!pruned.documentUri.isNullOrBlank()) {
                        runCatchingCancellable { safHelper.deleteDocument(pruned.documentUri) }
                    }
                    if (pruned.partFilePath.isNotBlank()) {
                        runCatchingCancellable { File(pruned.partFilePath).delete() }
                    }
                }
            }
            pumpQueue()
        }

        suspend fun pumpQueue() {
            queuePumpMutex.withLock {
                val activeAndQueued =
                    store
                        .ensureHydrated()
                        .downloads
                        .filter { it.isActiveOrQueued }
                val liveIds = activeAndQueued.map { it.id }.toSet()
                scheduledOrRunningIds.retainAll(liveIds)
                backoffPendingIds.retainAll(liveIds)
                val toStart =
                    selectJellyfinDownloadsToStart(
                        records = activeAndQueued,
                        maxConcurrent = MAX_CONCURRENT_JELLYFIN_DOWNLOADS,
                        activeIds = scheduledOrRunningIds,
                        backoffIds = backoffPendingIds,
                    )
                if (toStart.isEmpty()) return@withLock
                val wifiOnly = themeRepository.observePreferences().first().jellyfinDownloadWifiOnly
                for (nextRecord in toStart) {
                    // Android may have started this job by itself. Asking again would stop that run.
                    if (activeJobs.isRunning(nextRecord.id)) continue
                    scheduledOrRunningIds.add(nextRecord.id)
                    scheduleUidtJob(nextRecord, wifiOnly)
                    waitingWatch.watch(nextRecord.id)
                }
            }
        }

        suspend fun enqueueDownload(
            item: JellyfinMediaItem,
            format: JellyfinDownloadFormat,
        ): Result<JellyfinOfflineDownloadRecord> {
            val session =
                authManager.getCurrentSession()
                    ?: return Result.failure(IllegalStateException("Jellyfin server is not configured."))
            val downloadId = UUID.randomUUID().toString()
            val fileName =
                JellyfinDownloadUrlBuilder.sanitizeFileName(
                    title = item.title,
                    seriesName = item.seriesName,
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                    format = format,
                )
            val stagingDir = safHelper.stagingDirForTask("jf_$downloadId")
            val partFile = File(stagingDir, "$fileName.part")
            val now = System.currentTimeMillis()
            val record =
                JellyfinOfflineDownloadRecord(
                    id = downloadId,
                    itemId = item.id,
                    title = item.title,
                    mediaType = item.type.name,
                    seriesName = item.seriesName,
                    seasonNumber = item.seasonNumber,
                    episodeNumber = item.episodeNumber,
                    overview = item.overview,
                    runtimeMs = item.runtimeMs,
                    format = format,
                    downloadUrl = JellyfinDownloadUrlBuilder.buildUrlForFormat(session.baseUrl, item.id, format),
                    fileName = fileName,
                    partFilePath = partFile.absolutePath,
                    estimatedTotalBytes =
                        if (format == JellyfinDownloadFormat.ORIGINAL) {
                            0L
                        } else {
                            estimateTranscodedBytes(item.runtimeMs, format)
                        },
                    status = JellyfinOfflineDownloadStatus.QUEUED,
                    primaryImageUrl = item.primaryImageUrl,
                    createdAt = now,
                    updatedAt = now,
                )
            store.upsertDownload(record)
            pumpQueue()
            return Result.success(record)
        }

        suspend fun pauseDownload(downloadId: String) {
            store.updateDownloadStatus(downloadId, JellyfinOfflineDownloadStatus.PAUSED)
            val scheduler = context.getSystemService(JobScheduler::class.java)
            scheduler?.cancel(jobIdFor(downloadId))
            activeFallbackJobs.remove(downloadId)?.cancel()
            waitingWatch.forget(downloadId)
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.remove(downloadId)
            pumpQueue()
        }

        suspend fun resumeDownload(downloadId: String) {
            store.getDownload(downloadId) ?: return
            backoffPendingIds.remove(downloadId)
            if (!isRunningNow(downloadId)) scheduledOrRunningIds.remove(downloadId)
            store.updateDownloadStatus(downloadId, JellyfinOfflineDownloadStatus.QUEUED, errorMessage = null)
            pumpQueue()
        }

        suspend fun cancelDownload(downloadId: String) {
            downloadEngine.cancelAndCleanup(downloadId)
            val scheduler = context.getSystemService(JobScheduler::class.java)
            scheduler?.cancel(jobIdFor(downloadId))
            activeFallbackJobs.remove(downloadId)?.cancel()
            waitingWatch.forget(downloadId)
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.remove(downloadId)
            pumpQueue()
        }

        suspend fun removeDownload(
            downloadId: String,
            deleteLocalFile: Boolean = false,
        ) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            scheduler?.cancel(jobIdFor(downloadId))
            activeFallbackJobs.remove(downloadId)?.cancel()
            waitingWatch.forget(downloadId)
            backoffPendingIds.remove(downloadId)
            scheduledOrRunningIds.remove(downloadId)
            val removed = store.removeDownload(downloadId) ?: return
            if (
                removed.partFilePath.isNotBlank() &&
                (deleteLocalFile || removed.status != JellyfinOfflineDownloadStatus.COMPLETED)
            ) {
                runCatchingCancellable { File(removed.partFilePath).delete() }
            }
            if ((deleteLocalFile || removed.status != JellyfinOfflineDownloadStatus.COMPLETED) && !removed.documentUri.isNullOrBlank()) {
                runCatchingCancellable { safHelper.deleteDocument(removed.documentUri) }
            }
            pumpQueue()
        }

        private fun scheduleUidtJob(
            record: JellyfinOfflineDownloadRecord,
            wifiOnly: Boolean,
        ) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val component = ComponentName(context, JellyfinDownloadJobService::class.java)
            val extras =
                PersistableBundle().apply {
                    putString(JellyfinDownloadJobService.EXTRA_DOWNLOAD_ID, record.id)
                    putString(JellyfinDownloadJobService.EXTRA_TITLE, record.title)
                }
            val networkRequestBuilder =
                NetworkRequest
                    .Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            if (wifiOnly) {
                networkRequestBuilder.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
            val builder =
                JobInfo
                    .Builder(jobIdFor(record.id), component)
                    .setRequiredNetwork(networkRequestBuilder.build())
                    .setExtras(extras)
                    .setEstimatedNetworkBytes(
                        record.totalBytes.coerceAtLeast(10L * 1024L * 1024L),
                        JobInfo.NETWORK_BYTES_UNKNOWN.toLong(),
                    )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                builder.setUserInitiated(true)
            }
            val scheduled =
                runCatchingCancellable { scheduler?.schedule(builder.build()) }.getOrNull() ?: JobScheduler.RESULT_FAILURE
            if (scheduled != JobScheduler.RESULT_SUCCESS) {
                launchFallbackDownload(record.id)
            }
        }

        private fun launchFallbackDownload(downloadId: String) {
            if (activeFallbackJobs[downloadId]?.isActive == true) return
            val job =
                fallbackScope.launch {
                    val transferLocks = acquireJellyfinTransferLocks(context, fallbackScope)
                    try {
                        val record = store.getDownload(downloadId) ?: return@launch
                        if (!record.isActiveOrQueued) return@launch
                        val session = authManager.getCurrentSession()
                        val client =
                            authManager.buildOkHttpClient(
                                session?.trustSelfSignedCerts ?: false,
                                session?.accessToken,
                            )
                        val authHeader =
                            session?.let {
                                JellyfinAuthHeaderBuilder.build(
                                    Build.MODEL.orEmpty(),
                                    it.deviceId,
                                    BuildConfig.VERSION_NAME,
                                    it.accessToken,
                                )
                            }
                        val prefs = themeRepository.observePreferences().first()
                        if (!isNetworkEligibleForDownload(prefs.jellyfinDownloadWifiOnly)) {
                            store.updateDownloadStatus(
                                id = downloadId,
                                status = JellyfinOfflineDownloadStatus.QUEUED,
                                errorMessage = WAITING_FOR_WIFI_MESSAGE,
                            )
                            return@launch
                        }
                        val folderUri =
                            resolveDownloadFolderUri(
                                record = record,
                                moviesFolderUri = prefs.jellyfinMoviesFolderUri,
                                tvFolderUri = prefs.jellyfinTvFolderUri,
                                legacyFolderUri = prefs.jellyfinLocalFolderUri,
                            )
                        val directSafDestination =
                            if (
                                record.format == JellyfinDownloadFormat.ORIGINAL &&
                                !folderUri.isNullOrBlank() &&
                                safHelper.hasPersistedPermission(folderUri)
                            ) {
                                JellyfinDirectSafDestination(
                                    treeUri = Uri.parse(folderUri),
                                    subFolderPath = resolveTvSubfolderPath(record),
                                )
                            } else {
                                null
                            }
                        downloadEngine.executeDownload(
                            record = record,
                            okHttpClient = client,
                            authHeader = authHeader,
                            freeSpaceBytesProvider = {
                                queryAvailableSpaceBytes(context, folderUri)
                            },
                            exportToDestination = { partFile, rec ->
                                exportFallbackFile(partFile, rec, folderUri)
                            },
                            directSafDestination = directSafDestination,
                        )
                    } finally {
                        transferLocks.release()
                        activeFallbackJobs.remove(downloadId)
                        withContext(NonCancellable) {
                            onDownloadFinished(downloadId)
                        }
                    }
                }
            activeFallbackJobs[downloadId] = job
        }

        private fun isNetworkEligibleForDownload(wifiOnly: Boolean): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return !wifiOnly
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            return canRunFallbackDownloadOnNetwork(wifiOnly, isUnmetered, hasInternet)
        }

        private fun exportFallbackFile(
            partFile: File,
            record: JellyfinOfflineDownloadRecord,
            folderUri: String?,
        ): String {
            if (!folderUri.isNullOrBlank() && safHelper.hasPersistedPermission(folderUri)) {
                val availableOnSaf = queryAvailableSpaceBytes(context, folderUri)
                check(availableOnSaf >= partFile.length()) {
                    "Not enough storage space on selected Local Video Folder."
                }
                val treeUri = Uri.parse(folderUri)
                val subFolder = resolveTvSubfolderPath(record)
                val mimeType = if (record.format == JellyfinDownloadFormat.ORIGINAL) "video/*" else "video/mp4"
                val exported = safHelper.copyFileToSaf(treeUri, subFolder, partFile, record.fileName, mimeType).getOrNull()
                if (!exported.isNullOrBlank()) return exported
                Log.w(TAG, "SAF fallback export failed for ${record.fileName}; saving to internal app storage")
            } else if (!folderUri.isNullOrBlank()) {
                Log.w(TAG, "SAF permission missing for $folderUri; saving ${record.fileName} to internal app storage")
            }
            val fallbackDir = File(context.filesDir, "jellyfin_offline/media").apply { mkdirs() }
            val target = File(fallbackDir, record.fileName)
            check(copyPartFileAndCleanup(partFile, target)) {
                "Failed to verify internal fallback copy for ${record.fileName}."
            }
            return Uri.fromFile(target).toString()
        }

        private fun jobIdFor(downloadId: String): Int = jellyfinDownloadJobIdFor(downloadId)

        companion object {
            private const val TAG = "JellyfinDownloadQueue"
            const val WAITING_FOR_WIFI_MESSAGE = "Waiting for Wi-Fi (Wi-Fi-only downloads enabled)."
        }
    }

internal const val JELLYFIN_WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L
internal const val JELLYFIN_WAKE_LOCK_RENEWAL_INTERVAL_MS = 45L * 60L * 1000L

private class JellyfinDownloadTransferLocks(
    private val wakeLock: PowerManager.WakeLock?,
    private val wifiLock: WifiManager.WifiLock?,
    private val renewalJob: Job?,
) {
    fun release() {
        renewalJob?.cancel()
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock.release()
        }
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock.release()
        }
    }
}

@Suppress("DEPRECATION")
private fun acquireJellyfinTransferLocks(
    context: Context,
    renewalScope: CoroutineScope,
): JellyfinDownloadTransferLocks {
    val appContext = context.applicationContext ?: context
    val wakeLock =
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OdinDeck:JellyfinDownload")?.apply {
                setReferenceCounted(false)
                acquire(JELLYFIN_WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()
    val wifiLock =
        runCatching {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val mode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
            wm?.createWifiLock(mode, "OdinDeck:JellyfinDownloadWifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    val renewalJob =
        wakeLock?.let { lock ->
            renewalScope.launch {
                while (true) {
                    delay(JELLYFIN_WAKE_LOCK_RENEWAL_INTERVAL_MS)
                    runCatching { lock.acquire(JELLYFIN_WAKE_LOCK_TIMEOUT_MS) }
                }
            }
        }
    return JellyfinDownloadTransferLocks(wakeLock = wakeLock, wifiLock = wifiLock, renewalJob = renewalJob)
}
