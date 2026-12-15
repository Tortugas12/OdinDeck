package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class XrDisplayModeSnapshot(
    val is3dSbs: Boolean,
    val aspectMode: XrDisplayAspectMode,
    val threeDofMode: Xr3DofMode,
)

internal fun captureXrDisplayModeSnapshot(
    xrState: XrDeviceStateDto?,
    isExternalDisplaySbsWide: Boolean,
    ultraWidePrefEnabled: Boolean,
): XrDisplayModeSnapshot {
    val is3d = isExternalDisplaySbsWide || (xrState?.is3dSbsActive == true)
    val aspect =
        when {
            is3d -> XrDisplayAspectMode.STANDARD
            xrState?.aspectMode == XrDisplayAspectMode.ULTRAWIDE_32_9 || ultraWidePrefEnabled ->
                XrDisplayAspectMode.ULTRAWIDE_32_9
            else -> xrState?.aspectMode ?: XrDisplayAspectMode.STANDARD
        }
    val dof = xrState?.threeDofMode ?: Xr3DofMode.ANCHOR
    return XrDisplayModeSnapshot(
        is3dSbs = is3d,
        aspectMode = aspect,
        threeDofMode = dof,
    )
}

internal fun resolveConnectDefaultCommands(
    default3dSbsOnConnect: Boolean,
    ultraWideEnabled: Boolean,
    currentXrState: XrDeviceStateDto?,
    isExternalDisplaySbsWide: Boolean,
): List<XrCommandDto> {
    val commands = mutableListOf<XrCommandDto>()
    if (default3dSbsOnConnect && !ultraWideEnabled) {
        if (!isExternalDisplaySbsWide || currentXrState?.is3dSbsActive != true) {
            commands += XrCommandDto(XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name)
            commands += XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = true)
        }
        if (currentXrState?.threeDofMode != Xr3DofMode.ANCHOR) {
            commands += XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name)
        }
    }
    return commands
}

internal fun resolveRestoreCommands(
    snapshot: XrDisplayModeSnapshot,
    currentXrState: XrDeviceStateDto?,
    isExternalDisplaySbsWide: Boolean,
): List<XrCommandDto> {
    val commands = mutableListOf<XrCommandDto>()
    val currentSbs = isExternalDisplaySbsWide || (currentXrState?.is3dSbsActive == true)
    val currentAspect = currentXrState?.aspectMode ?: XrDisplayAspectMode.STANDARD
    val currentDof = currentXrState?.threeDofMode
    if (snapshot.is3dSbs) {
        if (!isExternalDisplaySbsWide || currentXrState?.is3dSbsActive != true) {
            commands += XrCommandDto(XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name)
            commands += XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = true)
        }
    } else {
        if (currentSbs) {
            commands += XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = false)
        }
        if (currentAspect != snapshot.aspectMode) {
            commands += XrCommandDto(XrCommandDto.SET_ASPECT_MODE, stringValue = snapshot.aspectMode.name)
        }
    }
    if (currentDof != snapshot.threeDofMode) {
        commands += XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = snapshot.threeDofMode.name)
    }
    return commands
}

internal fun XrCommandDto.isDisplayModeSwitchCommand(): Boolean = type == XrCommandDto.SET_3D_SBS || type == XrCommandDto.SET_ASPECT_MODE

internal fun CoroutineScope.observeJellyfinPlayback2dOverride(
    store: JellyfinPlaybackSessionStore,
    onPlayingChanged: (Boolean) -> Unit,
): Job =
    launch {
        store.activePlaybackPlan
            .map { it != null }
            .distinctUntilChanged()
            .dropWhile { !it }
            .collect(onPlayingChanged)
    }
