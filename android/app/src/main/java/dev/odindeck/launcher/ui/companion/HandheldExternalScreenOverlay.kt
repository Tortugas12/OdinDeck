package dev.odindeck.launcher.ui.companion

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.telemetry.DeviceTelemetryReader
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val BLACKOUT_AUTO_SLEEP_MS = 30_000L

/**
 * Covers the handheld's built-in screen while an external display is active
 * (HDMI / XR glasses). Either pure OLED black (tap to wake for 30s of touch activity)
 * or the companion deck. Renders nothing in all other situations, so AYN Thor Pro
 * dual-screen behavior is untouched.
 */
@Composable
internal fun HandheldExternalScreenOverlay(
    sessionBus: CompanionSessionBus,
    themePackRepository: ThemePackRepository,
    database: OdinDeckDatabase,
    telemetryReader: DeviceTelemetryReader,
    retroArchUdpClient: RetroArchUdpClient,
    installedAppsRepository: InstalledAppsRepository? = null,
    mediaController: CompanionMediaController? = null,
) {
    val overlaySlice by
        remember(sessionBus) {
            sessionBus.state
                .map { Triple(it.isHandheldExternalOverlayActive, it.isInGameOnExternalDisplay, it.handheldExternalMode) }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            initialValue = Triple(false, false, HandheldExternalMode.COMPANION_DECK),
        )
    val (isOverlayActive, isInGameExternal, handheldExternalMode) = overlaySlice
    if (!isOverlayActive) return
    val modeOverride = if (isInGameExternal) CompanionMode.IN_GAME else CompanionMode.BROWSING
    var temporarilyAwake by remember(handheldExternalMode, isOverlayActive) {
        mutableStateOf(false)
    }
    var wakeTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(temporarilyAwake, wakeTick) {
        if (temporarilyAwake) {
            delay(BLACKOUT_AUTO_SLEEP_MS)
            temporarilyAwake = false
        }
    }
    if (handheldExternalMode == HandheldExternalMode.OLED_BLACKOUT && !temporarilyAwake) {
        CompanionBlackoutSurface(
            onTapToWake = {
                temporarilyAwake = true
                wakeTick += 1
            },
        )
    } else {
        Box(
            modifier =
                Modifier.fillMaxSize().pointerInput(temporarilyAwake) {
                    if (!temporarilyAwake) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            wakeTick += 1
                        }
                    }
                },
        ) {
            CompanionScreenHost(
                sessionBus = sessionBus,
                themePackRepository = themePackRepository,
                database = database,
                telemetryReader = telemetryReader,
                retroArchUdpClient = retroArchUdpClient,
                installedAppsRepository = installedAppsRepository,
                mediaController = mediaController,
                isActivityHost = false,
                onDisconnectFinish = {},
                modeOverride = modeOverride,
                onBlackoutNow =
                    if (temporarilyAwake) {
                        { temporarilyAwake = false }
                    } else {
                        null
                    },
            )
        }
    }
}
