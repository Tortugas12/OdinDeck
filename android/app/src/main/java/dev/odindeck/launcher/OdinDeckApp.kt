package dev.odindeck.launcher

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import dev.odindeck.launcher.core.config.BrandConfig
import javax.inject.Inject

@HiltAndroidApp
class OdinDeckApp :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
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
        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(syncChannel)
    }
}
