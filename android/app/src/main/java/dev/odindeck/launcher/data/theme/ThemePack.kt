package dev.odindeck.launcher.data.theme

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.media.decodeSkipIntervals
import dev.odindeck.launcher.core.media.encodeSkipIntervals
import dev.odindeck.launcher.core.media.sanitizeSkipSeconds
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.ui.ConsoleNavReducer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.themeDataStore by preferencesDataStore(name = "odindeck_theme_prefs")

@Immutable
@Serializable
data class ThemePack(
    val id: String,
    val name: String,
    val isDark: Boolean = true,
    val accentHex: String = "#5CA8FF",
    val secondaryAccentHex: String = "#7CE8FF",
    val backgroundHex: String = "#0B101A",
    val surfaceHex: String = "#131C2E",
    val surfaceVariantHex: String = "#1B2840",
    val onSurfaceHex: String = "#F8FAFC",
    val mutedTextHex: String = "#C5D2E8",
    val surfaceOpacity: Float = 0.90f,
    val cardCornerRadiusDp: Int = 14,
    val platformCardRadiusDp: Int = 20,
    val gridColumns: Int = 6,
    val heroBlurRadiusDp: Int = 18,
    val heroScrimAlpha: Float = 0.72f,
    val fontScale: Float = 1.0f,
    val bgmPath: String? = null,
    val packDirPath: String? = null,
)

@Immutable
data class LauncherPreferences(
    val activeThemeId: String = BUILTIN_DARK_ID,
    val customThemeJson: String? = null,
    val heroBlurDp: Float = 18f,
    val heroDimAlpha: Float = 0.72f,
    val swapNintendoButtons: Boolean = false,
    val hideControlHintsWithGamepad: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val bgmEnabled: Boolean = false,
    val allowRootSaves: Boolean = false,
    val allowShizukuSaves: Boolean = false,
    val raHardcoreGuard: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val baseRomTreeUri: String? = null,
    val baseRomDisplayName: String = "",
    val baseBiosTreeUri: String? = null,
    val baseBiosDisplayName: String = "",
    val biosFlatLayout: Boolean = false,
    val themesTreeUri: String? = null,
    val defaultStartupTab: String = DEFAULT_STARTUP_TAB,
    val tailscaleRoutingMode: String = DEFAULT_TAILSCALE_ROUTING_MODE,
    val showSystemBadgeOnTiles: Boolean = true,
    val gridColumns: Int = DEFAULT_GRID_COLUMNS,
    val libraryLayoutMode: String = LIBRARY_LAYOUT_GRID,
    val systemIconPack: String = DEFAULT_SYSTEM_ICON_PACK,
    val usbAnywhereEnabled: Boolean = false,
    val usbAnywhereAutoHandoff: Boolean = false,
    val usbAnywherePort: Int = DEFAULT_USB_ANYWHERE_PORT,
    val enabledStreamingServiceIds: Set<String> = DEFAULT_ENABLED_STREAMING_SERVICES,
    val enabledScraperIds: Set<String> = DEFAULT_ENABLED_SCRAPERS,
    val favoritePlatformSlugs: Set<String> = emptySet(),
    val enabledPluginIds: Set<String> = PluginId.DEFAULT_UPGRADE_ENABLED,
    val dualScreenAutoLaunch: Boolean = true,
    val dualScreenOledShift: Boolean = true,
    val dualScreenBlackoutOnIdle: Boolean = false,
    val dualScreenDisplayOverrideId: Int = -1,
    val dualScreenRetroArchPort: Int = DEFAULT_RETROARCH_UDP_PORT,
    val dualScreenYieldExclusions: Set<String> = emptySet(),
    val companionReturnPillEnabled: Boolean = true,
    val companionAutoRefocusGame: Boolean = false,
    val companionAutoRefocusDelayMs: Int = DEFAULT_COMPANION_AUTO_REFOCUS_DELAY_MS,
    val recentCompanionAppPackages: List<String> = emptyList(),
    val externalDisplayAutoRoute: Boolean = true,
    val couchModeTvScaling: Boolean = true,
    val handheldExternalScreenMode: String = HANDHELD_MODE_COMPANION_DECK,
    val xrUltraWideModeEnabled: Boolean = false,
    val apolloUltraWideAppUuid: String = "",
    val xrGlanceDownEnabled: Boolean = true,
    val xrGlanceDownTriggerPitchDeg: Int = DEFAULT_GLANCE_DOWN_PITCH_DEG,
    val xrGlanceDownDebounceMs: Int = DEFAULT_GLANCE_DOWN_DEBOUNCE_MS,
    val xrWearAutoFlipEnabled: Boolean = false,
    val xrSbsUiDepthStep: Int = DEFAULT_SBS_UI_DEPTH_STEP,
    val xrSpatial3dLayoutEnabled: Boolean = true,
    val xrDefault3dSbsOnConnect: Boolean = true,
    val sbs3dGameIds: Set<String> = emptySet(),
    val sbs3dAlwaysGameIds: Set<String> = emptySet(),
    val sbs3dNeverPromptGameIds: Set<String> = emptySet(),
    val disabledExternalPluginIds: Set<String> = emptySet(),
    val pinnedCompanionMediaPackages: List<String>? = null,
    val showQuickConsoleMediaStrip: Boolean = true,
    val gpuDriverFeedsJson: String? = null,
    val gpuDriverManifestUrlOverride: String? = null,
    val gpuDriverUpdateCadence: String = DEFAULT_GPU_DRIVER_UPDATE_CADENCE,
    val gpuDriverSafTreeUri: String? = null,
    val gpuDriverEtagCacheJson: String? = null,
    val gpuDriverHistoryJson: String? = null,
    val gpuDriverNotifiedReleaseIdsJson: String? = null,
    val jellyfinShowContinueWatchingOnHome: Boolean = true,
    val jellyfinUseExternalPlayer: Boolean = false,
    val jellyfinLocalFolderUri: String? = null,
    val jellyfinMoviesFolderUri: String? = null,
    val jellyfinTvFolderUri: String? = null,
    val jellyfinDownloadWifiOnly: Boolean = true,
    val jellyfinOfflineStorageCapGb: Int = 0,
    val jellyfinAutoDeleteWatchedEpisodes: Boolean = false,
    val romDownloadWifiOnly: Boolean = false,
    val mediaSkipIntervalsByPackage: Map<String, Int> = emptyMap(),
    val edgeSwipeGesturesEnabled: Boolean = true,
    val showPerformanceHud: Boolean = false,
    val tileAspectRatio: String = TILE_ASPECT_SQUARE,
    val customWallpaperUri: String? = null,
    val kioskPinHash: String? = null,
    val buttonRemapJson: String? = null,
) {
    fun effectiveJellyfinMoviesFolderUri(): String? =
        jellyfinMoviesFolderUri?.takeIf { it.isNotBlank() } ?: jellyfinLocalFolderUri?.takeIf { it.isNotBlank() }

    fun effectiveJellyfinTvFolderUri(): String? =
        jellyfinTvFolderUri?.takeIf { it.isNotBlank() } ?: jellyfinLocalFolderUri?.takeIf { it.isNotBlank() }

    fun hasAnyJellyfinLocalFolder(): Boolean =
        !jellyfinMoviesFolderUri.isNullOrBlank() ||
            !jellyfinTvFolderUri.isNullOrBlank() ||
            !jellyfinLocalFolderUri.isNullOrBlank()

    fun isPluginEnabled(pluginId: String): Boolean = pluginId in enabledPluginIds

    fun isExternalPluginEnabled(pluginId: String): Boolean = pluginId !in disabledExternalPluginIds

    fun withExternalPluginEnabled(
        pluginId: String,
        enabled: Boolean,
    ): LauncherPreferences =
        copy(
            disabledExternalPluginIds =
                if (enabled) disabledExternalPluginIds - pluginId else disabledExternalPluginIds + pluginId,
        )

    companion object {
        const val HANDHELD_MODE_OLED_BLACKOUT = "OLED_BLACKOUT"
        const val HANDHELD_MODE_COMPANION_DECK = "COMPANION_DECK"
        const val DEFAULT_GLANCE_DOWN_PITCH_DEG = -22
        const val DEFAULT_GLANCE_DOWN_DEBOUNCE_MS = 250
        const val DEFAULT_SBS_UI_DEPTH_STEP = 2
        const val MIN_SBS_UI_DEPTH_STEP = 0
        const val MAX_SBS_UI_DEPTH_STEP = 3
        const val DEFAULT_COMPANION_AUTO_REFOCUS_DELAY_MS = 350
        const val DEFAULT_GPU_DRIVER_UPDATE_CADENCE = "DAILY"
        val ALLOWED_COMPANION_REFOCUS_DELAYS_MS: List<Int> = listOf(350, 1000, 2500)
        const val BUILTIN_DARK_ID = "odindeck_dark"
        const val BUILTIN_OLED_ID = "odindeck_oled"
        const val BUILTIN_LIGHT_ID = "odindeck_light"
        const val BUILTIN_DYNAMIC_CONSOLE_ID = "odindeck_dynamic_console"
        const val BUILTIN_SYNTHWAVE_NEON_ID = "odindeck_synthwave_neon"
        const val BUILTIN_CRIMSON_SAMURAI_ID = "odindeck_crimson_samurai"
        const val BUILTIN_EMERALD_DECK_ID = "odindeck_emerald_deck"
        const val BUILTIN_SOLAR_FORGE_ID = "odindeck_solar_forge"
        const val BUILTIN_NORD_AURORA_ID = "odindeck_nord_aurora"
        const val BUILTIN_FAMICOM_CLASSIC_ID = "odindeck_famicom_classic"
        const val BUILTIN_OBSIDIAN_STEALTH_ID = "odindeck_obsidian_stealth"
        const val DEFAULT_STARTUP_TAB = "HOME"
        const val DEFAULT_TAILSCALE_ROUTING_MODE = "AUTO"
        const val DEFAULT_USB_ANYWHERE_PORT = 3242
        const val DEFAULT_RETROARCH_UDP_PORT = 55355
        const val MIN_GRID_COLUMNS = 4
        const val MAX_GRID_COLUMNS = 8
        const val DEFAULT_GRID_COLUMNS = 6
        const val LIBRARY_LAYOUT_GRID = "GRID"
        const val LIBRARY_LAYOUT_SINGLE_ROW = "SINGLE_ROW"
        const val LIBRARY_LAYOUT_LIST_DETAIL = "LIST_DETAIL"
        const val LIBRARY_LAYOUT_COVERFLOW = "COVERFLOW"
        const val TILE_ASPECT_SQUARE = "SQUARE"
        const val TILE_ASPECT_BOXART = "BOXART_2_3"
        const val TILE_ASPECT_WIDE = "WIDE_16_9"
        const val DEFAULT_SYSTEM_ICON_PACK = "SILHOUETTE"
        val ALLOWED_LIBRARY_LAYOUTS: Set<String> =
            setOf(
                LIBRARY_LAYOUT_GRID,
                LIBRARY_LAYOUT_SINGLE_ROW,
                LIBRARY_LAYOUT_LIST_DETAIL,
                LIBRARY_LAYOUT_COVERFLOW,
            )
        val ALLOWED_TILE_ASPECT_RATIOS: Set<String> =
            setOf(TILE_ASPECT_SQUARE, TILE_ASPECT_BOXART, TILE_ASPECT_WIDE)
        val ALLOWED_SYSTEM_ICON_PACKS: Set<String> = setOf("SILHOUETTE", "EMBLEMS", "BLUEPRINT", "OLED_NEON")
        val DEFAULT_ENABLED_STREAMING_SERVICES: Set<String> =
            setOf(
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_ARTEMIS,
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_PXPLAY,
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_XBXPLAY,
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_XBOX_CLOUD,
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_STEAM_LINK,
            )
        val DEFAULT_ENABLED_SCRAPERS: Set<String> =
            setOf("steamgriddb", "screenscraper", "igdb", "libretro")
    }
}

private val BUILTIN_DARK =
    ThemePack(
        id = LauncherPreferences.BUILTIN_DARK_ID,
        name = "${BrandConfig.appName} Dark",
        isDark = true,
        accentHex = "#5CA8FF",
        secondaryAccentHex = "#7CE8FF",
        backgroundHex = "#0B101A",
        surfaceHex = "#131C2E",
        surfaceVariantHex = "#1B2840",
        onSurfaceHex = "#F8FAFC",
        mutedTextHex = "#C5D2E8",
        surfaceOpacity = 0.90f,
        heroScrimAlpha = 0.72f,
    )

internal val BUILTIN_OLED =
    ThemePack(
        id = LauncherPreferences.BUILTIN_OLED_ID,
        name = "${BrandConfig.appName} OLED Black",
        isDark = true,
        accentHex = "#38BDF8",
        secondaryAccentHex = "#A78BFA",
        backgroundHex = "#000000",
        surfaceHex = "#06080C",
        surfaceVariantHex = "#10151F",
        onSurfaceHex = "#FFFFFF",
        mutedTextHex = "#94A3B8",
        surfaceOpacity = 0.96f,
        heroScrimAlpha = 0.88f,
    )

private val BUILTIN_LIGHT =
    ThemePack(
        id = LauncherPreferences.BUILTIN_LIGHT_ID,
        name = "${BrandConfig.appName} Light",
        isDark = false,
        accentHex = "#246BFD",
        secondaryAccentHex = "#00A3C4",
        backgroundHex = "#EEF3FA",
        surfaceHex = "#FFFFFF",
        surfaceVariantHex = "#E2EAF6",
        onSurfaceHex = "#101828",
        mutedTextHex = "#475467",
        surfaceOpacity = 0.92f,
        heroScrimAlpha = 0.50f,
    )

private val BUILTIN_DYNAMIC_CONSOLE =
    ThemePack(
        id = LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID,
        name = "${BrandConfig.appName} Dynamic Console",
        isDark = true,
        accentHex = "#5CA8FF",
        secondaryAccentHex = "#7CE8FF",
        backgroundHex = "#0B101A",
        surfaceHex = "#131C2E",
        surfaceVariantHex = "#1B2840",
        onSurfaceHex = "#F8FAFC",
        mutedTextHex = "#C5D2E8",
        surfaceOpacity = 0.90f,
        heroScrimAlpha = 0.72f,
    )

private val BUILTIN_SYNTHWAVE_NEON =
    ThemePack(
        id = LauncherPreferences.BUILTIN_SYNTHWAVE_NEON_ID,
        name = "Synthwave Neon",
        isDark = true,
        accentHex = "#FF2E97",
        secondaryAccentHex = "#00E5FF",
        backgroundHex = "#0E081C",
        surfaceHex = "#1A0F30",
        surfaceVariantHex = "#261645",
        onSurfaceHex = "#F8F4FF",
        mutedTextHex = "#B8A8D8",
        surfaceOpacity = 0.84f,
        heroScrimAlpha = 0.74f,
    )

private val BUILTIN_CRIMSON_SAMURAI =
    ThemePack(
        id = LauncherPreferences.BUILTIN_CRIMSON_SAMURAI_ID,
        name = "Crimson Samurai",
        isDark = true,
        accentHex = "#FF3B5C",
        secondaryAccentHex = "#FFB84D",
        backgroundHex = "#12090C",
        surfaceHex = "#221016",
        surfaceVariantHex = "#311820",
        onSurfaceHex = "#FFF5F6",
        mutedTextHex = "#C8A2AA",
        surfaceOpacity = 0.86f,
        heroScrimAlpha = 0.76f,
    )

private val BUILTIN_EMERALD_DECK =
    ThemePack(
        id = LauncherPreferences.BUILTIN_EMERALD_DECK_ID,
        name = "Emerald Deck",
        isDark = true,
        accentHex = "#10F59A",
        secondaryAccentHex = "#00D4FF",
        backgroundHex = "#071410",
        surfaceHex = "#0E221C",
        surfaceVariantHex = "#16332A",
        onSurfaceHex = "#F0FFF9",
        mutedTextHex = "#92C5B4",
        surfaceOpacity = 0.86f,
        heroScrimAlpha = 0.74f,
    )

private val BUILTIN_SOLAR_FORGE =
    ThemePack(
        id = LauncherPreferences.BUILTIN_SOLAR_FORGE_ID,
        name = "Solar Forge",
        isDark = true,
        accentHex = "#FF9F1C",
        secondaryAccentHex = "#FF4D6D",
        backgroundHex = "#140F0A",
        surfaceHex = "#241A11",
        surfaceVariantHex = "#342619",
        onSurfaceHex = "#FFF9F2",
        mutedTextHex = "#C9B09A",
        surfaceOpacity = 0.86f,
        heroScrimAlpha = 0.74f,
    )

private val BUILTIN_NORD_AURORA =
    ThemePack(
        id = LauncherPreferences.BUILTIN_NORD_AURORA_ID,
        name = "Nord Aurora",
        isDark = true,
        accentHex = "#88C0D0",
        secondaryAccentHex = "#B48EAD",
        backgroundHex = "#141923",
        surfaceHex = "#1C2433",
        surfaceVariantHex = "#263044",
        onSurfaceHex = "#ECEFF4",
        mutedTextHex = "#9AA7BD",
        surfaceOpacity = 0.86f,
        heroScrimAlpha = 0.72f,
    )

private val BUILTIN_FAMICOM_CLASSIC =
    ThemePack(
        id = LauncherPreferences.BUILTIN_FAMICOM_CLASSIC_ID,
        name = "Famicom Classic",
        isDark = true,
        accentHex = "#E63946",
        secondaryAccentHex = "#F4C430",
        backgroundHex = "#171110",
        surfaceHex = "#281B19",
        surfaceVariantHex = "#382623",
        onSurfaceHex = "#FFF8F0",
        mutedTextHex = "#CBB3AC",
        surfaceOpacity = 0.88f,
        heroScrimAlpha = 0.76f,
    )

private val BUILTIN_OBSIDIAN_STEALTH =
    ThemePack(
        id = LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID,
        name = "Obsidian Stealth",
        isDark = true,
        accentHex = "#E2E8F0",
        secondaryAccentHex = "#38BDF8",
        backgroundHex = "#000000",
        surfaceHex = "#080A0F",
        surfaceVariantHex = "#121620",
        onSurfaceHex = "#FFFFFF",
        mutedTextHex = "#8A96A8",
        surfaceOpacity = 0.94f,
        heroScrimAlpha = 0.88f,
    )

private val BUILTIN_THEME_PACKS: List<ThemePack> =
    listOf(
        BUILTIN_DARK,
        BUILTIN_OLED,
        BUILTIN_DYNAMIC_CONSOLE,
        BUILTIN_SYNTHWAVE_NEON,
        BUILTIN_CRIMSON_SAMURAI,
        BUILTIN_EMERALD_DECK,
        BUILTIN_SOLAR_FORGE,
        BUILTIN_NORD_AURORA,
        BUILTIN_FAMICOM_CLASSIC,
        BUILTIN_OBSIDIAN_STEALTH,
        BUILTIN_LIGHT,
    )

private val BUILTIN_THEME_MAP: Map<String, ThemePack> = BUILTIN_THEME_PACKS.associateBy { it.id }

@Singleton
class ThemePackRepository {
    private val context: Context
    private val json: Json
    private val safHelper: SafDirectoryHelper?

    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
        safHelper: SafDirectoryHelper,
    ) {
        this.context = context
        this.json = json
        this.safHelper = safHelper
    }

    constructor(
        context: Context,
        json: Json,
    ) {
        this.context = context
        this.json = json
        this.safHelper = null
    }

    private val keyThemeId = stringPreferencesKey("active_theme_id")
    private val keyCustomThemeJson = stringPreferencesKey("custom_theme_json")
    private val keyHeroBlur = floatPreferencesKey("hero_blur_dp")
    private val keyHeroDim = floatPreferencesKey("hero_dim_alpha")
    private val keySwapNintendo = booleanPreferencesKey("swap_nintendo_buttons")
    private val keyHideControlHintsWithGamepad = booleanPreferencesKey("hide_control_hints_with_gamepad")
    private val keyHaptics = booleanPreferencesKey("haptics_enabled")
    private val keySfx = booleanPreferencesKey("sfx_enabled")
    private val keyBgm = booleanPreferencesKey("bgm_enabled")
    private val keyAllowRoot = booleanPreferencesKey("allow_root_saves")
    private val keyAllowShizuku = booleanPreferencesKey("allow_shizuku_saves")
    private val keyRaHardcore = booleanPreferencesKey("ra_hardcore_guard")
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_completed")
    private val keyBaseRomTreeUri = stringPreferencesKey("base_rom_tree_uri")
    private val keyBaseRomDisplayName = stringPreferencesKey("base_rom_display_name")
    private val keyBaseBiosTreeUri = stringPreferencesKey("base_bios_tree_uri")
    private val keyBaseBiosDisplayName = stringPreferencesKey("base_bios_display_name")
    private val keyBiosFlatLayout = booleanPreferencesKey("bios_flat_layout")
    private val keyThemesTreeUri = stringPreferencesKey("themes_tree_uri")
    private val keyDefaultStartupTab = stringPreferencesKey("default_startup_tab")
    private val keyTailscaleRoutingMode = stringPreferencesKey("tailscale_routing_mode")
    private val keyShowSystemBadgeOnTiles = booleanPreferencesKey("show_system_badge_on_tiles")
    private val keyGridColumns = intPreferencesKey("grid_columns")
    private val keyLibraryLayoutMode = stringPreferencesKey("library_layout_mode")
    private val keySystemIconPack = stringPreferencesKey("system_icon_pack")
    private val keyUsbAnywhereEnabled = booleanPreferencesKey("usb_anywhere_enabled")
    private val keyUsbAnywhereAutoHandoff = booleanPreferencesKey("usb_anywhere_auto_handoff")
    private val keyUsbAnywherePort = intPreferencesKey("usb_anywhere_port")
    private val keyEnabledStreamingServices = stringSetPreferencesKey("enabled_streaming_services")
    private val keyArtemisDefaultMigrated = booleanPreferencesKey("artemis_default_migrated")
    private val keyEnabledScrapers = stringSetPreferencesKey("enabled_scraper_ids")
    private val keyFavoritePlatforms = stringSetPreferencesKey("favorite_platform_slugs")
    private val keyEnabledPlugins = stringSetPreferencesKey("enabled_plugin_ids")
    private val keyPluginsMigrated = booleanPreferencesKey("plugins_v1_migrated")
    private val keyDualScreenAutoLaunch = booleanPreferencesKey("dual_screen_auto_launch")
    private val keyDualScreenOledShift = booleanPreferencesKey("dual_screen_oled_shift")
    private val keyDualScreenBlackoutOnIdle = booleanPreferencesKey("dual_screen_blackout_on_idle")
    private val keyDualScreenDisplayOverrideId = intPreferencesKey("dual_screen_display_override_id")
    private val keyDualScreenRetroArchPort = intPreferencesKey("dual_screen_retroarch_port")
    private val keyDualScreenYieldExclusions = stringSetPreferencesKey("dual_screen_yield_exclusions")
    private val keyCompanionReturnPillEnabled = booleanPreferencesKey("companion_return_pill_enabled")
    private val keyCompanionAutoRefocusGame = booleanPreferencesKey("companion_auto_refocus_game")
    private val keyCompanionAutoRefocusDelayMs = intPreferencesKey("companion_auto_refocus_delay_ms")
    private val keyRecentCompanionAppPackages = stringPreferencesKey("recent_companion_app_packages")
    private val keyExternalDisplayAutoRoute = booleanPreferencesKey("external_display_auto_route")
    private val keyCouchModeTvScaling = booleanPreferencesKey("couch_mode_tv_scaling")
    private val keyHandheldExternalScreenMode = stringPreferencesKey("handheld_external_screen_mode")
    private val keyXrUltraWideModeEnabled = booleanPreferencesKey("xr_ultrawide_mode_enabled")
    private val keyApolloUltraWideAppUuid = stringPreferencesKey("apollo_ultrawide_app_uuid")
    private val keyXrGlanceDownEnabled = booleanPreferencesKey("xr_glance_down_enabled")
    private val keyXrGlanceDownTriggerPitchDeg = intPreferencesKey("xr_glance_down_trigger_pitch_deg")
    private val keyXrGlanceDownDebounceMs = intPreferencesKey("xr_glance_down_debounce_ms")
    private val keyXrWearAutoFlipEnabled = booleanPreferencesKey("xr_wear_auto_flip_enabled")
    private val keyXrSbsUiDepthStep = intPreferencesKey("xr_sbs_ui_depth_step")
    private val keyXrSpatial3dLayoutEnabled = booleanPreferencesKey("xr_spatial_3d_layout_enabled")
    private val keyXrDefault3dSbsOnConnect = booleanPreferencesKey("xr_default_3d_sbs_on_connect")
    private val keySbs3dGameIds = stringSetPreferencesKey("sbs3d_game_ids")
    private val keySbs3dAlwaysGameIds = stringSetPreferencesKey("sbs3d_always_game_ids")
    private val keySbs3dNeverPromptGameIds = stringSetPreferencesKey("sbs3d_never_prompt_game_ids")
    private val keyDisabledExternalPlugins = stringSetPreferencesKey("disabled_external_plugin_ids")
    private val keyDualScreenMigrated = booleanPreferencesKey("plugins_v2_dual_screen_migrated")
    private val keyPinnedCompanionMediaPackages = stringPreferencesKey("pinned_companion_media_packages")
    private val keyShowQuickConsoleMediaStrip = booleanPreferencesKey("show_quick_console_media_strip")
    private val keyGpuDriverFeedsJson = stringPreferencesKey("gpu_driver_feeds_json")
    private val keyGpuDriverManifestUrlOverride = stringPreferencesKey("gpu_driver_manifest_url_override")
    private val keyGpuDriverUpdateCadence = stringPreferencesKey("gpu_driver_update_cadence")
    private val keyGpuDriverSafTreeUri = stringPreferencesKey("gpu_driver_saf_tree_uri")
    private val keyGpuDriverEtagCacheJson = stringPreferencesKey("gpu_driver_etag_cache_json")
    private val keyGpuDriverHistoryJson = stringPreferencesKey("gpu_driver_history_json")
    private val keyGpuDriverNotifiedReleaseIdsJson = stringPreferencesKey("gpu_driver_notified_release_ids_json")
    private val keyJellyfinShowContinueWatchingOnHome = booleanPreferencesKey("jellyfin_show_continue_watching_home")
    private val keyJellyfinUseExternalPlayer = booleanPreferencesKey("jellyfin_use_external_player")
    private val keyJellyfinLocalFolderUri = stringPreferencesKey("jellyfin_local_folder_uri")
    private val keyJellyfinMoviesFolderUri = stringPreferencesKey("jellyfin_movies_folder_uri")
    private val keyJellyfinTvFolderUri = stringPreferencesKey("jellyfin_tv_folder_uri")
    private val keyJellyfinDownloadWifiOnly = booleanPreferencesKey("jellyfin_download_wifi_only")
    private val keyJellyfinOfflineStorageCapGb = intPreferencesKey("jellyfin_offline_storage_cap_gb")
    private val keyJellyfinAutoDeleteWatchedEpisodes = booleanPreferencesKey("jellyfin_auto_delete_watched_episodes")
    private val keyRomDownloadWifiOnly = booleanPreferencesKey("rom_download_wifi_only")
    private val keyRedumpPluginMigrated = booleanPreferencesKey("plugins_v3_redump_migrated")

    val builtinDark: ThemePack = BUILTIN_DARK
    val builtinOled: ThemePack = BUILTIN_OLED
    val builtinLight: ThemePack = BUILTIN_LIGHT
    val builtinDynamicConsole: ThemePack = BUILTIN_DYNAMIC_CONSOLE
    val builtinSynthwaveNeon: ThemePack = BUILTIN_SYNTHWAVE_NEON
    val builtinCrimsonSamurai: ThemePack = BUILTIN_CRIMSON_SAMURAI
    val builtinEmeraldDeck: ThemePack = BUILTIN_EMERALD_DECK
    val builtinSolarForge: ThemePack = BUILTIN_SOLAR_FORGE
    val builtinNordAurora: ThemePack = BUILTIN_NORD_AURORA
    val builtinFamicomClassic: ThemePack = BUILTIN_FAMICOM_CLASSIC
    val builtinObsidianStealth: ThemePack = BUILTIN_OBSIDIAN_STEALTH
    val builtinThemePacks: List<ThemePack> = BUILTIN_THEME_PACKS
    private val builtinThemeMap: Map<String, ThemePack> = BUILTIN_THEME_MAP

    fun observePreferences(): Flow<LauncherPreferences> =
        context.themeDataStore.data.map { p ->
            readFromPreferences(p)
        }

    fun resolveThemePack(prefs: LauncherPreferences): ThemePack {
        val base =
            builtinThemeMap[prefs.activeThemeId]
                ?: prefs.customThemeJson?.let { parseThemePackJson(it).getOrNull() }
                ?: builtinDark
        return base.copy(
            heroBlurRadiusDp = prefs.heroBlurDp.toInt().coerceIn(0, 32),
            heroScrimAlpha = prefs.heroDimAlpha.coerceIn(0.2f, 0.95f),
        )
    }

    fun parseThemePackJson(
        rawJson: String,
        packDirPath: String? = null,
    ): Result<ThemePack> =
        runCatching {
            val parsed = json.decodeFromString(ThemePack.serializer(), rawJson)
            require(parsed.id.isNotBlank() && parsed.name.isNotBlank()) { "Theme pack must specify id and name." }
            parsed.copy(
                gridColumns = parsed.gridColumns.coerceIn(3, 8),
                cardCornerRadiusDp = parsed.cardCornerRadiusDp.coerceIn(0, 28),
                packDirPath = packDirPath,
            )
        }

    fun scanExternalThemePacks(themesTreeUri: String? = null): List<ThemePack> {
        val builtins = builtinThemePacks
        val helper = safHelper ?: return builtins
        if (themesTreeUri.isNullOrBlank()) return builtins

        val treeUri = runCatching { Uri.parse(themesTreeUri) }.getOrNull() ?: return builtins
        val children = helper.listChildren(treeUri)
        val external = mutableListOf<ThemePack>()

        children
            .firstOrNull { !it.isDirectory && it.name.equals("theme.json", ignoreCase = true) }
            ?.let { rootFile ->
                readSafThemePack(helper, rootFile.uri, themesTreeUri)?.let { external.add(it) }
            }

        for (packDir in children.filter { it.isDirectory }) {
            val themeFile =
                helper
                    .listChildren(treeUri, packDir.documentId)
                    .firstOrNull { !it.isDirectory && it.name.equals("theme.json", ignoreCase = true) }
                    ?: continue
            readSafThemePack(helper, themeFile.uri, packDir.uri)?.let { external.add(it) }
        }
        return (builtins + external).distinctBy { it.id }
    }

    private fun readSafThemePack(
        helper: SafDirectoryHelper,
        themeFileUri: String,
        packDirUri: String,
    ): ThemePack? =
        runCatching {
            helper.openInputStream(Uri.parse(themeFileUri))?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                parseThemePackJson(reader.readText(), packDirUri).getOrNull()
            }
        }.getOrNull()

    suspend fun selectTheme(pack: ThemePack) {
        context.themeDataStore.edit { p ->
            p[keyThemeId] = pack.id
            if (pack.id !in builtinThemeMap) {
                p[keyCustomThemeJson] = json.encodeToString(ThemePack.serializer(), pack)
            }
        }
    }

    suspend fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
        context.themeDataStore.edit { p ->
            val previous = readFromPreferences(p)
            val updated = transform(previous)
            p[keyThemeId] = updated.activeThemeId
            p[keyHeroBlur] = updated.heroBlurDp
            p[keyHeroDim] = updated.heroDimAlpha
            p[keySwapNintendo] = updated.swapNintendoButtons
            p[keyHideControlHintsWithGamepad] = updated.hideControlHintsWithGamepad
            p[keyHaptics] = updated.hapticsEnabled
            p[keySfx] = updated.sfxEnabled
            p[keyBgm] = updated.bgmEnabled
            p[keyAllowRoot] = updated.allowRootSaves
            p[keyAllowShizuku] = updated.allowShizukuSaves
            p[keyRaHardcore] = updated.raHardcoreGuard
            p[keyOnboardingDone] = updated.onboardingCompleted
            if (updated.baseRomTreeUri != null) p[keyBaseRomTreeUri] = updated.baseRomTreeUri else p.remove(keyBaseRomTreeUri)
            p[keyBaseRomDisplayName] = updated.baseRomDisplayName
            if (updated.baseBiosTreeUri != null) p[keyBaseBiosTreeUri] = updated.baseBiosTreeUri else p.remove(keyBaseBiosTreeUri)
            p[keyBaseBiosDisplayName] = updated.baseBiosDisplayName
            p[keyBiosFlatLayout] = updated.biosFlatLayout
            if (updated.themesTreeUri != null) p[keyThemesTreeUri] = updated.themesTreeUri else p.remove(keyThemesTreeUri)
            p[keyDefaultStartupTab] = updated.defaultStartupTab
            p[keyTailscaleRoutingMode] = updated.tailscaleRoutingMode
            p[keyShowSystemBadgeOnTiles] = updated.showSystemBadgeOnTiles
            p[keyGridColumns] =
                updated.gridColumns.coerceIn(
                    LauncherPreferences.MIN_GRID_COLUMNS,
                    LauncherPreferences.MAX_GRID_COLUMNS,
                )
            p[keyLibraryLayoutMode] =
                updated.libraryLayoutMode
                    .takeIf { it in LauncherPreferences.ALLOWED_LIBRARY_LAYOUTS }
                    ?: LauncherPreferences.LIBRARY_LAYOUT_GRID
            p[keySystemIconPack] =
                updated.systemIconPack
                    .takeIf { it in LauncherPreferences.ALLOWED_SYSTEM_ICON_PACKS }
                    ?: LauncherPreferences.DEFAULT_SYSTEM_ICON_PACK
            val pluginsChanged = updated.enabledPluginIds != previous.enabledPluginIds
            val usbFlagChanged = updated.usbAnywhereEnabled != previous.usbAnywhereEnabled
            val finalPlugins =
                when {
                    pluginsChanged -> updated.enabledPluginIds
                    usbFlagChanged && updated.usbAnywhereEnabled ->
                        updated.enabledPluginIds + PluginId.USB_ANYWHERE
                    usbFlagChanged && !updated.usbAnywhereEnabled ->
                        updated.enabledPluginIds - PluginId.USB_ANYWHERE
                    else -> updated.enabledPluginIds
                }.filterTo(linkedSetOf()) { it in PluginId.ALL_BUILTIN }
            val finalUsbAnywhereEnabled = PluginId.USB_ANYWHERE in finalPlugins

            p[keyUsbAnywhereEnabled] = finalUsbAnywhereEnabled
            p[keyUsbAnywhereAutoHandoff] = updated.usbAnywhereAutoHandoff
            p[keyUsbAnywherePort] =
                dev.odindeck.launcher.data.pc.UsbAnywhereClient
                    .sanitizePort(updated.usbAnywherePort)
            p[keyEnabledStreamingServices] = updated.enabledStreamingServiceIds
            if (updated.enabledStreamingServiceIds != previous.enabledStreamingServiceIds ||
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_ARTEMIS !in updated.enabledStreamingServiceIds
            ) {
                p[keyArtemisDefaultMigrated] = true
            }
            p[keyEnabledScrapers] = updated.enabledScraperIds
            p[keyFavoritePlatforms] = updated.favoritePlatformSlugs
            p[keyEnabledPlugins] = finalPlugins
            p[keyPluginsMigrated] = true
            writeDualScreenPreferences(p, updated)
            writeXrPreferences(p, updated)
        }
    }

    private fun writeXrPreferences(
        p: androidx.datastore.preferences.core.MutablePreferences,
        updated: LauncherPreferences,
    ) {
        p[keyExternalDisplayAutoRoute] = updated.externalDisplayAutoRoute
        p[keyCouchModeTvScaling] = updated.couchModeTvScaling
        p[keyHandheldExternalScreenMode] = sanitizeHandheldMode(updated.handheldExternalScreenMode)
        p[keyXrUltraWideModeEnabled] = updated.xrUltraWideModeEnabled
        p[keyApolloUltraWideAppUuid] = updated.apolloUltraWideAppUuid
        p[keyXrGlanceDownEnabled] = updated.xrGlanceDownEnabled
        p[keyXrGlanceDownTriggerPitchDeg] = updated.xrGlanceDownTriggerPitchDeg.coerceIn(-60, -5)
        p[keyXrGlanceDownDebounceMs] = updated.xrGlanceDownDebounceMs.coerceIn(50, 2000)
        p[keyXrWearAutoFlipEnabled] = updated.xrWearAutoFlipEnabled
        p[keyXrSbsUiDepthStep] =
            updated.xrSbsUiDepthStep.coerceIn(
                LauncherPreferences.MIN_SBS_UI_DEPTH_STEP,
                LauncherPreferences.MAX_SBS_UI_DEPTH_STEP,
            )
        p[keyXrSpatial3dLayoutEnabled] = updated.xrSpatial3dLayoutEnabled
        p[keyXrDefault3dSbsOnConnect] = updated.xrDefault3dSbsOnConnect
        p[keySbs3dGameIds] = updated.sbs3dGameIds
        p[keySbs3dAlwaysGameIds] = updated.sbs3dAlwaysGameIds
        p[keySbs3dNeverPromptGameIds] = updated.sbs3dNeverPromptGameIds
        p[keyDisabledExternalPlugins] = updated.disabledExternalPluginIds
        if (updated.gpuDriverFeedsJson != null) {
            p[keyGpuDriverFeedsJson] = updated.gpuDriverFeedsJson
        } else {
            p.remove(keyGpuDriverFeedsJson)
        }
        if (updated.gpuDriverManifestUrlOverride != null) {
            p[keyGpuDriverManifestUrlOverride] = updated.gpuDriverManifestUrlOverride
        } else {
            p.remove(keyGpuDriverManifestUrlOverride)
        }
        p[keyGpuDriverUpdateCadence] = updated.gpuDriverUpdateCadence
        if (updated.gpuDriverSafTreeUri != null) {
            p[keyGpuDriverSafTreeUri] = updated.gpuDriverSafTreeUri
        } else {
            p.remove(keyGpuDriverSafTreeUri)
        }
        if (updated.gpuDriverEtagCacheJson != null) {
            p[keyGpuDriverEtagCacheJson] = updated.gpuDriverEtagCacheJson
        } else {
            p.remove(keyGpuDriverEtagCacheJson)
        }
        p[keyShowQuickConsoleMediaStrip] = updated.showQuickConsoleMediaStrip
        if (updated.gpuDriverHistoryJson != null) {
            p[keyGpuDriverHistoryJson] = updated.gpuDriverHistoryJson
        } else {
            p.remove(keyGpuDriverHistoryJson)
        }
        if (updated.gpuDriverNotifiedReleaseIdsJson != null) {
            p[keyGpuDriverNotifiedReleaseIdsJson] = updated.gpuDriverNotifiedReleaseIdsJson
        } else {
            p.remove(keyGpuDriverNotifiedReleaseIdsJson)
        }
        p[keyJellyfinShowContinueWatchingOnHome] = updated.jellyfinShowContinueWatchingOnHome
        p[keyJellyfinUseExternalPlayer] = updated.jellyfinUseExternalPlayer
        if (updated.jellyfinLocalFolderUri != null) {
            p[keyJellyfinLocalFolderUri] = updated.jellyfinLocalFolderUri
        } else {
            p.remove(keyJellyfinLocalFolderUri)
        }
        if (updated.jellyfinMoviesFolderUri != null) {
            p[keyJellyfinMoviesFolderUri] = updated.jellyfinMoviesFolderUri
        } else {
            p.remove(keyJellyfinMoviesFolderUri)
        }
        if (updated.jellyfinTvFolderUri != null) {
            p[keyJellyfinTvFolderUri] = updated.jellyfinTvFolderUri
        } else {
            p.remove(keyJellyfinTvFolderUri)
        }
        p[keyJellyfinDownloadWifiOnly] = updated.jellyfinDownloadWifiOnly
        p[keyJellyfinOfflineStorageCapGb] = updated.jellyfinOfflineStorageCapGb.coerceAtLeast(0)
        p[keyJellyfinAutoDeleteWatchedEpisodes] = updated.jellyfinAutoDeleteWatchedEpisodes
        p[keyRomDownloadWifiOnly] = updated.romDownloadWifiOnly
        val encodedSkipIntervals = encodeSkipIntervals(updated.mediaSkipIntervalsByPackage)
        if (encodedSkipIntervals.isNotEmpty()) {
            p[KEY_MEDIA_SKIP_INTERVALS] = encodedSkipIntervals
        } else {
            p.remove(KEY_MEDIA_SKIP_INTERVALS)
        }
        p[KEY_EDGE_SWIPE_GESTURES] = updated.edgeSwipeGesturesEnabled
        writeOemPhase2Preferences(p, updated)
    }

    private fun sanitizeHandheldMode(mode: String): String =
        if (mode == LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT) {
            LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT
        } else {
            LauncherPreferences.HANDHELD_MODE_COMPANION_DECK
        }

    private fun writeDualScreenPreferences(
        p: androidx.datastore.preferences.core.MutablePreferences,
        updated: LauncherPreferences,
    ) {
        p[keyDualScreenAutoLaunch] = updated.dualScreenAutoLaunch
        p[keyDualScreenOledShift] = updated.dualScreenOledShift
        p[keyDualScreenBlackoutOnIdle] = updated.dualScreenBlackoutOnIdle
        p[keyDualScreenDisplayOverrideId] = updated.dualScreenDisplayOverrideId
        p[keyDualScreenRetroArchPort] = sanitizeRetroArchPort(updated.dualScreenRetroArchPort)
        p[keyDualScreenYieldExclusions] = updated.dualScreenYieldExclusions
        p[keyCompanionReturnPillEnabled] = updated.companionReturnPillEnabled
        p[keyCompanionAutoRefocusGame] = updated.companionAutoRefocusGame
        p[keyCompanionAutoRefocusDelayMs] =
            updated.companionAutoRefocusDelayMs.takeIf { it in LauncherPreferences.ALLOWED_COMPANION_REFOCUS_DELAYS_MS }
                ?: LauncherPreferences.DEFAULT_COMPANION_AUTO_REFOCUS_DELAY_MS
        p[keyRecentCompanionAppPackages] =
            updated.recentCompanionAppPackages
                .filter { it.isNotBlank() }
                .distinct()
                .take(4)
                .joinToString("|")
        val pinnedMedia = updated.pinnedCompanionMediaPackages
        if (pinnedMedia == null) {
            p.remove(keyPinnedCompanionMediaPackages)
        } else {
            p[keyPinnedCompanionMediaPackages] =
                pinnedMedia
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("|")
        }
        p[keyDualScreenMigrated] = true
    }

    private fun sanitizeRetroArchPort(port: Int): Int = port.takeIf { it in 1024..65535 } ?: LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT

    private fun readEnabledPluginIds(p: androidx.datastore.preferences.core.Preferences): Set<String> {
        val legacyUsbAnywhere = p.orDefault(keyUsbAnywhereEnabled, false)
        val rawPlugins = p[keyEnabledPlugins]
        val pluginsMigrated = p.orDefault(keyPluginsMigrated, false)
        val dualScreenMigrated = p.orDefault(keyDualScreenMigrated, false)
        return if (rawPlugins == null && !pluginsMigrated) {
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = null,
                legacyUsbAnywhereEnabled = legacyUsbAnywhere,
                dualScreenPluginMigrated = true,
            )
        } else {
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = rawPlugins,
                legacyUsbAnywhereEnabled = legacyUsbAnywhere,
                dualScreenPluginMigrated = dualScreenMigrated,
            )
        }
    }

    suspend fun currentTailscaleRoutingMode(): TailscaleRoutingMode =
        runCatching {
            TailscaleRoutingMode.fromName(observePreferences().first().tailscaleRoutingMode)
        }.getOrDefault(TailscaleRoutingMode.AUTO)

    private fun <T> androidx.datastore.preferences.core.Preferences.orDefault(
        key: androidx.datastore.preferences.core.Preferences.Key<T>,
        default: T,
    ): T = this[key] ?: default

    private fun LauncherPreferences.withXrPreferences(p: androidx.datastore.preferences.core.Preferences): LauncherPreferences =
        copy(
            externalDisplayAutoRoute = p.orDefault(keyExternalDisplayAutoRoute, true),
            couchModeTvScaling = p.orDefault(keyCouchModeTvScaling, true),
            handheldExternalScreenMode =
                sanitizeHandheldMode(
                    p.orDefault(keyHandheldExternalScreenMode, LauncherPreferences.HANDHELD_MODE_COMPANION_DECK),
                ),
            xrUltraWideModeEnabled = p.orDefault(keyXrUltraWideModeEnabled, false),
            apolloUltraWideAppUuid = p.orDefault(keyApolloUltraWideAppUuid, ""),
            xrGlanceDownEnabled = p.orDefault(keyXrGlanceDownEnabled, true),
            xrGlanceDownTriggerPitchDeg =
                p.orDefault(keyXrGlanceDownTriggerPitchDeg, LauncherPreferences.DEFAULT_GLANCE_DOWN_PITCH_DEG),
            xrGlanceDownDebounceMs =
                p.orDefault(keyXrGlanceDownDebounceMs, LauncherPreferences.DEFAULT_GLANCE_DOWN_DEBOUNCE_MS),
            xrWearAutoFlipEnabled = p.orDefault(keyXrWearAutoFlipEnabled, false),
            xrSbsUiDepthStep =
                p
                    .orDefault(keyXrSbsUiDepthStep, LauncherPreferences.DEFAULT_SBS_UI_DEPTH_STEP)
                    .coerceIn(LauncherPreferences.MIN_SBS_UI_DEPTH_STEP, LauncherPreferences.MAX_SBS_UI_DEPTH_STEP),
            xrSpatial3dLayoutEnabled = p.orDefault(keyXrSpatial3dLayoutEnabled, true),
            xrDefault3dSbsOnConnect = p.orDefault(keyXrDefault3dSbsOnConnect, true),
            sbs3dGameIds = p.orDefault(keySbs3dGameIds, emptySet()),
            sbs3dAlwaysGameIds = p.orDefault(keySbs3dAlwaysGameIds, emptySet()),
            sbs3dNeverPromptGameIds = p.orDefault(keySbs3dNeverPromptGameIds, emptySet()),
            disabledExternalPluginIds = p.orDefault(keyDisabledExternalPlugins, emptySet()),
            showQuickConsoleMediaStrip = p.orDefault(keyShowQuickConsoleMediaStrip, true),
            gpuDriverFeedsJson = p[keyGpuDriverFeedsJson],
            gpuDriverManifestUrlOverride = p[keyGpuDriverManifestUrlOverride],
            gpuDriverUpdateCadence = p.orDefault(keyGpuDriverUpdateCadence, LauncherPreferences.DEFAULT_GPU_DRIVER_UPDATE_CADENCE),
            gpuDriverSafTreeUri = p[keyGpuDriverSafTreeUri],
            gpuDriverEtagCacheJson = p[keyGpuDriverEtagCacheJson],
            gpuDriverHistoryJson = p[keyGpuDriverHistoryJson],
            gpuDriverNotifiedReleaseIdsJson = p[keyGpuDriverNotifiedReleaseIdsJson],
            jellyfinShowContinueWatchingOnHome = p.orDefault(keyJellyfinShowContinueWatchingOnHome, true),
            jellyfinUseExternalPlayer = p.orDefault(keyJellyfinUseExternalPlayer, false),
            jellyfinLocalFolderUri = p[keyJellyfinLocalFolderUri],
            jellyfinMoviesFolderUri = p[keyJellyfinMoviesFolderUri],
            jellyfinTvFolderUri = p[keyJellyfinTvFolderUri],
            jellyfinDownloadWifiOnly = p.orDefault(keyJellyfinDownloadWifiOnly, true),
            jellyfinOfflineStorageCapGb = (p[keyJellyfinOfflineStorageCapGb] ?: 0).coerceAtLeast(0),
            jellyfinAutoDeleteWatchedEpisodes = p.orDefault(keyJellyfinAutoDeleteWatchedEpisodes, false),
            romDownloadWifiOnly = p.orDefault(keyRomDownloadWifiOnly, false),
            mediaSkipIntervalsByPackage = decodeSkipIntervals(p[KEY_MEDIA_SKIP_INTERVALS]),
            edgeSwipeGesturesEnabled = p.orDefault(KEY_EDGE_SWIPE_GESTURES, true),
        ).withOemPhase2Preferences(p)

    private fun LauncherPreferences.withDualScreenPreferences(p: androidx.datastore.preferences.core.Preferences): LauncherPreferences =
        copy(
            dualScreenAutoLaunch = p.orDefault(keyDualScreenAutoLaunch, true),
            dualScreenOledShift = p.orDefault(keyDualScreenOledShift, true),
            dualScreenBlackoutOnIdle = p.orDefault(keyDualScreenBlackoutOnIdle, false),
            dualScreenDisplayOverrideId = p.orDefault(keyDualScreenDisplayOverrideId, -1),
            dualScreenRetroArchPort =
                sanitizeRetroArchPort(
                    p.orDefault(keyDualScreenRetroArchPort, LauncherPreferences.DEFAULT_RETROARCH_UDP_PORT),
                ),
            dualScreenYieldExclusions = p.orDefault(keyDualScreenYieldExclusions, emptySet()),
            companionReturnPillEnabled = p.orDefault(keyCompanionReturnPillEnabled, true),
            companionAutoRefocusGame = p.orDefault(keyCompanionAutoRefocusGame, false),
            companionAutoRefocusDelayMs =
                p
                    .orDefault(keyCompanionAutoRefocusDelayMs, LauncherPreferences.DEFAULT_COMPANION_AUTO_REFOCUS_DELAY_MS)
                    .takeIf { it in LauncherPreferences.ALLOWED_COMPANION_REFOCUS_DELAYS_MS }
                    ?: LauncherPreferences.DEFAULT_COMPANION_AUTO_REFOCUS_DELAY_MS,
            recentCompanionAppPackages =
                p[keyRecentCompanionAppPackages]
                    ?.split("|")
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    ?.take(4)
                    ?: emptyList(),
            pinnedCompanionMediaPackages =
                p[keyPinnedCompanionMediaPackages]?.let { raw ->
                    if (raw.isEmpty()) {
                        emptyList()
                    } else {
                        raw.split("|").filter { it.isNotBlank() }.distinct()
                    }
                },
        )

    private fun readFromPreferences(p: androidx.datastore.preferences.core.Preferences): LauncherPreferences {
        val rawStreaming = p[keyEnabledStreamingServices]
        val artemisMigrated = p.orDefault(keyArtemisDefaultMigrated, false)
        val resolvedStreaming =
            when {
                rawStreaming == null -> LauncherPreferences.DEFAULT_ENABLED_STREAMING_SERVICES
                !artemisMigrated ->
                    rawStreaming + dev.odindeck.launcher.data.pc.StreamingServicesRegistry.SERVICE_ARTEMIS
                else -> rawStreaming
            }
        val resolvedPlugins = readEnabledPluginIds(p)
        val resolvedUsbAnywhere = PluginId.USB_ANYWHERE in resolvedPlugins
        val visibleTabs = PluginRegistry.visibleTabs(resolvedPlugins)
        val gridColumns =
            p
                .orDefault(keyGridColumns, LauncherPreferences.DEFAULT_GRID_COLUMNS)
                .coerceIn(LauncherPreferences.MIN_GRID_COLUMNS, LauncherPreferences.MAX_GRID_COLUMNS)
        val layoutMode =
            p[keyLibraryLayoutMode]
                ?.takeIf { it in LauncherPreferences.ALLOWED_LIBRARY_LAYOUTS }
                ?: LauncherPreferences.LIBRARY_LAYOUT_GRID
        val iconPack =
            p[keySystemIconPack]
                ?.takeIf { it in LauncherPreferences.ALLOWED_SYSTEM_ICON_PACKS }
                ?: LauncherPreferences.DEFAULT_SYSTEM_ICON_PACK
        val rawStartupTab = p.orDefault(keyDefaultStartupTab, LauncherPreferences.DEFAULT_STARTUP_TAB)
        val sanitizedStartupTab =
            if (rawStartupTab.equals("APPS", ignoreCase = true) || rawStartupTab.equals("BIOS", ignoreCase = true)) {
                LauncherPreferences.DEFAULT_STARTUP_TAB
            } else {
                ConsoleNavReducer.resolveTab(rawStartupTab, visibleTabs).name
            }
        val usbAnywherePort =
            dev.odindeck.launcher.data.pc.UsbAnywhereClient.sanitizePort(
                p.orDefault(keyUsbAnywherePort, LauncherPreferences.DEFAULT_USB_ANYWHERE_PORT),
            )
        return LauncherPreferences(
            activeThemeId = p.orDefault(keyThemeId, LauncherPreferences.BUILTIN_DARK_ID),
            customThemeJson = p[keyCustomThemeJson],
            heroBlurDp = p.orDefault(keyHeroBlur, 18f),
            heroDimAlpha = p.orDefault(keyHeroDim, 0.72f),
            swapNintendoButtons = p.orDefault(keySwapNintendo, false),
            hideControlHintsWithGamepad = p.orDefault(keyHideControlHintsWithGamepad, false),
            hapticsEnabled = p.orDefault(keyHaptics, true),
            sfxEnabled = p.orDefault(keySfx, true),
            bgmEnabled = p.orDefault(keyBgm, false),
            allowRootSaves = p.orDefault(keyAllowRoot, false),
            allowShizukuSaves = p.orDefault(keyAllowShizuku, false),
            raHardcoreGuard = p.orDefault(keyRaHardcore, false),
            onboardingCompleted = p.orDefault(keyOnboardingDone, false),
            baseRomTreeUri = p[keyBaseRomTreeUri],
            baseRomDisplayName = p.orDefault(keyBaseRomDisplayName, ""),
            baseBiosTreeUri = p[keyBaseBiosTreeUri],
            baseBiosDisplayName = p.orDefault(keyBaseBiosDisplayName, ""),
            biosFlatLayout = p.orDefault(keyBiosFlatLayout, false),
            themesTreeUri = p[keyThemesTreeUri],
            defaultStartupTab = sanitizedStartupTab,
            tailscaleRoutingMode = p.orDefault(keyTailscaleRoutingMode, LauncherPreferences.DEFAULT_TAILSCALE_ROUTING_MODE),
            showSystemBadgeOnTiles = p.orDefault(keyShowSystemBadgeOnTiles, true),
            gridColumns = gridColumns,
            libraryLayoutMode = layoutMode,
            systemIconPack = iconPack,
            usbAnywhereEnabled = resolvedUsbAnywhere,
            usbAnywhereAutoHandoff = p.orDefault(keyUsbAnywhereAutoHandoff, false),
            usbAnywherePort = usbAnywherePort,
            enabledStreamingServiceIds = resolvedStreaming,
            enabledScraperIds = p.orDefault(keyEnabledScrapers, LauncherPreferences.DEFAULT_ENABLED_SCRAPERS),
            favoritePlatformSlugs = p.orDefault(keyFavoritePlatforms, emptySet()),
            enabledPluginIds = resolvedPlugins,
        ).withDualScreenPreferences(p).withXrPreferences(p)
    }

    suspend fun updateMediaSkipInterval(
        packageName: String,
        seconds: Int,
    ) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        val sanitized = sanitizeSkipSeconds(seconds)
        updatePreferences { prefs ->
            prefs.copy(mediaSkipIntervalsByPackage = prefs.mediaSkipIntervalsByPackage + (cleanPkg to sanitized))
        }
    }

    suspend fun setEdgeSwipeGesturesEnabled(enabled: Boolean) {
        updatePreferences { prefs ->
            prefs.copy(edgeSwipeGesturesEnabled = enabled)
        }
    }

    suspend fun ensureRedumpPluginMigrated(hasExistingRedumpConfig: Boolean) {
        context.themeDataStore.edit { p ->
            if (p[keyRedumpPluginMigrated] == true) return@edit
            p[keyRedumpPluginMigrated] = true
            if (hasExistingRedumpConfig) {
                val currentPlugins = readEnabledPluginIds(p)
                p[keyEnabledPlugins] = currentPlugins + PluginId.REDUMP_IMPORTER
                p[keyPluginsMigrated] = true
            }
        }
    }

    companion object {
        val KEY_MEDIA_SKIP_INTERVALS = stringPreferencesKey("media_skip_intervals_by_package")
        val KEY_EDGE_SWIPE_GESTURES = booleanPreferencesKey("edge_swipe_gestures_enabled")
        val KEY_SHOW_PERFORMANCE_HUD = booleanPreferencesKey("show_performance_hud")
        val KEY_TILE_ASPECT_RATIO = stringPreferencesKey("tile_aspect_ratio")
        val KEY_CUSTOM_WALLPAPER_URI = stringPreferencesKey("custom_wallpaper_uri")
        val KEY_KIOSK_PIN_HASH = stringPreferencesKey("kiosk_pin_hash")
        val KEY_BUTTON_REMAP_JSON = stringPreferencesKey("button_remap_json")

        /**
         * Resolves an OLED-safe dark [ThemePack] whenever the active user theme is light,
         * preserving user accent and typography settings so pure-black Companion controls stay
         * high-contrast across Display 0 and external companion hosts.
         */
        fun resolveOledCompanionFallback(themePack: ThemePack): ThemePack =
            if (themePack.isDark) {
                themePack
            } else {
                BUILTIN_OLED.copy(
                    accentHex = themePack.accentHex,
                    secondaryAccentHex = themePack.secondaryAccentHex,
                    cardCornerRadiusDp = themePack.cardCornerRadiusDp,
                    platformCardRadiusDp = themePack.platformCardRadiusDp,
                    gridColumns = themePack.gridColumns,
                    fontScale = themePack.fontScale,
                )
            }
    }
}

/** Couch Mode (10-foot TV) scaling: larger text and one fewer grid column (never below 4). */
fun resolveCouchModeScale(
    isCouchMode: Boolean,
    baseFontScale: Float,
    baseGridColumns: Int,
): Pair<Float, Int> =
    if (isCouchMode) {
        (baseFontScale * COUCH_MODE_FONT_FACTOR) to (baseGridColumns - 1).coerceAtLeast(LauncherPreferences.MIN_GRID_COLUMNS)
    } else {
        baseFontScale to baseGridColumns
    }

private const val COUCH_MODE_FONT_FACTOR = 1.18f

private fun writeOemPhase2Preferences(
    p: androidx.datastore.preferences.core.MutablePreferences,
    updated: LauncherPreferences,
) {
    p[ThemePackRepository.KEY_SHOW_PERFORMANCE_HUD] = updated.showPerformanceHud
    p[ThemePackRepository.KEY_TILE_ASPECT_RATIO] =
        updated.tileAspectRatio
            .takeIf { it in LauncherPreferences.ALLOWED_TILE_ASPECT_RATIOS }
            ?: LauncherPreferences.TILE_ASPECT_SQUARE
    if (updated.customWallpaperUri != null) {
        p[ThemePackRepository.KEY_CUSTOM_WALLPAPER_URI] = updated.customWallpaperUri
    } else {
        p.remove(ThemePackRepository.KEY_CUSTOM_WALLPAPER_URI)
    }
    if (updated.kioskPinHash != null) {
        p[ThemePackRepository.KEY_KIOSK_PIN_HASH] = updated.kioskPinHash
    } else {
        p.remove(ThemePackRepository.KEY_KIOSK_PIN_HASH)
    }
    if (updated.buttonRemapJson != null) {
        p[ThemePackRepository.KEY_BUTTON_REMAP_JSON] = updated.buttonRemapJson
    } else {
        p.remove(ThemePackRepository.KEY_BUTTON_REMAP_JSON)
    }
}

private fun LauncherPreferences.withOemPhase2Preferences(p: androidx.datastore.preferences.core.Preferences): LauncherPreferences =
    copy(
        showPerformanceHud = p[ThemePackRepository.KEY_SHOW_PERFORMANCE_HUD] ?: false,
        tileAspectRatio =
            p[ThemePackRepository.KEY_TILE_ASPECT_RATIO]
                ?.takeIf { it in LauncherPreferences.ALLOWED_TILE_ASPECT_RATIOS }
                ?: LauncherPreferences.TILE_ASPECT_SQUARE,
        customWallpaperUri = p[ThemePackRepository.KEY_CUSTOM_WALLPAPER_URI],
        kioskPinHash = p[ThemePackRepository.KEY_KIOSK_PIN_HASH],
        buttonRemapJson = p[ThemePackRepository.KEY_BUTTON_REMAP_JSON],
    )
