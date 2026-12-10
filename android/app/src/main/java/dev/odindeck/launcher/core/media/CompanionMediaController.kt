package dev.odindeck.launcher.core.media

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.Settings
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.display.CompanionAppLauncher
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val HEADLESS_CHECK_DELAY_MS = 1_500L
private const val HEADLESS_FALLBACK_VISIBLE_MS = 6_000L

@Singleton
class CompanionMediaController
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val themePackRepository: ThemePackRepository,
        private val companionSessionBus: CompanionSessionBus,
        private val companionAppLauncher: CompanionAppLauncher,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val audioManager = context.getSystemService(AudioManager::class.java)
        private val mediaSessionManager = context.getSystemService(MediaSessionManager::class.java)
        private val mutableState = MutableStateFlow(MediaSessionSnapshot())
        val state: StateFlow<MediaSessionSnapshot> = mutableState.asStateFlow()

        private var activeControllers: List<MediaController> = emptyList()
        private var preferredPackageName: String? = null
        private var excludedEmulatorPackage: String? = null
        private var storedPinnedPackages: List<String>? = null
        private var isListenerRegistered = false
        private var lastRemoteVolumeFraction = 0.5f
        private var headlessJob: Job? = null
        private val registeredCallbacks = mutableMapOf<MediaController, MediaController.Callback>()
        private val sessionsChangedListener =
            MediaSessionManager.OnActiveSessionsChangedListener { applyControllers(it.orEmpty()) }

        init {
            scope.launch { OdinDeckMediaNotificationListener.isConnected.collectLatest { refreshSessions() } }
            scope.launch {
                companionSessionBus.state.collectLatest { busState ->
                    if (excludedEmulatorPackage != busState.activeEmulatorPackage) {
                        excludedEmulatorPackage = busState.activeEmulatorPackage
                        applyControllers(activeControllers)
                    }
                }
            }
            scope.launch {
                themePackRepository.observePreferences().collectLatest { prefs ->
                    storedPinnedPackages = prefs.pinnedCompanionMediaPackages
                    val pinned = resolvePinnedMediaApps(storedPinnedPackages, resolveInstalledMediaLabels(context, storedPinnedPackages))
                    mutableState.update { it.copy(pinnedApps = pinned) }
                }
            }
        }

        fun refreshSessions() {
            val hasAccess = OdinDeckMediaNotificationListener.hasNotificationAccess(context)
            syncActiveSessionListener(hasAccess)
            val pinned = resolvePinnedMediaApps(storedPinnedPackages, resolveInstalledMediaLabels(context, storedPinnedPackages))
            mutableState.update { it.copy(hasNotificationAccess = hasAccess, pinnedApps = pinned) }
            if (!hasAccess) {
                applyControllers(emptyList())
                return
            }
            val component = OdinDeckMediaNotificationListener.componentName(context)
            applyControllers(runCatching { mediaSessionManager?.getActiveSessions(component) }.getOrNull().orEmpty())
        }

        fun selectSession(packageName: String) {
            preferredPackageName = packageName
            applyControllers(activeControllers)
        }

        fun play() = activeControllerOrNull()?.transportControls?.play().let { }

        fun pause() = activeControllerOrNull()?.transportControls?.pause().let { }

        fun togglePlayPause() {
            val controller = activeControllerOrNull() ?: return
            if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        }

        fun skipToNext() = activeControllerOrNull()?.transportControls?.skipToNext().let { }

        fun skipToPrevious() = activeControllerOrNull()?.transportControls?.skipToPrevious().let { }

        fun seekTo(positionMs: Long) = activeControllerOrNull()?.transportControls?.seekTo(positionMs.coerceAtLeast(0L)).let { }

        fun setVolumeFraction(fraction: Float) {
            val clamped = fraction.coerceIn(0f, 1f)
            val active = activeControllerOrNull()
            val isRemote = active?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
            if (resolveVolumeRoute(isRemote) == VolumeRoute.REMOTE_MEDIA_CONTROLLER && active != null) {
                val maxVol = active.playbackInfo.maxVolume
                if (maxVol > 0) {
                    if (clamped > 0f) lastRemoteVolumeFraction = clamped
                    active.setVolumeTo(computeVolumeStep(clamped, maxVol), 0)
                }
            } else {
                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                if (maxVol > 0) audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, computeVolumeStep(clamped, maxVol), 0)
            }
            updateVolumeSnapshot(active)
        }

        fun toggleMute() {
            val active = activeControllerOrNull()
            val isRemote = active?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
            if (resolveVolumeRoute(isRemote) == VolumeRoute.REMOTE_MEDIA_CONTROLLER && active != null) {
                val info = active.playbackInfo
                setVolumeFraction(if (info.currentVolume <= 0) lastRemoteVolumeFraction else 0f)
            } else {
                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
                updateVolumeSnapshot(active)
            }
        }

        fun playOrResumeHeadless() {
            val active = activeControllerOrNull()
            if (active != null) {
                active.transportControls.play()
                mutableState.update { it.copy(headlessFallbackApp = null) }
                return
            }
            audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
            headlessJob?.cancel()
            headlessJob =
                scope.launch {
                    delay(HEADLESS_CHECK_DELAY_MS)
                    if (mutableState.value.activeSession?.isPlaying != true) {
                        val fallback = mutableState.value.pinnedApps.firstOrNull() ?: return@launch
                        mutableState.update { it.copy(headlessFallbackApp = fallback) }
                        delay(HEADLESS_FALLBACK_VISIBLE_MS)
                        mutableState.update { if (it.headlessFallbackApp == fallback) it.copy(headlessFallbackApp = null) else it }
                    }
                }
        }

        fun dismissHeadlessFallback() {
            headlessJob?.cancel()
            mutableState.update { it.copy(headlessFallbackApp = null) }
        }

        fun launchPinnedApp(packageName: String) {
            dismissHeadlessFallback()
            val label =
                mutableState.value.pinnedApps
                    .firstOrNull { it.packageName == packageName }
                    ?.label ?: packageName
            if (!companionAppLauncher.launchOnCompanionDisplay(packageName, label)) {
                val launchIntent =
                    context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    } ?: return
                runCatching { context.startActivity(launchIntent) }
            }
        }

        fun pinMediaApp(packageName: String) {
            scope.launch {
                val installed = resolveInstalledMediaLabels(context, storedPinnedPackages).keys
                themePackRepository.updatePreferences { prefs ->
                    val current = resolvePinnedMediaPackages(prefs.pinnedCompanionMediaPackages, installed)
                    prefs.copy(pinnedCompanionMediaPackages = (current + packageName).distinct())
                }
            }
        }

        fun unpinMediaApp(packageName: String) {
            scope.launch {
                val installed = resolveInstalledMediaLabels(context, storedPinnedPackages).keys
                themePackRepository.updatePreferences { prefs ->
                    val current = resolvePinnedMediaPackages(prefs.pinnedCompanionMediaPackages, installed)
                    prefs.copy(pinnedCompanionMediaPackages = current.filterNot { it == packageName })
                }
            }
        }

        fun openNotificationListenerSettings() {
            startMediaSettingsActivity(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }

        fun openAppDetailsSettings() =
            startMediaSettingsActivity(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

        private fun syncActiveSessionListener(hasAccess: Boolean) {
            val manager = mediaSessionManager ?: return
            if (hasAccess && !isListenerRegistered) {
                runCatching {
                    val component = OdinDeckMediaNotificationListener.componentName(context)
                    manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
                    isListenerRegistered = true
                }
            } else if (!hasAccess && isListenerRegistered) {
                runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
                isListenerRegistered = false
            }
        }

        private fun applyControllers(controllers: List<MediaController>) {
            activeControllers = controllers
            registerControllerCallbacks(controllers)
            val candidates =
                controllers.map {
                    MediaControllerCandidate(it.packageName, it.playbackState?.state == PlaybackState.STATE_PLAYING)
                }
            val (activeCandidate, ordered) = selectActiveMediaSessions(candidates, excludedEmulatorPackage, preferredPackageName)
            val controllerMap = controllers.associateBy { it.packageName }
            val activeController = activeCandidate?.let { controllerMap[it.packageName] }
            preferredPackageName = activeCandidate?.packageName
            updateVolumeSnapshot(activeController)
            scope.launch {
                val sessions = ordered.mapNotNull { c -> controllerMap[c.packageName]?.let { extractMediaTrackSession(context, it) } }
                val activeSession = activeController?.let { sessions.firstOrNull { s -> s.packageName == it.packageName } }
                mutableState.update { state ->
                    state.copy(
                        activeSession = activeSession,
                        availableSessions = sessions,
                        headlessFallbackApp = if (activeSession?.isPlaying == true) null else state.headlessFallbackApp,
                    )
                }
            }
        }

        private fun registerControllerCallbacks(controllers: List<MediaController>) {
            registeredCallbacks.forEach { (controller, callback) -> runCatching { controller.unregisterCallback(callback) } }
            registeredCallbacks.clear()
            controllers.forEach { controller ->
                val callback =
                    object : MediaController.Callback() {
                        override fun onPlaybackStateChanged(state: PlaybackState?) = applyControllers(activeControllers)

                        override fun onMetadataChanged(metadata: MediaMetadata?) = applyControllers(activeControllers)

                        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                            updateVolumeSnapshot(activeControllerOrNull())
                        }
                    }
                runCatching {
                    controller.registerCallback(callback)
                    registeredCallbacks[controller] = callback
                }
            }
        }

        private fun activeControllerOrNull(): MediaController? {
            val activePkg = mutableState.value.activeSession?.packageName ?: preferredPackageName
            return activeControllers.firstOrNull { it.packageName == activePkg }
        }

        private fun updateVolumeSnapshot(activeController: MediaController?) {
            val (fraction, muted, isRemote) = readVolumeSnapshot(activeController, audioManager)
            mutableState.update { it.copy(volumeFraction = fraction, isMuted = muted, isRemoteVolume = isRemote) }
        }
    }
