package dev.odindeck.launcher.ui.input

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.data.theme.ThemePack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plays optional looping ambient console BGM from the active [ThemePack.bgmPath] when
 * `prefs.bgmEnabled` is true, with smooth fade-in/fade-out and automatic pause when a game,
 * emulator, or Jellyfin video player takes focus.
 */
@Singleton
class ConsoleBgmPlayer
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val playerLock = Any()
        private var mediaPlayer: MediaPlayer? = null
        private var currentSource: String? = null
        private var fadeJob: Job? = null
        private var isSuspendedForMediaOrGame: Boolean = false

        fun syncState(
            bgmEnabled: Boolean,
            themePack: ThemePack,
            isExternalMediaOrGameActive: Boolean,
        ) {
            isSuspendedForMediaOrGame = isExternalMediaOrGameActive
            val resolvedSource = resolveBgmSource(themePack)
            if (!bgmEnabled || isExternalMediaOrGameActive || resolvedSource == null) {
                fadeOutAndPause()
                return
            }
            if (currentSource == resolvedSource && mediaPlayer != null) {
                fadeInAndResume()
                return
            }
            startSource(resolvedSource)
        }

        fun onHostPaused() {
            fadeOutAndPause()
        }

        fun release() {
            fadeJob?.cancel()
            synchronized(playerLock) {
                mediaPlayer?.runCatching {
                    if (isPlaying) stop()
                    release()
                }
                mediaPlayer = null
                currentSource = null
            }
        }

        private fun startSource(source: String) {
            release()
            val player =
                runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes
                                .Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        if (source.startsWith("content://") || source.startsWith("file://")) {
                            setDataSource(context, Uri.parse(source))
                        } else {
                            setDataSource(source)
                        }
                        isLooping = true
                        setVolume(0f, 0f)
                        prepare()
                        start()
                    }
                }.getOrNull() ?: return

            synchronized(playerLock) {
                mediaPlayer = player
                currentSource = source
            }
            fadeTo(targetVolume = DEFAULT_BGM_VOLUME)
        }

        private fun fadeInAndResume() {
            synchronized(playerLock) {
                val player = mediaPlayer ?: return
                if (!player.isPlaying) {
                    player.runCatching {
                        setVolume(0f, 0f)
                        start()
                    }
                }
            }
            fadeTo(targetVolume = DEFAULT_BGM_VOLUME)
        }

        private fun fadeOutAndPause() {
            fadeTo(targetVolume = 0f, pauseAtEnd = true)
        }

        private fun fadeTo(
            targetVolume: Float,
            pauseAtEnd: Boolean = false,
        ) {
            fadeJob?.cancel()
            fadeJob =
                scope.launch {
                    val steps = FADE_STEPS
                    val startVol = if (targetVolume > 0f) 0f else DEFAULT_BGM_VOLUME
                    for (i in 1..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val vol = startVol + (targetVolume - startVol) * t
                        synchronized(playerLock) {
                            mediaPlayer?.runCatching { setVolume(vol, vol) }
                        }
                        delay(FADE_STEP_DELAY_MS)
                    }
                    if (pauseAtEnd) {
                        synchronized(playerLock) {
                            mediaPlayer?.runCatching { if (isPlaying) pause() }
                        }
                    }
                }
        }

        companion object {
            private const val DEFAULT_BGM_VOLUME = 0.28f
            private const val FADE_STEPS = 8
            private const val FADE_STEP_DELAY_MS = 40L

            fun resolveBgmSource(themePack: ThemePack): String? {
                val raw = themePack.bgmPath?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                if (raw.startsWith("content://") || raw.startsWith("file://")) return raw
                val packDir = themePack.packDirPath?.trim()?.takeIf { it.isNotEmpty() }
                return if (packDir != null && !raw.startsWith("/")) {
                    File(packDir, raw).takeIf { it.exists() }?.absolutePath
                } else {
                    File(raw).takeIf { it.exists() }?.absolutePath
                }
            }
        }
    }
