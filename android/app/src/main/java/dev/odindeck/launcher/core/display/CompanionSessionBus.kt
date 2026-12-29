package dev.odindeck.launcher.core.display

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.telemetry.RetroArchCommand
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class CompanionMediaInspectorState(
    val item: JellyfinMediaItem,
    val isStreaming: Boolean = true,
    val isLocal: Boolean = false,
    val focusedEpisode: JellyfinMediaItem? = null,
)

enum class CompanionMode {
    BROWSING,
    IN_GAME,
    YIELDED,
    BLACKOUT,
    DISCONNECTED,
}

enum class PcHotkey(
    val label: String,
    val keyEventCode: Int,
) {
    ESC("Esc", 111),
    ALT_TAB("Alt+Tab", 61),
    WIN("Win", 117),
    ENTER("Enter", 66),
    F11("F11", 141),
}

@Immutable
data class CompanionDisplayState(
    val mode: CompanionMode = CompanionMode.DISCONNECTED,
    val activeGame: GameItem? = null,
    val activeEmulatorPackage: String? = null,
    val isPcStreamingSession: Boolean = false,
    val isRetroArchSession: Boolean = false,
    val yieldReason: String? = null,
    val isBlackedOut: Boolean = false,
    val isDimmed: Boolean = false,
    val activeCardIndex: Int = 0,
    val detectedDisplays: List<ClassifiedDisplay> = emptyList(),
    val activeCompanionDisplayId: Int? = null,
    val oledShiftEnabled: Boolean = true,
    val elevatedInputAvailable: Boolean = false,
    val playniteBridgeConfigured: Boolean = false,
    val retroArchPort: Int = LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT,
    val activeExternalDisplayId: Int? = null,
    val externalDisplayKind: ExternalDisplayKind = ExternalDisplayKind.NONE,
    val handheldExternalMode: HandheldExternalMode = HandheldExternalMode.COMPANION_DECK,
    val couchModeActive: Boolean = false,
    val isSession3dSbsActive: Boolean = false,
    val isExternalMainPresentationShowing: Boolean = false,
    val isExternalMainActivityShowing: Boolean = false,
    val xrGlanceDownEnabled: Boolean = true,
    val xrState: XrDeviceStateDto? = null,
    val activeCompanionAppPackage: String? = null,
    val activeCompanionAppDisplayId: Int? = null,
    val isExternalDisplaySbsWide: Boolean = false,
    val isGlassesWornDebounced: Boolean = true,
    val xrSbsUiDepthStep: Int = LauncherPreferences.DEFAULT_SBS_UI_DEPTH_STEP,
    val activeExternalAppPackage: String? = null,
) {
    val isInGameOnExternalDisplay: Boolean
        get() = activeExternalDisplayId != null && (activeGame != null || activeExternalAppPackage != null)
    val isExternalMainActive: Boolean get() = isExternalMainActivityShowing || isExternalMainPresentationShowing
    val isHandheldExternalOverlayActive: Boolean get() = isInGameOnExternalDisplay || isExternalMainActive
}

sealed interface CompanionCommand {
    data class LaunchOrDownload(
        val gameId: String,
    ) : CompanionCommand

    data class ToggleFavorite(
        val gameId: String,
    ) : CompanionCommand

    data class CycleBacklogStatus(
        val gameId: String,
    ) : CompanionCommand

    data class RefreshRetroAchievements(
        val gameId: String,
    ) : CompanionCommand

    data class SendRetroArchCommand(
        val command: RetroArchCommand,
    ) : CompanionCommand

    data class SendPcHotkey(
        val hotkey: PcHotkey,
    ) : CompanionCommand

    data class SendPcTrackpadDelta(
        val dx: Float,
        val dy: Float,
    ) : CompanionCommand

    data class SendPcClick(
        val rightClick: Boolean = false,
    ) : CompanionCommand

    data object WakePc : CompanionCommand

    data object ReturnToLauncher : CompanionCommand

    data object ToggleBlackout : CompanionCommand

    data object ToggleDim : CompanionCommand

    data class SendXrCommand(
        val command: XrCommandDto,
    ) : CompanionCommand

    data class SetXrUltraWide(
        val enabled: Boolean,
    ) : CompanionCommand

    data class SetXrGlanceDown(
        val enabled: Boolean,
    ) : CompanionCommand

    data class SetXrSbsDepthStep(
        val step: Int,
    ) : CompanionCommand

    data class LaunchCompanionApp(
        val packageName: String,
    ) : CompanionCommand

    data object DismissCompanionApp : CompanionCommand

    data class OpenDockDrawer(
        val drawer: String,
    ) : CompanionCommand
}

@Singleton
class CompanionSessionBus
    @Inject
    constructor() {
        private val mutableState = MutableStateFlow(CompanionDisplayState())
        val state: StateFlow<CompanionDisplayState> = mutableState.asStateFlow()

        private val mutableFocusedGame = MutableStateFlow<GameItem?>(null)
        val focusedGame: StateFlow<GameItem?> = mutableFocusedGame.asStateFlow()

        private val mutableFocusedMedia = MutableStateFlow<CompanionMediaInspectorState?>(null)
        val focusedMedia: StateFlow<CompanionMediaInspectorState?> = mutableFocusedMedia.asStateFlow()

        private val mutableCommands = MutableSharedFlow<CompanionCommand>(extraBufferCapacity = 16)
        val commands: SharedFlow<CompanionCommand> = mutableCommands.asSharedFlow()

        private val activeCommandHost = AtomicReference(COMMAND_HOST_MAIN)

        fun claimCommandHost(hostId: String) {
            activeCommandHost.set(hostId)
        }

        fun releaseCommandHost(hostId: String) {
            activeCommandHost.compareAndSet(hostId, COMMAND_HOST_MAIN)
        }

        fun isCommandHost(hostId: String): Boolean = activeCommandHost.get() == hostId

        fun updateState(transform: (CompanionDisplayState) -> CompanionDisplayState) {
            mutableState.update(transform)
        }

        fun updateFocusedGame(game: GameItem?) {
            if (mutableFocusedGame.value != game) {
                mutableFocusedGame.value = game
            }
        }

        fun updateFocusedMedia(media: CompanionMediaInspectorState?) {
            if (mutableFocusedMedia.value != media) {
                mutableFocusedMedia.value = media
            }
        }

        fun updateActiveCardIndex(index: Int) {
            val maxIndex = if (mutableState.value.xrState?.isConnected == true) 5 else 4
            val clamped = index.coerceIn(0, maxIndex)
            mutableState.update { current ->
                if (current.activeCardIndex == clamped) current else current.copy(activeCardIndex = clamped)
            }
        }

        fun dispatchCommand(command: CompanionCommand): Boolean = mutableCommands.tryEmit(command)

        companion object {
            const val COMMAND_HOST_MAIN = "main"
            const val COMMAND_HOST_EXTERNAL = "external_main"
        }
    }
