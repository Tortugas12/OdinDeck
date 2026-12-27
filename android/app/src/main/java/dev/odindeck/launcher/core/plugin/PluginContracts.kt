package dev.odindeck.launcher.core.plugin

import kotlinx.serialization.Serializable

object PluginId {
    const val ROMM = "romm"
    const val PC_STREAMING = "pc_streaming"
    const val STREAMING_HUB = "streaming_hub"
    const val TAILSCALE = "tailscale"
    const val USB_ANYWHERE = "usbanywhere"
    const val RETROACHIEVEMENTS = "retroachievements"
    const val DUAL_SCREEN_COMPANION = "dual_screen_companion"
    const val JELLYFIN = "jellyfin"
    const val SEERR = "seerr"
    const val REDUMP_IMPORTER = "redump_importer"

    val ALL_BUILTIN: Set<String> =
        setOf(
            ROMM,
            PC_STREAMING,
            STREAMING_HUB,
            TAILSCALE,
            USB_ANYWHERE,
            RETROACHIEVEMENTS,
            DUAL_SCREEN_COMPANION,
            JELLYFIN,
            SEERR,
            REDUMP_IMPORTER,
        )

    /** Existing v1.0.0 installs keep all previously always-on integrations active on upgrade. */
    val DEFAULT_UPGRADE_ENABLED: Set<String> =
        setOf(ROMM, PC_STREAMING, STREAMING_HUB, TAILSCALE, RETROACHIEVEMENTS, DUAL_SCREEN_COMPANION)
}

@Serializable
enum class PluginTier {
    BUILTIN,
    EXTERNAL_APK,
}

@Serializable
enum class PluginCapability {
    LIBRARY_SOURCE,
    HUD_TAB,
    HUD_BADGE,
    QUICK_CONSOLE_ACTION,
    SETTINGS_PAGE,
    LAUNCH_HOOK,
    SESSION_HOOK,
    COMPANION_CARD,
}

enum class PluginQuickActionId {
    TAILSCALE_TOGGLE,
    WAKE_PC,
    OPEN_USB_ANYWHERE,
    COMPANION_BLACKOUT,
}

enum class PluginHudBadgeId {
    TAILSCALE_ACTIVE,
    COMPANION_ACTIVE,
}

/** Tier-2-ready companion display card descriptor (consumed in rev_14 Thor & rev_15 XR). */
@Serializable
data class CompanionCardSpec(
    val cardId: String,
    val pluginId: String,
    val title: String,
    val priority: Int = 100,
)

@Serializable
data class PluginManifest(
    val id: String,
    val name: String,
    val summary: String,
    val category: String,
    val tier: PluginTier = PluginTier.BUILTIN,
    val defaultEnabled: Boolean = true,
    val capabilities: Set<PluginCapability> = emptySet(),
    val settingsSectionKey: String? = null,
    val badgeNote: String? = null,
)
