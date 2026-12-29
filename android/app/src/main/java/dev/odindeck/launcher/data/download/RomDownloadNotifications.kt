@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.data.download

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.BrandConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

internal const val ROM_NOTIFICATION_ID_BASE = 4100

internal fun romDownloadNotificationIdFor(taskId: String): Int = ROM_NOTIFICATION_ID_BASE + (taskId.hashCode() and 0x0FFF)

internal fun canRunRomFallbackDownloadOnNetwork(
    wifiOnly: Boolean,
    isUnmeteredNetwork: Boolean,
    hasInternet: Boolean,
): Boolean = hasInternet && (!wifiOnly || isUnmeteredNetwork)

internal fun isNetworkEligibleForRomDownload(
    context: Context,
    wifiOnly: Boolean,
): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    return canRunRomFallbackDownloadOnNetwork(wifiOnly, isUnmetered, hasInternet)
}

internal fun buildRomDownloadProgressNotification(
    context: Context,
    taskId: String,
    title: String,
    percent: Int,
    indeterminate: Boolean,
    isPaused: Boolean = false,
): Notification {
    val toggleAction =
        if (isPaused) {
            buildRomActionPendingIntent(context, taskId, RomDownloadJobService.ACTION_RESUME, 1)
        } else {
            buildRomActionPendingIntent(context, taskId, RomDownloadJobService.ACTION_PAUSE, 2)
        }
    val cancelAction = buildRomActionPendingIntent(context, taskId, RomDownloadJobService.ACTION_CANCEL, 3)
    return NotificationCompat
        .Builder(context, BrandConfig.downloadNotificationChannelId)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("${BrandConfig.appName} — ${if (isPaused) "Paused" else "Downloading"}")
        .setContentText(title)
        .setOngoing(!isPaused)
        .setOnlyAlertOnce(true)
        .setProgress(100, percent.coerceIn(0, 100), indeterminate)
        .addAction(0, if (isPaused) "Resume" else "Pause", toggleAction)
        .addAction(0, "Cancel", cancelAction)
        .build()
}

internal fun buildRomDownloadTerminalNotification(
    context: Context,
    title: String,
    succeeded: Boolean,
    errorMessage: String? = null,
): Notification {
    val heading = if (succeeded) "Download Complete" else "Download Failed"
    val body =
        if (succeeded) {
            "$title is ready to play."
        } else {
            errorMessage?.takeIf { it.isNotBlank() } ?: "Failed to download $title."
        }
    return NotificationCompat
        .Builder(context, BrandConfig.downloadNotificationChannelId)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("${BrandConfig.appName} — $heading")
        .setContentText(body)
        .setOngoing(false)
        .setAutoCancel(true)
        .setProgress(0, 0, false)
        .build()
}

internal fun notifyRomDownloadSafely(
    context: Context,
    notificationId: Int,
    notification: Notification,
) {
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    runCatching {
        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
}

internal fun cancelRomDownloadNotification(
    context: Context,
    taskId: String,
) {
    runCatching {
        NotificationManagerCompat.from(context).cancel(romDownloadNotificationIdFor(taskId))
    }
}

private fun buildRomActionPendingIntent(
    context: Context,
    taskId: String,
    action: String,
    codeOffset: Int,
): PendingIntent {
    val intent =
        Intent(context, RomDownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(RomDownloadJobService.EXTRA_TASK_ID, taskId)
        }
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val requestCode = (taskId.hashCode() and 0x0FFF) * 10 + codeOffset
    return PendingIntent.getBroadcast(context, requestCode, intent, flags)
}

@AndroidEntryPoint
class RomDownloadActionReceiver : BroadcastReceiver() {
    @Inject
    lateinit var downloadQueueManager: DownloadQueueManager

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val taskId = intent.getStringExtra(RomDownloadJobService.EXTRA_TASK_ID) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    RomDownloadJobService.ACTION_PAUSE -> downloadQueueManager.pauseTask(taskId)
                    RomDownloadJobService.ACTION_RESUME -> downloadQueueManager.resumeTask(taskId)
                    RomDownloadJobService.ACTION_CANCEL -> downloadQueueManager.cancelTask(taskId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
