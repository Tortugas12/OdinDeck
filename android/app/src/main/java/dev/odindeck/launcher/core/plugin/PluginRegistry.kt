package dev.odindeck.launcher.core.plugin

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer

object PluginRegistry {
    val builtinPlugins: List<PluginManifest> =
        listOf(
            PluginManifest(
                id = PluginId.ROMM,
                name = "RomM Server",
                summary = "Sync ROMs, cloud saves, and BIOS files from your RomM server.",
                category = "Library",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.LIBRARY_SOURCE,
                        PluginCapability.SETTINGS_PAGE,
                        PluginCapability.SESSION_HOOK,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_ROMM,
                badgeNote = "BIOS manager in Settings -> Storage",
            ),
            PluginManifest(
                id = PluginId.PC_STREAMING,
                name = "PC Streaming",
                summary = "Stream PC games via Apollo, Artemis, and Playnite Bridge.",
                category = "Streaming",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.LIBRARY_SOURCE,
                        PluginCapability.QUICK_CONSOLE_ACTION,
                        PluginCapability.SETTINGS_PAGE,
                        PluginCapability.LAUNCH_HOOK,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_STREAMING_SERVICES,
                badgeNote = "Requires Remote Play • Controls Playnite PC library & Wake PC",
            ),
            PluginManifest(
                id = PluginId.STREAMING_HUB,
                name = "Remote Play",
                summary = "Dedicated Remote Play tab for Artemis, Moonlight, PXPlay, XBXPlay, Xbox Cloud, Steam Link, and PC Streaming.",
                category = "Streaming",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.HUD_TAB,
                        PluginCapability.SETTINGS_PAGE,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_STREAMING_SERVICES,
                badgeNote = "Controls Remote Play tab",
            ),
            PluginManifest(
                id = PluginId.TAILSCALE,
                name = "Tailscale VPN",
                summary = "Automatic Home LAN and Tailscale failover plus Quick Console VPN toggle.",
                category = "Network",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.HUD_BADGE,
                        PluginCapability.QUICK_CONSOLE_ACTION,
                        PluginCapability.SETTINGS_PAGE,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_TAILSCALE,
                badgeNote = "Controls TS HUD badge",
            ),
            PluginManifest(
                id = PluginId.USB_ANYWHERE,
                name = "USBAnywhere",
                summary = "Optional USB/IP companion for wired controllers and Steam Input over LAN or Tailscale.",
                category = "Network",
                tier = PluginTier.BUILTIN,
                defaultEnabled = false,
                capabilities =
                    setOf(
                        PluginCapability.QUICK_CONSOLE_ACTION,
                        PluginCapability.LAUNCH_HOOK,
                    ),
                settingsSectionKey = null,
                badgeNote = "Configured inside Remote Play",
            ),
            PluginManifest(
                id = PluginId.RETROACHIEVEMENTS,
                name = "RetroAchievements",
                summary = "Track earned achievements, progress counters, and hardcore status.",
                category = "Community",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.SETTINGS_PAGE,
                        PluginCapability.SESSION_HOOK,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_RETROACHIEVEMENTS,
                badgeNote = null,
            ),
            PluginManifest(
                id = PluginId.DUAL_SCREEN_COMPANION,
                name = "Dual-Screen Companion",
                summary = "Live Browsing Inspector, 4-card OLED In-Game Deck, and auto-yield on dual-screen handhelds.",
                category = "Display",
                tier = PluginTier.BUILTIN,
                defaultEnabled = true,
                capabilities =
                    setOf(
                        PluginCapability.COMPANION_CARD,
                        PluginCapability.QUICK_CONSOLE_ACTION,
                        PluginCapability.SETTINGS_PAGE,
                        PluginCapability.SESSION_HOOK,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_DUAL_SCREEN,
                badgeNote = "AYN Thor Pro & multi-display",
            ),
            PluginManifest(
                id = PluginId.JELLYFIN,
                name = "Jellyfin Media",
                summary = "Stream Movies and TV Shows from your self-hosted Jellyfin server with Quick Connect and Media3.",
                category = "Streaming",
                tier = PluginTier.BUILTIN,
                defaultEnabled = false,
                capabilities =
                    setOf(
                        PluginCapability.HUD_TAB,
                        PluginCapability.SETTINGS_PAGE,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_JELLYFIN,
                badgeNote = "Controls Media tab",
            ),
            PluginManifest(
                id = PluginId.SEERR,
                name = "Seerr Media Requests",
                summary = "Discover, search, and request Movies and TV Shows from your self-hosted Seerr server.",
                category = "Streaming",
                tier = PluginTier.BUILTIN,
                defaultEnabled = false,
                capabilities =
                    setOf(
                        PluginCapability.HUD_TAB,
                        PluginCapability.SETTINGS_PAGE,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_JELLYFIN,
                badgeNote = "Requires Jellyfin • Controls Discover → Movies/TV",
            ),
            PluginManifest(
                id = PluginId.REDUMP_IMPORTER,
                name = "Redump Importer",
                summary = "Browse Redump ROM mega-torrents and monitor server qBittorrent transfers.",
                category = "Library",
                tier = PluginTier.BUILTIN,
                defaultEnabled = false,
                capabilities =
                    setOf(
                        PluginCapability.HUD_TAB,
                        PluginCapability.SETTINGS_PAGE,
                    ),
                settingsSectionKey = ConsoleNavState.SECTION_ROMM,
                badgeNote = "Requires RomM • Controls Discover → ROMs & qBittorrent",
            ),
        )

    fun resolveUpgradeDefaults(
        storedPluginIds: Set<String>?,
        legacyUsbAnywhereEnabled: Boolean,
        dualScreenPluginMigrated: Boolean = true,
    ): Set<String> {
        if (storedPluginIds != null) {
            val filtered = storedPluginIds.filterTo(linkedSetOf()) { it in PluginId.ALL_BUILTIN }
            if (!dualScreenPluginMigrated) {
                filtered += PluginId.DUAL_SCREEN_COMPANION
            }
            return filtered
        }
        val defaults = PluginId.DEFAULT_UPGRADE_ENABLED.toMutableSet()
        if (legacyUsbAnywhereEnabled) {
            defaults += PluginId.USB_ANYWHERE
        }
        return defaults
    }

    /** PC Streaming is part of Remote Play. Its own toggle is kept, so turning Remote Play back on restores it. */
    fun isPcStreamingActive(enabledPluginIds: Set<String>): Boolean =
        PluginId.STREAMING_HUB in enabledPluginIds && PluginId.PC_STREAMING in enabledPluginIds

    fun isSeerrActive(
        enabledPluginIds: Set<String>,
        hasSeerrConfigured: Boolean,
    ): Boolean =
        PluginId.JELLYFIN in enabledPluginIds &&
            PluginId.SEERR in enabledPluginIds &&
            hasSeerrConfigured

    fun isRedumpActive(
        enabledPluginIds: Set<String>,
        hasRedumpConfigured: Boolean,
    ): Boolean =
        PluginId.ROMM in enabledPluginIds &&
            PluginId.REDUMP_IMPORTER in enabledPluginIds &&
            hasRedumpConfigured

    fun visibleTabs(
        enabledPluginIds: Set<String>,
        hasLocalMedia: Boolean = false,
        hasSeerrConfigured: Boolean = false,
        hasRedumpConfigured: Boolean = false,
    ): List<ConsoleTab> {
        val seerrActive = isSeerrActive(enabledPluginIds, hasSeerrConfigured)
        val redumpActive = isRedumpActive(enabledPluginIds, hasRedumpConfigured)
        return ConsoleTab.entries.filter { tab ->
            when (tab) {
                ConsoleTab.STREAMING -> PluginId.STREAMING_HUB in enabledPluginIds
                ConsoleTab.MEDIA -> PluginId.JELLYFIN in enabledPluginIds || hasLocalMedia
                ConsoleTab.DISCOVER -> seerrActive || redumpActive
                ConsoleTab.DOWNLOADS ->
                    PluginId.ROMM in enabledPluginIds ||
                        PluginId.JELLYFIN in enabledPluginIds ||
                        redumpActive ||
                        seerrActive
                ConsoleTab.BIOS -> false
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                -> true
            }
        }
    }

    fun visibleSettingsSections(
        @Suppress("UNUSED_PARAMETER") enabledPluginIds: Set<String>,
    ): List<String> = ConsoleNavState.SETTINGS_SECTIONS

    fun pluginIdForSettingsSection(sectionKey: String): String? =
        when (sectionKey.uppercase()) {
            ConsoleNavState.SECTION_ROMM -> PluginId.ROMM
            ConsoleNavState.SECTION_PC_STREAMING -> PluginId.PC_STREAMING
            ConsoleNavState.SECTION_STREAMING_SERVICES -> PluginId.STREAMING_HUB
            ConsoleNavState.SECTION_JELLYFIN -> PluginId.JELLYFIN
            ConsoleNavState.SECTION_TAILSCALE -> PluginId.TAILSCALE
            ConsoleNavState.SECTION_RETROACHIEVEMENTS -> PluginId.RETROACHIEVEMENTS
            ConsoleNavState.SECTION_DUAL_SCREEN -> PluginId.DUAL_SCREEN_COMPANION
            else -> null
        }

    fun resolveQuickActions(enabledPluginIds: Set<String>): Set<PluginQuickActionId> =
        buildSet {
            if (PluginId.TAILSCALE in enabledPluginIds) {
                add(PluginQuickActionId.TAILSCALE_TOGGLE)
            }
            val pcStreamingActive = isPcStreamingActive(enabledPluginIds)
            if (pcStreamingActive) {
                add(PluginQuickActionId.WAKE_PC)
            }
            if (pcStreamingActive && PluginId.USB_ANYWHERE in enabledPluginIds) {
                add(PluginQuickActionId.OPEN_USB_ANYWHERE)
            }
            if (PluginId.DUAL_SCREEN_COMPANION in enabledPluginIds) {
                add(PluginQuickActionId.COMPANION_BLACKOUT)
            }
        }

    fun isHudBadgeEnabled(
        badge: PluginHudBadgeId,
        enabledPluginIds: Set<String>,
    ): Boolean =
        when (badge) {
            PluginHudBadgeId.TAILSCALE_ACTIVE -> PluginId.TAILSCALE in enabledPluginIds
            PluginHudBadgeId.COMPANION_ACTIVE -> PluginId.DUAL_SCREEN_COMPANION in enabledPluginIds
        }

    fun isGameVisible(
        game: GameItem,
        enabledPluginIds: Set<String>,
    ): Boolean =
        when (game.sourceType) {
            SourceType.ROMM -> PluginId.ROMM in enabledPluginIds
            SourceType.PLAYNITE_PC -> isPcStreamingActive(enabledPluginIds)
            SourceType.LOCAL,
            SourceType.LOCAL_ROM,
            SourceType.ANDROID_APP,
            -> true
        }

    fun isPlatformVisible(
        platform: PlatformItem,
        enabledPluginIds: Set<String>,
    ): Boolean =
        when {
            platform.sourceType == SourceType.PLAYNITE_PC ||
                platform.slug.equals("pc_streaming", ignoreCase = true) ||
                platform.id.equals("pc_artemis", ignoreCase = true) ->
                isPcStreamingActive(enabledPluginIds)
            platform.sourceType == SourceType.ROMM ->
                PluginId.ROMM in enabledPluginIds
            else -> true
        }

    fun sanitizeTab(
        tab: ConsoleTab,
        enabledPluginIds: Set<String>,
    ): ConsoleTab {
        val visible = visibleTabs(enabledPluginIds)
        return if (tab in visible) tab else visible.firstOrNull() ?: ConsoleTab.HOME
    }

    fun sanitizeSettingsSection(
        section: String,
        enabledPluginIds: Set<String>,
    ): String {
        val normalized = SettingsFocusReducer.normalizeCategory(section)
        val visible = visibleSettingsSections(enabledPluginIds)
        return visible.firstOrNull { it.equals(normalized, ignoreCase = true) }
            ?: ConsoleNavState.SECTION_STORAGE
    }
}
