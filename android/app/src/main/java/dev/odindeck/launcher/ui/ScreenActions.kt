package dev.odindeck.launcher.ui

import androidx.compose.runtime.Immutable
import dev.odindeck.launcher.core.model.CompletionStatus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack

@Immutable
data class HomeLibraryStats(
    val totalPlaytimeSeconds: Long = 0L,
    val installedCount: Int = 0,
    val totalGamesCount: Int = 0,
    val favoriteGamesCount: Int = 0,
    val favoritePlatformsCount: Int = 0,
    val pinnedAppsCount: Int = 0,
    val raEarnedCount: Int = 0,
) {
    val totalFavoritesCount: Int get() = favoriteGamesCount + favoritePlatformsCount + pinnedAppsCount

    companion object {
        fun aggregate(
            games: List<GameItem>,
            pinnedAppsCount: Int = 0,
            favoritePlatformsCount: Int = 0,
        ): HomeLibraryStats =
            HomeLibraryStats(
                totalPlaytimeSeconds = games.sumOf { it.playtimeSeconds.coerceAtLeast(0L) },
                installedCount = games.count { it.isInstalled },
                totalGamesCount = games.size,
                favoriteGamesCount = games.count { it.isFavorite },
                favoritePlatformsCount = favoritePlatformsCount.coerceAtLeast(0),
                pinnedAppsCount = pinnedAppsCount.coerceAtLeast(0),
                raEarnedCount = games.sumOf { it.raEarnedCount.coerceAtLeast(0) },
            )
    }
}

@Immutable
data class GameEmulatorUiState(
    val activeEmulator: ResolvedEmulator? = null,
    val defaultEmulator: ResolvedEmulator? = null,
    val isGameOverride: Boolean = false,
    val compatibleEmulators: List<ResolvedEmulator> = emptyList(),
    val otherInstalledEmulators: List<ResolvedEmulator> = emptyList(),
)

@Immutable
data class HomeActions(
    val onOpenPlatform: (PlatformItem) -> Unit,
    val onOpenGame: (GameItem) -> Unit,
    val onQuickResumeGame: (GameItem) -> Unit = onOpenGame,
    val onFocusGame: (GameItem?) -> Unit = {},
    val onFocusHero: (String?) -> Unit,
    val onLaunchApp: (String) -> Unit,
    val onOpenAppsCategory: (AppCategory?) -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenStats: () -> Unit = {},
    val onSelectCollection: (String?) -> Unit = {},
    val onOpenMediaItem: (dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem) -> Unit = {},
    val onOpenMediaDetails: (dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem) -> Unit = onOpenMediaItem,
    val onFocusMediaItem: (dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?) -> Unit = {},
    val onSyncNow: () -> Unit,
    val onWakePc: () -> Unit,
    val onLaunchStreamingService: (dev.odindeck.launcher.data.pc.ResolvedStreamingService) -> Unit = {},
)

@Immutable
data class AppsDrawerActions(
    val onLaunchApp: (String) -> Unit,
    val onTogglePin: (String) -> Unit,
    val onToggleHidden: (String) -> Unit,
    val onSetCategory: (String, AppCategory) -> Unit,
    val onBack: () -> Unit,
)

@Immutable
data class GameDetailActions(
    val onPrimaryAction: () -> Unit,
    val onLaunchViaArtemis: () -> Unit = onPrimaryAction,
    val onSetCompletionStatus: (CompletionStatus) -> Unit = {},
    val onOpenCollections: () -> Unit = {},
    val onSyncSavesNow: () -> Unit = {},
    val onDeleteLocalRom: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onToggleHidden: () -> Unit,
    val onSearchArtwork: (ArtworkKind) -> Unit,
    val onSelectArtwork: (ArtworkCandidate) -> Unit,
    val onAutoScrape: () -> Unit = {},
    val onScrapeSystem: () -> Unit = {},
    val onRefreshRa: () -> Unit,
    val onSelectEmulator: (ResolvedEmulator) -> Unit = {},
    val onSaveEmulatorOverride: (dev.odindeck.launcher.data.db.EmulatorOverrideEntity) -> Unit = {},
    val onResetEmulatorToDefault: () -> Unit = {},
    val onSaveMetadata: (dev.odindeck.launcher.ui.detail.EditableGameMetadata) -> Unit = {},
    val onToggle3dSbsCapable: () -> Unit = {},
    val onLaunchIn3dSbs: () -> Unit = {},
    val onBack: () -> Unit,
)

@Immutable
data class SettingsActions(
    val onSaveRomm: (url: String, token: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onPairRommCode: (url: String, code: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit,
    val onTestRomm: () -> Unit = {},
    val onSyncRommNow: () -> Unit = {},
    val onDisconnectRomm: () -> Unit = {},
    val onSaveRedumpImporter: (url: String, token: String, trustSelfSigned: Boolean, tailscaleUrl: String) -> Unit = { _, _, _, _ -> },
    val onTestRedumpImporter: () -> Unit = {},
    val onDisconnectRedumpImporter: () -> Unit = {},
    val onSaveSeerr: (
        url: String,
        apiKey: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String,
        connectionMode: String,
    ) -> Unit = { _, _, _, _, _ -> },
    val onTestSeerr: () -> Unit = {},
    val onDisconnectSeerr: () -> Unit = {},
    val onSetServerTrust: (configKey: String, trustSelfSigned: Boolean) -> Unit = { _, _ -> },
    val onSavePcStreaming: (
        hostIp: String,
        tailscaleHost: String,
        apolloUser: String,
        apolloPass: String,
        mac: String,
        playniteToken: String,
        steamBpUuid: String,
    ) -> Unit,
    val onDiscoverPc: () -> Unit = {},
    val onPairPcCode: (hostIpOrTailscale: String, code: String) -> Unit = { _, _ -> },
    val onTestPcConnection: () -> Unit = {},
    val onSelectPcStreamingClient: (clientId: String) -> Unit = {},
    val onLaunchStreamingService: (dev.odindeck.launcher.data.pc.ResolvedStreamingService) -> Unit = {},
    val onOpenUsbAnywhere: () -> Unit = {},
    val onConnectTailscale: () -> Unit = {},
    val onDisconnectTailscale: () -> Unit = {},
    val onOpenTailscaleApp: () -> Unit = {},
    val onSaveScrapers: (
        sgdbKey: String,
        ssUser: String,
        ssPass: String,
        ssDevId: String,
        ssDevPass: String,
        igdbClientId: String,
        igdbClientSecret: String,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    val onSaveRa: (raUser: String, raKey: String) -> Unit = { _, _ -> },
    val onTestScraperConnections: () -> Unit = {},
    val onStartLibraryScrape: (forceAll: Boolean) -> Unit = {},
    val onCancelLibraryScrape: () -> Unit = {},
    val onSelectTheme: (ThemePack) -> Unit,
    val onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onOpenDeviceSettings: () -> Unit = {},
    val onOpenOverlayPermissionSettings: () -> Unit = {},
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit = {},
    val onScanLocalRoms: () -> Unit = {},
    val onOpenBiosManager: () -> Unit = {},
    val onOpenGpuDriverManager: () -> Unit = {},
    val onOffloadSystemRoms: (canonicalSlug: String) -> Unit = {},
    val onTogglePlugin: (pluginId: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onResetPluginsToDefault: () -> Unit = {},
    val onToggleExternalPlugin: (pluginId: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onRefreshExternalPlugins: () -> Unit = {},
    val onSetUltraWide: (Boolean) -> Unit = {},
    val onSet3dSbsActive: (Boolean) -> Unit = {},
    val onSetImuTelemetryEnabled: (Boolean) -> Unit = {},
    val onTestRetroArchUdp: (port: Int) -> Unit = {},
    val onRefreshDisplays: () -> Unit = {},
    val onTestRootAccess: () -> Unit = {},
    val onRequestShizukuPermission: () -> Unit = {},
    val onConnectJellyfin: (
        url: String,
        username: String,
        password: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String,
        connectionMode: String,
    ) -> Unit = { _, _, _, _, _, _ -> },
    val onStartJellyfinQuickConnect: (
        url: String,
        trustSelfSigned: Boolean,
        tailscaleUrl: String,
        connectionMode: String,
    ) -> Unit = { _, _, _, _ -> },
    val onCancelJellyfinQuickConnect: () -> Unit = {},
    val onTestJellyfin: () -> Unit = {},
    val onDisconnectJellyfin: () -> Unit = {},
    val onBack: () -> Unit,
)

@Immutable
data class BiosActions(
    val onSelectPlatform: (String?) -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onRefresh: () -> Unit,
    val onDownload: (BiosFileItem) -> Unit,
    val onDeleteLocal: (BiosFileItem) -> Unit,
    val onOpenSettings: () -> Unit = {},
    val onBack: () -> Unit,
)

enum class ConsoleTab(
    val label: String,
) {
    HOME("Home"),
    ALL_GAMES("All Games"),
    SYSTEMS("Systems"),
    STREAMING("Remote Play"),
    MEDIA("Videos"),
    DISCOVER("Discover"),
    BIOS("BIOS"),
    DOWNLOADS("Downloads"),
}

@Immutable
data class StreamingActions(
    val onWakePc: () -> Unit,
    val onOpenStreamingSettings: () -> Unit,
    val onOpenPcSettings: () -> Unit,
    val onLaunchStreamingService: (dev.odindeck.launcher.data.pc.ResolvedStreamingService) -> Unit = {},
    val onRefresh: () -> Unit = {},
)

@Immutable
data class QuickConsoleDrawerCallbacks(
    val onToggleTailscale: (connect: Boolean) -> Unit,
    val onWakePc: () -> Unit,
    val onOpenUsbAnywhere: () -> Unit = {},
    val onToggleCompanionBlackout: () -> Unit = {},
    val onXrCommand: (dev.odindeck.plugin.XrCommandDto) -> Unit = {},
    val onToggleUltraWide: (Boolean) -> Unit = {},
    val onToggleGlanceDown: (Boolean) -> Unit = {},
    val onSetSbsDepthStep: (Int) -> Unit = {},
    val onToggleHandheldScreen: () -> Unit = {},
    val onCancelScrape: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenStats: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenDeviceSettings: () -> Unit,
    val onTogglePerformanceHud: () -> Unit = {},
    val onStatusBanner: (String) -> Unit = {},
    val onDismiss: () -> Unit,
)

@Immutable
data class InlineFilterCallbacks(
    val isExpanded: Boolean = false,
    val focusRequestEpoch: Int = 0,
    val onExpandedChange: (Boolean) -> Unit = {},
    val onVisibleChanged: (Boolean) -> Unit = {},
    val onFocusedChanged: (Boolean) -> Unit = {},
)
