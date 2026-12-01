package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack

data class GameEmulatorUiState(
    val activeEmulator: ResolvedEmulator? = null,
    val defaultEmulator: ResolvedEmulator? = null,
    val isGameOverride: Boolean = false,
    val compatibleEmulators: List<ResolvedEmulator> = emptyList(),
    val otherInstalledEmulators: List<ResolvedEmulator> = emptyList(),
)

data class HomeActions(
    val onOpenPlatform: (PlatformItem) -> Unit,
    val onOpenGame: (GameItem) -> Unit,
    val onQuickResumeGame: (GameItem) -> Unit = onOpenGame,
    val onOpenQuickActions: (GameItem) -> Unit = {},
    val onFocusGame: (GameItem?) -> Unit = {},
    val onFocusHero: (String?) -> Unit,
    val onLaunchApp: (String) -> Unit,
    val onOpenAppsCategory: (AppCategory?) -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onSyncNow: () -> Unit,
    val onWakePc: () -> Unit,
)

data class AppsDrawerActions(
    val onLaunchApp: (String) -> Unit,
    val onTogglePin: (String) -> Unit,
    val onToggleHidden: (String) -> Unit,
    val onSetCategory: (String, AppCategory) -> Unit,
    val onBack: () -> Unit,
)

data class GameDetailActions(
    val onPrimaryAction: () -> Unit,
    val onDeleteLocalRom: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onToggleHidden: () -> Unit,
    val onSearchArtwork: (ArtworkKind) -> Unit,
    val onSelectArtwork: (ArtworkCandidate) -> Unit,
    val onRefreshRa: () -> Unit,
    val onSelectEmulator: (ResolvedEmulator) -> Unit = {},
    val onResetEmulatorToDefault: () -> Unit = {},
    val onBack: () -> Unit,
)

data class SettingsActions(
    val onSaveRomm: (url: String, token: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onPairRommCode: (url: String, code: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onTestRomm: () -> Unit = {},
    val onSyncRommNow: () -> Unit = {},
    val onDisconnectRomm: () -> Unit = {},
    val onSavePcStreaming: (
        hostIp: String,
        tailscaleHost: String,
        apolloUser: String,
        apolloPass: String,
        mac: String,
        playniteToken: String,
        steamBpUuid: String,
    ) -> Unit,
    val onConnectTailscale: () -> Unit = {},
    val onDisconnectTailscale: () -> Unit = {},
    val onOpenTailscaleApp: () -> Unit = {},
    val onSaveScraperRa: (sgdbKey: String, raUser: String, raKey: String) -> Unit,
    val onSelectTheme: (ThemePack) -> Unit,
    val onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit = {},
    val onScanLocalRoms: () -> Unit = {},
    val onOpenBiosManager: () -> Unit = {},
    val onBack: () -> Unit,
)

data class BiosActions(
    val onSelectPlatform: (String?) -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onRefresh: () -> Unit,
    val onDownload: (BiosFileItem) -> Unit,
    val onDeleteLocal: (BiosFileItem) -> Unit,
    val onBack: () -> Unit,
)

enum class ConsoleTab(
    val label: String,
) {
    HOME("Home"),
    ALL_GAMES("All Games"),
    SYSTEMS("Systems"),
    STREAMING("Streaming"),
    APPS("Apps"),
    BIOS("BIOS"),
    DOWNLOADS("Downloads"),
}

data class QuickActionsCallbacks(
    val onLaunchOrDownload: (GameItem) -> Unit,
    val onOpenDetails: (GameItem) -> Unit,
    val onSyncSavesNow: (GameItem) -> Unit,
    val onToggleFavorite: (GameItem) -> Unit,
    val onDeleteLocalRom: (GameItem) -> Unit,
    val onToggleHidden: (GameItem) -> Unit,
    val onDismiss: () -> Unit,
)

data class StreamingActions(
    val onToggleFilterBar: () -> Unit,
    val onFilterChange: (dev.odindeck.launcher.core.model.FilterState) -> Unit,
    val onOpenGame: (GameItem) -> Unit,
    val onFocusGame: (GameItem) -> Unit,
    val onWakePc: () -> Unit,
    val onSyncNow: () -> Unit,
    val onOpenStreamingSettings: () -> Unit,
    val onLaunchStreamingService: (dev.odindeck.launcher.data.pc.ResolvedStreamingService) -> Unit = {},
)
