package dev.odindeck.launcher.data.seerr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.odindeck.launcher.OdinDeckApp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

@Serializable
data class SeerrRequestSnapshot(
    val requestId: Int,
    val title: String,
    val requestStatusCode: Int,
    val mediaStatusCode: Int,
)

data class SeerrStatusNotification(
    val requestId: Int,
    val title: String,
    val badge: String,
    val body: String,
)

internal fun detectSeerrStatusNotifications(
    previous: Map<Int, SeerrRequestSnapshot>,
    current: List<SeerrRequestSnapshot>,
    isInitialSeed: Boolean,
): List<SeerrStatusNotification> {
    if (isInitialSeed || current.isEmpty()) return emptyList()
    val alerts = mutableListOf<SeerrStatusNotification>()
    for (item in current) {
        val prev = previous[item.requestId] ?: continue
        val prevMedia = SeerrMediaStatus.fromCode(prev.mediaStatusCode)
        val currMedia = SeerrMediaStatus.fromCode(item.mediaStatusCode)
        val prevReq = SeerrRequestStatus.fromCode(prev.requestStatusCode)
        val currReq = SeerrRequestStatus.fromCode(item.requestStatusCode)

        val becameAvailable =
            !prevMedia.isAvailableOrPartial && currMedia.isAvailableOrPartial
        val becameApproved =
            prevReq == SeerrRequestStatus.PENDING_APPROVAL && currReq == SeerrRequestStatus.APPROVED

        when {
            becameAvailable -> {
                val label = if (currMedia == SeerrMediaStatus.PARTIALLY_AVAILABLE) "Partially Available" else "Available"
                alerts.add(
                    SeerrStatusNotification(
                        requestId = item.requestId,
                        title = item.title,
                        badge = label,
                        body = "\"${item.title}\" is now $label in Jellyfin.",
                    ),
                )
            }
            becameApproved -> {
                alerts.add(
                    SeerrStatusNotification(
                        requestId = item.requestId,
                        title = item.title,
                        badge = "Approved",
                        body = "Your Seerr request for \"${item.title}\" was approved.",
                    ),
                )
            }
        }
    }
    return alerts
}

/**
 * Periodic WorkManager job that polls Seerr requests and posts Android notifications when a
 * pending or processing movie/TV request becomes Approved or Available.
 */
@HiltWorker
class SeerrRequestStatusWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val seerrRepository: SeerrRepository,
    ) : CoroutineWorker(appContext, workerParams) {
        private val json = Json { ignoreUnknownKeys = true }

        override suspend fun doWork(): Result {
            val result = seerrRepository.getRequestsEnriched(filter = "all", take = POLL_LIMIT, skip = 0)
            if (result !is SeerrRepository.SeerrResult.Success) {
                return Result.success()
            }
            val currentSnapshots =
                result.data.map { enriched ->
                    val req = enriched.request
                    val title = enriched.summary?.title?.takeIf { it.isNotBlank() } ?: "Media #${req.id}"
                    SeerrRequestSnapshot(
                        requestId = req.id,
                        title = title,
                        requestStatusCode = req.status,
                        mediaStatusCode = req.media?.status ?: SeerrMediaStatus.UNKNOWN.code,
                    )
                }
            val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val rawPrev = prefs.getString(KEY_SNAPSHOTS, null)
            val isInitialSeed = rawPrev == null
            val previousMap =
                if (rawPrev != null) {
                    runCatching {
                        json.decodeFromString<List<SeerrRequestSnapshot>>(rawPrev).associateBy { it.requestId }
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
            val alerts = detectSeerrStatusNotifications(previousMap, currentSnapshots, isInitialSeed)
            prefs.edit().putString(KEY_SNAPSHOTS, json.encodeToString(currentSnapshots)).apply()
            alerts.forEach(::postNotification)
            return Result.success()
        }

        private fun postNotification(alert: SeerrStatusNotification) {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val notification =
                NotificationCompat
                    .Builder(applicationContext, OdinDeckApp.CHANNEL_SEERR_REQUESTS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("${BrandConfig.appName} — ${alert.badge}")
                    .setContentText(alert.body)
                    .setAutoCancel(true)
                    .build()
            runCatching {
                NotificationManagerCompat
                    .from(applicationContext)
                    .notify(NOTIFICATION_ID_BASE + (alert.requestId and 0x0FFF), notification)
            }
        }

        companion object {
            private const val WORK_NAME = "odindeck_seerr_request_status"
            private const val PREFS_NAME = "seerr_request_status_snapshots"
            private const val KEY_SNAPSHOTS = "snapshots_json"
            private const val POLL_LIMIT = 40
            private const val POLL_INTERVAL_MINUTES = 30L
            private const val NOTIFICATION_ID_BASE = 6200

            fun schedule(context: Context) {
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                val request =
                    PeriodicWorkRequestBuilder<SeerrRequestStatusWorker>(
                        POLL_INTERVAL_MINUTES,
                        TimeUnit.MINUTES,
                    ).setConstraints(constraints)
                        .build()
                runCatching {
                    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                        WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request,
                    )
                }
            }
        }
    }
