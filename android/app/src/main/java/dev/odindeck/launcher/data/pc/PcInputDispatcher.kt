package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.PcHotkey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class PcInputDispatcher internal constructor(
    private val playniteBridgeClient: PlayniteBridgeClient,
    private val clockMs: () -> Long,
) {
    @Inject
    constructor(playniteBridgeClient: PlayniteBridgeClient) : this(
        playniteBridgeClient = playniteBridgeClient,
        clockMs = System::currentTimeMillis,
    )

    private val pendingDx = AtomicInteger(0)
    private val pendingDy = AtomicInteger(0)
    private val flushScheduled = AtomicBoolean(false)
    private val lastOfflineBannerMs = AtomicLong(0L)

    suspend fun isBridgeConfigured(): Boolean = playniteBridgeClient.isConfigured()

    suspend fun syncConfiguredState(sessionBus: CompanionSessionBus) {
        val configured = playniteBridgeClient.isConfigured()
        sessionBus.updateState { it.copy(playniteBridgeConfigured = configured) }
    }

    fun dispatchCommand(
        scope: CoroutineScope,
        command: CompanionCommand,
        onOfflineError: (String) -> Unit,
    ) {
        when (command) {
            is CompanionCommand.SendPcHotkey ->
                scope.launch(Dispatchers.IO) { sendHotkey(command.hotkey, onOfflineError) }
            is CompanionCommand.SendPcTrackpadDelta ->
                enqueueTrackpadDelta(scope, command.dx, command.dy, onOfflineError)
            is CompanionCommand.SendPcClick ->
                scope.launch(Dispatchers.IO) { sendClick(command.rightClick, onOfflineError) }
            else -> Unit
        }
    }

    fun enqueueTrackpadDelta(
        scope: CoroutineScope,
        dx: Float,
        dy: Float,
        onOfflineError: (String) -> Unit,
    ) {
        val scaledDx = (dx * TRACKPAD_SPEED_MULTIPLIER).roundToInt()
        val scaledDy = (dy * TRACKPAD_SPEED_MULTIPLIER).roundToInt()
        if (scaledDx == 0 && scaledDy == 0) return

        pendingDx.addAndGet(scaledDx)
        pendingDy.addAndGet(scaledDy)

        if (flushScheduled.compareAndSet(false, true)) {
            scope.launch(Dispatchers.IO) {
                delay(TRACKPAD_FLUSH_WINDOW_MS)
                flushScheduled.set(false)
                val flushDx = pendingDx.getAndSet(0)
                val flushDy = pendingDy.getAndSet(0)
                if (flushDx != 0 || flushDy != 0) {
                    val result = playniteBridgeClient.sendMouseMove(flushDx, flushDy)
                    if (result.isFailure) {
                        reportOfflineIfAllowed(onOfflineError)
                    }
                }
            }
        }
    }

    suspend fun sendClick(
        rightClick: Boolean,
        onOfflineError: (String) -> Unit,
    ): Result<PlayniteActionResponse> {
        val result = playniteBridgeClient.sendMouseClick(rightClick)
        if (result.isFailure) {
            reportOfflineIfAllowed(onOfflineError)
        }
        return result
    }

    suspend fun sendHotkey(
        hotkey: PcHotkey,
        onOfflineError: (String) -> Unit,
    ): Result<PlayniteActionResponse> {
        val result = playniteBridgeClient.sendHotkey(hotkey.name)
        if (result.isFailure) {
            reportOfflineIfAllowed(onOfflineError)
        }
        return result
    }

    private fun reportOfflineIfAllowed(onOfflineError: (String) -> Unit) {
        val now = clockMs()
        val prev = lastOfflineBannerMs.get()
        if (prev == 0L || now - prev >= OFFLINE_BANNER_COOLDOWN_MS) {
            if (lastOfflineBannerMs.compareAndSet(prev, now)) {
                onOfflineError(OFFLINE_BANNER_MESSAGE)
            }
        }
    }

    companion object {
        const val TRACKPAD_FLUSH_WINDOW_MS = 24L
        const val TRACKPAD_SPEED_MULTIPLIER = 1.6f
        const val OFFLINE_BANNER_COOLDOWN_MS = 5_000L
        const val OFFLINE_BANNER_MESSAGE = "Playnite Bridge offline — PC input unavailable"
    }
}
