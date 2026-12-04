package dev.odindeck.launcher.ui.companion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.telemetry.DeviceTelemetryReader
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.theme.ThemePackRepository

/**
 * Covers the handheld's built-in screen while a game runs on an external display
 * (HDMI / XR glasses). Either pure OLED black (tap to wake) or the companion deck.
 * Renders nothing in all other situations, so AYN Thor Pro dual-screen behavior is untouched.
 */
@Composable
internal fun HandheldExternalScreenOverlay(
    sessionBus: CompanionSessionBus,
    themePackRepository: ThemePackRepository,
    database: OdinDeckDatabase,
    telemetryReader: DeviceTelemetryReader,
    retroArchUdpClient: RetroArchUdpClient,
    onToggleHandheldMode: () -> Unit,
) {
    val state by sessionBus.state.collectAsStateWithLifecycle()
    if (!state.isHandheldExternalOverlayActive) return
    val modeOverride = if (state.isInGameOnExternalDisplay) CompanionMode.IN_GAME else CompanionMode.BROWSING
    if (state.handheldExternalMode == HandheldExternalMode.OLED_BLACKOUT) {
        CompanionBlackoutSurface(onTapToWake = onToggleHandheldMode)
    } else {
        CompanionScreenHost(
            sessionBus = sessionBus,
            themePackRepository = themePackRepository,
            database = database,
            telemetryReader = telemetryReader,
            retroArchUdpClient = retroArchUdpClient,
            isActivityHost = false,
            onDisconnectFinish = {},
            modeOverride = modeOverride,
        )
    }
}
