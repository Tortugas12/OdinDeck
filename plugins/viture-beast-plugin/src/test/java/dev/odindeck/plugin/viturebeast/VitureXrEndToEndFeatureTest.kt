package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.ExternalPluginJson
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.PluginLifecycleEventDto
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import dev.odindeck.plugin.XrLiveImuSample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * End-to-end XR feature verification for `:viture-beast-plugin` using a test-only
 * [FakeVitureHardwareAdapter] and mirroring [VitureBeastPluginService] orchestration
 * without touching `src/main` or `src/debug`.
 */
class VitureXrEndToEndFeatureTest {
    private class FakeVitureHardwareAdapter : VitureHardwareAdapter {
        private var state =
            XrDeviceStateDto(
                isConnected = false,
                sdkBackingMode = "FAKE_TEST_ADAPTER",
            )
        private var savedDimming = state.dimmingLevel
        private var imuListener: ((XrLiveImuSample) -> Unit)? = null

        var connectCalls = 0
            private set
        var disconnectCalls = 0
            private set
        var recenterCalls = 0
            private set
        var stateBroadcastCount = 0
            private set
        val recordedSbsCalls = mutableListOf<Boolean>()
        val recorded3DofCalls = mutableListOf<Xr3DofMode>()
        val recordedAspectCalls = mutableListOf<XrDisplayAspectMode>()

        override var onStateChanged: (() -> Unit)? = null
        override var onHardwareDofChanged: ((Xr3DofMode) -> Unit)? = null

        override fun connect() {
            connectCalls += 1
            state = state.copy(isConnected = true, deviceName = "VITURE Beast (Fake)")
            onStateChanged?.invoke()
        }

        override fun disconnect() {
            disconnectCalls += 1
            state =
                state.copy(
                    isConnected = false,
                    deviceName = "",
                    isAutoTransparent = false,
                    isManualTransparent = false,
                    imuSampleReceived = false,
                    lastPitchDegrees = 0f,
                    anchorBaselinePitchDeg = 0f,
                    dimmingLevel = savedDimming,
                    isWorn = true,
                    wearStatusSupported = false,
                )
            onStateChanged?.invoke()
        }

        override fun set3dSbs(enabled: Boolean) {
            recordedSbsCalls += enabled
            state = state.copy(is3dSbsActive = enabled)
        }

        override fun set3DofMode(mode: Xr3DofMode) {
            recorded3DofCalls += mode
            state = state.copy(threeDofMode = mode)
        }

        override fun setAspectMode(mode: XrDisplayAspectMode) {
            recordedAspectCalls += mode
            state = state.copy(aspectMode = mode)
        }

        override fun setDisplaySize(percent: Int) {
            state = state.copy(displaySizePercent = percent.coerceIn(70, 120))
        }

        override fun setDisplayDistance(level: Int) {
            state = state.copy(displayDistanceLevel = level.coerceIn(1, 10))
        }

        override fun setDimmingLevel(level: Int) {
            savedDimming = level.coerceIn(0, 8)
            state = state.copy(dimmingLevel = savedDimming, isManualTransparent = false)
        }

        override fun setElectrochromicTransparent(transparent: Boolean) {
            state = state.copy(isAutoTransparent = transparent, dimmingLevel = savedDimming)
        }

        override fun setManualTransparent(transparent: Boolean) {
            state = state.copy(isManualTransparent = transparent, dimmingLevel = savedDimming)
        }

        override fun setAnchorBaselinePitch(pitchDegrees: Float) {
            state = state.copy(anchorBaselinePitchDeg = pitchDegrees)
        }

        override fun recenterDof() {
            recenterCalls += 1
        }

        override fun setImuListener(listener: ((XrLiveImuSample) -> Unit)?) {
            imuListener = listener
        }

        override fun currentState(): XrDeviceStateDto = state

        fun simulateHardwareDofButton(mode: Xr3DofMode) {
            state = state.copy(threeDofMode = mode)
            onHardwareDofChanged?.invoke(mode)
            onStateChanged?.invoke()
        }

        fun simulateWearStatus(rawStatus: Int) {
            val (supported, worn) = decodeHardwareWearStatus(rawStatus)
            state = state.copy(wearStatusSupported = supported, isWorn = worn)
            onStateChanged?.invoke()
        }

        fun emitImuSample(
            pitchDegrees: Float,
            timestampMs: Long,
            accelX: Float = 0f,
            accelY: Float = -0.98f,
            accelZ: Float = 0.1f,
        ) {
            state = state.copy(lastPitchDegrees = pitchDegrees, imuSampleReceived = true)
            imuListener?.invoke(
                XrLiveImuSample(
                    pitchDegrees = pitchDegrees,
                    accelX = accelX,
                    accelY = accelY,
                    accelZ = accelZ,
                    timestampMs = timestampMs,
                ),
            )
        }

        fun markBroadcast() {
            stateBroadcastCount += 1
        }
    }

    private class PluginSessionHarness(
        val hardware: FakeVitureHardwareAdapter = FakeVitureHardwareAdapter(),
    ) {
        val telemetryGate = VitureImuTelemetryGate()
        val glance = GlanceDownTintController(initialAnchorActive = false)
        var glanceConfig = GlanceDownConfig()
            private set
        private var sbsStateBeforeGame: Boolean? = null
        private var revertAspectOnExit = false
        var activeCallbacks = 0
            private set
        val dispatchedImuSamples = mutableListOf<XrLiveImuSample>()
        val broadcastStates = mutableListOf<XrDeviceStateDto>()

        init {
            hardware.onStateChanged = ::broadcastState
            hardware.onHardwareDofChanged = { mode -> syncAnchorMode(mode) }
            hardware.setImuListener(::onImuSample)
            hardware.connect()
        }

        fun registerCallback() {
            activeCallbacks += 1
            broadcastState()
        }

        fun unregisterCallback() {
            activeCallbacks = (activeCallbacks - 1).coerceAtLeast(0)
            telemetryGate.onCallbackCountChanged(activeCallbacks)
        }

        fun executeCommand(command: XrCommandDto): PluginCommandResultDto {
            val encoded = ExternalPluginJson.json.encodeToString(XrCommandDto.serializer(), command)
            val decoded = ExternalPluginJson.json.decodeFromString(XrCommandDto.serializer(), encoded)
            val ok = applyCommand(decoded)
            if (ok && decoded.type != XrCommandDto.SET_IMU_TELEMETRY_ENABLED) {
                broadcastState()
            }
            val result =
                PluginCommandResultDto(
                    ok = ok,
                    message = if (ok) "" else "Unsupported or invalid command: ${decoded.type}",
                    xrState = hardware.currentState(),
                )
            val resultJson = ExternalPluginJson.json.encodeToString(PluginCommandResultDto.serializer(), result)
            return ExternalPluginJson.json.decodeFromString(PluginCommandResultDto.serializer(), resultJson)
        }

        fun onLifecycleEvent(event: PluginLifecycleEventDto) {
            val encoded = ExternalPluginJson.json.encodeToString(PluginLifecycleEventDto.serializer(), event)
            val decoded = ExternalPluginJson.json.decodeFromString(PluginLifecycleEventDto.serializer(), encoded)
            when (decoded.eventType) {
                PluginLifecycleEventDto.GAME_LAUNCHED -> {
                    val current = hardware.currentState()
                    if (sbsStateBeforeGame == null) {
                        sbsStateBeforeGame = current.is3dSbsActive
                    }
                    val desiredSbs = VitureGameSessionSbsPolicy.resolveTargetSbsOnLaunch(decoded.launchIn3dSbs)
                    if (current.is3dSbsActive != desiredSbs) {
                        hardware.set3dSbs(desiredSbs)
                    }
                    if (decoded.ultraWideRequested) {
                        revertAspectOnExit = current.aspectMode != XrDisplayAspectMode.ULTRAWIDE_32_9
                        hardware.setAspectMode(XrDisplayAspectMode.ULTRAWIDE_32_9)
                    }
                }
                PluginLifecycleEventDto.GAME_EXITED -> {
                    val savedSbs = sbsStateBeforeGame
                    val shouldRevertAspect = revertAspectOnExit
                    sbsStateBeforeGame = null
                    revertAspectOnExit = false
                    VitureGameSessionSbsPolicy
                        .resolveSbsOnExit(savedSbs, hardware.currentState().is3dSbsActive)
                        ?.let(hardware::set3dSbs)
                    if (shouldRevertAspect) {
                        hardware.setAspectMode(XrDisplayAspectMode.STANDARD)
                    }
                }
            }
            broadcastState()
        }

        private fun applyCommand(command: XrCommandDto): Boolean =
            when (command.type) {
                XrCommandDto.GET_XR_STATE -> true
                XrCommandDto.SET_3D_SBS -> command.boolValue?.let(hardware::set3dSbs) != null
                XrCommandDto.SET_3DOF_MODE ->
                    enumValues<Xr3DofMode>().firstOrNull { it.name == command.stringValue }?.let { mode ->
                        hardware.set3DofMode(mode)
                        syncAnchorMode(mode)
                    } != null
                XrCommandDto.SET_ASPECT_MODE ->
                    enumValues<XrDisplayAspectMode>()
                        .firstOrNull { it.name == command.stringValue }
                        ?.let(hardware::setAspectMode) != null
                XrCommandDto.SET_DISPLAY_SIZE -> command.intValue?.let(hardware::setDisplaySize) != null
                XrCommandDto.SET_DISPLAY_DISTANCE -> command.intValue?.let(hardware::setDisplayDistance) != null
                XrCommandDto.SET_DIMMING_LEVEL -> command.intValue?.let(hardware::setDimmingLevel) != null
                XrCommandDto.SET_MANUAL_TRANSPARENT -> command.boolValue?.let(hardware::setManualTransparent) != null
                else -> applyGlanceOrTelemetryCommand(command)
            }

        private fun applyGlanceOrTelemetryCommand(command: XrCommandDto): Boolean =
            when (command.type) {
                XrCommandDto.SET_IMU_TELEMETRY_ENABLED ->
                    command.boolValue?.let { enabled ->
                        telemetryGate.setEnabled(enabled)
                        true
                    } ?: false
                XrCommandDto.RECENTER_DOF -> {
                    recenterAnchorDof()
                    true
                }
                XrCommandDto.SET_GLANCE_DOWN_CONFIG -> {
                    updateGlanceConfig(command)
                    true
                }
                else -> false
            }

        private fun recenterAnchorDof() {
            hardware.recenterDof()
            val state = hardware.currentState()
            if (state.threeDofMode == Xr3DofMode.ANCHOR) {
                val transition = glance.recenter(state.lastPitchDegrees)
                if (transition.baselineUpdated) {
                    hardware.setAnchorBaselinePitch(glance.currentBaselinePitchDeg())
                }
                if (transition.changed) {
                    hardware.setElectrochromicTransparent(transition.isTransparent)
                }
            }
        }

        private fun updateGlanceConfig(command: XrCommandDto) {
            val next =
                glanceConfig.copy(
                    enabled = command.boolValue ?: glanceConfig.enabled,
                    triggerPitchDeg = command.intValue?.toFloat() ?: glanceConfig.triggerPitchDeg,
                    debounceMs = command.stringValue?.toLongOrNull() ?: glanceConfig.debounceMs,
                )
            glanceConfig = next
            glance.updateConfig(next)
            if (!next.enabled) {
                hardware.setElectrochromicTransparent(false)
            }
        }

        private fun syncAnchorMode(mode: Xr3DofMode) {
            val state = hardware.currentState()
            val transition =
                glance.setAnchorModeActive(
                    active = mode == Xr3DofMode.ANCHOR,
                    currentPitchDeg = state.lastPitchDegrees,
                    hasImuSample = state.imuSampleReceived,
                )
            if (transition.baselineUpdated) {
                hardware.setAnchorBaselinePitch(glance.currentBaselinePitchDeg())
            }
            if (transition.changed) {
                hardware.setElectrochromicTransparent(transition.isTransparent)
            }
        }

        private fun onImuSample(sample: XrLiveImuSample) {
            val transition = glance.onPitchSample(sample.pitchDegrees, sample.timestampMs)
            if (transition.baselineUpdated) {
                hardware.setAnchorBaselinePitch(glance.currentBaselinePitchDeg())
            }
            if (transition.changed) {
                hardware.setElectrochromicTransparent(transition.isTransparent)
            }
            if (telemetryGate.shouldDispatchBinderSample()) {
                dispatchedImuSamples += sample
            }
            if (transition.changed || transition.baselineUpdated) {
                broadcastState()
            }
        }

        private fun broadcastState() {
            hardware.markBroadcast()
            broadcastStates += hardware.currentState()
        }
    }

    @Test
    fun `SET_3D_SBS and game lifecycle snapshot and restore SBS state cleanly`() {
        val session = PluginSessionHarness()
        assertEquals(1, session.hardware.connectCalls)
        assertTrue(session.hardware.currentState().isConnected)

        val getState = session.executeCommand(XrCommandDto(XrCommandDto.GET_XR_STATE))
        assertTrue(getState.ok)
        assertFalse(getState.xrState!!.is3dSbsActive)

        val sbsOn = session.executeCommand(XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = true))
        assertTrue(sbsOn.ok)
        assertTrue(sbsOn.xrState!!.is3dSbsActive)

        // Launch a 2D game while launcher had SBS ON -> switches to 2D, then restores SBS ON on exit.
        session.onLifecycleEvent(
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                gameId = "g-2d",
                launchIn3dSbs = false,
            ),
        )
        assertFalse(session.hardware.currentState().is3dSbsActive)

        session.onLifecycleEvent(
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_EXITED,
                gameId = "g-2d",
            ),
        )
        assertTrue(session.hardware.currentState().is3dSbsActive)

        val sbsOff = session.executeCommand(XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = false))
        assertTrue(sbsOff.ok)
        assertFalse(sbsOff.xrState!!.is3dSbsActive)
    }

    @Test
    fun `SET_3DOF_MODE covers all modes and hardware button syncs anchor mode`() {
        val session = PluginSessionHarness()

        Xr3DofMode.entries.forEach { mode ->
            val res = session.executeCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = mode.name))
            assertTrue(res.ok, "Expected SET_3DOF_MODE ${mode.name} to succeed")
            assertEquals(mode, res.xrState!!.threeDofMode)
            assertTrue(VitureBeastProtocolMapper.isNativeOperatingMode(mode, res.xrState!!.aspectMode))
        }
        assertEquals(Xr3DofMode.entries, session.hardware.recorded3DofCalls)

        val invalid = session.executeCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = "UNKNOWN_MODE"))
        assertFalse(invalid.ok)

        // Hardware button switches from SIDE -> ANCHOR with an IMU sample already present.
        session.hardware.emitImuSample(pitchDegrees = 12f, timestampMs = 100L)
        session.hardware.simulateHardwareDofButton(Xr3DofMode.ANCHOR)
        assertEquals(Xr3DofMode.ANCHOR, session.hardware.currentState().threeDofMode)
        assertEquals(12f, session.hardware.currentState().anchorBaselinePitchDeg)
    }

    @Test
    fun `SET_ASPECT_MODE toggles STANDARD and ULTRAWIDE_32_9 and game exit reverts only when changed`() {
        val session = PluginSessionHarness()

        val wide =
            session.executeCommand(
                XrCommandDto(XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.ULTRAWIDE_32_9.name),
            )
        assertTrue(wide.ok)
        assertEquals(XrDisplayAspectMode.ULTRAWIDE_32_9, wide.xrState!!.aspectMode)

        // Launching UltraWide when already in ULTRAWIDE_32_9 should NOT revert to STANDARD on exit.
        session.onLifecycleEvent(
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                ultraWideRequested = true,
            ),
        )
        session.onLifecycleEvent(PluginLifecycleEventDto(eventType = PluginLifecycleEventDto.GAME_EXITED))
        assertEquals(XrDisplayAspectMode.ULTRAWIDE_32_9, session.hardware.currentState().aspectMode)

        val standard =
            session.executeCommand(
                XrCommandDto(XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name),
            )
        assertTrue(standard.ok)
        assertEquals(XrDisplayAspectMode.STANDARD, standard.xrState!!.aspectMode)

        // Launching UltraWide from STANDARD switches to ULTRAWIDE_32_9 and reverts to STANDARD on exit.
        session.onLifecycleEvent(
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                ultraWideRequested = true,
            ),
        )
        assertEquals(XrDisplayAspectMode.ULTRAWIDE_32_9, session.hardware.currentState().aspectMode)
        session.onLifecycleEvent(PluginLifecycleEventDto(eventType = PluginLifecycleEventDto.GAME_EXITED))
        assertEquals(XrDisplayAspectMode.STANDARD, session.hardware.currentState().aspectMode)
    }

    @Test
    fun `display size distance dimming manual transparency and recenterDof behave end-to-end`() {
        val session = PluginSessionHarness()

        val sizeLow = session.executeCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = 50))
        assertEquals(70, sizeLow.xrState!!.displaySizePercent)
        val sizeHigh = session.executeCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = 150))
        assertEquals(120, sizeHigh.xrState!!.displaySizePercent)

        val distLow = session.executeCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = 0))
        assertEquals(1, distLow.xrState!!.displayDistanceLevel)
        val distHigh = session.executeCommand(XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = 99))
        assertEquals(10, distHigh.xrState!!.displayDistanceLevel)

        // Manual transparency preserves saved dimming level, and explicit dimming clears manual transparency.
        session.executeCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = 5))
        val manualOn = session.executeCommand(XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = true))
        assertTrue(manualOn.xrState!!.isManualTransparent)
        assertEquals(5, manualOn.xrState!!.dimmingLevel)

        val dimmed = session.executeCommand(XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = 12))
        assertEquals(8, dimmed.xrState!!.dimmingLevel)
        assertFalse(dimmed.xrState!!.isManualTransparent)

        // Recenter in ANCHOR updates baseline pitch to latest IMU pitch.
        session.hardware.emitImuSample(pitchDegrees = 18f, timestampMs = 50L)
        session.executeCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name))
        session.hardware.emitImuSample(pitchDegrees = 25f, timestampMs = 100L)
        val recentered = session.executeCommand(XrCommandDto(XrCommandDto.RECENTER_DOF))
        assertTrue(recentered.ok)
        assertEquals(1, session.hardware.recenterCalls)
        assertEquals(25f, recentered.xrState!!.anchorBaselinePitchDeg)
    }

    @Test
    fun `glance down config and IMU samples respect baseline debounce and manual transparency`() {
        val session = PluginSessionHarness()
        session.executeCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name))
        session.executeCommand(
            XrCommandDto(
                XrCommandDto.SET_GLANCE_DOWN_CONFIG,
                boolValue = true,
                intValue = -20,
                stringValue = "300",
            ),
        )
        assertEquals(GlanceDownConfig(enabled = true, triggerPitchDeg = -20f, debounceMs = 300L), session.glanceConfig)

        // First sample captures baseline at +10 deg.
        session.hardware.emitImuSample(pitchDegrees = 10f, timestampMs = 0L)
        assertEquals(10f, session.hardware.currentState().anchorBaselinePitchDeg)
        assertFalse(session.hardware.currentState().isAutoTransparent)

        // Enable manual transparency; auto glance-down transitions must not clobber isManualTransparent.
        session.executeCommand(XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = true))
        assertTrue(session.hardware.currentState().isManualTransparent)

        // -12 deg is -22 deg relative to +10 deg baseline -> past -20 trigger; engages after 300ms debounce.
        session.hardware.emitImuSample(pitchDegrees = -12f, timestampMs = 100L)
        assertFalse(session.hardware.currentState().isAutoTransparent)
        session.hardware.emitImuSample(pitchDegrees = -12f, timestampMs = 399L)
        assertFalse(session.hardware.currentState().isAutoTransparent)
        session.hardware.emitImuSample(pitchDegrees = -12f, timestampMs = 400L)
        assertTrue(session.hardware.currentState().isAutoTransparent)
        assertTrue(session.hardware.currentState().isManualTransparent)

        // Looking back up to 0 deg (-10 relative >= -20 + 8 = -12 release threshold) clears auto-transparency after 300ms
        // without unexpectedly clearing manual transparency.
        session.hardware.emitImuSample(pitchDegrees = 0f, timestampMs = 600L)
        assertTrue(session.hardware.currentState().isAutoTransparent)
        session.hardware.emitImuSample(pitchDegrees = 0f, timestampMs = 900L)
        assertFalse(session.hardware.currentState().isAutoTransparent)
        assertTrue(session.hardware.currentState().isManualTransparent)
    }

    @Test
    fun `IMU telemetry gate blocks 20Hz binder dispatch by default and keeps local glance-down active`() {
        val session = PluginSessionHarness()
        session.registerCallback()
        session.executeCommand(XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name))

        // Gate defaults to OFF: Binder dispatch stays empty, but local glance-down still engages.
        assertFalse(session.telemetryGate.isEnabled)
        session.hardware.emitImuSample(pitchDegrees = 0f, timestampMs = 0L)
        session.hardware.emitImuSample(pitchDegrees = -25f, timestampMs = 100L)
        session.hardware.emitImuSample(pitchDegrees = -25f, timestampMs = 350L)
        assertTrue(session.hardware.currentState().isAutoTransparent)
        assertTrue(session.dispatchedImuSamples.isEmpty())

        // Enabling telemetry turns on Binder dispatch (without broadcasting a redundant state snapshot).
        val broadcastsBefore = session.hardware.stateBroadcastCount
        val enableRes = session.executeCommand(XrCommandDto(XrCommandDto.SET_IMU_TELEMETRY_ENABLED, boolValue = true))
        assertTrue(enableRes.ok)
        assertEquals(broadcastsBefore, session.hardware.stateBroadcastCount)
        assertTrue(session.telemetryGate.isEnabled)

        session.hardware.emitImuSample(pitchDegrees = -25f, timestampMs = 400L)
        assertEquals(1, session.dispatchedImuSamples.size)

        // Dropping active callbacks to 0 auto-disables Binder IMU dispatch.
        session.unregisterCallback()
        assertFalse(session.telemetryGate.isEnabled)
        session.hardware.emitImuSample(pitchDegrees = -25f, timestampMs = 450L)
        assertEquals(1, session.dispatchedImuSamples.size)
    }

    @Test
    fun `wear status decoding handles off-head worn and unsupported raw codes`() {
        val session = PluginSessionHarness()

        assertEquals(true to false, decodeHardwareWearStatus(0))
        assertEquals(true to true, decodeHardwareWearStatus(1))
        assertEquals(false to true, decodeHardwareWearStatus(-1))
        assertEquals(false to true, decodeHardwareWearStatus(42))

        session.hardware.simulateWearStatus(0)
        assertTrue(session.hardware.currentState().wearStatusSupported)
        assertFalse(session.hardware.currentState().isWorn)

        session.hardware.simulateWearStatus(1)
        assertTrue(session.hardware.currentState().wearStatusSupported)
        assertTrue(session.hardware.currentState().isWorn)

        session.hardware.simulateWearStatus(99)
        assertFalse(session.hardware.currentState().wearStatusSupported)
        assertTrue(session.hardware.currentState().isWorn)

        session.hardware.disconnect()
        assertFalse(session.hardware.currentState().isConnected)
        assertNull(VitureGameSessionSbsPolicy.resolveSbsOnExit(null, false))
    }
}
