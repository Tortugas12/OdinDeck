package dev.odindeck.launcher.core.media

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class OdinDeckMediaNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        mutableConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        mutableConnected.value = false
    }

    companion object {
        private val mutableConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = mutableConnected.asStateFlow()

        fun componentName(context: Context): ComponentName = ComponentName(context, OdinDeckMediaNotificationListener::class.java)

        fun hasNotificationAccess(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
