package dev.odindeck.launcher.core.display

import android.hardware.display.DeviceProductInfo
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.theme.LauncherPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal const val LAUNCH_COOLDOWN_MS = 1_500L

enum class CompanionSurfaceKind {
    NONE,
    PRESENTATION,
    ACTIVITY,
}

internal fun resolveDesiredCompanionSurface(
    mode: CompanionMode,
    hasActiveGame: Boolean,
): CompanionSurfaceKind =
    when (mode) {
        CompanionMode.DISCONNECTED, CompanionMode.YIELDED -> CompanionSurfaceKind.NONE
        CompanionMode.IN_GAME -> CompanionSurfaceKind.ACTIVITY
        CompanionMode.BROWSING -> CompanionSurfaceKind.PRESENTATION
        CompanionMode.BLACKOUT ->
            if (hasActiveGame) CompanionSurfaceKind.ACTIVITY else CompanionSurfaceKind.PRESENTATION
    }

internal fun shouldAttachCompanionSurface(
    targetDisplayId: Int,
    activeActivityDisplayId: Int?,
    activePresentationDisplayId: Int?,
    isPresentationShowing: Boolean,
    nowMs: Long,
    lastLaunchAttemptMs: Long,
    desiredSurface: CompanionSurfaceKind = CompanionSurfaceKind.ACTIVITY,
    cooldownMs: Long = LAUNCH_COOLDOWN_MS,
): Boolean =
    when (desiredSurface) {
        CompanionSurfaceKind.NONE -> false
        CompanionSurfaceKind.PRESENTATION ->
            !(activePresentationDisplayId == targetDisplayId && isPresentationShowing)
        CompanionSurfaceKind.ACTIVITY -> {
            val inCooldown = lastLaunchAttemptMs > 0L && (nowMs - lastLaunchAttemptMs) in 0 until cooldownMs
            activeActivityDisplayId != targetDisplayId && !inCooldown
        }
    }

internal fun resolveDimmedAfterBlackoutToggle(
    currentDimmed: Boolean,
    nextBlackout: Boolean,
): Boolean = if (!nextBlackout) false else currentDimmed

internal fun resolveUnblackedMode(
    current: CompanionDisplayState,
    blackout: Boolean,
): CompanionMode =
    when {
        blackout -> CompanionMode.BLACKOUT
        current.yieldReason != null -> CompanionMode.YIELDED
        current.activeGame != null -> CompanionMode.IN_GAME
        else -> CompanionMode.BROWSING
    }

@Suppress("DEPRECATION")
internal fun resolveActiveWirelessPresentationDisplayId(context: android.content.Context): Int? =
    runCatchingCancellable {
        val router = context.getSystemService(android.media.MediaRouter::class.java) ?: return@runCatchingCancellable null
        val route = router.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
        val presentationDisplay = route?.presentationDisplay ?: return@runCatchingCancellable null
        presentationDisplay.displayId.takeIf { it != Display.DEFAULT_DISPLAY }
    }.onFailure { err ->
        Log.d(TAG_DISPLAY, "MediaRouter live-video route query failed", err)
    }.getOrNull()

@Suppress("DEPRECATION")
internal fun toDescriptor(
    display: Display,
    wirelessCastDisplayId: Int? = null,
): DisplayDescriptor {
    val metrics = DisplayMetrics()
    display.getRealMetrics(metrics)
    val mode =
        runCatchingCancellable { display.mode }
            .onFailure { err -> Log.d(TAG_DISPLAY, "display.mode unavailable displayId=${display.displayId}", err) }
            .getOrNull()
    val rotation =
        runCatchingCancellable { display.rotation }
            .onFailure { err -> Log.d(TAG_DISPLAY, "display.rotation unavailable displayId=${display.displayId}", err) }
            .getOrDefault(0)
    val (widthPx, heightPx) =
        resolvePhysicalDisplayDimensions(
            physicalWidthPx = mode?.physicalWidth ?: 0,
            physicalHeightPx = mode?.physicalHeight ?: 0,
            rotation = rotation,
            fallbackWidthPx = metrics.widthPixels,
            fallbackHeightPx = metrics.heightPixels,
        )
    var isInternalSink: Boolean? = null
    var isDirectExternal: Boolean? = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        when (display.deviceProductInfo?.connectionToSinkType) {
            DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN -> isInternalSink = true
            DeviceProductInfo.CONNECTION_TO_SINK_DIRECT -> isDirectExternal = true
        }
    }
    return DisplayDescriptor(
        displayId = display.displayId,
        name = display.name.orEmpty(),
        widthPx = widthPx,
        heightPx = heightPx,
        refreshHz = display.refreshRate,
        flags = display.flags,
        isInternalSink = isInternalSink,
        isDirectExternalSink = isDirectExternal,
        isWirelessCastPresentation =
            wirelessCastDisplayId != null &&
                display.displayId == wirelessCastDisplayId &&
                isDirectExternal != true &&
                isInternalSink != true,
    )
}

internal fun shouldReturnToBrowsingOnResume(
    state: CompanionDisplayState,
    forceEndExternalSession: Boolean,
    isLaunchOrModeSwitchInProgress: Boolean = false,
): Boolean = forceEndExternalSession || (!isLaunchOrModeSwitchInProgress && !state.isInGameOnExternalDisplay)

internal fun isDoubleWideSbsDisplay(
    widthPx: Int,
    heightPx: Int,
): Boolean = widthPx >= 3200 && heightPx > 0 && widthPx >= heightPx * 2.5f

internal fun shouldExpectSbsSwitchOnExit(state: CompanionDisplayState): Boolean =
    state.isExternalDisplaySbsWide ||
        state.xrState?.is3dSbsActive == true ||
        (state.xrState?.isConnected == true && !state.isSession3dSbsActive)

internal fun shouldShowExternalMainActivity(
    externalDisplayId: Int?,
    autoRouteEnabled: Boolean,
    hasActiveGame: Boolean,
    isGlassesWorn: Boolean = true,
    isLaunchPreparationInProgress: Boolean = false,
): Boolean = externalDisplayId != null && autoRouteEnabled && !hasActiveGame && isGlassesWorn && !isLaunchPreparationInProgress

internal fun shouldShowExternalMainPresentation(
    externalDisplayId: Int?,
    autoRouteEnabled: Boolean,
    hasActiveGame: Boolean,
    hasActiveCompanionApp: Boolean = false,
    isGlassesWorn: Boolean = true,
    isLaunchPreparationInProgress: Boolean = false,
): Boolean =
    externalDisplayId != null &&
        autoRouteEnabled &&
        !hasActiveGame &&
        !hasActiveCompanionApp &&
        isGlassesWorn &&
        !isLaunchPreparationInProgress

internal fun CompanionDisplayState.withExternalDisplay(
    inventory: DisplayInventorySnapshot,
    prefs: LauncherPreferences,
): CompanionDisplayState {
    val externalId = inventory.selectedExternal?.descriptor?.displayId
    val isSbsWide =
        inventory.selectedExternal?.descriptor?.let { isDoubleWideSbsDisplay(it.widthPx, it.heightPx) } == true
    val pluginConnected = xrState?.isConnected == true
    val nextSession3dSbs =
        if (!pluginConnected) {
            externalId != null && isSbsWide
        } else {
            isSession3dSbsActive
        }
    return copy(
        activeExternalDisplayId = externalId,
        externalDisplayKind = inventory.externalKind,
        isExternalDisplaySbsWide = isSbsWide,
        isSession3dSbsActive = nextSession3dSbs,
        handheldExternalMode =
            if (prefs.handheldExternalScreenMode == LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT) {
                HandheldExternalMode.OLED_BLACKOUT
            } else {
                HandheldExternalMode.COMPANION_DECK
            },
        couchModeActive = externalId != null && inventory.externalKind == ExternalDisplayKind.TV_COUCH && prefs.couchModeTvScaling,
    )
}

internal fun CompanionDisplayState.withActiveGame(
    game: GameItem,
    targetPackage: String?,
    yieldReason: String?,
    hasCompanion: Boolean,
): CompanionDisplayState {
    val isPcStreaming =
        game.sourceType == SourceType.PLAYNITE_PC ||
            targetPackage?.contains("artemis", ignoreCase = true) == true ||
            targetPackage?.contains("moonlight", ignoreCase = true) == true
    val nextMode =
        when {
            !hasCompanion -> mode
            yieldReason != null -> CompanionMode.YIELDED
            isBlackedOut -> CompanionMode.BLACKOUT
            else -> CompanionMode.IN_GAME
        }
    return copy(
        mode = nextMode,
        activeGame = game,
        activeEmulatorPackage = targetPackage,
        isPcStreamingSession = isPcStreaming,
        isRetroArchSession = targetPackage?.contains("retroarch", ignoreCase = true) == true,
        yieldReason = yieldReason,
    )
}

internal fun syncElevatedAvailabilityIfNeeded(
    allowRoot: Boolean,
    allowShizuku: Boolean,
    lastFlags: Pair<Boolean, Boolean>?,
    scope: CoroutineScope,
    rootAdapter: RootLibsuAdapter,
    shizukuAdapter: ShizukuAdapter,
    sessionBus: CompanionSessionBus,
    onCachedReady: (Boolean) -> Unit,
): Pair<Pair<Boolean, Boolean>, Boolean>? {
    val flags = allowRoot to allowShizuku
    if (flags == lastFlags) return null
    if (!allowRoot && !allowShizuku) {
        onCachedReady(false)
        sessionBus.updateState { current ->
            if (!current.elevatedInputAvailable) current else current.copy(elevatedInputAvailable = false)
        }
        return flags to false
    }
    scope.launch(Dispatchers.IO) {
        val ready =
            (allowRoot && rootAdapter.isAvailable()) ||
                (allowShizuku && shizukuAdapter.isAvailable())
        onCachedReady(ready)
        sessionBus.updateState { current ->
            if (current.elevatedInputAvailable == ready) current else current.copy(elevatedInputAvailable = ready)
        }
    }
    return flags to false
}

internal fun applyDisconnectedCompanionState(
    sessionBus: CompanionSessionBus,
    inventory: DisplayInventorySnapshot,
    prefs: LauncherPreferences,
    cachedElevatedReady: Boolean,
) {
    sessionBus.updateState { current ->
        current
            .copy(
                mode = CompanionMode.DISCONNECTED,
                isDimmed = if (inventory.selectedExternal != null) current.isDimmed else false,
                detectedDisplays = inventory.displays,
                activeCompanionDisplayId = null,
                oledShiftEnabled = prefs.dualScreenOledShift,
                retroArchPort = prefs.dualScreenRetroArchPort,
                elevatedInputAvailable = cachedElevatedReady,
            ).withExternalDisplay(inventory, prefs)
    }
}
