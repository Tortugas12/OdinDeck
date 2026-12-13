package dev.odindeck.launcher.core.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.IBinder
import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android 13-17 compliant background media waker.
 *
 * Never calls `startActivity()` from background/overlay context. Uses a bounded 3-stage sequence:
 * 1. Connect via `android.media.browse.MediaBrowser` to the package's `MediaBrowserService`.
 * 2. Fallback: bind `MediaSessionService` / `MediaBrowserService` briefly to spin up the process.
 * 3. Dispatch package-scoped `Intent.ACTION_MEDIA_BUTTON` (`KEYCODE_MEDIA_PLAY`).
 */
@Singleton
open class MediaBackgroundWaker
    @Inject
    constructor() {
        open suspend fun warmInBackground(
            context: Context,
            packageName: String,
        ): Boolean {
            if (packageName.isBlank()) return false
            val appContext = context.applicationContext ?: context
            if (connectViaMediaBrowser(appContext, packageName, triggerPlay = false)) {
                return true
            }
            return bindMediaServiceBriefly(appContext, packageName)
        }

        open suspend fun wakeAndPlay(
            context: Context,
            packageName: String,
        ): Boolean {
            if (packageName.isBlank()) return false
            val appContext = context.applicationContext ?: context
            val connectedAndPlayed = connectViaMediaBrowser(appContext, packageName, triggerPlay = true)
            if (connectedAndPlayed) {
                return true
            }
            bindMediaServiceBriefly(appContext, packageName)
            return dispatchMediaPlayButton(appContext, packageName)
        }

        private suspend fun connectViaMediaBrowser(
            appContext: Context,
            packageName: String,
            triggerPlay: Boolean,
        ): Boolean {
            val component =
                withContext(Dispatchers.IO) {
                    resolveServiceComponent(appContext, packageName, ACTION_MEDIA_BROWSER_SERVICE)
                } ?: return false

            val result = CompletableDeferred<Boolean>()
            var browser: MediaBrowser? = null
            try {
                withContext(Dispatchers.Main.immediate) {
                    val callback =
                        object : MediaBrowser.ConnectionCallback() {
                            override fun onConnected() {
                                val ok =
                                    if (triggerPlay) {
                                        val token = browser?.sessionToken
                                        token != null &&
                                            runCatching {
                                                MediaController(appContext, token).transportControls.play()
                                            }.isSuccess
                                    } else {
                                        true
                                    }
                                result.complete(ok)
                            }

                            override fun onConnectionFailed() {
                                result.complete(false)
                            }

                            override fun onConnectionSuspended() {
                                result.complete(false)
                            }
                        }
                    browser = MediaBrowser(appContext, component, callback, null)
                    browser?.connect()
                }
                return withTimeoutOrNull(WAKE_TIMEOUT_MS) { result.await() } == true
            } catch (_: Throwable) {
                return false
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    runCatching { browser?.disconnect() }
                }
            }
        }

        private suspend fun bindMediaServiceBriefly(
            appContext: Context,
            packageName: String,
        ): Boolean {
            val resolved =
                withContext(Dispatchers.IO) {
                    resolveServiceComponent(appContext, packageName, ACTION_MEDIA3_SESSION_SERVICE)
                        ?.let { ACTION_MEDIA3_SESSION_SERVICE to it }
                        ?: resolveServiceComponent(appContext, packageName, ACTION_MEDIA_BROWSER_SERVICE)
                            ?.let { ACTION_MEDIA_BROWSER_SERVICE to it }
                } ?: return false

            val (action, component) = resolved
            val intent = Intent(action).setComponent(component)
            val connected = CompletableDeferred<Boolean>()
            val connection =
                object : ServiceConnection {
                    override fun onServiceConnected(
                        name: ComponentName?,
                        service: IBinder?,
                    ) {
                        connected.complete(true)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        connected.complete(false)
                    }

                    override fun onNullBinding(name: ComponentName?) {
                        connected.complete(true)
                    }

                    override fun onBindingDied(name: ComponentName?) {
                        connected.complete(false)
                    }
                }

            var bound = false
            return try {
                bound =
                    runCatching {
                        appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                    }.getOrDefault(false)
                if (!bound) {
                    false
                } else {
                    withTimeoutOrNull(WAKE_TIMEOUT_MS) { connected.await() } == true
                }
            } finally {
                if (bound) {
                    withContext(NonCancellable) {
                        runCatching { appContext.unbindService(connection) }
                    }
                }
            }
        }

        private suspend fun dispatchMediaPlayButton(
            appContext: Context,
            packageName: String,
        ): Boolean =
            withContext(Dispatchers.IO) {
                val receiverComponent = resolveMediaButtonReceiver(appContext, packageName)
                val now = SystemClock.uptimeMillis()
                val downIntent = buildMediaPlayButtonIntent(packageName, KeyEvent.ACTION_DOWN, now, receiverComponent)
                val upIntent = buildMediaPlayButtonIntent(packageName, KeyEvent.ACTION_UP, now, receiverComponent)
                val downOk = runCatching { appContext.sendBroadcast(downIntent) }.isSuccess
                val upOk = runCatching { appContext.sendBroadcast(upIntent) }.isSuccess
                downOk && upOk
            }

        @Suppress("DEPRECATION")
        private fun resolveServiceComponent(
            appContext: Context,
            packageName: String,
            action: String,
        ): ComponentName? {
            val intent = Intent(action).setPackage(packageName)
            val matches = runCatching { appContext.packageManager.queryIntentServices(intent, 0) }.getOrNull()
            val serviceInfo = matches?.firstOrNull()?.serviceInfo ?: return null
            return ComponentName(serviceInfo.packageName, serviceInfo.name)
        }

        @Suppress("DEPRECATION")
        private fun resolveMediaButtonReceiver(
            appContext: Context,
            packageName: String,
        ): ComponentName? {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(packageName)
            val matches = runCatching { appContext.packageManager.queryBroadcastReceivers(intent, 0) }.getOrNull()
            val activityInfo = matches?.firstOrNull()?.activityInfo ?: return null
            return ComponentName(activityInfo.packageName, activityInfo.name)
        }

        companion object {
            const val WAKE_TIMEOUT_MS: Long = 1_500L
            const val ACTION_MEDIA_BROWSER_SERVICE: String = "android.media.browse.MediaBrowserService"
            const val ACTION_MEDIA3_SESSION_SERVICE: String = "androidx.media3.session.MediaSessionService"

            fun buildMediaPlayButtonIntent(
                packageName: String,
                keyAction: Int,
                eventTimeMs: Long,
                receiverComponent: ComponentName? = null,
            ): Intent =
                Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    setPackage(packageName)
                    if (receiverComponent != null) {
                        component = receiverComponent
                    }
                    putExtra(
                        Intent.EXTRA_KEY_EVENT,
                        KeyEvent(eventTimeMs, eventTimeMs, keyAction, KeyEvent.KEYCODE_MEDIA_PLAY, 0),
                    )
                }
        }
    }
