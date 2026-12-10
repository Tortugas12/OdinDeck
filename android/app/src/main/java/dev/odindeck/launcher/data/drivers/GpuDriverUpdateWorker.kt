package dev.odindeck.launcher.data.drivers

import android.Manifest
import android.app.NotificationManager
import android.content.Context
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
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.flow.first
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
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val cadence = prefsRepo.observePreferences().first().gpuDriverUpdateCadence
            if (cadence.equals(GpuDriverUpdateCadence.OFF.name, ignoreCase = true)) {
                return Result.success()
            }
            val hardware = hardwareDetector.detect()
            val result = feedRepository.fetchAllReleases(hardware)
            val eligible =
                result.releases.filter {
                    it.compatibility == DriverCompatibility.RECOMMENDED ||
                        it.compatibility == DriverCompatibility.COMPATIBLE
                }
            if (eligible.isNotEmpty()) {
                postGroupedNotification(eligible)
            }
            return Result.success()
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
            val notification =
                NotificationCompat
                    .Builder(applicationContext, BrandConfig.syncNotificationChannelId)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("GPU Driver Updates Available")
                    .setContentText(summary)
                    .setGroup(NOTIFICATION_GROUP)
                    .setAutoCancel(true)
                    .build()
            manager.notify(NOTIFICATION_ID, notification)
        }

        companion object {
            const val WORK_NAME = "odindeck_gpu_driver_update"
            private const val NOTIFICATION_GROUP = "odindeck_gpu_driver_updates"
            private const val NOTIFICATION_ID = 4102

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
