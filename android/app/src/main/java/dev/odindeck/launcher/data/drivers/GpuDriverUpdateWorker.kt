package dev.odindeck.launcher.data.drivers

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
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
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.OdinDeckApp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

@HiltWorker
class GpuDriverUpdateWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val hardwareDetector: GpuHardwareDetector,
        private val feedRepository: GpuDriverFeedRepository,
        private val prefsRepo: ThemePackRepository,
        private val json: Json,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val prefs = prefsRepo.observePreferences().first()
            if (prefs.gpuDriverUpdateCadence.equals(GpuDriverUpdateCadence.OFF.name, ignoreCase = true)) {
                return Result.success()
            }
            val hardware = hardwareDetector.detect()
            val result = feedRepository.fetchAllReleases(hardware)
            val eligible =
                result.releases.filter {
                    it.compatibility == DriverCompatibility.RECOMMENDED ||
                        it.compatibility == DriverCompatibility.COMPATIBLE
                }
            val previouslyNotified = decodeNotifiedIds(prefs.gpuDriverNotifiedReleaseIdsJson)
            val newlySeen = eligible.filterNot { it.id in previouslyNotified }
            if (newlySeen.isNotEmpty()) {
                postGroupedNotification(newlySeen)
                val updatedIds = (previouslyNotified + newlySeen.map { it.id }).toList().takeLast(MAX_NOTIFIED_IDS)
                val encoded = json.encodeToString(ListSerializer(String.serializer()), updatedIds)
                prefsRepo.updatePreferences { it.copy(gpuDriverNotifiedReleaseIdsJson = encoded) }
            }
            return Result.success()
        }

        private fun decodeNotifiedIds(raw: String?): Set<String> {
            if (raw.isNullOrBlank()) return emptySet()
            return runCatching {
                json.decodeFromString(ListSerializer(String.serializer()), raw).toSet()
            }.getOrDefault(emptySet())
        }

        private fun postGroupedNotification(releases: List<GpuDriverRelease>) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted =
                    ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
            val top = releases.first()
            val summary =
                if (releases.size == 1) {
                    "${top.tagName} (${top.assetName})"
                } else {
                    "${releases.size} compatible GPU drivers available (${top.tagName} + more)"
                }
            val launchIntent =
                Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_GPU_DRIVERS, true)
                }
            val contentIntent =
                PendingIntent.getActivity(
                    applicationContext,
                    NOTIFICATION_ID,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val notification =
                NotificationCompat
                    .Builder(applicationContext, OdinDeckApp.CHANNEL_GPU_DRIVERS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("GPU Driver Updates Available")
                    .setContentText(summary)
                    .setContentIntent(contentIntent)
                    .setGroup(NOTIFICATION_GROUP)
                    .setAutoCancel(true)
                    .build()
            manager.notify(NOTIFICATION_ID, notification)
        }

        companion object {
            const val WORK_NAME = "odindeck_gpu_driver_update"
            const val EXTRA_OPEN_GPU_DRIVERS = "dev.odindeck.launcher.OPEN_GPU_DRIVERS"
            private const val NOTIFICATION_GROUP = "odindeck_gpu_driver_updates"
            private const val NOTIFICATION_ID = 4102
            private const val MAX_NOTIFIED_IDS = 128

            fun schedule(
                context: Context,
                cadence: GpuDriverUpdateCadence,
            ) {
                val wm = WorkManager.getInstance(context)
                if (cadence == GpuDriverUpdateCadence.OFF) {
                    wm.cancelUniqueWork(WORK_NAME)
                    return
                }
                val intervalDays = if (cadence == GpuDriverUpdateCadence.WEEKLY) 7L else 1L
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .build()
                val request =
                    PeriodicWorkRequestBuilder<GpuDriverUpdateWorker>(intervalDays, TimeUnit.DAYS)
                        .setConstraints(constraints)
                        .build()
                wm.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }
        }
    }
