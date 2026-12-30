package dev.odindeck.launcher

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.compose.foundation.AndroidComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.HiltAndroidApp
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.storage.StorageReserve
import okio.Path.Companion.toOkioPath
import javax.inject.Inject

@HiltAndroidApp
class OdinDeckApp :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .setJobSchedulerJobIdRange(WORK_MANAGER_JOB_ID_MIN, WORK_MANAGER_JOB_ID_MAX)
                // Without a handler WorkManager crashes the app when storage is too full for its database.
                .setInitializationExceptionHandler { Log.w("OdinDeckApp", "Background work is unavailable", it) }
                .build()

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .memoryCache {
                MemoryCache
                    .Builder()
                    .maxSizeBytes(COIL_MEMORY_CACHE_BYTES)
                    .build()
            }.diskCache {
                DiskCache
                    .Builder()
                    .directory(context.cacheDir.resolve("coil_art_cache").toOkioPath())
                    .maxSizeBytes(COIL_DISK_CACHE_BYTES)
                    .build()
            }.crossfade(150)
            .build()

    override fun onCreate() {
        super.onCreate()
        finishSlowListPrefetches()
        StorageReserve.prepare(this)
        dev.odindeck.launcher.core.diagnostics.CrashLogManager
            .installUncaughtExceptionHandler(this)
        createNotificationChannels()
        dev.odindeck.launcher.data.seerr.SeerrRequestStatusWorker
            .schedule(this)
    }

    /**
     * Compose 1.13 gives a list item that is prepared ahead of scrolling at most one frame, even when the app is idle.
     * An item that needs longer never finishes: it asks for a new frame forever, and while it is half composed it
     * keeps every state change in the app until memory runs out. The earlier idle check gives it all the time it needs.
     */
    @OptIn(ExperimentalFoundationApi::class)
    private fun finishSlowListPrefetches() {
        AndroidComposeFoundationFlags.isPrefetchSchedulerLateFrameDetectionEnabled = false
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val downloadChannel =
            NotificationChannel(
                BrandConfig.downloadNotificationChannelId,
                getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.download_channel_desc)
                setShowBadge(false)
            }
        val syncChannel =
            NotificationChannel(
                BrandConfig.syncNotificationChannelId,
                getString(R.string.sync_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = getString(R.string.sync_channel_desc)
                setShowBadge(false)
            }
        val gpuDriverChannel =
            NotificationChannel(
                CHANNEL_GPU_DRIVERS,
                "GPU Driver Updates",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifications when new compatible GPU drivers are available"
            }
        val seerrChannel =
            NotificationChannel(
                CHANNEL_SEERR_REQUESTS,
                "Seerr Media Requests",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifications when requested movies or TV shows are approved or available"
            }
        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(syncChannel)
        manager.createNotificationChannel(gpuDriverChannel)
        manager.createNotificationChannel(seerrChannel)
    }

    companion object {
        const val CHANNEL_GPU_DRIVERS = "odindeck_gpu_drivers"
        const val CHANNEL_SEERR_REQUESTS = "odindeck_seerr_requests"
        internal const val WORK_MANAGER_JOB_ID_MIN = 1_000
        internal const val WORK_MANAGER_JOB_ID_MAX = 19_999
        private const val COIL_MEMORY_CACHE_BYTES = 48L * 1024L * 1024L
        private const val COIL_DISK_CACHE_BYTES = 150L * 1024L * 1024L

        fun clearImageMemoryCache(context: Context) {
            SingletonImageLoader.get(context).memoryCache?.clear()
        }

        init {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            Shell.setDefaultBuilder(
                Shell.Builder
                    .create()
                    .setTimeout(10),
            )
        }
    }
}
