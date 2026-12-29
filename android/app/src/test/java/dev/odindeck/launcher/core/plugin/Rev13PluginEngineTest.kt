package dev.odindeck.launcher.core.plugin

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev13PluginEngineTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `upgrade migration preserves v1_0_0 defaults and legacy usbAnywhereEnabled flag`() {
        val freshOrLegacyOff =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = null,
                legacyUsbAnywhereEnabled = false,
            )
        assertEquals(PluginId.DEFAULT_UPGRADE_ENABLED, freshOrLegacyOff)
        assertFalse(PluginId.USB_ANYWHERE in freshOrLegacyOff)

        val legacyUsbOn =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = null,
                legacyUsbAnywhereEnabled = true,
            )
        assertEquals(PluginId.ALL_BUILTIN - setOf(PluginId.JELLYFIN, PluginId.SEERR, PluginId.REDUMP_IMPORTER), legacyUsbOn)
        assertTrue(PluginId.USB_ANYWHERE in legacyUsbOn)

        val alreadyMigrated =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = setOf(PluginId.ROMM, PluginId.TAILSCALE, "unknown_future_id"),
                legacyUsbAnywhereEnabled = true,
            )
        assertEquals(setOf(PluginId.ROMM, PluginId.TAILSCALE), alreadyMigrated)

        val userDisabledAll =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = emptySet(),
                legacyUsbAnywhereEnabled = true,
            )
        assertTrue(userDisabledAll.isEmpty())
    }

    @Test
    fun `visibleTabs gates STREAMING and BIOS dynamically and ConsoleNavReducer cycles only visible tabs`() {
        val allEnabledTabs = PluginRegistry.visibleTabs(PluginId.DEFAULT_UPGRADE_ENABLED)
        assertEquals(
            listOf(
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                ConsoleTab.STREAMING,
                ConsoleTab.DOWNLOADS,
            ),
            allEnabledTabs,
        )

        val noStreamingOrRomm = setOf(PluginId.PC_STREAMING, PluginId.TAILSCALE, PluginId.RETROACHIEVEMENTS)
        val reducedTabs = PluginRegistry.visibleTabs(noStreamingOrRomm)
        assertEquals(
            listOf(ConsoleTab.HOME, ConsoleTab.ALL_GAMES, ConsoleTab.SYSTEMS),
            reducedTabs,
        )

        var state =
            ConsoleNavReducer.initial(
                onboardingCompleted = true,
                defaultStartupTab = "BIOS",
                visibleTabs = reducedTabs,
            )
        assertEquals(ConsoleTab.HOME, state.activeTab)

        val visited = mutableListOf(state.activeTab)
        repeat(reducedTabs.size) {
            state = ConsoleNavReducer.cycleTab(state, forward = true, visibleTabs = reducedTabs)
            visited.add(state.activeTab)
        }
        assertEquals(
            listOf(
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                ConsoleTab.HOME,
            ),
            visited,
        )

        // Turning off ROMM while on BIOS sanitizes activeTab cleanly to HOME
        val onBios = ConsoleNavReducer.selectTab(state, ConsoleTab.BIOS)
        val sanitized = ConsoleNavReducer.sanitizeActiveTab(onBios, reducedTabs)
        assertEquals(ConsoleTab.HOME, sanitized.activeTab)
    }

    @Test
    fun `visibleSettingsSections keeps all 14 sections permanent and cycles cleanly`() {
        val allDisabled = emptySet<String>()
        val visible = PluginRegistry.visibleSettingsSections(allDisabled)
        assertEquals(ConsoleNavState.SETTINGS_SECTIONS, visible)
        assertEquals(14, visible.size)

        assertEquals(
            ConsoleNavState.SECTION_ROMM,
            PluginRegistry.sanitizeSettingsSection("ROMM", allDisabled),
        )
        assertEquals(
            ConsoleNavState.SECTION_STORAGE,
            PluginRegistry.sanitizeSettingsSection("UNKNOWN", allDisabled),
        )
        assertEquals(
            ConsoleNavState.SECTION_ROMM,
            SettingsFocusReducer.sanitizeCategory("ROMM_BIOS", visible),
        )
        assertEquals(
            ConsoleNavState.SECTION_SCRAPERS,
            SettingsFocusReducer.sanitizeCategory("SCRAPERS_RA", visible),
        )
        assertEquals(
            ConsoleNavState.SECTION_EXTERNAL_PLUGINS,
            SettingsFocusReducer.sanitizeCategory("PLUGINS", visible),
        )

        var navState = ConsoleNavReducer.openSettings(ConsoleNavReducer.initial(true, "HOME"))
        assertEquals(ConsoleNavState.SECTION_STORAGE, navState.settingsSection)
        navState = ConsoleNavReducer.cycleSettingsSection(navState, forward = true, visibleSections = visible)
        assertEquals(ConsoleNavState.SECTION_EMULATORS, navState.settingsSection)
        navState = ConsoleNavReducer.cycleSettingsSection(navState, forward = false, visibleSections = visible)
        assertEquals(ConsoleNavState.SECTION_STORAGE, navState.settingsSection)
        navState = ConsoleNavReducer.cycleSettingsSection(navState, forward = false, visibleSections = visible)
        assertEquals(ConsoleNavState.SECTION_EXTERNAL_PLUGINS, navState.settingsSection)
    }

    @Test
    fun `quick actions and HUD badge reflect enabled plugins`() {
        val allActions = PluginRegistry.resolveQuickActions(PluginId.ALL_BUILTIN)
        assertEquals(
            setOf(
                PluginQuickActionId.TAILSCALE_TOGGLE,
                PluginQuickActionId.WAKE_PC,
                PluginQuickActionId.OPEN_USB_ANYWHERE,
                PluginQuickActionId.COMPANION_BLACKOUT,
            ),
            allActions,
        )
        assertTrue(PluginRegistry.isHudBadgeEnabled(PluginHudBadgeId.TAILSCALE_ACTIVE, PluginId.ALL_BUILTIN))

        val minimal = setOf(PluginId.ROMM)
        assertTrue(PluginRegistry.resolveQuickActions(minimal).isEmpty())
        assertFalse(PluginRegistry.isHudBadgeEnabled(PluginHudBadgeId.TAILSCALE_ACTIVE, minimal))
    }

    @Test
    fun `isGameVisible and isPlatformVisible hide disabled sources non-destructively`() {
        val rommGame =
            GameItem(
                id = "romm_10",
                remoteId = "10",
                platformId = "romm_ps2",
                platformSlug = "ps2",
                sourceType = SourceType.ROMM,
                title = "Shadow of the Colossus",
                sortTitle = "shadow of the colossus",
                isInstalled = true,
            )
        val pcGame =
            GameItem(
                id = "pc_42",
                remoteId = "42",
                platformId = "pc_artemis",
                platformSlug = "pc_streaming",
                sourceType = SourceType.PLAYNITE_PC,
                title = "Hades II",
                sortTitle = "hades ii",
                isInstalled = true,
            )
        val localGame =
            GameItem(
                id = "local_7",
                remoteId = "7",
                platformId = "local_gba",
                platformSlug = "gba",
                sourceType = SourceType.LOCAL_ROM,
                title = "Metroid Fusion",
                sortTitle = "metroid fusion",
                isInstalled = true,
            )

        val rommPlatform =
            PlatformItem(
                id = "romm_ps2",
                slug = "ps2",
                fsSlug = "ps2",
                name = "PlayStation 2",
                abbreviation = "PS2",
                sourceType = SourceType.ROMM,
                romCount = 12,
                installedCount = 2,
                totalSizeBytes = 1024L,
            )
        val pcPlatform =
            PlatformItem(
                id = "pc_artemis",
                slug = "pc_streaming",
                fsSlug = "pc_streaming",
                name = "PC Streaming",
                abbreviation = "PC",
                sourceType = SourceType.PLAYNITE_PC,
                romCount = 8,
                installedCount = 8,
                totalSizeBytes = 0L,
            )
        val localPlatform =
            PlatformItem(
                id = "local_gba",
                slug = "gba",
                fsSlug = "gba",
                name = "Game Boy Advance",
                abbreviation = "GBA",
                sourceType = SourceType.LOCAL_ROM,
                romCount = 5,
                installedCount = 5,
                totalSizeBytes = 512L,
            )

        val onlyLocal = setOf(PluginId.STREAMING_HUB)
        assertFalse(PluginRegistry.isGameVisible(rommGame, onlyLocal))
        assertFalse(PluginRegistry.isGameVisible(pcGame, onlyLocal))
        assertTrue(PluginRegistry.isGameVisible(localGame, onlyLocal))
        assertFalse(PluginRegistry.isPlatformVisible(rommPlatform, onlyLocal))
        assertFalse(PluginRegistry.isPlatformVisible(pcPlatform, onlyLocal))
        assertTrue(PluginRegistry.isPlatformVisible(localPlatform, onlyLocal))

        // Re-enabling restores visibility immediately
        val restored = setOf(PluginId.ROMM, PluginId.STREAMING_HUB, PluginId.PC_STREAMING)
        assertTrue(PluginRegistry.isGameVisible(rommGame, restored))
        assertTrue(PluginRegistry.isGameVisible(pcGame, restored))
        assertTrue(PluginRegistry.isPlatformVisible(rommPlatform, restored))
        assertTrue(PluginRegistry.isPlatformVisible(pcPlatform, restored))
    }

    @Test
    fun `turning off Remote Play turns off PC Streaming everywhere and keeps its own toggle`() {
        val on = setOf(PluginId.STREAMING_HUB, PluginId.PC_STREAMING, PluginId.USB_ANYWHERE)
        val off = on - PluginId.STREAMING_HUB
        assertTrue(PluginRegistry.isPcStreamingActive(on))
        assertFalse(PluginRegistry.isPcStreamingActive(off))
        assertFalse(PluginRegistry.isPcStreamingActive(on - PluginId.PC_STREAMING))
        assertEquals(
            setOf(PluginQuickActionId.WAKE_PC, PluginQuickActionId.OPEN_USB_ANYWHERE),
            PluginRegistry.resolveQuickActions(on),
        )
        assertEquals(emptySet<PluginQuickActionId>(), PluginRegistry.resolveQuickActions(off))
    }

    @Test
    fun `LauncherPreferences defaults and Tier-2 contracts serialize cleanly`() {
        val prefs = LauncherPreferences()
        assertTrue(prefs.isPluginEnabled(PluginId.ROMM))
        assertFalse(prefs.isPluginEnabled(PluginId.USB_ANYWHERE))

        val manifest = PluginRegistry.builtinPlugins.first()
        val encodedManifest = json.encodeToString(PluginManifest.serializer(), manifest)
        assertEquals(manifest, json.decodeFromString(PluginManifest.serializer(), encodedManifest))

        val card = CompanionCardSpec(cardId = "thor_now_playing", pluginId = PluginId.ROMM, title = "Now Playing", priority = 10)
        val encodedCard = json.encodeToString(CompanionCardSpec.serializer(), card)
        assertEquals(card, json.decodeFromString(CompanionCardSpec.serializer(), encodedCard))
    }
}
