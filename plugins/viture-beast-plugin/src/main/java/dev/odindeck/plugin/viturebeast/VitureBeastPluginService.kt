package dev.odindeck.plugin.viturebeast

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.RemoteCallbackList
import dev.odindeck.plugin.ExternalPluginJson
import dev.odindeck.plugin.ExternalPluginManifestDto
import dev.odindeck.plugin.ExternalPluginProtocol
import dev.odindeck.plugin.IOdinDeckPlugin
import dev.odindeck.plugin.IOdinDeckPluginCallback
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.PluginLifecycleEventDto
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import dev.odindeck.plugin.XrLiveImuSample

/** Pure policy for 2D <-> SBS snapshot/restore across game launches. */
internal object VitureGameSessionSbsPolicy {
    /** Returns the target SBS state for a game launch (forces 2D when launchIn3dSbs is false). */
    fun resolveTargetSbsOnLaunch(launchIn3dSbs: Boolean): Boolean = launchIn3dSbs

    /** Returns the SBS state to apply on game exit, or null if no hardware switch is needed. */
    fun resolveSbsOnExit(
        sbsStateBeforeGame: Boolean?,
        currentSbsActive: Boolean,
    ): Boolean? = sbsStateBeforeGame?.takeIf { it != currentSbsActive }
}

/** Pure policy gating 20 Hz IMU Binder IPC while keeping local glance-down evaluation always active. */
internal class VitureImuTelemetryGate {
    @Volatile
    private var enabled: Boolean = false

    val isEnabled: Boolean get() = enabled

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    fun onCallbackCountChanged(activeCallbackCount: Int) {
        if (activeCallbackCount <= 0) {
            enabled = false
        }
    }

    fun shouldDispatchBinderSample(): Boolean = enabled
}

/** Tier 2 OdinDeck plugin exposing VITURE Beast XR controls over the `dev.odindeck.PLUGIN` AIDL bridge. */
class VitureBeastPluginService : Service() {
    private val callbacks = RemoteCallbackList<IOdinDeckPluginCallback>()
    private val imuTelemetryGate = VitureImuTelemetryGate()
    private val glance = GlanceDownTintController(initialAnchorActive = false)
    private var glanceConfig = GlanceDownConfig()
    private var adapter: VitureHardwareAdapter? = null
    private var sbsStateBeforeGame: Boolean? = null
    private var revertAspectOnExit = false
    private val lock = Any()
    private val callbackLock = Any()

    override fun onCreate() {
        super.onCreate()
        val hardware =
            NativeVitureSdkAdapter(
                context = applicationContext,
                isGlanceDownEnabled = { synchronized(lock) { glanceConfig.enabled } },
                isImuTelemetryEnabled = { imuTelemetryGate.isEnabled },
            )
        hardware.onStateChanged = ::broadcastState
        hardware.onHardwareDofChanged = { mode -> syncAnchorMode(hardware, mode) }
        hardware.setImuListener(::onImuSample)
        hardware.connect()
        adapter = hardware
    }

    override fun onDestroy() {
        imuTelemetryGate.setEnabled(false)
        adapter?.run {
            onHardwareDofChanged = null
            setImuListener(null)
            disconnect()
        }
        adapter = null
        callbacks.kill()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun onImuSample(sample: XrLiveImuSample) {
        val hardware = adapter ?: return
        val transition = synchronized(lock) { glance.onPitchSample(sample.pitchDegrees, sample.timestampMs) }
        if (transition.baselineUpdated) {
            hardware.setAnchorBaselinePitch(synchronized(lock) { glance.currentBaselinePitchDeg() })
        }
        if (transition.changed) hardware.setElectrochromicTransparent(transition.isTransparent)
        if (imuTelemetryGate.shouldDispatchBinderSample()) {
            dispatch {
                it.onImuAxesUpdated(
                    PLUGIN_ID,
                    sample.pitchDegrees,
                    sample.accelX,
                    sample.accelY,
                    sample.accelZ,
                    sample.timestampMs,
                )
            }
        }
        if (transition.changed || transition.baselineUpdated) broadcastState()
    }

    private fun broadcastState() {
        val json = ExternalPluginJson.json.encodeToString(XrDeviceStateDto.serializer(), currentState())
        dispatch { it.onPluginStateChanged(PLUGIN_ID, json) }
    }

    private fun dispatch(block: (IOdinDeckPluginCallback) -> Unit) {
        synchronized(callbackLock) {
            val count = callbacks.beginBroadcast()
            try {
                for (i in 0 until count) {
                    runCatching { block(callbacks.getBroadcastItem(i)) }
                }
            } finally {
                callbacks.finishBroadcast()
            }
        }
    }

    private fun currentState(): XrDeviceStateDto = adapter?.currentState() ?: XrDeviceStateDto(isConnected = false)

    private fun executeCommand(command: XrCommandDto): PluginCommandResultDto {
        val hardware = adapter ?: return PluginCommandResultDto(ok = false, message = "Adapter unavailable")
        val applied = applyCommand(hardware, command)
        if (applied && command.type != XrCommandDto.SET_IMU_TELEMETRY_ENABLED) broadcastState()
        return PluginCommandResultDto(
            ok = applied,
            message = if (applied) "" else "Unsupported or invalid command: ${command.type}",
            xrState = hardware.currentState(),
        )
    }

    private fun applyCommand(
        hardware: VitureHardwareAdapter,
        command: XrCommandDto,
    ): Boolean =
        when (command.type) {
            XrCommandDto.GET_XR_STATE -> true
            XrCommandDto.SET_3D_SBS -> command.boolValue?.let(hardware::set3dSbs) != null
            XrCommandDto.SET_3DOF_MODE ->
                parseEnum<Xr3DofMode>(command.stringValue)?.let { mode ->
                    hardware.set3DofMode(mode)
                    syncAnchorMode(hardware, mode)
                } != null
            XrCommandDto.SET_ASPECT_MODE ->
                parseEnum<XrDisplayAspectMode>(command.stringValue)?.let(hardware::setAspectMode) != null
            XrCommandDto.SET_DISPLAY_SIZE -> command.intValue?.let(hardware::setDisplaySize) != null
            XrCommandDto.SET_DISPLAY_DISTANCE -> command.intValue?.let(hardware::setDisplayDistance) != null
            XrCommandDto.SET_DIMMING_LEVEL -> command.intValue?.let(hardware::setDimmingLevel) != null
            XrCommandDto.SET_MANUAL_TRANSPARENT -> command.boolValue?.let(hardware::setManualTransparent) != null
            XrCommandDto.SET_IMU_TELEMETRY_ENABLED ->
                command.boolValue?.let { enabled ->
                    imuTelemetryGate.setEnabled(enabled)
                    hardware.refreshImuPolling()
                    true
                } ?: false
            XrCommandDto.RECENTER_DOF -> {
                recenterDof(hardware)
                true
            }
            XrCommandDto.SET_GLANCE_DOWN_CONFIG -> {
                applyGlanceConfig(command)
                true
            }
            else -> false
        }

    private fun syncAnchorMode(
        hardware: VitureHardwareAdapter,
        mode: Xr3DofMode,
    ) {
        val state = hardware.currentState()
        val transition =
            synchronized(lock) {
                glance.setAnchorModeActive(
                    active = mode == Xr3DofMode.ANCHOR,
                    currentPitchDeg = state.lastPitchDegrees,
                    hasImuSample = state.imuSampleReceived,
                )
            }
        if (transition.baselineUpdated) {
            hardware.setAnchorBaselinePitch(synchronized(lock) { glance.currentBaselinePitchDeg() })
        }
        if (transition.changed) hardware.setElectrochromicTransparent(transition.isTransparent)
    }

    private fun recenterDof(hardware: VitureHardwareAdapter) {
        hardware.recenterDof()
        val state = hardware.currentState()
        if (state.threeDofMode == Xr3DofMode.ANCHOR) {
            val transition = synchronized(lock) { glance.recenter(state.lastPitchDegrees) }
            if (transition.baselineUpdated) {
                hardware.setAnchorBaselinePitch(synchronized(lock) { glance.currentBaselinePitchDeg() })
            }
            if (transition.changed) hardware.setElectrochromicTransparent(transition.isTransparent)
        }
    }

    /** `boolValue` = enabled, `intValue` = trigger pitch degrees, `stringValue` = debounce milliseconds. */
    private fun applyGlanceConfig(command: XrCommandDto) {
        val updated =
            synchronized(lock) {
                val next =
                    glanceConfig.copy(
                        enabled = command.boolValue ?: glanceConfig.enabled,
                        triggerPitchDeg = command.intValue?.toFloat() ?: glanceConfig.triggerPitchDeg,
                        debounceMs = command.stringValue?.toLongOrNull() ?: glanceConfig.debounceMs,
                    )
                glanceConfig = next
                glance.updateConfig(next)
                next
            }
        if (!updated.enabled) adapter?.setElectrochromicTransparent(false)
        adapter?.refreshImuPolling()
    }

    private fun onLifecycleEvent(event: PluginLifecycleEventDto) {
        val hardware = adapter ?: return
        when (event.eventType) {
            PluginLifecycleEventDto.GAME_LAUNCHED -> {
                synchronized(lock) {
                    val current = hardware.currentState()
                    if (sbsStateBeforeGame == null) {
                        sbsStateBeforeGame = current.is3dSbsActive
                    }
                    val desiredSbs = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(event.launchIn3dSbs)
                    if (current.is3dSbsActive != desiredSbs) {
                        hardware.set3dSbs(desiredSbs)
                    }
                    if (event.ultraWideRequested) {
                        revertAspectOnExit = current.aspectMode != XrDisplayAspectMode.ULTRAWIDE_32_9
                        hardware.setAspectMode(XrDisplayAspectMode.ULTRAWIDE_32_9)
                    }
                }
            }
            PluginLifecycleEventDto.GAME_EXITED -> {
                val (savedSbs, shouldRevertAspect) =
                    synchronized(lock) {
                        val pair = sbsStateBeforeGame to revertAspectOnExit
                        sbsStateBeforeGame = null
                        revertAspectOnExit = false
                        pair
                    }
                VitureGameSessionSbsPolicy
                    .resolveSbsOnExit(savedSbs, hardware.currentState().is3dSbsActive)
                    ?.let(hardware::set3dSbs)
                if (shouldRevertAspect) hardware.setAspectMode(XrDisplayAspectMode.STANDARD)
            }
        }
        broadcastState()
    }

    private val binder =
        object : IOdinDeckPlugin.Stub() {
            override fun getProtocolVersion(): Int {
                requireSameSignatureCaller()
                return ExternalPluginProtocol.PROTOCOL_VERSION
            }

            override fun getManifestJson(): String {
                requireSameSignatureCaller()
                return ExternalPluginJson.json.encodeToString(ExternalPluginManifestDto.serializer(), manifest())
            }

            override fun registerCallback(callback: IOdinDeckPluginCallback?) {
                requireSameSignatureCaller()
                callback?.let { callbacks.register(it) }
                broadcastState()
            }

            override fun unregisterCallback(callback: IOdinDeckPluginCallback?) {
                requireSameSignatureCaller()
                callback?.let { callbacks.unregister(it) }
                imuTelemetryGate.onCallbackCountChanged(callbacks.registeredCallbackCount)
                adapter?.refreshImuPolling()
            }

            override fun executeCommandJson(commandJson: String?): String {
                requireSameSignatureCaller()
                val result =
                    runCatching {
                        executeCommand(
                            ExternalPluginJson.json.decodeFromString(XrCommandDto.serializer(), commandJson.orEmpty()),
                        )
                    }.getOrElse { PluginCommandResultDto(ok = false, message = it.message.orEmpty()) }
                return ExternalPluginJson.json.encodeToString(PluginCommandResultDto.serializer(), result)
            }

            override fun onLifecycleEventJson(eventJson: String?) {
                requireSameSignatureCaller()
                runCatching {
                    ExternalPluginJson.json.decodeFromString(PluginLifecycleEventDto.serializer(), eventJson.orEmpty())
                }.getOrNull()?.let(::onLifecycleEvent)
            }
        }

    private fun manifest() =
        ExternalPluginManifestDto(
            id = PLUGIN_ID,
            name = "VITURE Beast XR",
            versionName = "1.3.0",
            summary = "3D SBS, UltraWide 32:9, 3DoF, sizing and glance-down transparency for VITURE Beast glasses.",
            category = "XR",
            capabilities = setOf("xr_display", "3d_sbs", "ultrawide", "glance_down_tint", "wear_detection"),
            supportsXrDisplay = true,
            usbVendorIds = listOf(VITURE_VENDOR_ID),
            usbProductIds = VITURE_PRODUCT_IDS.sorted(),
        )

    private inline fun <reified T : Enum<T>> parseEnum(name: String?): T? = enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        const val PLUGIN_ID = "viture_beast_xr"
    }
}
