package dev.odindeck.launcher.ui.input

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin

enum class ConsoleSound {
    FOCUS_TICK,
    CONFIRM,
    BACK,
    TAB_SWITCH,
    ERROR,
}

/**
 * Provides tactile console feedback:
 * - Android HapticFeedbackConstants (CLOCK_TICK / CONFIRM / REJECT) respecting prefs.hapticsEnabled
 * - Lightweight procedural zero-asset PCM UI chimes via AudioTrack respecting prefs.sfxEnabled
 */
@Singleton
class ConsoleFeedbackManager
    @Inject
    constructor() {
        private val audioExecutor = Executors.newSingleThreadExecutor()

        private val toneCache: Map<ConsoleSound, ShortArray> by lazy {
            mapOf(
                ConsoleSound.FOCUS_TICK to synthesizeTone(startHz = 520.0, endHz = 620.0, durationMs = 24, gain = 0.12),
                ConsoleSound.CONFIRM to synthesizeTone(startHz = 580.0, endHz = 880.0, durationMs = 60, gain = 0.16),
                ConsoleSound.BACK to synthesizeTone(startHz = 420.0, endHz = 280.0, durationMs = 48, gain = 0.14),
                ConsoleSound.TAB_SWITCH to synthesizeTone(startHz = 460.0, endHz = 700.0, durationMs = 44, gain = 0.13),
                ConsoleSound.ERROR to synthesizeTone(startHz = 240.0, endHz = 180.0, durationMs = 85, gain = 0.18),
            )
        }

        fun onFocusMoved(
            view: View?,
            hapticsEnabled: Boolean,
            sfxEnabled: Boolean,
        ) {
            if (hapticsEnabled) {
                view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            if (sfxEnabled) playToneAsync(ConsoleSound.FOCUS_TICK)
        }

        fun onConfirm(
            view: View?,
            hapticsEnabled: Boolean,
            sfxEnabled: Boolean,
        ) {
            if (hapticsEnabled) {
                val constant =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else {
                        HapticFeedbackConstants.VIRTUAL_KEY
                    }
                view?.performHapticFeedback(constant)
            }
            if (sfxEnabled) playToneAsync(ConsoleSound.CONFIRM)
        }

        fun onBack(
            view: View?,
            hapticsEnabled: Boolean,
            sfxEnabled: Boolean,
        ) {
            if (hapticsEnabled) {
                view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            if (sfxEnabled) playToneAsync(ConsoleSound.BACK)
        }

        fun onTabSwitch(
            view: View?,
            hapticsEnabled: Boolean,
            sfxEnabled: Boolean,
        ) {
            if (hapticsEnabled) {
                view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            if (sfxEnabled) playToneAsync(ConsoleSound.TAB_SWITCH)
        }

        fun onError(
            view: View?,
            hapticsEnabled: Boolean,
            sfxEnabled: Boolean,
        ) {
            if (hapticsEnabled) {
                val constant =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.REJECT
                    } else {
                        HapticFeedbackConstants.LONG_PRESS
                    }
                view?.performHapticFeedback(constant)
            }
            if (sfxEnabled) playToneAsync(ConsoleSound.ERROR)
        }

        private val playGeneration = AtomicLong(0L)
        private val trackLock = Any()
        private var activeTrack: AudioTrack? = null

        private fun playToneAsync(sound: ConsoleSound) {
            val samples = toneCache[sound] ?: return
            val ticket = playGeneration.incrementAndGet()
            audioExecutor.execute {
                if (playGeneration.get() != ticket) return@execute
                runCatching {
                    val minBuf =
                        AudioTrack
                            .getMinBufferSize(
                                SAMPLE_RATE,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                            ).coerceAtLeast(samples.size * 2)
                    val track =
                        AudioTrack
                            .Builder()
                            .setAudioAttributes(
                                AudioAttributes
                                    .Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build(),
                            ).setAudioFormat(
                                AudioFormat
                                    .Builder()
                                    .setSampleRate(SAMPLE_RATE)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build(),
                            ).setBufferSizeInBytes(minBuf)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build()
                    track.write(samples, 0, samples.size)
                    synchronized(trackLock) {
                        activeTrack?.runCatching {
                            stop()
                            release()
                        }
                        activeTrack = track
                    }
                    track.play()
                }
            }
        }

        private fun synthesizeTone(
            startHz: Double,
            endHz: Double,
            durationMs: Int,
            gain: Double,
        ): ShortArray {
            val count = (SAMPLE_RATE * durationMs) / 1000
            val pcm = ShortArray(count)
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toDouble() / count.coerceAtLeast(1)
                val freq = startHz + (endHz - startHz) * t
                phase += 2.0 * PI * freq / SAMPLE_RATE
                val envelope =
                    when {
                        t < 0.12 -> t / 0.12
                        else -> (1.0 - t) / 0.88
                    }.coerceIn(0.0, 1.0)
                val sample =
                    (sin(phase) * envelope * gain * Short.MAX_VALUE)
                        .toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i] = sample.toShort()
            }
            return pcm
        }

        companion object {
            private const val SAMPLE_RATE = 22_050
        }
    }
