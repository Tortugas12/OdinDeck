package dev.odindeck.launcher.data.download

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.theme.ThemePackRepository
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

internal const val ROMM_DOWNLOAD_JOB_ID_MIN = 30_000
internal const val ROMM_DOWNLOAD_JOB_ID_SPAN = 20_000
internal const val ROMM_DOWNLOAD_JOB_ID_MAX = ROMM_DOWNLOAD_JOB_ID_MIN + ROMM_DOWNLOAD_JOB_ID_SPAN - 1

internal fun rommDownloadJobIdFor(taskId: String): Int =
    ROMM_DOWNLOAD_JOB_ID_MIN + ((taskId.hashCode() and 0x7FFFFFFF) % ROMM_DOWNLOAD_JOB_ID_SPAN)

internal fun shouldRescheduleDownloadJob(
    isFailure: Boolean,
    currentStatus: String?,
): Boolean = isFailure && currentStatus == DownloadStatus.QUEUED.name

/**
 * Android 15 User-Initiated Data Transfer (UIDT) JobService for multi-GB ROM downloads.
 * Immune to Android 15's 6-hour rolling timeout on FOREGROUND_SERVICE_TYPE_DATA_SYNC.
 */
@AndroidEntryPoint
class RomDownloadJobService : JobService() {
    @Inject
    lateinit var downloadEngine: RomDownloadEngine

    @Inject
    lateinit var downloadTaskDao: DownloadTaskDao

    @Inject
    lateinit var authManager: RommAuthManager

    @Inject
    lateinit var downloadQueueManager: DownloadQueueManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs get() = downloadQueueManager.activeJobs

    override fun onStartJob(params: JobParameters): Boolean {
        val taskId = params.extras.getString(EXTRA_TASK_ID) ?: return false
        // Android ends the whole app if this is not shown within ten seconds, so it cannot wait for the queue or the database.
        val knownTitle = params.extras.getString(EXTRA_TITLE).orEmpty()
        postProgress(params, taskId, knownTitle, 0, indeterminate = true, removeWhenDone = true)
        val stopCause = { SystemPreemptionCancellationException("RomDownloadJobService restarted") }
        downloadQueueManager.onTaskStarted(taskId)
        activeJobs.start(
            scope = serviceScope,
            id = taskId,
            stopCause = stopCause,
            onNeverRan = { downloadQueueManager.onTaskNeverRan(taskId) },
        ) { runTask(params, taskId) }
        return true
    }

    private suspend fun runTask(
        params: JobParameters,
        taskId: String,
    ) {
        var shouldCallFinished = false
        val transferLocks = acquireTransferLocks(this, serviceScope)
        try {
            val task = downloadTaskDao.getById(taskId)
            if (task == null || !isRommTaskRunnableStatus(task.status)) {
                shouldCallFinished = true
                jobFinished(params, false)
                return
            }
            postProgress(params, taskId, task.gameTitle, 0, indeterminate = true)
            val token = authManager.getStoredToken()
            val authHeader = token?.let { authManager.buildBearerHeader(it) }
            val result =
                downloadEngine.executeTask(task, authHeader) { progress ->
                    val pct = (progress.fraction * 100).toInt()
                    postProgress(params, taskId, task.gameTitle, pct, indeterminate = false)
                }
            val updatedTask = downloadTaskDao.getById(taskId)
            val shouldReschedule =
                shouldRescheduleDownloadJob(
                    isFailure = result.isFailure,
                    currentStatus = updatedTask?.status,
                )
            postTerminalIfFinished(taskId, task.gameTitle, updatedTask)
            shouldCallFinished = !shouldReschedule
            jobFinished(params, shouldReschedule)
        } finally {
            transferLocks.release()
            val isLatestRun = activeJobs.finish(taskId, currentCoroutineContext()[Job])
            withContext(NonCancellable) {
                if (!isLatestRun) return@withContext
                if (shouldCallFinished) {
                    downloadQueueManager.onTaskFinished(taskId)
                } else {
                    downloadQueueManager.onTaskStoppedForRetry(taskId)
                }
            }
        }
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val taskId = params.extras.getString(EXTRA_TASK_ID)
        val stopCause = SystemPreemptionCancellationException("RomDownloadJobService.onStopJob")
        activeJobs.stop(taskId, stopCause)
        return true
    }

    override fun onNetworkChanged(params: JobParameters) {
        // Active HTTP transfers handle transient network changes via retry/resume.
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun postProgress(
        params: JobParameters,
        taskId: String,
        title: String,
        percent: Int,
        indeterminate: Boolean,
        removeWhenDone: Boolean = false,
    ) {
        val notification = buildRomDownloadProgressNotification(this, taskId, title, percent, indeterminate)
        val notificationId = romDownloadNotificationIdFor(taskId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val whenDone = if (removeWhenDone) JOB_END_NOTIFICATION_POLICY_REMOVE else JOB_END_NOTIFICATION_POLICY_DETACH
            setNotification(params, notificationId, notification, whenDone)
        } else if (!removeWhenDone) {
            notifyRomDownloadSafely(this, notificationId, notification)
        }
    }

    private fun postTerminalIfFinished(
        taskId: String,
        title: String,
        updatedTask: DownloadTaskEntity?,
    ) {
        when (updatedTask?.status) {
            DownloadStatus.COMPLETED.name -> {
                notifyRomDownloadSafely(
                    this,
                    romDownloadNotificationIdFor(taskId),
                    buildRomDownloadTerminalNotification(this, title, succeeded = true),
                )
            }
            DownloadStatus.FAILED.name -> {
                notifyRomDownloadSafely(
                    this,
                    romDownloadNotificationIdFor(taskId),
                    buildRomDownloadTerminalNotification(this, title, succeeded = false, errorMessage = updatedTask.errorMessage),
                )
            }
            DownloadStatus.PAUSED.name -> {
                val pct =
                    if (updatedTask.totalBytes > 0L) {
                        ((updatedTask.bytesDownloaded * 100L) / updatedTask.totalBytes).toInt()
                    } else {
                        0
                    }
                notifyRomDownloadSafely(
                    this,
                    romDownloadNotificationIdFor(taskId),
                    buildRomDownloadProgressNotification(this, taskId, title, pct, indeterminate = false, isPaused = true),
                )
            }
            DownloadStatus.CANCELLED.name -> cancelRomDownloadNotification(this, taskId)
        }
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TITLE = "extra_title"
        const val ACTION_PAUSE = "dev.odindeck.launcher.action.ROM_PAUSE"
        const val ACTION_RESUME = "dev.odindeck.launcher.action.ROM_RESUME"
        const val ACTION_CANCEL = "dev.odindeck.launcher.action.ROM_CANCEL"
    }
}

@Singleton
class DownloadQueueManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val downloadTaskDao: DownloadTaskDao,
        private val serverConfigDao: ServerConfigDao,
        private val authManager: RommAuthManager,
        private val safHelper: dev.odindeck.launcher.core.storage.SafDirectoryHelper,
        private val downloadEngine: RomDownloadEngine,
        private val themeRepository: ThemePackRepository,
    ) {
        private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val activeFallbackJobs = ConcurrentHashMap<String, Job>()
        private val scheduledOrRunningTaskIds = ConcurrentHashMap.newKeySet<String>()
        private val backoffPendingTaskIds = ConcurrentHashMap.newKeySet<String>()

        @Volatile
        private var prioritizedTaskId: String? = null
        private val queuePumpMutex = Mutex()
        internal val activeJobs = ActiveDownloadJobs()
        private val waitingWatch = WaitingDownloadWatch(fallbackScope, isWaiting = ::isWaitingForJob, startAgain = ::startAgain)
        private val prefs by lazy {
            context.getSharedPreferences(PREFS_NAME_ROMM_DOWNLOADS, Context.MODE_PRIVATE)
        }
        private val mutableMaxConcurrentDownloads =
            MutableStateFlow(
                clampMaxConcurrentRommDownloads(
                    prefs.getInt(PREF_KEY_MAX_CONCURRENT_DOWNLOADS, DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS),
                ),
            )
        val maxConcurrentDownloads: StateFlow<Int> = mutableMaxConcurrentDownloads.asStateFlow()

        suspend fun setMaxConcurrentDownloads(limit: Int) {
            val clamped = clampMaxConcurrentRommDownloads(limit)
            prefs.edit().putInt(PREF_KEY_MAX_CONCURRENT_DOWNLOADS, clamped).apply()
            mutableMaxConcurrentDownloads.value = clamped
            pumpQueue()
        }

        fun onTaskStarted(taskId: String) {
            if (prioritizedTaskId == taskId) {
                prioritizedTaskId = null
            }
            backoffPendingTaskIds.remove(taskId)
            scheduledOrRunningTaskIds.add(taskId)
        }

        suspend fun onTaskStoppedForRetry(taskId: String) {
            scheduledOrRunningTaskIds.remove(taskId)
            backoffPendingTaskIds.add(taskId)
            waitingWatch.watch(taskId)
            pumpQueue()
        }

        fun onTaskNeverRan(taskId: String) {
            fallbackScope.launch { onTaskStoppedForRetry(taskId) }
        }

        private suspend fun isWaitingForJob(taskId: String): Boolean =
            !isRunningNow(taskId) &&
                downloadTaskDao.getById(taskId)?.status == DownloadStatus.QUEUED.name

        private fun isRunningNow(taskId: String): Boolean = activeJobs.isRunning(taskId) || activeFallbackJobs[taskId]?.isActive == true

        /** The user asked for this download, so a job that Android was asked to start but hasn't must not hold it back. */
        private fun allowNewStart(taskId: String) {
            backoffPendingTaskIds.remove(taskId)
            if (!isRunningNow(taskId)) scheduledOrRunningTaskIds.remove(taskId)
        }

        private suspend fun startAgain(taskId: String) {
            backoffPendingTaskIds.remove(taskId)
            scheduledOrRunningTaskIds.remove(taskId)
            pumpQueue()
        }

        suspend fun onTaskFinished(taskId: String) {
            waitingWatch.forget(taskId)
            backoffPendingTaskIds.remove(taskId)
            scheduledOrRunningTaskIds.remove(taskId)
            pumpQueue()
        }

        /**
         * Puts downloads that claim to be running, but that nothing in this process is working on,
         * back in the queue. A force stop also removes their JobScheduler job, so without this they
         * would stay at "Downloading" forever.
         */
        suspend fun resumeInterrupted() {
            val now = System.currentTimeMillis()
            downloadTaskDao
                .observeActive()
                .first()
                .filter {
                    (it.status == DownloadStatus.DOWNLOADING.name || it.status == DownloadStatus.EXTRACTING.name) &&
                        !isInProgressHere(it.taskId)
                }.forEach { downloadTaskDao.updateStatus(it.taskId, DownloadStatus.QUEUED.name, null, now) }
            pumpQueue()
        }

        private fun isInProgressHere(taskId: String): Boolean =
            taskId in scheduledOrRunningTaskIds || activeFallbackJobs[taskId]?.isActive == true

        suspend fun pumpQueue() {
            queuePumpMutex.withLock {
                val activeAndQueued =
                    downloadTaskDao.observeActive().first().filter { isRommTaskRunnableStatus(it.status) }
                val liveIds = activeAndQueued.map { it.taskId }.toSet()
                scheduledOrRunningTaskIds.retainAll(liveIds)
                backoffPendingTaskIds.retainAll(liveIds)
                val toStart =
                    selectRommTasksToStart(
                        tasks = activeAndQueued,
                        maxConcurrent = mutableMaxConcurrentDownloads.value,
                        activeTaskIds = scheduledOrRunningTaskIds,
                        backoffTaskIds = backoffPendingTaskIds,
                        prioritizedTaskId = prioritizedTaskId,
                    )
                val wifiOnly = themeRepository.observePreferences().first().romDownloadWifiOnly
                for (nextTask in toStart) {
                    // Android may have started this job by itself. Asking again would stop that run.
                    if (activeJobs.isRunning(nextTask.taskId)) continue
                    scheduledOrRunningTaskIds.add(nextTask.taskId)
                    scheduleUidtJob(nextTask, wifiOnly)
                    waitingWatch.watch(nextTask.taskId)
                }
            }
        }

        suspend fun enqueueRomDownload(
            game: GameEntity,
            extractArchive: Boolean = true,
        ): Result<DownloadTaskEntity> {
            val existingActive = downloadTaskDao.getActiveForGame(game.id)
            if (existingActive != null) {
                if (existingActive.status == DownloadStatus.PAUSED.name || !isRunningNow(existingActive.taskId)) {
                    resumeTask(existingActive.taskId)
                }
                return Result.success(existingActive)
            }
            val config =
                serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)
                    ?: return Result.failure(IllegalStateException("RomM server is not configured."))
            val candidates = authManager.resolveCandidateBaseUrls(config)
            if (candidates.isEmpty()) {
                return Result.failure(IllegalStateException("RomM server URL is blank."))
            }
            val romId =
                game.remoteId.toLongOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid RomM ID for ${game.title}"))
            val fileName = game.fileName.ifBlank { "${game.title}.rom" }
            val url = buildRomDownloadUrl(candidates.first(), romId, fileName)

            val taskId = UUID.randomUUID().toString()
            val stagingDir = safHelper.stagingDirForTask(taskId)
            val targetFile = File(stagingDir, fileName)
            val partFile = File(stagingDir, "$fileName.part")
            val now = System.currentTimeMillis()
            val task =
                DownloadTaskEntity(
                    taskId = taskId,
                    gameId = game.id,
                    romId = romId,
                    gameTitle = game.title,
                    platformSlug = game.platformSlug,
                    fileName = fileName,
                    downloadUrl = url,
                    targetPath = targetFile.absolutePath,
                    partFilePath = partFile.absolutePath,
                    bytesDownloaded = if (partFile.exists()) partFile.length() else 0L,
                    totalBytes = game.fileSizeBytes,
                    status = DownloadStatus.QUEUED.name,
                    extractArchive = extractArchive,
                    createdAt = now,
                    updatedAt = now,
                )
            downloadTaskDao.upsert(task)
            pumpQueue()
            return Result.success(task)
        }

        companion object {
            fun buildRomDownloadUrl(
                baseUrl: String,
                romId: Long,
                fileName: String,
            ): String {
                val cleanBase = baseUrl.trimEnd('/')
                val encodedFile =
                    dev.odindeck.launcher.core.storage.SafDirectoryHelper
                        .encodeUrlPathSegment(fileName)
                return "$cleanBase/api/roms/$romId/content/$encodedFile"
            }
        }

        suspend fun pauseTask(taskId: String) {
            if (prioritizedTaskId == taskId) {
                prioritizedTaskId = null
            }
            // Persist PAUSED before cancelling JobScheduler so any resulting onStopJob
            // SystemPreemptionCancellationException preserves PAUSED instead of reverting to QUEUED.
            downloadTaskDao.updateStatus(taskId, DownloadStatus.PAUSED.name, null, System.currentTimeMillis())
            downloadEngine.markPausedInLiveProgress(taskId)
            val scheduler = context.getSystemService(JobScheduler::class.java)
            scheduler?.cancel(jobIdFor(taskId))
            activeFallbackJobs.remove(taskId)?.cancel()
            waitingWatch.forget(taskId)
            backoffPendingTaskIds.remove(taskId)
            scheduledOrRunningTaskIds.remove(taskId)
            pumpQueue()
        }

        /**
         * Steam-style "Start Now": preempts any currently active download back to [DownloadStatus.QUEUED]
         * (preserving its progress so it resumes automatically afterward) and immediately starts [taskId].
         */
        suspend fun prioritizeTask(taskId: String) {
            downloadTaskDao.getById(taskId) ?: return
            val now = System.currentTimeMillis()
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val activeTasks = downloadTaskDao.observeActive().first()
            val otherActiveIds =
                (
                    activeTasks
                        .filter { it.status == DownloadStatus.DOWNLOADING.name }
                        .map { it.taskId } + scheduledOrRunningTaskIds
                ).filter { it != taskId }.distinct()

            prioritizedTaskId = taskId
            downloadEngine.resetRetryCount(taskId)
            allowNewStart(taskId)
            downloadTaskDao.updateStatus(taskId, DownloadStatus.QUEUED.name, null, now)

            for (otherId in otherActiveIds) {
                downloadTaskDao.updateStatus(otherId, DownloadStatus.QUEUED.name, null, now)
                downloadEngine.markPausedInLiveProgress(otherId)
                scheduler?.cancel(jobIdFor(otherId))
                activeFallbackJobs.remove(otherId)?.cancel()
                backoffPendingTaskIds.remove(otherId)
                scheduledOrRunningTaskIds.remove(otherId)
            }
            pumpQueue()
        }

        suspend fun resumeTask(taskId: String) {
            downloadTaskDao.getById(taskId) ?: return
            downloadEngine.resetRetryCount(taskId)
            allowNewStart(taskId)
            downloadTaskDao.updateStatus(taskId, DownloadStatus.QUEUED.name, null, System.currentTimeMillis())
            pumpQueue()
        }

        suspend fun cancelTask(taskId: String) {
            if (prioritizedTaskId == taskId) {
                prioritizedTaskId = null
            }
            downloadEngine.cancelAndCleanup(taskId)
            cancelRomDownloadNotification(context, taskId)
            val scheduler = context.getSystemService(JobScheduler::class.java)
            scheduler?.cancel(jobIdFor(taskId))
            activeFallbackJobs.remove(taskId)?.cancel()
            waitingWatch.forget(taskId)
            backoffPendingTaskIds.remove(taskId)
            scheduledOrRunningTaskIds.remove(taskId)
            pumpQueue()
        }

        private fun scheduleUidtJob(
            task: DownloadTaskEntity,
            wifiOnly: Boolean,
        ) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val component = ComponentName(context, RomDownloadJobService::class.java)
            val extras =
                PersistableBundle().apply {
                    putString(RomDownloadJobService.EXTRA_TASK_ID, task.taskId)
                    putString(RomDownloadJobService.EXTRA_TITLE, task.gameTitle)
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
                    .Builder(jobIdFor(task.taskId), component)
                    .setRequiredNetwork(networkRequestBuilder.build())
                    .setExtras(extras)
                    .setEstimatedNetworkBytes(
                        task.totalBytes.coerceAtLeast(1024L * 1024L),
                        JobInfo.NETWORK_BYTES_UNKNOWN.toLong(),
                    )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                builder.setUserInitiated(true)
            }
            val scheduled = runCatching { scheduler?.schedule(builder.build()) }.getOrNull() ?: JobScheduler.RESULT_FAILURE
            if (scheduled != JobScheduler.RESULT_SUCCESS) {
                launchFallbackDownload(task.taskId, wifiOnly)
            }
        }

        private fun launchFallbackDownload(
            taskId: String,
            wifiOnly: Boolean,
        ) {
            if (activeFallbackJobs[taskId]?.isActive == true) return
            val job =
                fallbackScope.launch {
                    val transferLocks = acquireTransferLocks(context, fallbackScope)
                    try {
                        val task = downloadTaskDao.getById(taskId) ?: return@launch
                        if (!isRommTaskRunnableStatus(task.status)) return@launch
                        if (!isNetworkEligibleForRomDownload(context, wifiOnly)) {
                            downloadTaskDao.updateStatus(
                                taskId = taskId,
                                status = DownloadStatus.QUEUED.name,
                                errorMessage = "Waiting for Wi-Fi connection.",
                                updatedAt = System.currentTimeMillis(),
                            )
                            return@launch
                        }
                        notifyRomDownloadSafely(
                            context,
                            romDownloadNotificationIdFor(taskId),
                            buildRomDownloadProgressNotification(context, taskId, task.gameTitle, 0, indeterminate = true),
                        )
                        val token = authManager.getStoredToken()
                        val authHeader = token?.let { authManager.buildBearerHeader(it) }
                        downloadEngine.executeTask(task, authHeader) { progress ->
                            notifyRomDownloadSafely(
                                context,
                                romDownloadNotificationIdFor(taskId),
                                buildRomDownloadProgressNotification(
                                    context,
                                    taskId,
                                    task.gameTitle,
                                    (progress.fraction * 100).toInt(),
                                    indeterminate = false,
                                ),
                            )
                        }
                        val finalTask = downloadTaskDao.getById(taskId)
                        when (finalTask?.status) {
                            DownloadStatus.COMPLETED.name ->
                                notifyRomDownloadSafely(
                                    context,
                                    romDownloadNotificationIdFor(taskId),
                                    buildRomDownloadTerminalNotification(context, task.gameTitle, succeeded = true),
                                )
                            DownloadStatus.FAILED.name ->
                                notifyRomDownloadSafely(
                                    context,
                                    romDownloadNotificationIdFor(taskId),
                                    buildRomDownloadTerminalNotification(
                                        context,
                                        task.gameTitle,
                                        succeeded = false,
                                        errorMessage = finalTask.errorMessage,
                                    ),
                                )
                            DownloadStatus.CANCELLED.name -> cancelRomDownloadNotification(context, taskId)
                        }
                    } finally {
                        transferLocks.release()
                        activeFallbackJobs.remove(taskId)
                        onTaskFinished(taskId)
                    }
                }
            activeFallbackJobs[taskId] = job
        }

        private fun jobIdFor(taskId: String): Int = rommDownloadJobIdFor(taskId)
    }

internal const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L
internal const val WAKE_LOCK_RENEWAL_INTERVAL_MS = 45L * 60L * 1000L

internal fun launchWakeLockRenewalJob(
    scope: CoroutineScope,
    intervalMs: Long = WAKE_LOCK_RENEWAL_INTERVAL_MS,
    onRenew: () -> Unit,
): Job =
    scope.launch {
        while (true) {
            delay(intervalMs)
            runCatching { onRenew() }
        }
    }

private class DownloadTransferLocks(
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
private fun acquireTransferLocks(
    context: Context,
    renewalScope: CoroutineScope,
): DownloadTransferLocks {
    val appContext = context.applicationContext ?: context
    val wakeLock =
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OdinDeck:RomDownload")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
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
            wm?.createWifiLock(mode, "OdinDeck:RomDownloadWifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    val renewalJob =
        wakeLock?.let { lock ->
            launchWakeLockRenewalJob(renewalScope) {
                lock.acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }
    return DownloadTransferLocks(wakeLock = wakeLock, wifiLock = wifiLock, renewalJob = renewalJob)
}
