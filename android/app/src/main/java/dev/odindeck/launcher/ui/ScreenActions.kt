package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.data.scraper.ArtworkCandidate
import dev.odindeck.launcher.data.scraper.ArtworkKind
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack

data class HomeActions(
    val onOpenPlatform: (PlatformItem) -> Unit,
    val onOpenGame: (GameItem) -> Unit,
    val onFocusHero: (String?) -> Unit,
    val onLaunchApp: (String) -> Unit,
    val onOpenAppsDrawer: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onSyncNow: () -> Unit,
    val onWakePc: () -> Unit,
)

data class GameDetailActions(
    val onPrimaryAction: () -> Unit,
    val onDeleteLocalRom: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onToggleHidden: () -> Unit,
    val onSearchArtwork: (ArtworkKind) -> Unit,
    val onSelectArtwork: (ArtworkCandidate) -> Unit,
    val onRefreshRa: () -> Unit,
    val onBack: () -> Unit,
)

data class SettingsActions(
    val onSaveRomm: (url: String, token: String, trustSelfSigned: Boolean) -> Unit,
    val onPairRommCode: (url: String, code: String, trustSelfSigned: Boolean) -> Unit,
    val onSavePcStreaming: (
        hostIp: String,
        apolloUser: String,
        apolloPass: String,
        mac: String,
        playniteToken: String,
        steamBpUuid: String,
    ) -> Unit,
    val onSaveScraperRa: (sgdbKey: String, raUser: String, raKey: String) -> Unit,
    val onSelectTheme: (ThemePack) -> Unit,
    val onUpdatePrefs: ((LauncherPreferences) -> LauncherPreferences) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onRequestStoragePermission: () -> Unit,
    val onBack: () -> Unit,
)
